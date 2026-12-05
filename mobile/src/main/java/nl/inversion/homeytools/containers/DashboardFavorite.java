package nl.inversion.homeytools.containers;

/** Stores the data needed to display and perform one dashboard quick action. */
public class DashboardFavorite {

    public static final String TYPE_WEBHOOK_EVENT = "webhook_event";
    public static final String TYPE_REFRESH = "refresh";

    private final int position;
    private final String type;
    private final String text;
    private final String eventId;

    /**
     * Creates a dashboard favorite.
     *
     * @param position one-based position in the dashboard grid
     * @param type action type, such as {@link #TYPE_WEBHOOK_EVENT} or {@link #TYPE_REFRESH}
     * @param text label displayed on the quick-action card
     * @param eventId associated webhook-event ID, or {@code null} for other action types
     */
    public DashboardFavorite(int position, String type, String text, String eventId) {
        this.position = position;
        this.type = type;
        this.text = text;
        this.eventId = eventId;
    }

    /** Returns this favorite's one-based position in the dashboard grid. */
    public int getPosition() {
        return position;
    }

    /** Returns the action type. */
    public String getType() {
        return type;
    }

    /** Returns the label displayed on the quick-action card. */
    public String getText() {
        return text;
    }

    /** Returns the associated webhook-event ID, or {@code null} for other action types. */
    public String getEventId() {
        return eventId;
    }
}
