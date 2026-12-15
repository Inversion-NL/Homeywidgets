package nl.inversion.homeytools.HomeyIntegration;

import android.app.Application;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.MutableLiveData;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.text.DateFormat;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Date;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import nl.inversion.homeytools.R;

import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionStore.Binding;
import nl.inversion.homeytools.HomeyIntegration.HomeyConnectionStore.Route;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Code;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Operation;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Result;

/**
 * Holds Homey connection and diagnostics state across Activity recreation and serializes explicit actions
 * on a worker thread. Live and simulation bindings are kept separate.
 */
public final class HomeyConnectionModel extends AndroidViewModel {

    private interface Work {
        String run() throws IOException, GeneralSecurityException, JSONException;
    }

    final MutableLiveData<Boolean> busy = new MutableLiveData<>(false);
    final MutableLiveData<String> results = new MutableLiveData<>("");
    final MutableLiveData<String> configuredOrigin = new MutableLiveData<>("");
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final ArrayDeque<String> history = new ArrayDeque<>();

    /** UI-safe snapshot of connection and key presence; never contains a full credential. */
    static final class Integration {
        final boolean configured, paired, pending, authFailed;
        final String maskedKey;

        /** Builds the settings card state. */
        Integration(boolean configured, boolean paired, boolean pending, boolean authFailed, String maskedKey) {
            this.configured = configured;
            this.paired = paired;
            this.pending = pending;
            this.authFailed = authFailed;
            this.maskedKey = maskedKey;
        }
    }

    final MutableLiveData<Integration> integration = new MutableLiveData<>();

    private final MutableLiveData<Boolean> welcomeReady = new MutableLiveData<>(false);
    private final MutableLiveData<String> welcomeMessage = new MutableLiveData<>();

    /** Keeps route selection separate so discovery can supply a verified route later. */
    private static Route welcomeRoute() {
        return Route.RELAY;
    }

    /** Observes the explicitly verified onboarding completion state. */
    public androidx.lifecycle.LiveData<Boolean> welcomeReady() { return welcomeReady; }

    /** Observes whether the onboarding executor is currently handling an action. */
    public androidx.lifecycle.LiveData<Boolean> welcomeBusy() { return busy; }

    /** Observes whether the selected onboarding route already has a verified origin. */
    public androidx.lifecycle.LiveData<String> welcomeOrigin() { return configuredOrigin; }

    /** Observes the latest action message without the diagnostic log header. */
    public androidx.lifecycle.LiveData<String> welcomeMessage() { return welcomeMessage; }

    /** Observes localized action results that exclude credentials and QR content. */
    public androidx.lifecycle.LiveData<String> welcomeResults() { return results; }

    /** Reads the secure relay record without contacting Homey. */
    public void loadWelcomeConnection() { select(welcomeRoute()); }

    /** Tests the saved relay identity and validates an existing binding when present. */
    public void testWelcomeConnection() {
        Route route = welcomeRoute();
        welcomeReady.setValue(false);
        run(route, R.string.homey_info, () -> {
            Binding connection = binding(route);
            if (connection == null) return string(R.string.homey_config_required);
            boolean paired;
            try {
                paired = pairing(route).verifyConfiguredConnection();
            } catch (PhonePairing.Rejected failure) {
                if ("HTTP_401".equals(failure.getMessage()) || "HTTP_403".equals(failure.getMessage())) {
                    AutomaticBatteryUpdates.get(getApplication()).pauseAuth(route);
                }
                Code bindingError = HomeyRestClient.errorCode(failure.getMessage());
                AutomaticBatteryUpdates.get(getApplication()).observeBindingResult(route, bindingError);
                refreshConnection(route);
                throw failure;
            }
            refreshConnection(route);
            welcomeReady.postValue(paired);
            return string(paired ? R.string.homey_pair_bound : R.string.welcome_relay_verified);
        });
    }

    /** Resumes pairing with the original persisted request. */
    public void resumeWelcomePairing() {
        welcomeReady.setValue(false);
        recover(welcomeRoute());
    }

    /** Cancels a pending local claim using the existing repair rules. */
    public void cancelWelcomePairing() {
        welcomeReady.setValue(false);
        clear(welcomeRoute());
    }

    /** Creates the Activity-owned model without starting a request. */
    public HomeyConnectionModel(@NonNull Application application) {
        super(application);
    }

    boolean isBusy() {
        return Boolean.TRUE.equals(busy.getValue());
    }

    /** Loads local route status without sending requests. */
    void select(Route route) {
        configuredOrigin.setValue("");
        if (!isBusy()) run(route, R.string.homey_config, () -> {
            refreshConnection(route);
            return null;
        });
    }

    /** Verifies the independently entered key against vetted QR hints and claims the same owner code. */
    public void pairLive(String code, String key) {
        Route route = Route.RELAY;
        welcomeReady.setValue(false);
        run(route, R.string.homey_phone, () -> {
            PhoneBindingProtocol.PairingCode parsed = PhoneBindingProtocol.scan(code, System.currentTimeMillis());
            if (!HomeyRestClient.claimBatteryUpload()) return string(R.string.homey_pair_busy);
            PhonePairing service = pairing(route);
            try {
                boolean localAllowed = android.os.Build.VERSION.SDK_INT < 37
                        || getApplication().checkSelfPermission(android.Manifest.permission.ACCESS_LOCAL_NETWORK)
                        == android.content.pm.PackageManager.PERMISSION_GRANTED;
                service.stageAutomatic(parsed, key, localAllowed);
            } finally {
                HomeyRestClient.releaseBatteryUpload();
            }
            return finishPairing(route, service);
        });
    }

    /** Retries the persisted claim without rescanning or rebuilding its payload. */
    void recover(Route route) {
        run(route, R.string.homey_phone, () -> finishPairing(route, pairing(route)));
    }

    /** Cancels the local pending transaction and directs ambiguous cases to owner repair. */
    void clear(Route route) {
        run(route, R.string.homey_phone, () -> {
            if (binding(route) == null) return string(R.string.homey_config_required);
            if (!HomeyRestClient.claimBatteryUpload()) return string(R.string.homey_pair_busy);
            boolean attempted;
            try {
                attempted = pairing(route).cancelClaim();
                if (route != Route.SIMULATION) AndroidAutoSync.get(getApplication()).restore();
                if (attempted) AutomaticBatteryUpdates.get(getApplication()).observeBindingResult(route, Code.BINDING_REQUIRED);
            } finally {
                HomeyRestClient.releaseBatteryUpload();
            }
            refreshConnection(route);
            return string(attempted ? R.string.homey_pair_owner_repair : R.string.homey_pair_cancelled);
        });
    }

    /** Validates and replaces a key without replacing a binding or changing consent. */
    void repairKey(Route route, String candidate) {
        run(route, R.string.homey_config, () -> {
            AutomaticBatteryUpdates updates = AutomaticBatteryUpdates.get(getApplication());
            if (binding(route) == null) return string(R.string.homey_config_required);
            if (!HomeyRestClient.claimBatteryUpload()) return string(R.string.homey_pair_busy);
            try {
                Boolean available = pairing(route).repairKey(candidate);
                updates.connectionVerified(route);
                if (route != Route.SIMULATION) {
                    AndroidAutoSync.get(getApplication()).restore();
                    GeofenceRestIntegration.schedule(getApplication());
                }
                refreshConnection(route);
                return string(Boolean.FALSE.equals(available)
                        ? R.string.homey_pair_unavailable : R.string.homey_pair_key_fixed);
            } finally {
                HomeyRestClient.releaseBatteryUpload();
            }
        });
    }

    /** Stops previous consent before any owner claim, then refreshes the confirmed routing state. */
    private String finishPairing(Route route, PhonePairing pairing)
            throws IOException, GeneralSecurityException, JSONException {
        if (binding(route) == null) return string(R.string.homey_config_required);
        if (!HomeyRestClient.claimBatteryUpload()) return string(R.string.homey_pair_busy);
        try {
            AutomaticBatteryUpdates.get(getApplication()).beforePairing(route);
            pairing.claim(System.currentTimeMillis());
            AutomaticBatteryUpdates.get(getApplication()).bindingConfirmed(route);
            if (route != Route.SIMULATION) {
                AndroidAutoSync.get(getApplication()).restore();
                GeofenceRestIntegration.schedule(getApplication());
            }
            if (route == welcomeRoute()) welcomeReady.postValue(true);
            return string(R.string.homey_pair_bound);
        } finally {
            HomeyRestClient.releaseBatteryUpload();
            refreshConnection(route);
        }
    }

    /** Returns the pairing transaction service for the explicitly selected transport and record. */
    private PhonePairing pairing(Route route) {
        return new PhonePairing(HomeyConnectionStore.forRoute(getApplication(), route),
                route == Route.SIMULATION ? new HomeySimulationTransport()
                        : new HomeyRoutingTransport(getApplication(), HomeyConnectionStore.get(getApplication())));
    }

    /** Posts only displayable origin and binding state, never keys or QR contents. */
    private void refreshConnection(Route route) throws IOException, GeneralSecurityException, JSONException {
        Binding current = binding(route);
        configuredOrigin.postValue(current == null ? "" : current.origin.toString());
        JSONObject state = HomeyConnectionStore.forRoute(getApplication(), route).installation();
        boolean configured = current != null;
        String key = configured ? current.key : "";
        String mask = key.isEmpty() ? "—" : "••••••••" + (key.length() > 4 ? key.substring(key.length() - 4) : "");
        AutomaticBatteryUpdates updates = AutomaticBatteryUpdates.get(getApplication());
        integration.postValue(new Integration(configured,
                configured && current.tuple != null && !updates.bindingNeedsRepair(route),
                state.has("claim"), updates.authFailed(route), mask));
    }

    private Binding binding(Route route) throws IOException, GeneralSecurityException, JSONException {
        return HomeyConnectionStore.forRoute(getApplication(), route).read(route);
    }

    /** Serializes explicit UI operations and publishes only safe localized errors. */
    private void run(Route route, int label, Work work) {
        if (isBusy()) return;
        busy.setValue(true);
        Date time = new Date();
        executor.execute(() -> {
            String message;
            try {
                message = work.run();
            } catch (PhonePairing.Rejected rejection) {
                message = pairingError(rejection);
            } catch (IOException | GeneralSecurityException | JSONException | RuntimeException error) {
                message = string(R.string.homey_storage_error);
            }
            if (message != null) {
                history.addFirst(getApplication().getString(R.string.homey_log,
                        string(label), DateFormat.getDateTimeInstance().format(time), string(routeLabel(route)), message));
                if (history.size() > 20) history.removeLast();
                results.postValue(String.join("\n\n", history));
                welcomeMessage.postValue(message);
            }
            busy.postValue(false);
        });
    }

    /** Presents safe actionable pairing and repair categories in the UI language. */
    private String pairingError(PhonePairing.Rejected rejection) {
        switch (rejection.getMessage()) {
            case "LOCAL_PERMISSION_REQUIRED": return string(R.string.homey_local_permission);
            case "HTTP_401": case "HTTP_403": return string(R.string.homey_auto_auth);
            case "PAIRING_EXPIRED": case "PAIRING_CONSUMED": case "PAIRING_MISMATCH":
            case "CLAIM_RETRY_EXHAUSTED": return string(R.string.homey_pair_owner_repair);
            case "BINDING_REQUIRED": case "BINDING_MISMATCH": case "UNKNOWN_DEVICE":
                return string(R.string.homey_integration_binding_rejected);
            case "TIMEOUT": return string(R.string.homey_integration_timeout);
            case "HTTP_429": case "RETRY_WAIT":
                return string(R.string.homey_pair_wait);
            default: return string(R.string.homey_failed) + " · " + rejection.getMessage();
        }
    }

    static int routeLabel(Route route) {
        switch (route) {
            case LOCAL: return R.string.homey_local;
            case RELAY: return R.string.homey_relay;
            default: return R.string.homey_simulation;
        }
    }

    private String string(int id) {
        return getApplication().getString(id);
    }

    @Override
    protected void onCleared() {
        executor.shutdownNow();
    }
}
