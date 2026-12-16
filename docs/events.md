# Android Events v1

The [Homey Events contract](https://github.com/Inversion-NL/HomeyTools-Homey/blob/e311b7e1ae794c7abc7606ec984572b513ae2638/docs/EVENTS.md) defines the assigned catalog and trigger. The Android phone screen uses the assigned REST catalog and dispatcher. Phase 6 closes the phone legacy Events entry points.

The live outbox admits up to 16 active actions for the current binding. The dispatcher reserves a tap against the rendered Event before starting background work. Rebuilding the list or reopening the screen cannot start another send for that active Event. Foreground and recovery attempts share a reservation by journal token and attempt number. At capacity, a new action fails locally with `QUEUE_FULL`. Existing actions keep their original place, message ID, and deadline. Android uses encrypted storage excluded from backups. Changing the binding or repairing credentials ends existing pending sends.

The first attempt runs on the app executor after the original request has been committed. Retries reuse that request and stop within 30 seconds from the tap. One-time WorkManager work with a network constraint can resume previously committed work after process loss. WorkManager cannot guarantee execution in that window. Doze and loss of connectivity can consume it. A reboot or an unreadable boot identity prevents replay. A crash between journal commit and WorkManager registration can leave work waiting for the next process start. If a POST may have left the phone before a crash, Android reports the result as unknown. Terminal outcomes cancel pending recovery work for the same token. Retry-After also applies to retryable Homey errors returned with HTTP 200. A delay that would reach the original deadline rules out that retry.

Events route discovery checks the Homey identity and `events.v1`, including on a fallback probe. A rejection takes effect before journal cleanup. Android suspends the cached projection before persisting a reduced list on `EVENT_NOT_AVAILABLE` and refreshes it immediately. Failed cache writes disable offline reuse and dispatch in memory. A private marker also blocks reuse across process restarts when the filesystem permits it. If storage cannot persist even that marker, the in-memory block lasts only for the process.

A verified ACK confirms the handoff to Homey. Actual Flow execution requires separate verification. The existing offline simulation uses the same protocol decoder and a separate installation namespace with in-process retries. If a partial or uncertain handoff loses its row during synchronization, the screen retains a warning without the old Event name.

## Android screen and cutover

Open Events from the phone dashboard. Android refreshes the assigned catalog when the screen opens and when the refresh control is used. Homey remains the place to create, edit, assign, and delete Events. The screen distinguishes a verified empty list from a sync failure and labels offline cached results. Per-event feedback reports sending, retry, acceptance, expiry, failure, partial handoff, or uncertainty.

Event widgets, Event quick actions, launcher shortcuts, and Wear Event actions are paused. Previously placed widgets show an unavailable state after the app is updated. The phone retires legacy launcher shortcuts and returns an empty list to older watches that request Events. The updated watch shows an unavailable notice and keeps settings and battery sharing accessible. It neither requests nor sends legacy Events. An older watch with its own cached rows can still show them indefinitely, but the updated phone has no receiver for those send requests. The cutover retains local Event, favorite, and widget records. The battery refresh favorite is still available.

On an installation without a live Homey connection, select **Try Events demo** on the first welcome page. The demo uses an isolated fixture and returning to onboarding leaves live pairing untouched.

## Phase 7 offline verification

One independent review of the local implementation found three high-priority issues involving tap admission, revocation during storage failure and loss of delivery warnings. The fixes were checked locally. The mobile JVM suite passed 67 tests, including 23 Events tests, with no skips. Both debug builds, mobile instrumentation compilation and both debug lint checks passed. Lint reported 287 mobile and 15 Wear warnings.

JVM tests exercise competing reservations and injected failures. Physical checks still need to cover WorkManager timing, process death, Doze and reboot, Keystore failures, lost acknowledgements and route changes, actual Homey handoff and Flow execution, EN/NL accessibility and upgrades with existing widgets, shortcuts, favorites and watch data.
