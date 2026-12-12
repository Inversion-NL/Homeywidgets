package nl.inversion.homeytools.HomeyIntegration;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.fail;

/** Verifies the phone pairing codec using only local protocol fixtures. */
public final class PhoneBindingProtocolTest {
    private static final String DEVICE = "11111111-1111-4111-8111-111111111111";
    private static final String REFERENCE = "22222222-2222-4222-8222-222222222222";
    private static final String INSTALLATION = "33333333-3333-4333-8333-333333333333";

    /** Verifies that routing data is echoed and unknown device availability remains null. */
    @Test
    public void verifiesBoundReceiptAndUnknownAvailability() throws Exception {
        PhoneBindingProtocol.PairingCode qr = PhoneBindingProtocol.scan(qr(), 1);
        JSONObject claim = new JSONObject(qr.claim(INSTALLATION));
        assertEquals(5, claim.length());
        assertEquals(REFERENCE, claim.getString("pairingReference"));
        JSONObject receipt = new JSONObject().put("protocolVersion", 1).put("accepted", true)
                .put("deviceId", DEVICE).put("installationId", INSTALLATION)
                .put("bindingVersion", 2).put("state", "active");
        PhoneBindingProtocol.Binding binding = PhoneBindingProtocol.confirm(receipt, claim);
        assertEquals(2, binding.bindingVersion);
        receipt.put("appId", HomeyRestClient.APP_ID).put("homeyId", "homey")
                .put("available", JSONObject.NULL);
        assertNull(PhoneBindingProtocol.availability(receipt, "homey", binding));
    }

    /** Rejects a QR that contains duplicate fields even when the parsed values would otherwise match. */
    @Test
    public void rejectsDuplicateQrField() throws Exception {
        try {
            PhoneBindingProtocol.scan(qr().replace("{", "{\"protocolVersion\":1,"), 1);
            fail("Duplicate field accepted");
        } catch (JSONException expected) {
            assertEquals("Duplicate JSON field", expected.getMessage());
        }
    }

    /** Checks exact paste/QR validation and rejects unsafe destinations before credentials leave Android. */
    @Test
    public void verifiesOfficialNullableRoutes() throws Exception {
        JSONObject fixture = new JSONObject(qr());
        PhoneBindingProtocol.PairingCode parsed = PhoneBindingProtocol.scan(" \n" + qr() + "\n ", 1);
        assertEquals("192-0-2-42.homey.homeylocal.com", parsed.local.getHost());
        assertEquals("homey.connect.athom.com", parsed.relay.getHost());
        assertNull(PhoneBindingProtocol.scan(fixture.put("localUrl", JSONObject.NULL).toString(), 1).local);
        for (String unsafe : new String[]{"https://wrong.connect.athom.com", "http://homey.connect.athom.com",
                "https://homey.connect.athom.com:444", "https://homey.connect.athom.com/path"}) {
            try {
                PhoneBindingProtocol.scan(fixture.put("cloudUrl", unsafe).toString(), 1);
                fail("Unsafe relay accepted");
            } catch (JSONException expected) {
                assertEquals("Invalid route hint", expected.getMessage());
            }
        }
        assertFalseFallback();
    }

    /** Ensures authorization, throttling and TLS are never classified as connectivity fallback. */
    private static void assertFalseFallback() {
        for (int status : new int[]{401, 403, 429, 503}) {
            org.junit.Assert.assertFalse(HomeyRoutingTransport.unavailable(new HomeyRestClient.Reply(status, "")));
        }
        org.junit.Assert.assertFalse(HomeyRoutingTransport.unavailable(
                new HomeyRestClient.Reply(0, "", HomeyRestClient.Code.TLS_ERROR)));
        org.junit.Assert.assertTrue(HomeyRoutingTransport.unavailable(
                new HomeyRestClient.Reply(0, "", HomeyRestClient.Code.TIMEOUT)));
    }

    /** Supplies an owner-issued phone QR fixture with a fixed millisecond expiry. */
    private static String qr() throws JSONException {
        return new JSONObject().put("protocolVersion", 1).put("appId", HomeyRestClient.APP_ID)
                .put("deviceType", "phone").put("homeyId", "homey").put("deviceId", DEVICE)
                .put("pairingReference", REFERENCE).put("expiresAt", 300_000)
                .put("localUrl", "https://192-0-2-42.homey.homeylocal.com")
                .put("cloudUrl", "https://homey.connect.athom.com").toString();
    }
}
