package nl.inversion.homeytools.HomeyIntegration;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URI;
import java.security.GeneralSecurityException;

import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Operation;

/** Runs explicit phone setup, claim recovery and key rotation on a caller-owned background thread. */
final class PhonePairing {
    private static final int DEADLINE_MS = 10_000;
    /** Serializes setup and credential mutations across screens in the app process. */
    private static final Object TRANSACTION_LOCK = new Object();
    private final HomeyConnectionStore storage;
    private final HomeyRestClient.Transport transport;

    /** Uses trusted configuration storage and an injectable protected transport. */
    PhonePairing(HomeyConnectionStore storage, HomeyRestClient.Transport transport) {
        this.storage = storage;
        this.transport = transport;
    }

    /**
     * Verifies an independently confirmed Homey origin before saving it.
     * An already paired installation can only change its credential through repairKey.
     */
    void configure(URI origin, String key) throws IOException, JSONException, GeneralSecurityException {
        synchronized (TRANSACTION_LOCK) {
            configureLocked(HomeyRestClient.origin(origin.toString()), key, HomeyConnectionStore.Route.LOCAL);
        }
    }

    /** Verifies and saves a connection for the explicit route. */
    void configure(HomeyConnectionStore.Route route, URI origin, String key)
            throws IOException, JSONException, GeneralSecurityException {
        synchronized (TRANSACTION_LOCK) {
            configureLocked(HomeyRestClient.origin(origin.toString()), key, route);
        }
    }

    /** Executes the transaction while holding the process-wide pairing lock. */
    private void configureLocked(URI origin, String key, HomeyConnectionStore.Route route) throws IOException, JSONException, GeneralSecurityException {
        JSONObject before = storage.installation();
        if (before.has("claim")) throw new JSONException("Connection already in use");
        String homeyId = identity(origin, key);
        if (before.has("homeyId") && !homeyId.equals(before.getString("homeyId"))) {
            throw new JSONException("Wrong Homey");
        }
        if (before.has("binding")) validateBinding(before, origin, key);
        before.remove("automaticRoute");
        before.remove("localUrl");
        before.remove("cloudUrl");
        before.put("route", route.name()).put("origin", origin.toString()).put("key", key).put("homeyId", homeyId)
                .put("geofenceCredentialEpoch", java.util.UUID.randomUUID().toString());
        storage.saveInstallation(before);
    }

    /** Verifies the owner QR origins before atomically saving routes, credential and exact claim. */
    void stageAutomatic(PhoneBindingProtocol.PairingCode qr, String key, boolean allowLocal)
            throws IOException, JSONException, GeneralSecurityException {
        synchronized (TRANSACTION_LOCK) {
            JSONObject state = storage.installation();
            if (state.has("claim") || state.has("homeyId") && !qr.homeyId.equals(state.opt("homeyId"))) {
                throw new JSONException("Pending claim or different Homey");
            }
            if (qr.expiresAt <= System.currentTimeMillis()) throw new JSONException("Expired pairing code");
            if (!allowLocal && qr.local != null && qr.relay == null) throw new Rejected("LOCAL_PERMISSION_REQUIRED");
            boolean local = allowLocal && verifyHint(qr.local, qr.homeyId, key);
            boolean relay = false;
            if (local) {
                try {
                    relay = verifyHint(qr.relay, qr.homeyId, key);
                } catch (IOException | JSONException unavailableRelay) {
                    // Local verification already succeeded. Verify relay again before using it.
                }
            } else {
                relay = verifyHint(qr.relay, qr.homeyId, key);
            }
            if (!local && !relay) throw new Rejected("OFFLINE");
            if (qr.expiresAt <= System.currentTimeMillis()) throw new JSONException("Expired pairing code");
            JSONObject candidate = new JSONObject().put("automaticRoute", true).put("homeyId", qr.homeyId)
                    .put("localUrl", qr.local == null ? JSONObject.NULL : qr.local.toString())
                    .put("cloudUrl", qr.relay == null ? JSONObject.NULL : qr.relay.toString())
                    .put("route", HomeyConnectionStore.Route.RELAY.name())
                    .put("origin", (local ? qr.local : qr.relay).toString()).put("key", key);
            state.put("claimConnection", candidate).put("claim", qr.claim(state.getString("installationId")))
                    .put("claimExpiry", qr.expiresAt).put("claimSent", false);
            storage.saveInstallation(state);
        }
    }

    /** Checks one hinted route directly, advancing only after a connectivity failure. */
    private boolean verifyHint(URI origin, String expected, String key) throws IOException, JSONException {
        if (origin == null) return false;
        HomeyRestClient client = new HomeyRestClient(new HomeyHttpsTransport(), System::currentTimeMillis, Thread::sleep);
        HomeyRestClient.Reply reply = client.exchange(origin, key, Operation.INFO, null, 3500);
        if (HomeyRoutingTransport.unavailable(reply)) return false;
        if (reply.status != 200 || reply.transportFailure != null) {
            throw new Rejected(reply.transportFailure == null ? "HTTP_" + reply.status : reply.transportFailure.name());
        }
        JSONObject info = HomeyRestClient.strictObject(reply.body);
        if (!Integer.valueOf(1).equals(info.opt("protocolVersion"))
                || !HomeyRestClient.APP_ID.equals(info.opt("appId"))
                || !expected.equals(info.opt("homeyId"))) throw new JSONException("Wrong Homey");
        return true;
    }

    /** Stages a fresh owner QR and persists the exact claim before any claim request is attempted. */
    void stage(PhoneBindingProtocol.PairingCode qr, long now)
            throws IOException, JSONException, GeneralSecurityException {
        synchronized (TRANSACTION_LOCK) {
            stageLocked(qr, now);
        }
    }

    /** Executes the transaction while holding the process-wide pairing lock. */
    private void stageLocked(PhoneBindingProtocol.PairingCode qr, long now)
            throws IOException, JSONException, GeneralSecurityException {
        JSONObject state = storage.installation();
        if (!qr.homeyId.equals(state.opt("homeyId"))) throw new JSONException("Wrong Homey");
        if (qr.expiresAt <= now) throw new JSONException("Expired pairing code");
        if (state.has("claim")) throw new JSONException("Recover or cancel the pending claim first");
        state.put("claim", qr.claim(state.getString("installationId")))
                .put("claimExpiry", qr.expiresAt).put("claimSent", false);
        storage.saveInstallation(state);
    }

    /**
     * Submits or recovers the exact durable claim. A previously attempted claim can recover a
     * committed receipt after QR expiry. Callers must bound retries and respect server rate limits.
     */
    PhoneBindingProtocol.Binding claim(long now) throws IOException, JSONException, GeneralSecurityException {
        synchronized (TRANSACTION_LOCK) {
            return claimLocked(now);
        }
    }

    /** Executes the transaction while holding the process-wide pairing lock. */
    private PhoneBindingProtocol.Binding claimLocked(long now) throws IOException, JSONException, GeneralSecurityException {
        JSONObject state = storage.installation();
        String body = state.getString("claim");
        long retryNotBefore = state.optLong("claimRetryNotBefore");
        if (now < retryNotBefore) throw new Rejected("RETRY_WAIT", retryNotBefore);
        int attempts = state.optInt("claimAttempts");
        if (attempts >= 4) throw new Rejected("CLAIM_RETRY_EXHAUSTED");
        if (!state.getBoolean("claimSent") && state.getLong("claimExpiry") <= now) {
            throw new JSONException("Expired pairing code");
        }
        JSONObject pending = state.optJSONObject("claimConnection");
        JSONObject connection = pending == null ? state : pending;
        URI origin = HomeyRestClient.origin(connection.getString("origin"));
        String key = connection.getString("key");
        if (!connection.getString("homeyId").equals(identity(origin, key))) throw new JSONException("Wrong Homey");
        if (!state.getBoolean("claimSent") && state.getLong("claimExpiry") <= System.currentTimeMillis()) {
            throw new JSONException("Expired pairing code");
        }
        long attemptTime = System.currentTimeMillis();
        long retryDelay = (1_000L << Math.min(attempts, 2))
                + java.util.concurrent.ThreadLocalRandom.current().nextLong(250);
        state.put("claimSent", true).put("claimAttempts", attempts + 1)
                .put("claimRetryNotBefore", attemptTime + retryDelay);
        storage.saveInstallation(state);
        JSONObject receipt;
        try {
            receipt = accepted(origin, key, Operation.CLAIM, body);
        } catch (IOException failure) {
            long serverDeadline = failure instanceof Rejected ? ((Rejected) failure).retryNotBefore : 0L;
            state.put("claimRetryNotBefore", Math.max(System.currentTimeMillis() + retryDelay, serverDeadline));
            storage.saveInstallation(state);
            throw failure;
        }
        PhoneBindingProtocol.Binding binding = PhoneBindingProtocol.confirm(receipt, new JSONObject(body));
        if (pending != null) {
            for (java.util.Iterator<String> names = pending.keys(); names.hasNext();) {
                String name = names.next();
                state.put(name, pending.get(name));
            }
        }
        state.put("binding", binding.envelope())
                .put("geofenceBindingEpoch", java.util.UUID.randomUUID().toString());
        clearClaim(state);
        storage.saveInstallation(state);
        return binding;
    }

    /**
     * Discards the local recovery record after explicit cancellation. If a request may already
     * have committed, a subsequent owner repair is required to resolve the device state.
     * @return whether the claim may already have reached Homey
     */
    boolean cancelClaim() throws IOException, JSONException, GeneralSecurityException {
        synchronized (TRANSACTION_LOCK) {
            JSONObject state = storage.installation();
            boolean attempted = state.optBoolean("claimSent");
            clearClaim(state);
            storage.saveInstallation(state);
            return attempted;
        }
    }

    /** Rotates a credential only after authenticating the same Homey and validating the saved binding. */
    Boolean repairKey(String candidate) throws IOException, JSONException, GeneralSecurityException {
        synchronized (TRANSACTION_LOCK) {
            return repairKeyLocked(candidate);
        }
    }

    /** Executes the transaction while holding the process-wide pairing lock. */
    private Boolean repairKeyLocked(String candidate) throws IOException, JSONException, GeneralSecurityException {
        JSONObject state = storage.installation();
        URI origin = HomeyRestClient.origin(state.getString("origin"));
        String homeyId = state.getString("homeyId");
        if (!homeyId.equals(identity(origin, candidate))) throw new JSONException("Wrong Homey");
        Boolean available = validateBinding(state, origin, candidate);
        state.put("key", candidate).put("geofenceCredentialEpoch", java.util.UUID.randomUUID().toString());
        storage.saveInstallation(state);
        return available;
    }

    /** Verifies the saved binding with the candidate connection without changing it. */
    private Boolean validateBinding(JSONObject state, URI origin, String candidate) throws IOException, JSONException {
        String homeyId = state.getString("homeyId");
        JSONObject saved = state.getJSONObject("binding");
        PhoneBindingProtocol.Binding binding = new PhoneBindingProtocol.Binding(saved.getString("deviceId"),
                saved.getString("installationId"), saved.getLong("bindingVersion"));
        JSONObject receipt = request(origin, candidate, Operation.VALIDATE, binding.envelope().toString());
        if ((receipt.has("homeyId") && !homeyId.equals(receipt.opt("homeyId")))
                || (receipt.has("appId") && !HomeyRestClient.APP_ID.equals(receipt.opt("appId")))) {
            throw new JSONException("Wrong Homey or app");
        }
        rejectApplicationFailure(receipt);
        return PhoneBindingProtocol.availability(receipt, homeyId, binding);
    }

    /** Verifies the configured identity and an existing active binding without changing storage. */
    boolean verifyConfiguredConnection() throws IOException, JSONException, GeneralSecurityException {
        synchronized (TRANSACTION_LOCK) {
            JSONObject state = storage.installation();
            URI origin = HomeyRestClient.origin(state.getString("origin"));
            String key = state.getString("key");
            if (!state.getString("homeyId").equals(identity(origin, key))) throw new JSONException("Wrong Homey");
            if (state.has("claim") || !state.has("binding")) return false;
            validateBinding(state, origin, key);
            return true;
        }
    }

    /** Reads the authenticated platform identity from the independently configured origin. */
    private String identity(URI origin, String key) throws IOException, JSONException {
        JSONObject response = request(origin, key, Operation.INFO, null);
        Object homey = response.opt("homeyId");
        if (!HomeyRestClient.APP_ID.equals(response.opt("appId")) || !(homey instanceof String)
                || !((String) homey).matches("[a-zA-Z0-9_-]{1,80}")) {
            throw new JSONException("Invalid Homey identity");
        }
        return (String) homey;
    }

    /** Reads a successful application envelope without exposing the raw body in errors. */
    private JSONObject accepted(URI origin, String key, Operation operation, String body) throws IOException, JSONException {
        JSONObject response = request(origin, key, operation, body);
        rejectApplicationFailure(response);
        return response;
    }

    /** Extracts a typed rejection while keeping server text out of diagnostics. */
    private static void rejectApplicationFailure(JSONObject response) throws Rejected {
        if (Boolean.FALSE.equals(response.opt("accepted"))) {
            JSONObject error = response.optJSONObject("error");
            throw new Rejected(error == null ? "INVALID_RESPONSE" : error.optString("code"));
        }
    }

    /** Sends one protected request and requires a complete protocol v1 envelope. */
    private JSONObject request(URI origin, String key, Operation operation, String body) throws IOException, JSONException {
        HomeyRestClient.Reply reply = transport.send(origin, key, operation, body, DEADLINE_MS);
        if (reply.status < 200 || reply.status >= 300 || reply.transportFailure != null) {
            if (reply.status == 429) {
                long now = System.currentTimeMillis();
                long delay = SnapshotDelivery.retryAfter(reply.retryAfter, now);
                long retryNotBefore = delay < 0 ? 0
                        : delay > Long.MAX_VALUE - now ? Long.MAX_VALUE : now + delay;
                throw new Rejected("HTTP_429", retryNotBefore);
            }
            throw new Rejected(reply.transportFailure == null ? "HTTP_" + reply.status : reply.transportFailure.name());
        }
        if (reply.body == null) throw new JSONException("Missing response");
        JSONObject response = HomeyRestClient.strictObject(reply.body);
        if (!Integer.valueOf(1).equals(response.opt("protocolVersion"))) throw new JSONException("Wrong protocol");
        return response;
    }

    /** Removes temporary claim fields after a confirmed binding. */
    private static void clearClaim(JSONObject state) {
        state.remove("claimConnection");
        state.remove("claim");
        state.remove("claimExpiry");
        state.remove("claimSent");
        state.remove("claimRetryNotBefore");
        state.remove("claimAttempts");
    }

    /** Safe rejection with an allowlisted category and no response text. */
    static final class Rejected extends IOException {
        /** Earliest permitted retry in epoch milliseconds, or zero when no valid hint was provided. */
        final long retryNotBefore;

        /** Converts remote rejection values to a bounded category. */
        Rejected(String code) {
            this(code, 0);
        }

        /** Keeps the validated rate-limit deadline without retaining any server header text. */
        Rejected(String code, long retryNotBefore) {
            super(safeCode(code));
            this.retryNotBefore = retryNotBefore;
        }

        /** Keeps only known protocol or HTTP error categories. */
        private static String safeCode(String code) {
            if (code.matches("HTTP_[1-5][0-9][0-9]")) return code;
            switch (code) {
                case "UNKNOWN_DEVICE": case "BINDING_REQUIRED": case "BINDING_MISMATCH":
                case "PAIRING_MISMATCH": case "PAIRING_EXPIRED": case "PAIRING_CONSUMED":
                case "INSTALLATION_CONFLICT": case "REPAIR_INCOMPLETE": case "STATE_UNAVAILABLE":
                case "DEVICE_UNAVAILABLE": case "BUSY": case "TIMEOUT": case "TRANSPORT_LOSS":
                case "INVALID_REQUEST": case "OFFLINE": case "TLS_ERROR":
                case "RETRY_WAIT": case "CLAIM_RETRY_EXHAUSTED": case "LOCAL_PERMISSION_REQUIRED":
                    return code;
                default:
                    return "INVALID_RESPONSE";
            }
        }
    }
}
