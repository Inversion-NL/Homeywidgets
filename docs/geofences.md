# Geofences — Android REST integration

Design agreed on 2026-12-10 and updated for the bound REST v1 protocol. Android changes are local. The physical acceptance gate remains open.

## Canonical contract (dev)

Read [Homey docs/GEOFENCES.md](https://github.com/Inversion-NL/HomeyTools-Homey/blob/dev/docs/GEOFENCES.md) before implementation. This is the single authority for exact wire schema, IDs, revisions, sequence, TTL, errors, lifecycle, consent, freshness, Flow cards and acceptance tests. It extends the existing [bound REST v1 protocol](https://github.com/Inversion-NL/HomeyTools-Homey/blob/dev/docs/PROTOCOL.md). Do not use the older main-branch proposals as implementation instructions.

## Android implementation scope

- Reuse the existing map editor, list, local storage and Google Play Services monitoring. New fence preselects current valid position if available; retain manual/search fallback and radius. Existing center changes only on explicit edit. Stable UUID per fence; copy gets new UUID, rename retains it. Keep geometry on Android.
- Explicit geofence sharing opt-in independent of battery sharing; existing per-fence enabled state. Pairing never enables sharing. Config sync on saved create/edit/copy/rename/enable/disable/delete, and consent changes; persist latest pending snapshot, acknowledge exact revision only, show pending/synced/error. Opt-out cancels events and sends only empty catalog to revoke sharing, retry on reconnection.
- Reuse current Java Homey transport, protected /v1, binding tuple, TLS, routing and key repair. Check feature geofences.v1 before REST delivery; if unsupported, show unavailable/pending, never fall back to webhooks. Add /v1/geofences/sync (silent catalog and state) and /v1/geofences/event (genuine transitions). No coordinates/radius, names/keys/payloads in logs, new authentication or public endpoints.
- Persist counters and latest pending config/event per fence; exact retry, bounded queue/backoff, default 5min configurable TTL (1–60min design bound); drop expired/superseded events, reconcile state silently. Do not send periodic duplicate events. Preserve existing battery sharing and binding behavior.
- Existing INITIAL_TRIGGER_DWELL and initial callbacks establish silent baseline; normalize genuine DWELL to enter and suppress duplicate ENTER/DWELL. No initial, re-registration, restart, permission-loss or recovery trigger. Unknown is not outside. Refresh last-known state only when monitoring continuity is trustworthy; otherwise invalidate unknown. Proposed freshness 60min; best-effort refresh target 15min via existing WorkManager scheduling where feasible, independent of battery consent; respect Doze. No new alarms/foreground services/extra wakeups or permissions without approval.
- Owner decision 2026-12-13: REST-only, remove the old geofence webhook dispatch, enter/exit webhook selection UI, unused code/config/tests and fallback in this task. No migration, backwards compatibility or dual delivery. All other legacy webhook functionality (widgets, favorites, shortcuts, Wear/actions) may be removed or temporarily broken; do not spend effort preserving or repairing it. No requirement to convert those other features now. Preserve working REST features, security, privacy and battery efficiency. No Wear geofence scope.

## Tests and handoff

Follow [canonical acceptance cases](https://github.com/Inversion-NL/HomeyTools-Homey/blob/dev/docs/GEOFENCES.md#acceptance-and-implementation-order) and AGENTS.md. Use the current published Homey contract and fixtures. Record review evidence and physical test gaps. Installation, live requests and application-code publication require explicit approval.

## Android implementation and verification

The Android implementation is local, based on Android commit `7b2769b`. The [Homey v1 contract](https://github.com/Inversion-NL/HomeyTools-Homey/blob/dev/docs/GEOFENCES.md) and [shared fixtures](https://github.com/Inversion-NL/HomeyTools-Homey/blob/dev/tests/fixtures/geofences-v1.json) define the wire format. Android verifies Homey's identity and `geofences.v1` before sending a catalog.

- Settings exposes separate sharing consent, an offline event TTL of 1, 5, 15, 30 or 60 minutes (default 5), and sync status. The editor keeps geometry on the phone. Geofence automation is configured in Homey Flows. Geofence webhook selection and dispatch have been removed locally.
- The encrypted, backup-excluded outbox holds the latest desired catalog and at most one event per fence and binding. Opt-out supersedes normal delivery with a higher-revision empty catalog, including when offline. An opt-in during revocation waits for its acknowledgement.
- Delivery uses a short storage transaction to prepare the request and a separate transaction to apply a matching binding, revision, message ID and sequence receipt. Requests retain their body and expiry across retries and respect Retry-After. A new binding starts a new outbox generation. Android verifies durable writes before sending, and a separately encrypted generation witness requires binding repair if initialized counters are missing. Key repair keeps the existing binding and reconciles the latest state silently.
- The first observation after registration is silent. ENTER and DWELL with the same local presence do not produce duplicate events. WorkManager targets a 15-minute refresh for known presence with continuity. Lost continuity or reports aged 60 minutes yield unknown presence. The worker does not poll for GPS fixes.

Local verification passed on 2026-12-13: 16 geofence behavior tests and 19 JVM tests in total, `:mobile:lintDebug`, and `:mobile:assembleDebugAndroidTest`. An early lint reporting failure cleared on rerun against stable resources. The instrumented package was built. The independent Android Test Agent gave a local GO after checking the review fixes.

Run the local behavior tests with `gradlew.bat :mobile:testDebugUnitTest --tests "*GeofenceDeliveryTest"`. These tests use a simulated clock and transport. Physical location callbacks, Doze, on-device persistence across reboot and Homey Flow acceptance still need the authorized device test. No live Homey requests were made.

Before Play publication, review the [current geofencing foreground-service deadline](https://support.google.com/googleplay/android-developer/table/12921780) against the existing callback service. The background-location disclosure and Data safety declaration should reflect shared fence labels and inferred presence.

The dashboard permission indicator and the Settings geofencing switch do not request location access when geofencing has no enabled geofences; the permission flow starts only once an enabled geofence requires access. Enabling geofencing without an enabled fence keeps geofencing off and shows the existing explanatory toast.
