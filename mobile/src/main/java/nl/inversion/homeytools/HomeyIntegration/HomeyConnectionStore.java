package nl.inversion.homeytools.HomeyIntegration;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Stores each live route's connection and phone binding in the app's no-backup directory.
 * Android Keystore protects the AES-GCM key. The route is authenticated with each
 * ciphertext so a stored local binding cannot be reused as a relay binding.
 */
final class HomeyConnectionStore {
    private static final String ALIAS = "homey_poc_connection_v1";
    private static final int IV_BYTES = 12;

    enum Route { LOCAL, RELAY, SIMULATION }

    /** A verified origin, its bearer key and the optional phone UUID fetched on that route. */
    static final class Binding {
        final URI origin;
        final String key;
        final String phoneId;

        Binding(URI origin, String key, String phoneId) {
            this.origin = origin;
            this.key = key;
            this.phoneId = phoneId;
        }
    }

    private static HomeyConnectionStore shared;
    private final File directory;

    static synchronized HomeyConnectionStore get(Context context) {
        if (shared == null) shared = new HomeyConnectionStore(context.getApplicationContext());
        return shared;
    }

    HomeyConnectionStore(Context context) {
        directory = context.getNoBackupFilesDir();
    }

    /** Loads a route's binding, or returns null if the binding file is absent. */
    synchronized Binding read(Route route) throws IOException, GeneralSecurityException, JSONException {
        byte[] encrypted;
        try {
            encrypted = file(route).readFully();
        } catch (FileNotFoundException missing) {
            return null;
        }
        if (encrypted.length <= IV_BYTES) throw new IOException();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), new GCMParameterSpec(128, encrypted, 0, IV_BYTES));
        cipher.updateAAD(route.name().getBytes(StandardCharsets.UTF_8));
        JSONObject json = new JSONObject(new String(
                cipher.doFinal(encrypted, IV_BYTES, encrypted.length - IV_BYTES), StandardCharsets.UTF_8));
        return new Binding(HomeyRestClient.origin(json.getString("origin")), json.getString("key"),
                json.has("phone") ? json.getString("phone") : null);
    }

    /** Atomically replaces a live route's encrypted binding. */
    synchronized void write(Route route, Binding binding) throws IOException, GeneralSecurityException, JSONException {
        byte[] plain = new JSONObject().put("origin", binding.origin.toString()).put("key", binding.key)
                .put("phone", binding.phoneId).toString().getBytes(StandardCharsets.UTF_8);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, secretKey());
        cipher.updateAAD(route.name().getBytes(StandardCharsets.UTF_8));
        byte[] encrypted = cipher.doFinal(plain);
        byte[] data = ByteBuffer.allocate(IV_BYTES + encrypted.length).put(cipher.getIV()).put(encrypted).array();
        AtomicFile file = file(route);
        FileOutputStream output = file.startWrite();
        try {
            output.write(data);
            file.finishWrite(output);
        } catch (IOException error) {
            file.failWrite(output);
            throw error;
        }
    }

    /** Removes the route's saved origin, bearer key and phone UUID together. */
    synchronized void clear(Route route) {
        file(route).delete();
    }

    private AtomicFile file(Route route) {
        if (route == Route.SIMULATION) throw new IllegalArgumentException();
        return new AtomicFile(new File(directory, "homey_poc_" + route.name()));
    }

    private static SecretKey secretKey() throws GeneralSecurityException, IOException {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey existing = (SecretKey) store.getKey(ALIAS, null);
        if (existing != null) return existing;
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build());
        return generator.generateKey();
    }
}
