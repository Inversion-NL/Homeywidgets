# Geofences — Android REST integration

Design agreed 2026-12-10; refreshed 2026-12-13 for the current bound REST v1 protocol. Status: DESIGN ONLY; existing Android geofence editor/monitoring still uses legacy webhooks. Homey implementation first, then Android integration. Neither REST geofence implementation nor physical acceptance is complete.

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

Follow [canonical acceptance cases](https://github.com/Inversion-NL/HomeyTools-Homey/blob/dev/docs/GEOFENCES.md#acceptance-and-implementation-order) and AGENTS.md. Homey must publish implemented contract and shared fixtures before Android implementation. Run focused critical review once, record actual evidence and physical test gaps; no installs, live uploads or code pushes without explicit approval.
