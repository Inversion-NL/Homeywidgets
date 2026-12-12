package nl.inversion.homeytools.HomeyIntegration;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

import java.net.URI;

/** Checks HTTPS origin normalization and construction of the protected endpoint prefix. */
public class HomeyOriginTest {
    @Test
    public void normalizesHttpsOriginAndUsesFullAppPrefix() {
        assertEquals(URI.create("https://example.test"), HomeyRestClient.origin("HTTPS://EXAMPLE.TEST:443/"));
        assertEquals("/api/app/nl.inversion.homeytools/v1/battery/snapshot",
                HomeyRestClient.PREFIX + HomeyRestClient.Operation.SNAPSHOT.path);
    }

    @Test
    public void rejectsCredentialsPathsAndInsecureOrigins() {
        for (String invalid : new String[]{"http://example.test", "https://user@example.test",
                "https://example.test/api", "https://example.test/?x=1", "https://example.test/#other",
                "https://example.test:65536", "https://", "example.test"}) {
            assertThrows(IllegalArgumentException.class, () -> HomeyRestClient.origin(invalid));
        }
    }
}
