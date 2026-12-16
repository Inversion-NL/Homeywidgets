package nl.inversion.homeytools.Events;

import nl.inversion.homeytools.HomeyIntegration.EventDispatcher.Status;
import nl.inversion.homeytools.R;
import org.junit.Test;

import static org.junit.Assert.*;

public class EventListTest {
    @Test public void activeActionsDisableSendUntilATerminalOutcome() {
        for (Status status : Status.values()) {
            assertEquals(status == Status.SENDING || status == Status.QUEUED, EventList.isActive(status));
        }
    }

    @Test public void handoffAndAmbiguousOutcomesHaveDistinctMessages() {
        assertEquals(R.string.events_accepted, EventList.message(Status.ACCEPTED, ""));
        assertEquals(R.string.events_partial, EventList.message(Status.PARTIAL, ""));
        assertEquals(R.string.events_unknown, EventList.message(Status.UNKNOWN, ""));
        assertEquals(R.string.events_expired, EventList.message(Status.EXPIRED, ""));
        assertEquals(R.string.events_queue_full, EventList.message(Status.FAILED, "QUEUE_FULL"));
    }
    @Test public void withdrawalDoesNotHideAnEarlierAmbiguousHandoff() {
        for (String reason : new String[]{"EVENT_NOT_AVAILABLE", "AUTH_REQUIRED", "INVALID_RESPONSE"}) {
            assertEquals(R.string.events_unknown, EventList.missingMessage(false, Status.UNKNOWN, reason));
            assertEquals(0, EventList.missingMessage(true, Status.UNKNOWN, reason));
        }
        assertEquals(R.string.events_partial, EventList.missingMessage(false, Status.PARTIAL, "PARTIAL_DISPATCH"));
        assertEquals(R.string.events_no_longer_assigned,
                EventList.missingMessage(false, Status.FAILED, "EVENT_NOT_AVAILABLE"));
        assertEquals(0, EventList.missingMessage(false, Status.ACCEPTED, ""));
    }
}
