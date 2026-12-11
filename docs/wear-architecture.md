# Phone and Wear OS architecture

Status: maintainer-approved functional decisions, 2026-12-11. Proposed implementation, not deployed. Supersedes single-phone target, not current PoC contract. Validate current source and official SDKs before implementation.

## Identity and topology
Multiple Android phones per Homey, one Homey per Android installation, zero or one Wear device per phone. Android is the sole REST gateway; Wear uses Wear OS Data Layer only. Separate Homey devices, capabilities, Insights and Flows. Random persistent installation UUIDs for phone and Wear, distinct from Homey ID and Homey device ID. No permanent hardware ID, MAC, serial or Data Layer node ID. Reinstall/reset may change installation ID; prevent backup cloning.
Android and Homey store bindings; Homey authoritative for validity, Android for sharing consent. Bind Wear to registered phone; version bindings and reject obsolete versions. Device IDs are routing identifiers, not credentials.

## Pairing and lifecycle
Phone pairing first, then Wear. User creates device in Homey, scans QR with necessary identifiers and temporary single-use reference, never API key. Reusable scanner; final Activity placement deferred. Verify Homey identity against verified connection; Wear QR must match paired Homey. Initial credential bootstrap, QR format, expiry and SDK UI need technical design; never send credentials to arbitrary QR origins.
Require reachable Wear installation; automatically propose sole eligible watch, select if multiple reachable; no on-watch confirmation initially. Never switch binding automatically. Validate binding and device existence on every upload; uploads cannot create devices. Enforce one Wear per phone and prevent conflicting claims. Handle expiry, replay, concurrent claims, interrupted pairing and lost responses.
Explicit add versus replace; manual re-pair after phone or Wear replacement, reinstall/reset. Preserve Homey device IDs, Flows and Insights (history may span physical devices). Invalidate old binding and pending uploads; reset current values to unknown before accepting new source data. Replacement Wear sharing off. No automatic phone recovery.
Deletion invalidates binding and rejects subsequent uploads to deleted device; stop Android uploads on confirmed deletion. Define dependent Wear lifecycle on phone deletion/replacement; proposed fail closed until valid parent binding exists, without silently deleting Wear history. Serialize lifecycle changes against sensor writes; test delayed/in-flight requests and restart persistence.

## Authentication and privacy
Architecture v0.4: Athom protected endpoints, homey.app.control, normal HTTPS, no redirects/downgrade, no own REST authentication/backend, no additional permissions. Secure Android credential storage; no credentials on Wear, QR or logs.
Separate API keys per phone neither required nor default recommendation; shared keys permitted. Device deletion revokes routing/binding, NOT Athom API key. Lost/stolen phone may require key revocation; shared-key revocation affects all holders. Maintainer accepts for PoC that bindings prevent accidental misrouting but do not cryptographically isolate valid app-control keyholders. Do not claim user/device authorization or isolation; production suitability remains open.
Per-Wear master and individual metric switches on Android; sharing off by default for new/replacement Wear. Purge pending values on opt-out and send explicit withdrawal as appropriate. No fabricated zero values.

## Sensor delivery and energy
Inventory existing Wear implementation and actual hardware-supported metrics; reuse phone metric definitions where applicable, not mandatory all 13.
Reuse snapshot validation, expiry, deduplication and bounded retries. Initially one snapshot per device per cycle, centrally scheduled by Android, same default interval as phone. Later batch phone and its Wear in one request with independent per-device outcomes. No inter-phone coordination.
Newest pending sample per device only, no historical replay; separate phone/Wear queues and status. Preserve original Wear measurement timestamp. Retain last known values when unreachable, mark stale after 60 minutes provisionally; request fresh reading on reconnect without excessive wakeups.
Separate permitted sample age from upload validity in future Wear contract; existing phone five-minute measuredAt-based TTL unchanged until versioned contract approved. Never refresh timestamps artificially. Define clock skew and delayed delivery handling.
Energy efficiency mandatory on both devices: avoid unnecessary polling, persistent foreground services, exact alarms and wakelocks; no guaranteed exact cadence. Measure actual energy impact and reliability. Consider Athom rate-limit response before final transport strategy.
Tools overview for phone and optional Wear: name, last battery, availability and binding status, distinguish current from cached; reuse battery UI where suitable. Final Activity names/navigation deferred. Preserve Material style and Dutch/English translations.

## Implementation order
1. Complete expanded phone battery implementation and live tests.
2. Validate current source and official SDKs; design shared pairing protocol and secure initial configuration.
3. Implement phone pairing with multi-phone support from start; replace singleton assumptions in lookup, validation, state, deduplication and status with device-specific handling. Preserve legacy PoC until explicit migration. Test two physical phones, concurrent claims/uploads, wrong bindings, deletion, restart and replacement.
4. Implement manual phone recovery and replacement.
5. Implement Wear pairing including minimal Wear identity/discovery and Homey Wear driver; then replacement/recovery.
6. Inventory and integrate Wear battery data, then automatic delivery.
7. Optimize gateway batching; perform long-running reliability and energy tests on both devices.

Open technical items: exact QR/credential bootstrap, pairing transaction/recovery semantics, binding persistence/migration, parent deletion lifecycle, Wear clock/sample age limits, batching contract and rate limits, SDK feasibility and production security review. No implementation, deployment or live-test approval implied. Follow AGENTS.md including independent test agents, source documentation and documentation-only synchronization.

## API-key repair (approved 2026-12-11)
Authentication and device pairing are separate. The Homey Tools Android app must offer a reusable credential repair flow without re-pairing phone or Wear. HTTP 401 pauses authenticated uploads and prompts credential repair; HTTP 403 pauses uploads and prompts permission/key verification. Neither network failures nor HTTP 429 imply invalid credentials; confirmed deleted/invalid bindings require separate device repair. Allow proactive key replacement from settings. Validate candidate key over trusted HTTPS against the existing Homey identity, required app-control access and existing bindings before securely replacing the stored key. Distinguish invalid binding from invalid credential; never silently pair to a different Homey. Keep candidate and existing credentials out of logs, QR codes and Wear. Preserve device IDs, binding versions, Insights, Flows, sensor selections and scheduling preferences. After successful repair resume only previously enabled uploads with fresh measurements, never replay expired samples or override consent. If validation fails, do not overwrite the stored credential or resume paused uploads. A shared revoked key requires repair separately on each affected phone. Provide clear Dutch/English guidance for obtaining a new key and distinguish key repair from device repair. Test revoked/invalid key, insufficient permissions, wrong Homey, network failure, deleted binding, successful rotation and restart persistence. Exact UI and safe validation endpoint remain technical design items; no implementation or live-test claim.
