# Testing strategy v0.1

Approved decisions: AGT-001 independent test review after each completed code change; AGT-002 independent review; AGT-003 primary agent fixes and requests retest. TST-001 test without physical Homey; TST-002 recognizable demo mode; TST-003 test new functionality; TST-004 real Homey test before release; TST-005 explicitly report failures and unexecuted tests.

## Development gate
Inspect actual Gradle modules/tasks. Run relevant compilation, unit tests, lint, simulated webhook/REST and demo tests, and relevant emulator tests where available. Include wear and webhook_api when affected. Cover success, rejection, timeout, offline/recovery and permission denial. Report exact commands, outcomes, missing coverage and blockers. Repeat after fixes. Never remove or weaken tests to hide defects.

## Release gate
Run broader UI and real Homey integration tests, background/geofence and battery scheduling checks on real devices, and review Play requirements. Fifteen-minute battery updates are a target, not a guarantee under Android background scheduling. Check pre-launch reports when available. No publication without approval.

## Implementation status
This is a policy, not an implemented test suite or CI gate. Add automated Gradle/CI enforcement incrementally. Verify local Codex subagent support; otherwise report fallback.
