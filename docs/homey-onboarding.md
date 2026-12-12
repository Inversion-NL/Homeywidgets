# Android onboarding and Homey relay

Status: locally implemented Android work. The wizard changes have not been published as application code on Android `dev`.

The first-run wizard has three pages: welcome, prepare Homey, and connect. There is no Skip action. Exiting before a confirmed binding leaves first-run setup incomplete. Page one uses the supplied Homey and phone illustration. All onboarding pages share the supplied colorful square logo, centered vertically on the boundary of the purple header and page surface. The header draws behind the Android status bar, and navigation stays within system and keyboard insets.

On page three, the app reads the verified Athom relay configuration from the existing Keystore-backed AES-GCM record in Android's no-backup directory. The stored key is never put into the form. If the relay record is absent, enter an official HTTPS relay origin and an Apps control API key, then confirm the destination. The connection test verifies the protected Homey identity and, for an already paired installation, validates the saved binding. Scan the owner QR displayed by Homey with the existing on-device camera scanner. Pending claims can be resumed with the stored request or cancelled. Done requires explicit verification of an active binding or a successful claim.

The wizard chooses the relay through a single route selector in the pairing model. Future supported discovery can supply a verified route behind that selector. QR content never selects a URL or contains credentials. Onboarding does not opt users into sharing battery readings.

See [Phone pairing and bound battery delivery](homey-phone-pairing.md) for the shared protocol and release verification. No physical Homey calls are needed for a build or local UI checks.

Local verification: debug build, host unit tests, debug lint, diff check and the targeted AVD navigation test passed. The test confirmed that the wizard has no Skip control and Done stays disabled before pairing is verified. QR camera capture and a live relay connection were not exercised in this change.

The local Android connection screen, model, tests and resource filenames use Homey connection naming. The persisted Keystore alias and the protocol's `poc.echo` identifier retain their existing values for credential and server compatibility. The branding change passed debug assembly, unit tests, lint, diff check and the targeted AVD test for header/logo placement and completion gating. Both image resources were copied byte-for-byte from the supplied source files.

## Automatic route selection

Blocked by the [Homey v1 contract at 616019b](https://github.com/Inversion-NL/HomeyTools-Homey/blob/616019b221a6a286631e90f695bf2fdcb1d42450/docs/PROTOCOL.md). The published specification marks `localUrl` and `cloudUrl` as proposed. The add/repair QR still has seven fields and the protected `/v1/info` response has no route addresses. Homey has no documented provider for both official origins under its current permissions. Android keeps its existing verified route configuration until an official source and the shared contract are available. The protocol examples were checked and an independent Android Test Agent confirmed the blocker. No Android code or device tests were necessary for this documentation change.
