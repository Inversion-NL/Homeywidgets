# Android onboarding and Homey relay

Status: locally implemented Android work. The wizard changes have not been published as application code on Android `dev`.

The first-run wizard has three pages: welcome, prepare Homey, and connect. There is no Skip action. Exiting before a confirmed binding leaves first-run setup incomplete. Screen designs reuse the Android logo and existing Homey illustration.

On page three, the app reads the verified Athom relay configuration from the existing Keystore-backed AES-GCM record in Android's no-backup directory. The stored key is never put into the form. If the relay record is absent, enter an official HTTPS relay origin and an Apps control API key, then confirm the destination. The connection test verifies the protected Homey identity and, for an already paired installation, validates the saved binding. Scan the owner QR displayed by Homey with the existing on-device camera scanner. Pending claims can be resumed with the stored request or cancelled. Done requires explicit verification of an active binding or a successful claim.

The wizard chooses the relay through a single route selector in the pairing model. Future supported discovery can supply a verified route behind that selector. QR content never selects a URL or contains credentials. Onboarding does not opt users into sharing battery readings.

See [Phone pairing and bound battery delivery](homey-phone-pairing.md) for the shared protocol and release verification. No physical Homey calls are needed for a build or local UI checks.

Local verification: debug build, host unit tests, debug lint, diff check and the targeted AVD navigation test passed. The test confirmed that the wizard has no Skip control and Done stays disabled before pairing is verified. QR camera capture and a live relay connection were not exercised in this change.
