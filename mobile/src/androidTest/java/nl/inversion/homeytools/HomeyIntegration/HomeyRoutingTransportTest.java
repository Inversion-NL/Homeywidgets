package nl.inversion.homeytools.HomeyIntegration;

import android.content.Context;
import android.content.ContextWrapper;
import androidx.test.platform.app.InstrumentationRegistry;
import org.json.JSONObject;
import org.junit.Test;
import java.io.File;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

/** Exercises actual route selection without a real Homey or a network. */
public final class HomeyRoutingTransportTest {
    /** Checks local preference, one mutation after fallback and the persisted LAN refresh. */
    @Test
    public void fallsBackAfterLocalProbeFailureAndRefreshesLocalHint() throws Exception {
        Context target = InstrumentationRegistry.getInstrumentation().getTargetContext();
        File dir = java.nio.file.Files.createTempDirectory(target.getNoBackupFilesDir().toPath(), "routing-").toFile();
        Context isolated = new ContextWrapper(target) {
            /** Redirects encrypted fixture writes away from the user's saved connection. */
            @Override public File getNoBackupFilesDir() { return dir; }
            /** Keeps permission behavior deterministic in the route test. */
            @Override public Context getApplicationContext() { return this; }
            /** Simulates an already granted LAN permission. */
            @Override public int checkSelfPermission(String permission) { return android.content.pm.PackageManager.PERMISSION_GRANTED; }
        };
        try {
            HomeyConnectionStore storage = new HomeyConnectionStore(isolated);
            URI local = URI.create("https://192-0-2-142.homey.homeylocal.com");
            URI relay = URI.create("https://route-fixture.connect.athom.com");
            String replacement = "https://192-0-2-143.homey.homeylocal.com";
            storage.saveInstallation(storage.installation().put("automaticRoute", true)
                    .put("origin", local.toString()).put("key", "fixture-key").put("homeyId", "route-fixture")
                    .put("localUrl", local.toString()).put("cloudUrl", relay.toString()));
            List<String> operations = new ArrayList<>();
            HomeyRoutingTransport router = new HomeyRoutingTransport(isolated, storage, (origin, key, op, body, deadline) -> {
                operations.add(origin.getHost() + " " + op);
                if (origin.equals(local)) throw new UnknownHostException();
                if (op == HomeyRestClient.Operation.INFO) {
                    return new HomeyRestClient.Reply(200, "{\"protocolVersion\":1,\"appId\":\"nl.inversion.homeytools\","
                            + "\"homeyId\":\"route-fixture\",\"localUrl\":\"" + replacement + "\",\"cloudUrl\":null}");
                }
                assertEquals("{\"messageId\":\"same\"}", body);
                return new HomeyRestClient.Reply(200, "{}");
            });
            assertEquals(200, router.send(local, "fixture-key", HomeyRestClient.Operation.SNAPSHOT,
                    "{\"messageId\":\"same\"}", 10_000).status);
            assertEquals(Arrays.asList(local.getHost() + " INFO", relay.getHost() + " INFO",
                    relay.getHost() + " SNAPSHOT"), operations);
            assertEquals(replacement, storage.installation().getString("localUrl"));
        } finally {
            File[] files = dir.listFiles();
            if (files != null) for (File file : files) file.delete();
            dir.delete();
        }
    }
}
