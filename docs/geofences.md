# Geofences — REST integration (post-PoC)

Design agreed 2026-12-10. Preserve the existing Android map editor: when creating a geofence on site, preselect the phone's current valid location; the user only needs a name and radius. Retain search/manual location selection, enabled state and configurable offline event TTL (default 5 minutes). Editing an existing fence must not move its saved center automatically.

After the REST migration, remove the legacy enter/exit action selection controls. Android manages and monitors fences; Homey owns automation. Synchronize saved create/edit/rename/enable/disable/delete immediately; retain the latest pending configuration offline and show "synced" only after a REST acknowledgement. Do not send coordinates or radius. Homey persists the per-phone fence list and uses it as a dynamic autocomplete selector in WHEN/AND Flow cards, even when the phone is offline. Stable IDs preserve Flow identity on rename; no trigger for removed/disabled fences. Configuration sync and initial state restoration do not fire transition Flows.

Canonical shared contract and acceptance tests are in the Homey repository:
- [Architecture](https://github.com/Inversion-NL/HomeyTools-Homey/blob/main/docs/ARCHITECTURE.md#geofence-integration-post-poc)
- [Protocol](https://github.com/Inversion-NL/HomeyTools-Homey/blob/main/docs/PROTOCOL.md#geofence-configuration-sync-post-poc)
- [Flow cards](https://github.com/Inversion-NL/HomeyTools-Homey/blob/main/docs/FLOW_CARDS.md#dynamic-geofence-selector-post-poc)
- [Acceptance tests](https://github.com/Inversion-NL/HomeyTools-Homey/blob/main/docs/TEST_PLAN.md#geofence-integration-acceptance-post-poc-open)

This is a design note, not implemented or live-tested behavior. Do not expand the REST transport PoC or remove existing webhook controls prematurely.
