# Android phone pairing

## Status

The [Homey v1 protocol](https://github.com/Inversion-NL/HomeyTools-Homey/blob/dev/docs/PROTOCOL.md) is the sole wire contract. The Homey implementation reported at `406ef9b` has not been installed or application-published. Android pairing work is local only, based on Android dev `5706c2b` plus the existing unpublished Android battery work.

The local draft includes a version 1 QR and binding codec, an installation UUID in Android's no-backup directory, atomic Keystore-encrypted records, and a background-callable transaction component for connection verification, claim replay and key replacement. It is not wired into the app's settings, scanner, simulator or WorkManager path. The current Android PoC still uses the previous wire contract. No pairing-ready Android build is available on dev.

## Security and consent

Users independently select a trusted Local HTTPS or Athom relay origin and supply an Athom key with Apps control. A QR contains the intended Homey and device identity, owner reference and expiry. It carries no URL or key. Read the protected Homey identity before submitting a claim. Store the exact claim before sending it so the original installation/message pair can recover a lost response. Keep references and keys out of logs, exports and transferable backups.

Credential replacement first checks the expected Homey and validates the existing binding with the candidate key. Temporary SDK unavailability is distinct from invalid authentication. Device repair changes the source generation and retains the Homey device. Sharing requires explicit separate consent.

## Remaining integration

- Wire the Material configuration and pairing screen, scanner with camera permission handling and safe route selection.
- Connect application status and scoped key repair, and enforce bounded claim recovery including Retry-After.
- Use only bound snapshots and explicit bound status queries throughout Android. Remove the old singleton lookup and percentage-only route when the replacement path is functional.
- Guard worker retries and stale responses across consent, key and binding changes. Preserve existing settings and dashboard, widget, favorite, geofence and Wear behavior.
- Add simulator coverage for replacement, expired QR and repair, permissions, network/rate limiting and uncertain snapshots. Verify the complete path on an emulator before any physical release or Homey test.

## Verification recorded during development

The local mobile debug build, unit-test task, instrumentation APK build and debug lint passed after the final origin and transport guards. The baseline invocation timed out in the IDE tool. The independent Android Test Agent reviewed the partial implementation statically. Review fixes included strict receipt matching, duplicate-field rejection, encrypted write readback, failure identity checks, explicit claim cancellation and a persisted claim Retry-After deadline. The AVD launch timed out and no emulator was visible to ADB, so the instrumentation suite was compiled without being executed. No physical Homey calls or physical installs were made.

## Physical verification after approval

1. On the AVD, test QR parsing, denied camera permissions, rotation, expired and wrong-Homey QR, duplicate scans, lost simulated responses and process restart. Confirm pairing causes no sensor upload. Verify installation identity survives app restarts and a second clean AVD has a distinct identity.
2. On the Galaxy Z Fold 7, verify the screen folded and unfolded, dark and light mode, and both languages. Verify trusted Local HTTPS on Wi-Fi and the official relay on cellular as explicit separate routes.
3. Pair an owner-created test device. Enable one battery metric, confirm it updates, then enable and revoke additional metrics. Confirm disabled state, pending data deletion and unchanged unrelated metrics.
4. Rotate the key, test a rejected candidate, then verify successful replacement preserves the binding and consent. Test offline recovery and phone replacement through the Homey owner repair flow. Confirm prior-device rejection and preservation of the repaired device's Flow and Insights references.
5. Run scheduled battery uploads through Doze and a reboot. Observe aggregate attempts, delays, expiry and rate limiting. Compare successful logical deliveries with HTTP attempts and inspect diagnostics for credential/reference redaction.
