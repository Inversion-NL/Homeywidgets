# Android battery-snapshot-1 PoC

This is a historical development runbook. For the current Android pairing and bound protocol status, see [Phone pairing and bound battery delivery](homey-phone-pairing.md).

## Availability

This is unpublished Android work based on `dev` at `d9f99f3`. GitHub `dev` contains the percentage PoC from `8b06266`. Application and test publication still require owner approval. The Homey project reports that candidate `40170ba` was installed and the protected status read worked. That evidence covers migration and read-only status, while Android snapshot delivery and the new Flow/Insights behavior still require live verification. [Canonical Homey protocol](https://github.com/Inversion-NL/HomeyTools-Homey/blob/dev/docs/PROTOCOL.md) · [Homey migration runbook](https://github.com/Inversion-NL/HomeyTools-Homey/blob/dev/docs/BATTERY_SNAPSHOT_RUNBOOK.md)

## Operation and consent

In **Tools → Battery**, use the individual phone switches and save with the toolbar checkmark. The existing Tools collection switch remains a prerequisite. The automatic upload switch grants ongoing permission, starts off for new installations, and controls a single WorkManager schedule. Choose **Extended battery snapshot** explicitly. Existing users retain Legacy battery percentage until they choose extended mode. The automatic route and interval stay independent of the manual test controls. A manual live snapshot asks for consent to send once. The metric-status request only runs from the manual button.

The dashboard favorite **Sync now** requests a one-time local battery refresh when collection is enabled and asks the existing automatic Homey worker to run under its current consent and route. WorkManager coalesces repeated requests. The dashboard confirms the request, while the synchronization card shows the upload result.

Extended mode sends one protected POST to `/v1/battery/snapshot`. Status reads use protected GET `/v1/battery/status`. Both use the verified HTTPS origin, the existing Athom Apps-control key, the existing single phone's pairing UUID and the same app prefix. Keystore encryption, no-backup storage, platform TLS and disabled redirects still apply. The local preview omits the phone and message IDs. The diagnostics contain validated metric names/states and fixed error codes. Simulation uses a fictional reading and a separate transport, state and counters, with no live credentials or requests.

## Mapping

One fresh BatteryReading supplies the complete frame. Selected unavailable or out-of-range readings serialize as JSON null. Omitted fields preserve their latest Homey value and timestamp. Explicit Android enum unknown is preserved as the canonical unknown enum.

| Wire metric | Android source and JSON conversion |
| --- | --- |
| `battery_percent` | Battery level, integer percent |
| `temperature_c` | Battery temperature, signed Celsius |
| `charging_status` | Android status to the canonical charging enum |
| `power_w` | Absolute current × voltage estimate, W |
| `charger_type` | Android plug code to the canonical charger enum |
| `battery_health` | Android health code to the canonical health enum |
| `voltage_v` | mV ÷ 1000 |
| `technology` | Trimmed chemistry, validated ASCII and maximum 32 characters |
| `average_current_ma` | Signed µA ÷ 1000 |
| `remaining_charge_mah` | µAh ÷ 1000 |
| `current_ma` | Signed µA ÷ 1000 |
| `remaining_energy_wh` | nWh ÷ 1,000,000,000 |
| `time_until_full_seconds` | ms ÷ 1000, truncated to integer seconds |

Homey performs the final mA-to-A conversion. See [SENSORS.md](https://github.com/Inversion-NL/HomeyTools-Homey/blob/dev/docs/SENSORS.md) and [FLOW_CARDS.md](https://github.com/Inversion-NL/HomeyTools-Homey/blob/dev/docs/FLOW_CARDS.md) for sentinels, exact bounds, enums, capabilities and historical behavior.

## Delivery and statistics

Manual and automatic uploads share one send slot. A snapshot has one UUIDv4, one measuredAt and a 60-second TTL, with compact JSON limited to 4096 UTF-8 bytes. The retry budget is three after the initial attempt. A retry retains the same body. HTTP 429 honors either seconds or HTTP-date, and a required wait outside the expiry drops the sample. Partial or uncertain receipts stop replay. The next eligible run takes a fresh measurement. A snapshot HTTP 404 pauses extended scheduling and requires explicit review and re-enable. Authentication failures pause automatic sends until the saved binding has been verified again.

When a saved selection changes, eligibility is checked again before each attempt and during snapshot backoff. The scope ledger retains metric names only and retries withdrawals in a fresh disabledMetrics declaration. A fresh opt-in excludes that metric from pending withdrawals. Disabling automatic sharing stops scheduling and in-memory retries. While automatic sharing remains on, a disabled-only declaration can clear explicitly withdrawn metrics even if local collection is off. Turning collection off alone does not change the stored metric selections. With all metrics off and withdrawals confirmed, a scheduled worker can wake but makes no sensor request. A previously delivered request may still apply, and unsharing does not erase historical Insights.

Aggregates are bounded and persist per route outside backups. WorkManager counts background invocations independently from attempts and logical uploads. JSON bytes count bodies written to the transport, with fixture bytes in simulation, and exclude headers/TLS/network overhead. Response times cover each logical upload, including retry waits. The interval statistics measure time between accepted uploads. Reset clears the currently selected route. Process death discards unsent sample bodies and retains aggregate counters already stored.

## Android validation

- `gradlew.bat :mobile:assembleDebug :mobile:assembleDebugAndroidTest :mobile:testDebugUnitTest :mobile:lintDebug --offline` passed. The mobile build also compiles its shared webhook dependency.
- The full Android 17 emulator suite passed via ADB with 17 tests. It covered individual and bundled mapping, units, enums, null and disabled payloads, strict receipts, duplicate and retry behavior, expiry, partial/uncertain errors, 401/403, 404, 429 and offline recovery using controlled transports. WorkManager ran the legacy and extended simulation paths with a single periodic registration. Tests also checked saved-state reload, withdrawal preparation, mode compatibility and persistent counters.
- An initial emulator instrumentation run stopped before reporting tests. A second run completed with three Espresso focus failures while the emulator System UI was unresponsive. Closing that system dialog restored focus and the full unchanged suite passed on rerun.
- The Tools, Battery, Geofences and Events screens opened in an emulator navigation smoke test. This did not exercise a live geofence transition or webhook send.
- A persistent-state reload in instrumentation is separate from an actual phone reboot. The Galaxy Z Fold 7 checks below, actual Homey traffic, Homey Flows/Insights, long-running scheduling, and live relay throttling still require physical validation. No Homey app or firmware was installed or changed by this Android task.

## Release privacy review

Extended mode can transmit the opted-in battery values and the pairing-scoped phone UUID through either configured route, including while the Activity is closed. Homey may retain previously received numeric Insights after withdrawal. Recheck the privacy notice and Data safety declarations for the periodic use and supported data fields before release. Provide reviewer instructions for offline simulation and any separately approved live test setup. [Android release checklist](google-play-requirements.md)

## Galaxy Z Fold 7 live acceptance

Run live steps only after explicit approval. Record the Android revision, Homey firmware and running app revision privately. Use one paired phone and an approved temporary Apps-control key. Record sanitized counts, codes and timings. Keep raw IDs, URLs, credentials and readings out of shared logs.

1. With live automatic sharing off, exercise the snapshot card in offline simulation. Check all 13 selected metrics, a one-metric selection, JSON null and disabled-only data. Query status manually. Confirm the live Homey remains untouched.
2. On the home network, verify Local HTTPS with the known manual legacy test. Select extended mode only after Homey snapshot compatibility is confirmed. Run one manual snapshot for each metric, then all 13 together. Compare units and enum labels on Homey. Test negative charging current, unavailable measurements and history/Flow behavior with harmless, owner-approved conditions.
3. Save a deselection while a request is waiting for retry. Check that the old body is dropped, then confirm the current Homey status becomes Not shared. Re-enable the metric and check a fresh sample wins. Deselect all metrics and confirm one withdrawal declaration, followed by no periodic sensor requests.
4. For a 24–48 hour run, use Local HTTPS on Wi-Fi for the first 12–24 hours. Lock the phone and observe normal WorkManager delays. Interrupt Wi-Fi for at least one scheduled window and verify that recovery uses a fresh snapshot. Switch off before choosing Athom relay on 5G for the second half. Reboot and unlock without opening the PoC, then verify the next scheduled upload and persisted counters.
5. Test the dedicated revoked key and repair it using a successful phone lookup. Use controlled simulated 404, 429, partial and uncertain replies. Do not induce a relay flood. At the end, switch off during an upload and verify that further attempts stop. Inspect any already-applied fields separately.

Reference: [Homey security](https://github.com/Inversion-NL/HomeyTools-Homey/blob/dev/docs/SECURITY.md) · [Homey test plan](https://github.com/Inversion-NL/HomeyTools-Homey/blob/dev/docs/TEST_PLAN.md).
