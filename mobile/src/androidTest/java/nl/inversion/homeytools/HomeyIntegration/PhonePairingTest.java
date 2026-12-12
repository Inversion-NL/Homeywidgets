package nl.inversion.homeytools.HomeyIntegration;

import android.content.Context;
import android.content.ContextWrapper;

import androidx.test.platform.app.InstrumentationRegistry;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.fail;

/** Exercises durable pairing and credential replacement with a fake transport and isolated storage. */
public final class PhonePairingTest {
    private static final String DEVICE = "11111111-1111-4111-8111-111111111111";

    /** Reopens storage after a lost response and recovers the same claim after its original expiry. */
    @Test
    public void recoversClaimAndReplacesOnlyValidatedCredential() throws Exception {
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        File directory = new File(app.getNoBackupFilesDir(), "pairing-test-" + UUID.randomUUID());
        if (!directory.mkdir()) throw new IOException("Cannot create isolated test directory");
        Context context = new ContextWrapper(app) {
            /** Redirects pairing state to the disposable instrumentation test fixture. */
            @Override
            public File getNoBackupFilesDir() {
                return directory;
            }
        };
        try {
            HomeyConnectionStore storage = new HomeyConnectionStore(context);
            AtomicReference<String> sent = new AtomicReference<>();
            HomeyRestClient.Transport fake = (origin, key, operation, body, deadline) -> {
                try {
                    return respond(sent, key, operation, body);
                } catch (JSONException error) {
                    throw new IOException("Malformed test fixture", error);
                }
            };
            PhonePairing flow = new PhonePairing(storage, fake);
            flow.configure(URI.create("https://homey.example.invalid"), "original-test-key");
            long now = System.currentTimeMillis();
            long expiry = now + 60_000;
            flow.stage(new PhoneBindingProtocol.PairingCode("test-homey", DEVICE, UUID.randomUUID().toString(),
                    expiry), now);
            String installationId = storage.installation().getString("installationId");
            try {
                flow.claim(now);
                fail("Expected response loss");
            } catch (IOException expected) {
                assertEquals("Fixture response lost", expected.getMessage());
            }
            HomeyConnectionStore reopened = new HomeyConnectionStore(context);
            PhonePairing recovered = new PhonePairing(reopened, fake);
            assertEquals(installationId, recovered.claim(expiry + 1).installationId);
            assertFalse(reopened.installation().has("claim"));
            try {
                recovered.repairKey("rejected-test-key");
                fail("Expected rejection");
            } catch (PhonePairing.Rejected expected) {
                assertEquals("HTTP_403", expected.getMessage());
            }
            assertEquals("original-test-key", reopened.installation().getString("key"));
            assertNull(recovered.repairKey("replacement-test-key"));
            assertEquals("replacement-test-key", reopened.installation().getString("key"));
            assertEquals(installationId, reopened.installation().getString("installationId"));
            assertEquals(2, reopened.installation().getJSONObject("binding").getInt("bindingVersion"));
        } finally {
            File[] files = directory.listFiles();
            if (files != null) {
                for (File file : files) file.delete();
            }
            directory.delete();
        }
    }

    /** Returns strict example responses, losing only the first claim reply after recording its body. */
    private static HomeyRestClient.Reply respond(AtomicReference<String> sent, String key,
            HomeyRestClient.Operation operation, String body) throws JSONException, IOException {
        if ("rejected-test-key".equals(key)) return new HomeyRestClient.Reply(403, null);
        JSONObject result = new JSONObject().put("protocolVersion", 1);
        switch (operation) {
            case INFO:
                result.put("appId", HomeyRestClient.APP_ID).put("homeyId", "test-homey")
                        .put("appVersion", "1.0.0").put("features", new org.json.JSONArray().put("poc.echo"));
                break;
            case CLAIM:
                if (sent.compareAndSet(null, body)) throw new IOException("Fixture response lost");
                assertEquals(sent.get(), body);
                result.put("accepted", true).put("deviceId", DEVICE).put("state", "active")
                        .put("installationId", new JSONObject(body).getString("installationId")).put("bindingVersion", 2);
                break;
            case VALIDATE:
                result = new JSONObject(body).put("accepted", true).put("state", "active")
                        .put("homeyId", "test-homey").put("appId", HomeyRestClient.APP_ID)
                        .put("available", JSONObject.NULL);
                break;
            default:
                throw new AssertionError(operation);
        }
        return new HomeyRestClient.Reply(200, result.toString());
    }
}
