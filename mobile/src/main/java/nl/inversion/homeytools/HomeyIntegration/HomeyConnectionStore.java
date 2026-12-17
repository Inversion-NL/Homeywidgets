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
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Stores Homey connection and installation records in the no-backup directory.
 * Android Keystore protects the AES-GCM key; associated data binds each ciphertext to its record type.
 */
final class HomeyConnectionStore {
    private static final String ALIAS = "homey_poc_connection_v1";
    private static final int IV_BYTES = 12;

    enum Route { LOCAL, RELAY, SIMULATION }

    /** A verified origin, its bearer key and the optional confirmed phone binding. */
    static final class Binding {
        final URI origin;
        final String key;
        final String phoneId;
        /** Server-confirmed routing tuple, absent until a claim has completed. */
        final PhoneBindingProtocol.Binding tuple;

        /** Retains the validated binding for both snapshot and status requests. */
        Binding(URI origin, String key, PhoneBindingProtocol.Binding tuple) {
            this.origin = origin;
            this.key = key;
            this.tuple = tuple;
            this.phoneId = tuple == null ? null : tuple.deviceId;
        }
    }

    private static HomeyConnectionStore shared;
    private final File directory;
    private final String record;
    private volatile long installationRevision;
    private static HomeyConnectionStore simulator;

    static synchronized HomeyConnectionStore get(Context context) {
        if (shared == null) shared = new HomeyConnectionStore(context.getApplicationContext());
        return shared;
    }

    /** Opens the installation's live record. */
    HomeyConnectionStore(Context context) {
        this(context, "homey_installation_v1");
    }

    /** Separates live credentials and identity from offline fixtures. */
    private HomeyConnectionStore(Context context, String record) {
        directory = context.getNoBackupFilesDir();
        this.record = record;
    }

    /** Returns the installation record for the explicitly selected transport. */
    static synchronized HomeyConnectionStore forRoute(Context context, Route route) {
        if (route != Route.SIMULATION) return get(context);
        if (simulator == null) simulator = new HomeyConnectionStore(context, "homey_simulation_v1");
        return simulator;
    }

    /** Loads the route's verified connection and any completed phone binding. */
    synchronized Binding read(Route route) throws IOException, GeneralSecurityException, JSONException {
        JSONObject state = installation();
        JSONObject pending = state.optJSONObject("claimConnection");
        JSONObject connection = pending == null ? state : pending;
        if (!connection.has("origin") || !connection.optBoolean("automaticRoute") && !route.name().equals(connection.opt("route"))) {
            return null;
        }
        JSONObject saved = state.has("claim") ? null : state.optJSONObject("binding");
        PhoneBindingProtocol.Binding tuple = saved == null ? null : new PhoneBindingProtocol.Binding(
                saved.getString("deviceId"), saved.getString("installationId"), saved.getLong("bindingVersion"));
        if (route == Route.SIMULATION && tuple != null) HomeySimulationTransport.restore(tuple);
        return new Binding(HomeyRestClient.origin(connection.getString("origin")), connection.getString("key"), tuple);
    }

    /** Refreshes only the LAN hint if the authenticated connection and claim have not changed. */
    synchronized void refreshLocalRoute(JSONObject previous, URI replacement)
            throws IOException, GeneralSecurityException, JSONException {
        JSONObject current = installation();
        if (!current.toString().equals(previous.toString())) return;
        current.put("localUrl", replacement.toString());
        writeVerified(installationFile(), record, current);
    }

    /** Allows the standalone Events demo only before this installation is configured for live use. */
    synchronized boolean hasLiveEventsConnection() throws IOException, GeneralSecurityException, JSONException {
        JSONObject state = readEncrypted(installationFile(), record);
        return state != null && (state.has("origin") || state.has("binding")
                || state.has("claim") || state.has("claimConnection"));
    }

    /** Loads the confidential installation record, creating a random UUID on first use. */
    synchronized JSONObject installation() throws IOException, GeneralSecurityException, JSONException {
        JSONObject state = readEncrypted(installationFile(), record);
        if (state != null) return state;
        state = new JSONObject().put("installationId", UUID.randomUUID().toString());
        saveInstallation(state);
        return state;
    }

    /** Replaces the installation's connection, binding or pending claim as one atomic transaction. */
    synchronized void saveInstallation(JSONObject state) throws IOException, GeneralSecurityException, JSONException {
        boolean previouslySaved = installationFile().getBaseFile().exists();
        installationRevision++;
        writeVerified(installationFile(), record, state);
        if (previouslySaved && eventsInstallationChanged != null) eventsInstallationChanged.run();
    }

    /** Lets local diagnostics discard a snapshot after a connection, binding or claim write. */
    long installationRevision() { return installationRevision; }

    private Runnable eventsInstallationChanged;

    /** Listens for atomic installation updates without receiving connection secrets. */
    synchronized void onEventsInstallationChanged(Runnable listener) {
        eventsInstallationChanged = listener;
    }

    /** Reads one Events record from the live or simulated installation's private namespace. */
    synchronized JSONObject events(boolean queue) throws IOException, GeneralSecurityException, JSONException {
        String name = record + (queue ? "_events_queue" : "_events_catalog");
        if (!queue && new File(directory, name + ".blocked").exists()) {
            throw new IOException("Events catalog requires successful refresh");
        }
        return readEncrypted(new AtomicFile(new File(directory, name)), name);
    }

    /** Persists Events independently of whole-installation or telemetry writes. */
    synchronized void saveEvents(boolean queue, JSONObject data)
            throws IOException, GeneralSecurityException, JSONException {
        String name = record + (queue ? "_events_queue" : "_events_catalog");
        AtomicFile file = new AtomicFile(new File(directory, name));
        if (queue) {
            writeVerified(file, name, data);
            return;
        }
        // If atomic replacement fails, the previous catalog could otherwise reappear on restart.
        File blocked = new File(directory, name + ".blocked");
        try {
            writeVerified(file, name, data);
        } catch (IOException | GeneralSecurityException | JSONException | RuntimeException failure) {
            // Best effort, even if the Keystore is unavailable. The in-memory guard remains set.
            if (!blocked.createNewFile() && !blocked.exists()) throw new IOException(failure);
            throw failure;
        }
        if (blocked.exists() && !blocked.delete()) throw new IOException("Events cache still blocked");
    }

    /** Indicates that a known generation lost its counters and needs explicit binding repair. */
    static final class GeofenceHistoryLost extends IOException {
        /** Keeps the reported error free of device identifiers or payloads. */
        GeofenceHistoryLost() { super("Geofence history missing for this binding"); }
    }

    /** Reads the encrypted outbox and fails closed if the active generation previously used it. */
    synchronized JSONObject geofences(String generation) throws IOException, GeneralSecurityException, JSONException {
        JSONObject witness = readEncrypted(geofenceWitnessFile(), record + "_geofence_witness");
        String initialized = witness == null ? "" : witness.optString("generation");
        if (!initialized.isEmpty() && !generation.equals(initialized)) return new JSONObject();
        JSONObject state = readEncrypted(geofenceFile(), record + "_geofences");
        if (GeofenceState.historyMissing(generation, initialized, state == null ? "" : state.optString("generation"))) {
            throw new GeofenceHistoryLost();
        }
        return state == null ? new JSONObject() : state;
    }

    /** Saves counters before a generation witness; callers cannot send until both writes finish. */
    synchronized void saveGeofences(JSONObject state) throws IOException, GeneralSecurityException, JSONException {
        String generation = state.getString("generation");
        JSONObject witness = readEncrypted(geofenceWitnessFile(), record + "_geofence_witness");
        writeVerified(geofenceFile(), record + "_geofences", state);
        if (witness == null || !generation.equals(witness.opt("generation"))) {
            writeVerified(geofenceWitnessFile(), record + "_geofence_witness",
                    new JSONObject().put("generation", generation));
        }
    }

    /** Keeps consent and the outbox independent of pairing's whole-installation writes. */
    synchronized JSONObject androidAuto() throws IOException, GeneralSecurityException, JSONException {
        JSONObject state = readEncrypted(androidAutoFile(), record + "_android_auto");
        return state == null ? new JSONObject() : state;
    }

    /** Commits consent, ordering watermark and pending payload together before dispatch. */
    synchronized void saveAndroidAuto(JSONObject state) throws IOException, GeneralSecurityException, JSONException {
        writeVerified(androidAutoFile(), record + "_android_auto", state);
    }

    private AtomicFile androidAutoFile() {
        return new AtomicFile(new File(directory, record + "_android_auto"));
    }

    /** Keeps geofence ciphertext independent of whole-record pairing updates. */
    private AtomicFile geofenceFile() {
        return new AtomicFile(new File(directory, record + "_geofences"));
    }

    /** Retains evidence of first use if only the outbox file is lost. */
    private AtomicFile geofenceWitnessFile() {
        return new AtomicFile(new File(directory, record + "_geofence_witness"));
    }

    /** Resolves the installation file inside Android's excluded-from-backup directory. */
    private AtomicFile installationFile() {
        return new AtomicFile(new File(directory, record));
    }

    /** Authenticates and decrypts one local record, returning null only when it has not been written. */
    private static JSONObject readEncrypted(AtomicFile file, String identity)
            throws IOException, GeneralSecurityException, JSONException {
        byte[] encrypted;
        try {
            encrypted = file.readFully();
        } catch (FileNotFoundException missing) {
            if (file.getBaseFile().exists()) throw missing;
            return null;
        }
        if (encrypted.length <= IV_BYTES) throw new IOException();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), new GCMParameterSpec(128, encrypted, 0, IV_BYTES));
        cipher.updateAAD(identity.getBytes(StandardCharsets.UTF_8));
        return new JSONObject(new String(
                cipher.doFinal(encrypted, IV_BYTES, encrypted.length - IV_BYTES), StandardCharsets.UTF_8));
    }

    /** Verifies the atomic write before allowing a committed record to drive network I/O. */
    private static void writeVerified(AtomicFile file, String identity, JSONObject state)
            throws IOException, GeneralSecurityException, JSONException {
        writeEncrypted(file, identity, state);
        JSONObject verified = readEncrypted(file, identity);
        if (verified == null || !state.toString().equals(verified.toString())) {
            throw new IOException("Protected state was not committed");
        }
    }

    /** Encrypts a local record with AES-GCM and atomically commits it with a fresh IV. */
    private static void writeEncrypted(AtomicFile file, String identity, JSONObject state)
            throws IOException, GeneralSecurityException {
        byte[] plain = state.toString().getBytes(StandardCharsets.UTF_8);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, secretKey());
        cipher.updateAAD(identity.getBytes(StandardCharsets.UTF_8));
        byte[] encrypted = cipher.doFinal(plain);
        byte[] data = ByteBuffer.allocate(IV_BYTES + encrypted.length).put(cipher.getIV()).put(encrypted).array();
        FileOutputStream output = file.startWrite();
        try {
            output.write(data);
            output.getFD().sync();
            file.finishWrite(output);
        } catch (IOException error) {
            file.failWrite(output);
            throw error;
        }
    }

    /** Loads or creates the non-exportable Android Keystore AES key. */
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
