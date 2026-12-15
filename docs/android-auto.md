# Android Auto projection status

## Scope and consent

The mobile Tools screen shares only the phone's projection state with its paired Homey. The existing switch defaults to off. A previous local-detection preference cannot grant sharing. With a confirmed live binding, the owner explicitly confirms sharing in Tools. Battery and location settings have no bearing on the choice. The Android Auto card shows the local state, pending work, safe error codes and the time of the last verified receipt, including consent declarations.

The implementation has no car-screen app, vehicle sensors, foreground service, extra permission, exact alarm, webhook fallback or separate backend. It sends no vehicle or location data. Simulator routes, identities and credentials cannot select live delivery. The instrumented runner blocks Android Auto synchronization in `newApplication` before provider initialization. The storage and routing fixture uses its own directory and a fake transport.

## Observation and background limits

`HomeyWidgetsApplication` restores `AndroidAutoSync`. A single application-context `AndroidAutoMonitor` owns the [CarConnection](https://developer.android.com/reference/androidx/car/app/connection/CarConnection) source. Creation, [observeForever and removeObserver](https://developer.android.com/reference/androidx/lifecycle/LiveData) run on main. The Activity observes presentation LiveData using its own lifecycle. Neither a visible Activity nor a car-screen session is required. A registration revision rejects detached callbacks. Repeated identical callbacks within a registration are suppressed.

| AndroidX observation | Local display | REST state |
| --- | --- | --- |
| PROJECTION | Connected | connected |
| NOT_CONNECTED | Disconnected | disconnected |
| NATIVE | Android Automotive OS | unknown |
| Null, unsupported value, registration exception or initial query timeout | Unavailable | unknown |

Source inspection of `androidx.car.app:app:1.8.0-rc01` (`CarConnection.java` and `CarConnectionTypeLiveData.java` in the matching sources JAR) found an asynchronous provider query on activation and after a connection broadcast. A null cursor, missing state column or empty result is converted internally to NOT_CONNECTED. The public value cannot distinguish those failures from a real disconnect. A false disconnect and a subsequent Flow are possible. The app does not read the provider directly or attempt to infer the cause.

Closing the Activity or locking the screen does not detach the application observer. Delivery remains best effort. Android may [defer broadcasts in cached processes](https://developer.android.com/develop/background-work/background-tasks/broadcasts), suspend execution or kill the process. A killed process has no active observer. The next eligible app or worker start reconciles durable state. Force-stop can prevent recovery until the user launches the app. [Doze and App Standby](https://developer.android.com/training/monitoring-device-state/doze-standby) can defer networking and jobs beyond the freshness window.

An independent [periodic WorkManager request](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work) targets 15 minutes while enabled. It replaces the observer with a new CarConnection and waits off main for a new callback or an unknown result after eight seconds. Only the callback supplies an observation timestamp. A cached value is never assigned a new time. WorkManager cannot guarantee a maximum update interval or capture short transitions while suspended.

## Delivery and ordering

The [pinned Homey v1 contract](https://github.com/Inversion-NL/HomeyTools-Homey/blob/333d89ca47fb77b6c93140ca4b1beefa05191f9e/docs/ANDROID_AUTO.md) defines `POST /api/app/nl.inversion.homeytools/v1/android-auto`. The client reuses the Homey phone binding, bearer key, HTTPS verification and local/relay selection. There is no feature-flag requirement on `/v1/info`. The compact payload has exactly nine fields — `protocolVersion` (1), `deviceId`, `installationId`, `bindingVersion`, `messageId`, `state`, `measuredAt`, `expiresAt` and `sharing`. UUIDs and the restricted state vocabulary keep it well below 4096 bytes.

The HomeyConnectionStore lock protects a separate Keystore AES-GCM AtomicFile in no-backup storage. It holds consent, the ordering watermark, the pending declaration or immutable head, at most one newer observation, retry timing and bounded receipt expiries. Intermediate unsent changes may be coalesced. WorkManager receives no payload or secrets. Network I/O runs outside the storage lock. A process-wide delivery lock serializes workers. The binding tuple, pairing epoch, credential epoch, key, consent token and exact request are checked across route discovery, POST and response processing. Key repair keeps consent and the original unexpired body. Replacement binding requires a new opt-in.

1. Every enable or re-enable persists a barrier and discards older queued work. The first request declares `sharing:true, state:unknown`.
2. HTTP 200 must contain exactly a typed v1 success receipt with `accepted:true`, the matching message ID, an integer `receivedAt` from 30 seconds before measurement up to but excluding expiry, and a boolean `duplicate`. An exact duplicate receipt releases the barrier. A rejected or malformed response cannot release it.
3. Confirmation rotates the observer token. Only a fresh, strictly newer sample with a new ID can follow. A clock rollback waits for a real newer measurement. No fabricated timestamp is used.
4. Disabling closes the local send gate immediately, detaches monitoring, cancels periodic refresh, discards pending observations and persists a newer `sharing:false, state:unknown` declaration. An already transmitted request cannot be recalled. Its reply cannot clear the new declaration. A background commit stores the preference veto before the encrypted update. Recovery interprets a veto only as revocation. The UI keeps the last committed switch position disabled during the write. A kill before any durable write can still lose an unconfirmed tap. The old periodic job is cancelled after WorkManager persists the withdrawal job. A recovery wake-up checks consent before starting any observation. Offline opt-out survives restart and is renewed after expiry. Explicit re-enable supersedes a pending withdrawal with a new mandatory silent barrier. Until Homey receives it, the previous state may remain fresh for up to 60 minutes from measurement.

Transport TTL is five minutes. Temporary transport loss, busy/device-unavailable responses, 5xx and capacity errors use bounded exponential delay with jitter and the same body, ID and expiry. The client also respects bounded Retry-After hints. The local ledger counts known unexpired acknowledgements including withdrawals. At 63, new sharing waits. A withdrawal can use slot 64. Homey remains authoritative for lost receipts and older full journals. All 64 slots may already be occupied, delaying a withdrawal for up to 5m30s under normal clock behavior. No live receipt is evicted.

After a delayed or retried observation is accepted and there is no newer queued sample, the monitor requests a fresh reading. Expiry discards a measurement and requests a fresh query. Declarations can be regenerated. Clock skew, stale samples and conflicts retire the affected ID and retain any pending barrier. Repair authentication in Homey settings, or repair the binding for unknown/replaced devices. Schema failures and uncertain state stop automatic retries. Android cannot independently confirm a Homey app restart. An uncertain generation remains blocked across phone restarts and API-key repair until explicit binding replacement. A receipt confirms reservation, never successful Flow execution.

## Local verification and outstanding acceptance

Local checks on 2026-12-15 used the Android Studio JBR and Gradle wrapper in offline mode.

| Check | Result |
| --- | --- |
| `:mobile:testDebugUnitTest` | 44 passed, 0 skipped or failed. Includes 19 Android Auto tests, 22 geofence tests, two origin tests and the example test. |
| `:mobile:assembleDebug` and `:mobile:assembleDebugAndroidTest` | Both APKs built. No installation or instrumented execution. |
| `:mobile:lintDebug` | 0 errors, 244 warnings, 1 hint across mobile. Java 8 source/target deprecation warnings remain. |
| `git diff --check` | Passed for tracked edits. |

The JVM tests exercise registration and detach, duplicate callbacks, fresh queries, detection failures, consent, interrupted revocation, offline and in-flight replacement, restart from serialized state, exact retries, re-enable, capacity, TTL, clock rollback, receipt rejection, binding and key changes, uncertainty and simulator exclusion. The independent Android Test Agent flagged withdrawal durability/scheduling and instrumented initialization order on the reviewed snapshot. The changes above address both findings. The local suite and builds passed again after those fixes. No second agent review took place.

**GO for local development and authorized acceptance testing. NO-GO for release or a claim of end-to-end operation.** The instrumented Keystore/route fixture and existing battery, pairing, credential-repair and routing tests were built only. JVM tests do not establish device behavior.

With separate approval, complete the following checks on isolated test data.

- Run the instrumented suite, verify the offline runner before WorkManager startup and reopen encrypted records after process death. Exercise interrupted opt-out during enqueue, pending HTTP and API-key repair.
- Compare wired and wireless Android Auto on a physical phone and car, including a locked screen, another foreground app, a closed status Activity and reconnects. Compare observed disconnects with the physical link.
- Verify Doze, reboot, process death and force-stop/relaunch. Check expiry after 60 minutes and ensure no stale cache receives a fresh timestamp.
- Verify local HTTPS and relay against a test Homey. Check authorization failures, lost/duplicate ACKs, full receipt journal, off/on while offline, replacement binding and silent first known state. Confirm only subsequent fresh opposite transitions trigger Flows.
- Check both languages, switch cancellation, permission-independent battery behavior and the error/pending/last-success display. Verify no sensor data or credentials in logs or analytics.
