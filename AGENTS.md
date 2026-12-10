# Homey Tools — Codex instructions

Use one primary developer agent and one independent Android Test Agent. Work on dev; never push, merge or publish without explicit user permission.

After every completed code change (not every individual edit), invoke android_test_agent to review the diff, test coverage, demo mode and relevant Play requirements. The primary agent fixes findings and requests a fresh review. Do not mark work complete with failing or unexecuted required checks; report blockers explicitly. Never weaken tests to hide defects. If subagents are unavailable, report this and perform the checks yourself without claiming independent review.

Read docs/testing-strategy.md, docs/demo-mode.md and docs/google-play-requirements.md. Inspect actual Gradle tasks and existing module instructions before changing code. Consider mobile, wear and webhook_api when shared code changes. Preserve existing behavior and architecture; ask before architectural deviations. Demo mode is an approved requirement, not yet implemented. Do not claim simulated results prove real Homey connectivity.

For the post-PoC geofence integration, read [docs/geofences.md](docs/geofences.md) and its linked canonical Homey protocol/Flow-card specifications before implementing changes.
