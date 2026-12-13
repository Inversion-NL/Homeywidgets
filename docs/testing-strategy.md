# Testing strategy v0.1

For the latest local Android v1 pairing and bound-battery verification, see [Phone pairing and bound battery delivery](homey-phone-pairing.md).

Approved decisions: AGT-001 independent test review after each completed code change; AGT-002 independent review; AGT-003 primary agent fixes and requests retest. TST-001 test without physical Homey; TST-002 recognizable demo mode; TST-003 test new functionality; TST-004 real Homey test before release; TST-005 explicitly report failures and unexecuted tests.

## Development gate
Inspect actual Gradle modules/tasks. Run relevant compilation, unit tests, lint, simulated webhook/REST and demo tests, and relevant emulator tests where available. Include wear and webhook_api when affected. Cover success, rejection, timeout, offline/recovery and permission denial. Report exact commands, outcomes, missing coverage and blockers. Repeat after fixes. Never remove or weaken tests to hide defects.

## Release gate
Run broader UI and real Homey integration tests, background/geofence and battery scheduling checks on real devices, and review Play requirements. Fifteen-minute battery updates are a target, not a guarantee under Android background scheduling. Check pre-launch reports when available. No publication without approval.

## Implementation status
This is a policy, not an implemented test suite or CI gate. Add automated Gradle/CI enforcement incrementally. Verify local Codex subagent support; otherwise report fallback.


## Manual Homey REST PoC verification

The project owner reported successful tests on their own Android phone against the same physical Homey over two routes:

- **Local HTTPS** on the home network, using the Homey's secure local hostname.
- **Athom relay** over mobile 5G, using the Homey's actual Athom-provided `remoteUrl`.

Both routes used the same user-created Homey API key with `homey.app.control`. The PoC selects a saved configuration by route label, while the configured origin determines the destination. Entering the local HTTPS origin under both labels exercises only the local connection. Athom documents the secure local hostname and returns the remote origin in the Homey entry under `GET /user/me`. [Local HTTPS](https://support.homey.app/hc/en-us/articles/8178797067292-Create-and-use-API-Keys-on-Homey-Pro) · [Athom Web API](https://api.developer.homey.app/http-and-socket.io/http-specification)

The project owner subsequently reported successful manual phone battery uploads over both Local HTTPS and Athom relay. This is manual validation. Background scheduling, recovery and Flow effects require separate validation.

See [Automatic Homey battery uploads](homey-automatic-battery-poc.md) for the background PoC and the 24–48 hour device test.

## Android geofence REST verification

For geofence REST behavior, run `gradlew.bat :mobile:testDebugUnitTest --tests "*GeofenceDeliveryTest"`. See [geofence verification](geofences.md#android-implementation-and-verification) for the local results and pending physical acceptance.
