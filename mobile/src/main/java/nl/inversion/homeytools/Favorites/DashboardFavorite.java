package nl.inversion.homeytools.Favorites;

/** Stores the data needed to display and perform one dashboard quick action. */
public class DashboardFavorite {

    public static final String TYPE_EVENT = "webhook_event";
    public static final String TYPE_REST_EVENT = "rest_event";
    public static final String TYPE_REFRESH = "refresh";

    private final int position;
    private final String type;
    private final String text;
    private final String eventId;
    private final String scope;

    /**
     * Creates a dashboard favorite.
     *
     * @param position one-based position in the dashboard grid
     * @param type action type, such as {@link #TYPE_REST_EVENT} or {@link #TYPE_REFRESH}
     * @param text label displayed on the quick-action card
     * @param eventId associated event ID, or {@code null} for other action types
     */
    public DashboardFavorite(int position, String type, String text, String eventId) {
        this(null, position, type, text, eventId);
    }

    /** Creates a REST favorite scoped to one verified Events installation. */
    public DashboardFavorite(String scope, int position, String type, String text, String eventId) {
        this.position = position;
        this.type = type;
        this.text = text;
        this.eventId = eventId;
        this.scope = scope;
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

    /** Returns the associated event ID, or {@code null} for other action types. */
    public String getEventId() {
        return eventId;
    }

    /** Returns the Events installation scope, or null for legacy actions. */
    public String getScope() { return scope; }
}
