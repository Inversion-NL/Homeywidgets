# Android phone pairing and bound battery delivery

## Status

The [Homey v1 protocol](https://github.com/Inversion-NL/HomeyTools-Homey/blob/dev/docs/PROTOCOL.md) is the sole wire contract. The Homey repository records the owner-installed development candidate at `406ef9b`; Android did not contact or change that installation during this task. The Android application and tests are published on `dev` at [`350e8dd`](https://github.com/Inversion-NL/Homeywidgets/commit/350e8dd3e7674b867b6fbc0f04bdd47392f46cfd). No Android release was published. The older automatic-battery and snapshot PoC documents describe development history.

## Setup and repair

Open Settings → Homey connection and pairing. Scan the owner QR or paste the code copied from Homey and enter the Apps-control API key separately. Both routes use the same validated claim flow for pairing and repair. Android verifies the Homey identity over normal HTTPS, prefers reachable Local HTTPS and uses Athom relay on eligible connectivity failures. See [Android onboarding and Homey relay](homey-onboarding.md) for the route behavior and installed Homey limitation. The on-device CameraX / bundled ML Kit scanner uses optional camera permission.

The encrypted no-backup record contains the random installation ID and the confirmed binding. It stores and verifies the exact claim before sending. Resume uses that saved request, with no more than four POST attempts. It honors the persisted retry deadline and server Retry-After. A confirmed replacement requires a new sensor-sharing opt-in. Cancelling an ambiguously delivered claim pauses delivery and directs the user to owner repair. The repair-key action checks Homey identity and the persisted binding before replacing credentials. A valid but temporarily unavailable device does not invalidate the key. An authentication pause and a binding-repair pause serve different purposes.

## Snapshot delivery and privacy

WorkManager and the manual snapshot action send only the bound v1 snapshot. The singleton lookup and percentage-only route have been removed from the Android sender. The optional status query sends a POST with the exact tuple; it is never polled. The existing per-metric consent, null and disabledMetrics handling, aggregated statistics and one unique periodic schedule are reused. The new scheduler store starts with sharing off. Legacy files are neither imported nor deleted. Claim, credential changes and sensor deliveries share a process-wide gate. A pending claim hides the existing binding from senders; successful repair invalidates any stale consent prompt. A replacement discards old withdrawal bookkeeping through the binding generation in its scope. The simulator uses fictional readings and a separate secure record, and performs no REST network calls.

## Verification

The earlier pairing-phase Gradle debug build, instrumentation APK build, host unit tests, debug lint and `git diff --check` passed. The full instrumentation run on `emulator-5554` reported **19 tests passed** with no assumption skip. Tests cover Settings navigation, light/dark mode, rotation, offline pairing that advances the persisted binding version, encrypted storage, replay after lost claim response, key rotation, simulated unique WorkManager scheduling and opt-out, and bound snapshot/status validation. An earlier instrumented run exposed an obsolete 60-second expectation and skipped the scheduler fixture because legacy settings existed. The expectation now follows the canonical 300-second TTL, and bound scheduling is isolated from the no-migration legacy records and jobs. An independent Android Test Agent reviewed the code and rechecked fixes around encrypted write/readback, consent races, retry backoff, route pauses, the optional camera and worker generation. Its final review was static.

No physical phones were installed and no real Homey requests were sent. Physical verification is still needed for camera focus and capture, local Wi-Fi/relay reachability, SDK availability, owner device repair and real scheduling under Doze.

## Live verification after separate approval

1. On the AVD, test the offline pairing and snapshot path through Settings, light and dark themes, rotation, expiry, cancellation and repeated opening. Check that pairing does not itself send battery data.
2. On the Galaxy Z Fold 7, exercise folded and unfolded views, camera denial and grant, QR framing and the first binding. Verify local HTTPS on Wi-Fi and the official relay on cellular as explicitly selected routes.
3. Enable one metric, then all supported metrics. Confirm values and metadata, revoke individual metrics, and verify disabled state and no stale upload after changing selection.
4. Test rejected and successful key replacements and verify retention of identity and consent. Use owner device repair for a replacement phone and verify previous-device rejection and retained Flow and Insights references.
5. Run scheduled battery uploads through Doze and a reboot. Observe attempts, delays, expiry and rate limiting. Compare successful logical deliveries with HTTP attempts and inspect diagnostics for credential/reference redaction.

The publication check passed debug and test APK assembly, unit tests, lint, and the full mobile instrumentation suite with 22 tests on `emulator-5554`. No physical pairing or live Homey traffic was exercised.

## Homey integration settings (local Android change)

The local Android worktree replaces the developer screen with four cards for connection, masked authentication, phone pairing and synchronization. The page reads local state on opening. Connection verification, key replacement, and scan or paste for pairing/repair remain explicit actions. The synchronization card shows the latest successful delivery and changes the existing WorkManager interval. Manual snapshot controls, metric-status diagnostics, test counters and the separate upload switch were removed from the page. Shared onboarding, route handling, pairing and WorkManager code are retained.

Tools → Battery is the single UI switch for battery collection and authorized Homey updates. After pairing it reflects live upload consent, with selected battery metrics and a valid binding still required. Turning off suppresses further uploads and cancels scheduled work. Turning on requires explicit confirmation, scoped to the currently paired binding. The Settings collection switch was removed. Local measurement cadence and Homey upload cadence remain separate settings.

Debug and test APK builds, unit tests, lint, diff check and all 22 AVD instrumentation tests passed. The independent Android Test Agent reviewed the affected paths and rechecked the consent and repair fixes. No live Homey verification or publication of these Android code changes occurred.

### First upload after enabling Battery (local Android change)

Read-only diagnostics on a physical development device showed consent enabled, 13 selected metrics, no upload attempts and a scheduled Homey worker waiting for its initial timing delay. An enabled device could wait at least the configured periodic interval. Saving a changed metric selection could schedule a separate immediate run, which accounts for some differing observations.

With the local fix, successful opt-in with saved phone metrics now enqueues one immediate unique job, reusing the selection worker and its contention handling. Android still determines actual execution time and the periodic cadence is unchanged. Existing consent is preserved; opening a screen does not generate an upload.

Debug and test APK builds, host tests, lint and the independent review succeeded. The AVD suite reported 22 checks, with the scheduler fixture skipped because the emulator had an existing active or non-simulated configuration. The emulator configuration was preserved. No new app installation on the physical phone and no live requests were performed for this fix.

### Shared update interval (local Android change)

Settings → Synchronisation → Update interval is the sole interval setting. Android applies the saved value to local battery measurement and already authorized periodic Homey uploads. The Homey integration card shows synchronization status and last success, with no second interval control. The Homey worker reapplies the shared value on app start so an already scheduled job adopts it. The Battery switch in Tools continues to control consent.

### Synchronisation statistics popup (local Android change)

Long-press the Data synchronization card to show the last observed connection route and availability, the last successful upload, live upload counters, attempts, retries and upload duration. Statistics are read locally and combined across the live scheduler buckets; the offline simulator is excluded. The popup makes no network request and displays no identifiers, keys or origins. Debug build, host tests, lint, focused AVD long-press test and independent review passed. Application changes remain local.
