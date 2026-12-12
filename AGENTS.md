# Homey Tools — Codex instructions

Use one primary developer agent and one independent Android Test Agent. Work on dev; documentation-only pushes follow the standing permission below. All other pushes, merges and publications require explicit user permission.

After each completed coherent implementation phase, invoke android_test_agent to review the diff, test coverage, demo mode and relevant Play requirements. The primary agent fixes findings and requests a fresh review. Do not mark work complete with failing or unexecuted required checks; report blockers explicitly. Never weaken tests to hide defects. If subagents are unavailable, report this and perform the checks yourself without claiming independent review.

Read docs/testing-strategy.md, docs/demo-mode.md and docs/google-play-requirements.md. Inspect actual Gradle tasks and existing module instructions before changing code. Consider mobile, wear and webhook_api when shared code changes. Preserve existing behavior and architecture; ask before architectural deviations. Demo mode is an approved requirement, not yet implemented. Do not claim simulated results prove real Homey connectivity.

For the post-PoC geofence integration, read [docs/geofences.md](docs/geofences.md) and its linked canonical Homey protocol/Flow-card specifications before implementing changes.

## Mandatory documentation synchronization (Definition of Done)

- Update relevant repository documentation as part of every completed task, including code changes, architecture decisions, protocol changes, test results, failed attempts, blockers and outstanding work. Keep documentation consistent with actual implementation and evidence; distinguish local/unpublished code, deployed versions, mock tests and live results. Never claim unverified functionality is available on dev.
- The maintainer grants standing permission to commit and push documentation-only changes to this repository's dev branch without asking each time. This explicitly supersedes earlier blanket push-approval rules for documentation only. Application code, tests, build/configuration files and mixed commits still require explicit approval before transfer to dev or push. No automatic merge to main/master, release or deployment.
- Publish documentation in a separate documentation-only commit, using a clean dev-based checkout/worktree when necessary. Inspect the staged diff and outgoing commits before pushing; never include unapproved code, credentials, private logs or unrelated changes. Do not push an agent branch containing unapproved code to dev merely to publish docs. Preserve existing local work; never force-push or overwrite concurrent changes.
- If documentation describes unapproved or unpushed implementation, label it clearly as proposed/local-only and identify the relevant revision when available. Keep the canonical contract's implementation/deployment status explicit. Once approved code is published, synchronize the documentation status.
- Before reporting completion, verify the documentation commit is present on remote dev and report its commit SHA and updated files. If GitHub access, conflicts, branch protection or another blocker prevents synchronization, report it explicitly and retain the documentation changes safely; do not claim synchronization succeeded.
- Read the other Homey Tools repository's current dev documentation when integration changes affect the shared contract. Update this repository's own documentation and flag any required counterpart updates; do not modify the other repository without authorization.

## Mandatory source-code documentation

- Add language-appropriate documentation to every new or modified class, interface, enum, constructor, method and function, including private helpers: JavaDoc for Java, TSDoc/JSDoc for TypeScript, JSDoc for JavaScript, and the equivalent convention for other languages. Document significant fields, constants, types and enum members where their meaning is not self-evident.
- Explain purpose, behavior, parameters, return values, exceptions and relevant side effects. Where applicable, document units, nullability, validation, threading, asynchronous behavior, lifecycle, security/privacy constraints and retry semantics. Use appropriate documentation tags and follow existing language conventions.
- Keep documentation accurate whenever implementation or contracts change. Prefer concise, meaningful documentation over boilerplate that merely repeats names or signatures. For trivial accessors and overrides, concise documentation or inherited documentation is sufficient where supported.
- Document why non-obvious implementation decisions were made with focused inline comments. Do not include secrets or sensitive user data in comments or examples.
- Apply these requirements to production and test code. Improve missing documentation in touched code; do not perform unrelated repository-wide rewrites unless explicitly requested.
- Source-code documentation is part of the Definition of Done. The independent Test Agent must review its presence, accuracy and consistency with behavior and report omissions. Fix findings before declaring work complete.
- Source-code comments are part of source files, not documentation-only changes for Git authorization purposes. Existing approval requirements for pushing application/test code remain unchanged.

## Development-phase simplicity and compatibility policy

- Until the maintainer explicitly changes this policy, Homey Tools is a pre-release development project without active end users. Do not assume existing PoC installations, test devices, test history, settings, storage schemas or wire contracts must be migrated or preserved.
- Prefer one current implementation and a clean installation/re-pairing over legacy endpoints, parallel protocols, compatibility adapters, migration scripts or special compatibility rollback builds. Keep protocol v1 during this development phase unless a concrete need is agreed. Remove obsolete code and tests for deliberately retired behavior; retain relevant security and regression coverage.
- Add migration, compatibility or preservation logic only where a concrete functional, safety or operational need exists; document the reason and scope. This policy supersedes earlier mandatory additive migration, legacy wire compatibility and test-history preservation requirements in instructions and older documentation. Reconcile affected documentation when implementing changes.
- This does not remove approved product requirements such as replacing a paired phone while preserving its Homey device identity, Flows and Insights, or rotating credentials without re-pairing. Preserve current intended functionality, security, privacy, consent and reliability.
- A clean reset is an allowed design assumption, not permission to delete actual devices, data, credentials, local work or Git history. Obtain explicit permission for destructive operations, physical installation/live tests and non-documentation pushes. Assess practical recovery before deployment; no special legacy-compatible rollback implementation is required solely to preserve disposable test data.
- The independent Test Agent must check for unnecessary migration/compatibility complexity. Revisit this policy before supporting real users or publishing a release.

## Token and resource efficiency

- Minimize token consumption without compromising correctness, security or required functionality. Read only task-relevant documentation and source files; avoid repeated repository-wide analysis and rereading unchanged files.
- Reuse approved decisions and existing components. Group related changes into coherent implementation phases; invoke the independent Test Agent once per completed coherent phase with a focused diff and test scope, not after every individual change. This supersedes earlier review-frequency instructions. Fix findings and request focused retests.
- Run targeted tests during development and the required full regression suite before final delivery. Repeat reviews and tests only where changes or findings justify them.
- Keep documentation, progress updates and final reports concise and factual; reference canonical specifications rather than duplicating them.
- Avoid unnecessary subagents, speculative implementations and unrelated refactoring. Use proportionate reasoning effort where configurable.
- Never reduce security, required test coverage, source documentation or implementation quality merely to save tokens.
