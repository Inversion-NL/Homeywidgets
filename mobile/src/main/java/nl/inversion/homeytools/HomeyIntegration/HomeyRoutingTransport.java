package nl.inversion.homeytools.HomeyIntegration;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.SystemClock;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URI;
import java.security.GeneralSecurityException;

import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Code;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Operation;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Reply;

/** Selects a verified route. Delivery code retains ownership of every mutation attempt and its budget. */
final class HomeyRoutingTransport implements HomeyRestClient.Transport {
    private static final long LOCAL_COOLDOWN_MS = 60_000;
    private static URI cooledLocal;
    private static long localUntil;
    /** Verification cache is bounded to one origin per route and expires without a timer. */
    private static final java.util.Map<Boolean, String> VERIFIED = new java.util.HashMap<>();
    private static final java.util.Map<Boolean, Long> VERIFIED_UNTIL = new java.util.HashMap<>();
    private static final java.util.Set<Boolean> EVENTS_VERIFIED = new java.util.HashSet<>();
    private static volatile String localStatus = "—", relayStatus = "—", active = "—";
    private final HomeyConnectionStore storage;
    private final Context context;
    private final HomeyRestClient https;

    /** Uses the installation's no-backup configuration and normal TLS client. */
    HomeyRoutingTransport(Context context, HomeyConnectionStore storage) {
        this(context, storage, new HomeyHttpsTransport());
    }

    /** Allows the same route policy to be verified with a network-free transport. */
    HomeyRoutingTransport(Context context, HomeyConnectionStore storage, HomeyRestClient.Transport transport) {
        this.context = context.getApplicationContext();
        this.storage = storage;
        https = new HomeyRestClient(transport, System::currentTimeMillis, Thread::sleep);
    }

    /** Returns the last observed local HTTPS outcome, or an em dash before testing. */
    static String localResult() { return localStatus; }

    /** Returns the last observed relay outcome, or an em dash before testing. */
    static String relayResult() { return relayStatus; }

    /** Returns the last successfully selected route label. */
    static String activeLabel() { return active; }

    /** Sends at most one mutation using a single deadline for storage, discovery and delivery. */
    @Override
    public Reply send(URI origin, String key, Operation operation, String body, int deadlineMs) throws IOException {
        long end = SystemClock.elapsedRealtime() + deadlineMs;
        try {
            JSONObject state = storage.installation();
            JSONObject pending = state.optJSONObject("claimConnection");
            if (pending != null && (operation == Operation.INFO || operation == Operation.CLAIM)
                    && origin.toString().equals(pending.opt("origin")) && java.util.Objects.equals(key, pending.opt("key"))) {
                return route(pending, key, operation, body, end);
            }
            if (!state.optBoolean("automaticRoute") || !origin.toString().equals(state.opt("origin"))) {
                // A restored manual-route trigger may have no discovery in this process.
                if (operation == Operation.EVENTS_TRIGGER) {
                    int budget = remaining(end);
                    if (budget <= 0) return new Reply(0, "", Code.TIMEOUT);
                    Reply info = https.exchange(origin, key, Operation.INFO, null, Math.min(3500, budget));
                    Reply rejected = rejectProbe(operation, info, state.getString("homeyId"));
                    if (rejected != null) return rejected;
                }
                int remaining = remaining(end);
                return remaining <= 0 ? new Reply(0, "", Code.TIMEOUT)
                        : https.exchange(origin, key, operation, body, remaining);
            }
            return route(state, key, operation, body, end);
        } catch (JSONException | GeneralSecurityException invalid) {
            return new Reply(0, "", Code.STORAGE_ERROR);
        }
    }

    /** Probes the changed route before exposing a mutation to it, within the caller's deadline. */
    private Reply route(JSONObject state, String key, Operation op, String body, long end)
            throws JSONException, IOException, GeneralSecurityException {
        String expected = state.getString("homeyId");
        URI local = PhoneBindingProtocol.route(state, "localUrl", expected);
        URI relay = PhoneBindingProtocol.route(state, "cloudUrl", expected);
        boolean useLocal = local != null && (relay == null || !cooling(local)) && permitsLocal();
        URI chosen = useLocal ? local : relay;
        if (chosen == null) return new Reply(0, "", Code.OFFLINE);
        if (op != Operation.INFO && verified(useLocal, chosen, expected, op)) {
            return deliver(useLocal, chosen, local, key, op, body, end);
        }
        int probeBudget = remaining(end);
        if (probeBudget <= 0) return new Reply(0, "", Code.TIMEOUT);
        Reply info = https.exchange(chosen, key, Operation.INFO, null, Math.min(3500, probeBudget));
        record(useLocal, info);
        if (useLocal && unavailable(info) && relay != null) {
            cool(local);
            useLocal = false;
            chosen = relay;
            int remaining = remaining(end);
            if (remaining <= 0) return info;
            info = https.exchange(chosen, key, Operation.INFO, null, Math.min(3500, remaining));
            record(false, info);
        }
        Reply rejected = rejectProbe(op, info, expected);
        if (rejected != null) return rejected;
        JSONObject identity;
        try {
            identity = HomeyRestClient.strictObject(info.body);
        } catch (IOException | JSONException malformed) {
            return new Reply(0, "", Code.INVALID_RESPONSE);
        }
        if (!Integer.valueOf(1).equals(identity.opt("protocolVersion"))
                || !HomeyRestClient.APP_ID.equals(identity.opt("appId"))
                || !expected.equals(identity.opt("homeyId"))) return new Reply(0, "", Code.INVALID_RESPONSE);
        rememberVerification(useLocal, chosen, expected, isEvent(op)
                || op == Operation.INFO && EventsProtocol.discover(info, expected) == Code.OK);
        active = useLocal ? "Local HTTPS" : "Athom relay";
        if (!useLocal && state.getString("key").equals(key) && op != Operation.CLAIM
                && op != Operation.VALIDATE) {
            URI replacement = PhoneBindingProtocol.route(identity, "localUrl", expected);
            if (replacement != null && !replacement.equals(local)) {
                storage.refreshLocalRoute(state, replacement);
            }
        }
        if (op == Operation.INFO) return info;
        return deliver(useLocal, chosen, local, key, op, body, end);
    }

    /** Makes exactly one application request after identity verification. */
    private Reply deliver(boolean useLocal, URI chosen, URI local, String key, Operation op, String body, long end) {
        int remaining = remaining(end);
        if (remaining <= 0) return new Reply(0, "", Code.TIMEOUT);
        Reply result = https.exchange(chosen, key, op, body, remaining);
        if (useLocal && unavailable(result)) cool(local);
        else if (result.status > 0) active = useLocal ? "Local HTTPS" : "Athom relay";
        record(useLocal, result);
        return result;
    }

    private static boolean isEvent(Operation op) {
        return op == Operation.EVENTS || op == Operation.EVENTS_TRIGGER;
    }

    /** A successful identity probe alone cannot authorize an Events operation on a new route. */
    static Reply rejectProbe(Operation op, Reply info, String expected) {
        if (info.status != 200 || info.transportFailure != null) return info;
        if (isEvent(op)) {
            Code discovery = EventsProtocol.discover(info, expected);
            if (discovery != Code.OK) return new Reply(0, "", discovery);
        }
        return null;
    }

    /** Reuses short-lived identity checks for the same route and Homey. */
    private static synchronized boolean verified(boolean local, URI origin, String homey, Operation op) {
        return (!isEvent(op) || EVENTS_VERIFIED.contains(local))
                && (homey + "|" + origin).equals(VERIFIED.get(local))
                && SystemClock.elapsedRealtime() < VERIFIED_UNTIL.getOrDefault(local, 0L);
    }

    /** Bounds protected identity verification to two in-memory entries. */
    private static synchronized void rememberVerification(boolean local, URI origin, String homey, boolean events) {
        if (events) EVENTS_VERIFIED.add(local);
        else EVENTS_VERIFIED.remove(local);
        VERIFIED.put(local, homey + "|" + origin);
        VERIFIED_UNTIL.put(local, SystemClock.elapsedRealtime() + LOCAL_COOLDOWN_MS);
    }

    /** Limits discovery and delivery together to the original attempt deadline. */
    private static int remaining(long end) {
        return (int) Math.max(0, end - SystemClock.elapsedRealtime());
    }

    /** Fails over only for transport loss before any authoritative HTTP status. */
    static boolean unavailable(Reply reply) {
        return reply.status == 0 && (reply.transportFailure == Code.OFFLINE
                || reply.transportFailure == Code.TIMEOUT || reply.transportFailure == Code.TRANSPORT_LOSS);
    }

    /** Allows directly reachable local routes, including VPNs, without inspecting network type. */
    private boolean permitsLocal() {
        return Build.VERSION.SDK_INT < 37 || context.checkSelfPermission(android.Manifest.permission.ACCESS_LOCAL_NETWORK)
                == PackageManager.PERMISSION_GRANTED;
    }

    /** Debounces discovery after a local connectivity failure. */
    private static synchronized void cool(URI local) {
        VERIFIED.remove(true);
        cooledLocal = local;
        localUntil = SystemClock.elapsedRealtime() + LOCAL_COOLDOWN_MS;
    }

    /** Checks whether this exact local origin is currently cooling down. */
    private static synchronized boolean cooling(URI local) {
        return local.equals(cooledLocal) && SystemClock.elapsedRealtime() < localUntil;
    }

    /** Tracks status labels without retaining any server response or secret. */
    private static void record(boolean local, Reply reply) {
        String status = reply.status > 0 ? Integer.toString(reply.status)
                : reply.transportFailure == null ? "—" : reply.transportFailure.name();
        if (local) localStatus = status;
        else relayStatus = status;
    }
}
