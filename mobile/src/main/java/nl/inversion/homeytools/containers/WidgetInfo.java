package nl.inversion.homeytools.containers;

public class WidgetInfo {

    private int id;
    private String webhookId;
    private WidgetAppearance appearance;

    public WidgetInfo(int id, String webhookId) {
        this.id = id;
        this.webhookId = webhookId;
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public String getWebhookId() {
        return webhookId;
    }

    public void setWebhookId(String webhookId) {
        this.webhookId = webhookId;
    }
    public WidgetAppearance getAppearance() {
        return appearance;
    }

    public void setAppearance(WidgetAppearance appearance) {
        this.appearance = appearance;
    }
}
