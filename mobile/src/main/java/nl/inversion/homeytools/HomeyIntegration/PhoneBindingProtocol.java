package nl.inversion.homeytools.HomeyIntegration;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URI;
import java.util.UUID;

/** Encodes the Homey v1 phone binding requests and validates owner-issued pairing data. */
final class PhoneBindingProtocol {
    private static final long MAX_SAFE_INTEGER = 9_007_199_254_740_991L;

    /** Prevents construction of this stateless protocol codec. */
    private PhoneBindingProtocol() {}

    /**
     * Parses a newly scanned QR at the supplied epoch millisecond time.
     * @throws IOException if the text is not a single strict JSON object
     * @throws JSONException if the object is malformed, expired or addressed to another app
     */
    static PairingCode scan(String text, long now) throws IOException, JSONException {
        if (text == null || text.length() > 4096) throw new JSONException("Invalid pairing code");
        JSONObject qr = HomeyRestClient.strictObject(text);
        String homeyId = string(qr, "homeyId");
        String deviceId = string(qr, "deviceId");
        String reference = string(qr, "pairingReference");
        if (qr.length() != 9 || !versionOne(qr) || !HomeyRestClient.APP_ID.equals(qr.opt("appId"))
                || !"phone".equals(qr.opt("deviceType"))
                || !homeyId.matches("[a-zA-Z0-9_-]{1,80}")
                || !HomeyRestClient.phoneId(deviceId)
                || !HomeyRestClient.phoneId(reference)
                || integer(qr.opt("expiresAt")) <= now) {
            throw new JSONException("Invalid or expired pairing code");
        }
        return new PairingCode(homeyId, deviceId, reference, integer(qr.opt("expiresAt")),
                route(qr, "localUrl", homeyId), route(qr, "cloudUrl", homeyId));
    }

    /** Validates the official address form before a credential can be sent there. */
    static URI route(JSONObject object, String field, String homeyId) throws JSONException {
        Object value = object.get(field);
        if (value == JSONObject.NULL) return null;
        if (!(value instanceof String)) throw new JSONException("Invalid route hint");
        try {
            URI raw = URI.create((String) value);
            if (raw.getPort() != -1) throw new IllegalArgumentException();
            URI origin = HomeyRestClient.origin(raw.toString());
            String host = origin.getHost();
            if ("cloudUrl".equals(field)) {
                if (!homeyId.matches("[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?")
                        || !host.equalsIgnoreCase(homeyId + ".connect.athom.com")) throw new IllegalArgumentException();
            } else {
                String suffix = ".homey.homeylocal.com";
                if (!host.endsWith(suffix)) throw new IllegalArgumentException();
                String address = host.substring(0, host.length() - suffix.length());
                if (!address.matches("(?:[0-9]{1,3}-){3}[0-9]{1,3}")) throw new IllegalArgumentException();
                for (String part : address.split("-")) {
                    if (Integer.parseInt(part) > 255) throw new IllegalArgumentException();
                }
            }
            return origin;
        } catch (IllegalArgumentException unsafe) {
            throw new JSONException("Invalid route hint");
        }
    }

    /** Owner-provided routes and confidential pairing reference. */
    static final class PairingCode {
        final String homeyId;
        final String deviceId;
        private final String reference;
        /** Optional official HTTPS hints, syntax-checked but not yet identity-verified. */
        final URI local;
        final URI relay;
        /** Expiry assigned by the Homey owner interface, in epoch milliseconds. */
        final long expiresAt;

        /** Holds validated routing and pairing data while a claim is being prepared. */
        PairingCode(String homeyId, String deviceId, String reference, long expiresAt) {
            this(homeyId, deviceId, reference, expiresAt, null, null);
        }

        /** Holds validated QR routing hints independently of the bearer credential. */
        PairingCode(String homeyId, String deviceId, String reference, long expiresAt, URI local, URI relay) {
            this.homeyId = homeyId;
            this.deviceId = deviceId;
            this.reference = reference;
            this.expiresAt = expiresAt;
            this.local = local;
            this.relay = relay;
        }

        /** Serializes one new transaction. Persist the returned string before its first network attempt. */
        String claim(String installationId) throws JSONException {
            if (!HomeyRestClient.phoneId(installationId)) throw new JSONException("Invalid installation identity");
            return new JSONObject().put("protocolVersion", 1).put("deviceId", deviceId)
                    .put("installationId", installationId).put("pairingReference", reference)
                    .put("messageId", UUID.randomUUID().toString()).toString();
        }
    }

    /** Routing coordinates for the active Homey device generation. These fields are not credentials. */
    static final class Binding {
        final String deviceId;
        final String installationId;
        final long bindingVersion;

        /** Captures the stable device identity, installation identity and server-assigned generation. */
        Binding(String deviceId, String installationId, long bindingVersion) {
            this.deviceId = deviceId;
            this.installationId = installationId;
            this.bindingVersion = bindingVersion;
        }

        /** Builds the read-only validation/status envelope, also used as the base for snapshots. */
        JSONObject envelope() throws JSONException {
            return new JSONObject().put("protocolVersion", 1).put("deviceId", deviceId)
                    .put("installationId", installationId).put("bindingVersion", bindingVersion);
        }

        /** Checks the exact echoed routing coordinates without allowing JSON type coercion. */
        boolean matches(JSONObject receipt) {
            return bindingVersion > 0 && bindingVersion <= MAX_SAFE_INTEGER
                    && HomeyRestClient.phoneId(deviceId) && HomeyRestClient.phoneId(installationId)
                    && versionOne(receipt) && Boolean.TRUE.equals(receipt.opt("accepted"))
                    && deviceId.equals(receipt.opt("deviceId")) && installationId.equals(receipt.opt("installationId"))
                    && bindingVersion == integer(receipt.opt("bindingVersion"));
        }
    }

    /** Returns the confirmed active tuple for the persisted claim or rejects an inconsistent receipt. */
    static Binding confirm(JSONObject receipt, JSONObject claim) throws JSONException {
        Binding binding = new Binding(string(claim, "deviceId"), string(claim, "installationId"),
                integer(receipt.opt("bindingVersion")));
        if (receipt.length() != 6 || !binding.matches(receipt) || !"active".equals(receipt.opt("state"))) {
            throw new JSONException("Invalid binding receipt");
        }
        return binding;
    }

    /** Returns tri-state SDK availability after matching identities and the existing binding. */
    static Boolean availability(JSONObject receipt, String homeyId, Binding binding) throws JSONException {
        Object available = receipt.opt("available");
        if (receipt.length() != 9 || !binding.matches(receipt) || !"active".equals(receipt.opt("state"))
                || !HomeyRestClient.APP_ID.equals(receipt.opt("appId")) || !homeyId.equals(receipt.opt("homeyId"))
                || !(JSONObject.NULL == available || available instanceof Boolean)) {
            throw new JSONException("Invalid binding validation receipt");
        }
        return available instanceof Boolean ? (Boolean) available : null;
    }

    /** Reads a JSON string without coercing numbers, booleans or null. */
    private static String string(JSONObject object, String name) {
        Object value = object.opt(name);
        return value instanceof String ? (String) value : "";
    }

    /** Checks the only supported protocol version. */
    private static boolean versionOne(JSONObject json) {
        return integer(json.opt("protocolVersion")) == 1;
    }

    /** Reads a non-negative, precisely representable JSON integer, or returns -1 for invalid values. */
    private static long integer(Object value) {
        if (!(value instanceof Integer || value instanceof Long)) return -1;
        long number = ((Number) value).longValue();
        return number >= 0 && number <= MAX_SAFE_INTEGER ? number : -1;
    }
}
