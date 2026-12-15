package nl.inversion.homeytools.HomeyIntegration;

import android.content.Context;
import android.content.ContextWrapper;

import androidx.test.platform.app.InstrumentationRegistry;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.net.URI;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

/** Real Keystore and AtomicFile, private fixture directory and a network-free router. */
public class AndroidAutoStorageTest {
    @Test public void persistedBarrierSurvivesReopenAndRoutesWithoutAFeatureFlag() throws Exception {
        Context target = InstrumentationRegistry.getInstrumentation().getTargetContext();
        File dir = Files.createTempDirectory(target.getNoBackupFilesDir().toPath(), "auto-test-").toFile();
        Context isolated = new ContextWrapper(target) {
            @Override public File getNoBackupFilesDir() { return dir; }
            @Override public Context getApplicationContext() { return this; }
        };
        try {
            HomeyConnectionStore storage = new HomeyConnectionStore(isolated);
            URI relay = URI.create("https://auto-fixture.connect.athom.com");
            storage.saveInstallation(storage.installation().put("automaticRoute", true)
                    .put("homeyId", "auto-fixture").put("origin", relay.toString())
                    .put("localUrl", JSONObject.NULL).put("cloudUrl", relay.toString()).put("key", "fixture"));
            PhoneBindingProtocol.Binding tuple = new PhoneBindingProtocol.Binding(
                    "11111111-1111-4111-8111-111111111111", "22222222-2222-4222-8222-222222222222", 1);
            AndroidAutoState state = new AndroidAutoState(new JsonObject(), tuple, "generation", "epoch");
            long now = System.currentTimeMillis();
            state.consent(true, now);
            String original = state.head().body;
            storage.saveAndroidAuto(new JSONObject(state.data.toString()));
            HomeyConnectionStore reopened = new HomeyConnectionStore(isolated);
            AndroidAutoState restored = new AndroidAutoState(
                    JsonParser.parseString(reopened.androidAuto().toString()).getAsJsonObject(), tuple, "generation", "epoch");
            assertEquals(original, restored.head().body);
            List<HomeyRestClient.Operation> calls = new ArrayList<>();
            HomeyRoutingTransport router = new HomeyRoutingTransport(isolated, reopened, (origin, key, op, body, budget) -> {
                calls.add(op);
                assertEquals(relay, origin);
                assertEquals("fixture", key);
                if (op == HomeyRestClient.Operation.INFO) {
                    return new HomeyRestClient.Reply(200, "{\"protocolVersion\":1,\"appId\":\"nl.inversion.homeytools\","
                            + "\"homeyId\":\"auto-fixture\",\"localUrl\":null,\"features\":[]}");
                }
                assertEquals(original, body);
                return new HomeyRestClient.Reply(200, "{\"protocolVersion\":1,\"accepted\":true,\"duplicate\":true,"
                        + "\"messageId\":\"" + restored.head().id + "\",\"receivedAt\":" + now + "}");
            });
            HomeyRestClient.Reply reply = router.send(relay, "fixture", HomeyRestClient.Operation.ANDROID_AUTO,
                    original, 10_000);
            restored.complete(restored.head(), reply, now, 0);
            assertEquals(Arrays.asList(HomeyRestClient.Operation.INFO, HomeyRestClient.Operation.ANDROID_AUTO), calls);
            assertEquals(AndroidAutoState.Phase.ACTIVE, restored.phase());
            assertNull(restored.head());
            assertTrue(restored.pending());
        } finally {
            File[] files = dir.listFiles();
            if (files != null) for (File file : files) Files.deleteIfExists(file.toPath());
            Files.deleteIfExists(dir.toPath());
        }
    }
}
