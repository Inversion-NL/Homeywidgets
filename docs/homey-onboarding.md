# Android onboarding and Homey relay

Status: Android onboarding and automatic pairing are available in the source on `dev` at [`350e8dd`](https://github.com/Inversion-NL/Homeywidgets/commit/350e8dd3e7674b867b6fbc0f04bdd47392f46cfd). No Android release or physical installation was performed.

The first-run wizard shows Welcome, Prepare your Homey, and Connect to Homey. On Android 17 and later it adds an optional local network permission page after Prepare your Homey. The Android permission prompt only opens from the permission button. Users can continue without granting access and use the Homey relay when it is reachable. Exiting before a confirmed binding leaves first-run setup incomplete. Page one uses the supplied Homey and phone illustration. All onboarding pages share the supplied colorful square logo, centered vertically on the boundary of the purple header and page surface. The header draws behind the Android status bar, and navigation stays within system and keyboard insets.

On Connect to Homey, scan the Homey QR or paste the pairing code copied from Homey. The text is the same v1 JSON as the QR. Enter the API key separately. Both methods also work for device repair, using the same parser and durable claim. Troubleshooting contains the optional connection test and actions to resume or cancel a pending claim. Done requires a confirmed pairing or explicit validation of an existing binding. Pairing never opts in to battery sharing.

See [Phone pairing and bound battery delivery](homey-phone-pairing.md) for the shared protocol and release verification. No physical Homey calls are needed for a build or local UI checks.

Local verification: debug build, host unit tests, debug lint, diff check and the targeted AVD navigation test passed. The test confirmed that the wizard has no Skip control and Done stays disabled before pairing is verified. QR camera capture and a live relay connection were not exercised in this change.

The Android connection screen, model, tests and resource filenames use Homey connection naming. The persisted Keystore alias and the protocol's `poc.echo` identifier retain their existing values for credential and server compatibility. The branding change passed debug assembly, unit tests, lint, diff check and the targeted AVD test for header/logo placement and completion gating. Both image resources were copied byte-for-byte from the supplied source files.

## Automatic route selection

The Android implementation follows [Homey v1 on dev](https://github.com/Inversion-NL/HomeyTools-Homey/blob/33e30a84846085dbd00b032a50242f5863760499/docs/PROTOCOL.md). The installed Homey candidate documented in that contract predates the address fields. Live compatibility and the temporary relay hostname are unverified.

Both nullable hints must use the official hostname forms declared by the contract and pass normal TLS and Homey identity checks. Android prefers reachable LAN HTTPS, including via VPN, and uses the relay for connectivity failure. Authorization, throttling, TLS and application errors do not trigger failover. Each delivery retains its original message ID, payload, expiry and retry budget. Route checks happen on demand with short in-memory caching and a cooldown for failed local routes. Authenticated relay info can refresh the stored local hint. The connection screen shows the last observed route results. Stored keys and candidate claims remain encrypted; a candidate is promoted only after a validated claim.

Debug and test APK builds, host tests, lint, diff check and six targeted AVD tests passed. Offline coverage includes strict route syntax, the common pairing codec, fallback without an extra mutation, LAN hint refresh, claim recovery, key repair and the onboarding completion gate. An independent Android Test Agent reviewed the change and rechecked the fixes statically. No physical deployment, live Homey tests or Android application-code publication occurred.

The publication check passed debug and test APK assembly, unit tests, lint, and the full mobile instrumentation suite with 22 tests on `emulator-5554`. No physical pairing or live Homey traffic was exercised.
