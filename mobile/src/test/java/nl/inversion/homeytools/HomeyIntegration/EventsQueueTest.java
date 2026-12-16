package nl.inversion.homeytools.HomeyIntegration;

import java.net.URI;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.Test;

import nl.inversion.homeytools.HomeyIntegration.EventDispatcher.Status;
import nl.inversion.homeytools.HomeyIntegration.EventsQueue.Entry;
import nl.inversion.homeytools.HomeyIntegration.HomeyRestClient.Code;

import static org.junit.Assert.*;

public class EventsQueueTest {
    private static final long WALL = 1_800_000_000_000L;
    private static final long ELAPSED = 123_000;
    private static final int BOOT = 5;
    private static final String DEVICE = "11111111-1111-4111-8111-111111111111";
    private static final String INSTALLATION = "22222222-2222-4222-8222-222222222222";
    private static final String EVENT = "33333333-3333-4333-8333-333333333333";
    private static final String MESSAGE = "44444444-4444-4444-8444-444444444444";
    private static final String TOKEN = "55555555-5555-4555-8555-555555555555";
    private static final PhoneBindingProtocol.Binding BINDING =
            new PhoneBindingProtocol.Binding(DEVICE, INSTALLATION, 1);

    @Test
    public void capsElapsedAndWallTimeAndRejectsAnUnprovenBoot() {
        Entry entry = entry();
        assertEquals(30_000, entry.remaining(WALL, ELAPSED, BOOT));
        assertEquals(1000, entry.remaining(WALL - 60_000, ELAPSED + 29_000, BOOT));
        assertEquals(0, entry.remaining(WALL - 60_000, ELAPSED + 30_000, BOOT));
        assertEquals(0, entry.remaining(WALL + 30_000, ELAPSED + 100, BOOT));
        assertEquals(0, entry.remaining(WALL + 10, ELAPSED - 1, BOOT));
        assertEquals(0, entry.remaining(WALL + 10, ELAPSED + 10, BOOT + 1));
        assertEquals(0, entry.remaining(WALL + 10, ELAPSED + 10, -1));
    }

    @Test
    public void restoresOnlyTheIdenticalActionWithinTheOriginalWindow() throws Exception {
        EventsRepository.Connection connection = connection("epoch", "key", false);
        EventsQueue queue = new EventsQueue();
        Entry original = entry();
        queue.entries.add(original);
        assertTrue(queue.containsEvent(EVENT));
        original.reserve();
        assertThrows(IllegalStateException.class, original::reserve);
        original.handoff = true;
        Entry interrupted = EventsQueue.read(queue.json(connection), connection).find(TOKEN);
        assertTrue(interrupted.handoff && interrupted.reserved);

        original.queue(ELAPSED + 1300, true);
        Entry pending = EventsQueue.read(queue.json(connection), connection).find(TOKEN);
        assertEquals(original.trigger.body, pending.trigger.body);
        assertEquals(MESSAGE, pending.trigger.messageId);
        assertEquals(WALL + 30_000, pending.trigger.expiresAt);
        assertEquals(ELAPSED + 1300, pending.due);
        assertEquals(1, pending.attempts);
        assertTrue(pending.uncertain);
        pending.reserve();
        assertEquals(2, pending.attempts);
    }

    @Test
    public void excludesStaleCredentialBindingAndMode() throws Exception {
        EventsRepository.Connection current = connection("epoch", "key", false);
        EventsQueue queue = new EventsQueue();
        queue.entries.add(entry());
        assertTrue(EventsQueue.read(queue.json(current), connection("new", "key", false)).entries.isEmpty());
        assertTrue(EventsQueue.read(queue.json(current), connection("epoch", "new", false)).entries.isEmpty());
        assertTrue(EventsQueue.read(queue.json(current), connection("epoch", "key", true)).entries.isEmpty());
        assertFalse(EventsRepository.currentRequest(2, 1, current, current));
        assertFalse(EventsRepository.currentRequest(2, 2, current, connection("epoch", "new", false)));
        assertTrue(EventsRepository.currentRequest(2, 2, current, current));
    }

    @Test
    public void respectsBackoffAndNeverLowersServerHint() {
        assertEquals(1007, EventsQueue.retryDelay(1, -1, 7));
        assertEquals(2007, EventsQueue.retryDelay(2, 500, 7));
        assertEquals(4007, EventsQueue.retryDelay(3, -1, 7));
        assertEquals(12_000, EventsQueue.retryDelay(1, SnapshotDelivery.retryAfter("12", WALL), 7));
        assertEquals(Long.MAX_VALUE, EventsQueue.retryDelay(2, Long.MAX_VALUE, 19));
    }

    @Test
    public void laterRejectionDoesNotDismissEarlierUncertainty() {
        assertEquals(Status.EXPIRED, EventsQueue.terminal(result(Code.EXPIRED), false, false));
        assertEquals(Status.UNKNOWN, EventsQueue.terminal(result(Code.EXPIRED), true, false));
        assertEquals(Status.UNKNOWN, EventsQueue.terminal(result(Code.EVENT_NOT_AVAILABLE), true, true));
        assertEquals(Status.UNKNOWN, EventsQueue.terminal(result(Code.TIMEOUT), false, true));
        assertEquals(Status.UNKNOWN, EventsQueue.terminal(result(Code.UPDATE_UNCERTAIN), false, true));
        assertEquals(Status.PARTIAL, EventsQueue.terminal(result(Code.PARTIAL_DISPATCH), true, true));
        assertEquals(Status.ACCEPTED, EventsQueue.terminal(result(Code.OK), true, true));
    }

    @Test
    public void admissionWinsOnlyOnceAcrossRebuiltRowsQueuedRetriesAndConcurrentTaps() throws Exception {
        EventDispatcher.Actions actions = new EventDispatcher.Actions();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService taps = Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Callable<Boolean> tap = () -> {
                start.await();
                return actions.begin(EVENT) != null;
            };
            Future<Boolean> first = taps.submit(tap);
            Future<Boolean> second = taps.submit(tap);
            start.countDown();
            assertNotEquals(first.get(5, TimeUnit.SECONDS), second.get(5, TimeUnit.SECONDS));
            assertEquals(Status.SENDING, actions.snapshot().get(EVENT).status);
            actions.update(EVENT, Status.QUEUED, "TIMEOUT", false);
            for (int i = 0; i < 101; i++) actions.update("other" + i, Status.ACCEPTED, "OK", false);
            assertEquals(Status.QUEUED, actions.snapshot().get(EVENT).status);
            assertNull(actions.begin(EVENT));
            actions.update(EVENT, Status.UNKNOWN, "UPDATE_UNCERTAIN", false);
            assertNotNull(actions.begin(EVENT));
        } finally {
            taps.shutdownNow();
        }
    }

    @Test
    public void identicalIdOnAnOlderRowDoesNotAuthorizeAnotherBinding() {
        EventsProtocol.Event old = new EventsProtocol.Event(EVENT, "Morning", null);
        EventsProtocol.Event current = new EventsProtocol.Event(EVENT, "Morning", null);
        EventsRepository.Projection shown = new EventsRepository.Projection(connection("new", "epoch", false),
                new EventsProtocol.Catalog(1, Collections.singletonList(current)));
        assertFalse(shown.shows(old));
        assertTrue(shown.shows(current));
    }

    @Test
    public void failedCacheReplacementKeepsPriorVerificationBlockedUntilVerifiedRefresh() throws Exception {
        EventsRepository.CacheGuard guard = new EventsRepository.CacheGuard();
        EventsRepository.Connection live = connection("epoch", "key", false);
        for (boolean replacement : new boolean[]{false, true}) {
            assertThrows(java.io.IOException.class, () -> guard.persist(live, replacement, () -> {
                assertTrue(guard.blocks(live));
                throw new java.io.IOException();
            }));
            assertTrue(guard.blocks(connection("epoch", "key", false)));
            assertFalse(guard.blocks(connection("epoch", "key", true)));
            guard.persist(live, false, () -> {});
            assertTrue(guard.blocks(live));
            guard.persist(live, true, () -> {});
            assertFalse(guard.blocks(live));
        }
    }

    @Test
    public void directAndWorkerContendForOneTokenAndRejectStaleWorkerGeneration() throws Exception {
        EventsRepository.Connection connection = connection("epoch", "key", false);
        EventsQueue direct = new EventsQueue();
        direct.entries.add(entry());
        EventsQueue worker = EventsQueue.read(direct.json(connection), connection);
        EventsQueue.Reservations owners = new EventsQueue.Reservations();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            Future<Entry> foreground = threads.submit(() -> {
                start.await();
                return owners.acquire(direct, TOKEN, 0);
            });
            Future<Entry> rescue = threads.submit(() -> {
                start.await();
                return owners.acquire(worker, TOKEN, 0);
            });
            start.countDown();
            Entry first = foreground.get(5, TimeUnit.SECONDS);
            Entry second = rescue.get(5, TimeUnit.SECONDS);
            assertNotEquals(first == null, second == null);
            Entry owner = first != null ? first : second;
            owner.reserve();
            owner.queue(ELAPSED + 1000, true);
            EventsQueue retry = EventsQueue.read((first != null ? direct : worker).json(connection), connection);
            assertNull(owners.acquire(retry, TOKEN, 1));
            owners.release(TOKEN);
            assertNull(owners.acquire(retry, TOKEN, 0));
            Entry recovered = owners.acquire(retry, TOKEN, 1);
            assertEquals(owner.trigger.body, recovered.trigger.body);
            assertTrue(recovered.uncertain);
            assertNull(owners.acquire(retry, TOKEN, 1));
        } finally {
            threads.shutdownNow();
        }
    }

    private static EventsProtocol.Result result(Code code) {
        return new EventsProtocol.Result(code, 200, null, false, 0);
    }

    private static Entry entry() {
        return new Entry(TOKEN, EventsProtocol.trigger(BINDING, EVENT, MESSAGE, WALL, WALL + 30_000), ELAPSED, BOOT);
    }

    private static EventsRepository.Connection connection(String generation, String epoch, boolean simulation) {
        HomeyConnectionStore.Binding target = new HomeyConnectionStore.Binding(
                URI.create("https://homey.example"), "opaque-test-key", BINDING);
        return new EventsRepository.Connection(target, "homey", generation, epoch, simulation);
    }
}
