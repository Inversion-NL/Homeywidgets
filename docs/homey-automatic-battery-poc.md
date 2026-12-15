# Automatic Homey battery uploads

This is a historical development runbook. For the current Android pairing and bound protocol status, see [Phone pairing and bound battery delivery](homey-phone-pairing.md).

For the extended sender and current approval status, see [Android battery-snapshot-1 PoC](homey-battery-snapshot.md). This older runbook covers the percentage PoC.

On Android, open **Settings → Homey PoC test environment → Automatic battery updates**. The switch starts off. Enable local battery collection and, in **Tools → Battery**, select the phone's battery percentage and save the selection. The automatic switch grants permission to send that selected value. For a live route, first save that route's connection and retrieve the phone ID using the existing manual controls. Choose the automatic route and interval (15 or 30 minutes, or 1, 4, 8, 12, 16 or 24 hours), then enable uploads and confirm the live route. Turn uploads off before changing the route or interval.

The dashboard phone card displays the interval configured in **Settings → Synchronisation → Update interval**; it is not a separate dashboard setting. The periodic task and the immediate action use the same worker. WorkManager schedules the first periodic run after the selected interval. Android may defer runs under Doze, battery restrictions or other scheduling limits. **Run background task now** requests a single run without replacing the periodic work. A recent percentage already stored by local collection is shown for live routes. Simulation shows a fixed fictional percentage, uses an offline transport and has separate statistics. The route selected for a manual test is separate from the automatic route. To run exclusively offline, also switch off live automatic uploads or select simulation on the automatic card.

The worker makes a fresh measurement on each run. Manual and automatic uploads share a single send slot, so a concurrent attempt is skipped without queuing a second sample. Its one pending sample is kept in memory only, and the same message ID, payload and expiry are used across bounded retries. A process restart discards the in-memory sample. WorkManager's periodic schedule, the opt-in and per-route statistics persist on the device. A valid duplicate receipt counts as one accepted upload for the current sample. An uncertain update stops retries for that sample. A subsequent run takes a fresh measurement. Turning uploads off clears pending work and stops retries. A request already delivered or in flight can still be applied by Homey.

A 401 or 403 pauses automatic sends. Restore the selected route's connection and successfully retrieve the phone ID to clear the pause. Replacing or deleting the saved binding switches off automatic permission for that route. **Reset statistics** resets the selected route's counters and timestamps. The last response time covers the upload operation, including retries. Failures before any request are shown as status codes and do not increment the failed-upload counter.

## Implementation and verification status

The Android PoC is on `dev` in commit `8b06266`. Build, unit tests, lint, and 11 Android instrumentation tests passed for that change. The emulator ran the automatic WorkManager task with the offline transport. The suite also checked stored-state reload, opt-out with a pending sample, and authentication pause and recovery. The independent Android Test Agent reported no remaining blockers after re-review.

The project owner verified manual uploads over Local HTTPS and Athom relay on physical hardware. The reported difference between the AVD and Homey battery percentages remains unresolved. Live automatic delivery, device reboot and long-running background scheduling remain open in the device test below.

## 24–48 hour device test

Run live steps only after approval. Keep the existing manual tests available as a reference. Use one paired phone device and record times, route, interval, success/failure counts and Homey's displayed battery value. Keep credentials and complete request data out of notes and screenshots.

| When | Action | Check |
| --- | --- | --- |
| Before the run | With sharing off, verify configuration for both live routes and save the phone percentage selection. First turn on simulation and use **Run background task now** with airplane mode on. | Simulation completes offline, its statistics remain separate, and the Homey phone value does not change. |
| First 12–24 h | With approval, enable Local HTTPS at 15 minutes on the home network. Request one immediate run, then leave the app in the background with the screen locked. | Await an initial success and compare later successful runs with Homey's battery capability. Record actual intervals, including delays with the phone idle. |
| During the local run | Interrupt Wi-Fi for at least one scheduled window, then restore it. Do not select relay during this step. | A failed attempt is visible if WorkManager ran while offline. Pending never exceeds one. A later successful run uses a fresh measurement if the previous sample expired. |
| Second 12–24 h | Turn uploads off, select Athom relay, go onto 5G and confirm enabling again. Reboot the phone while automatic updates are enabled. Unlock after boot and let the job run without opening the PoC. | The schedule resumes after reboot on relay only. Confirm a subsequent success and compare the value on Homey. |
| Controlled recovery | Use a dedicated test key. Revoke it, request a run, and wait for an auth failure. Enter a replacement key, retrieve the phone ID and confirm enabling again if the binding change turned it off. | The task pauses after 401/403. No further sends occur while paused. Successful phone lookup allows recovery. |
| Finish | Request a run and turn off automatic uploads while the UI reports that it is running. Then leave sharing off for one interval. | Pending becomes zero immediately and no new sends or retries occur. A request already in flight may complete. Clear statistics and verify the binding still supports a manual test. |

During either live window, also disable local collection or deselect and save the phone percentage. Confirm the next run cannot send, then restore the setting. The duration test does not require adding a Wear device or enabling any Homey Flow.
