package nl.inversion.homeywidgets.Containers;

@SuppressWarnings("unused")
public class WebhookEvent {

    private String id;
    private String name;
    private String description;
    private String webhookId;
    private String token;
    private String event;
    private String data1;
    private String data2 = "";
    private String data3 = "";

    public WebhookEvent(
            String id,
            String name,
            String description,
            String webhookId,
            String token,
            String event,
            String data1) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.webhookId = webhookId;
        this.token = token;
        this.event = event;
        this.data1 = data1;
    }

    public WebhookEvent(
            String id,
            String name,
            String description,
            String webhookId,
            String token,
            String event,
            String data1,
            String data2) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.webhookId = webhookId;
        this.token = token;
        this.event = event;
        this.data1 = data1;
        this.data2 = data2;
    }

    public WebhookEvent(
            String id,
            String name,
            String description,
            String webhookId,
            String token,
            String event,
            String data1,
            String data2,
            String data3) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.webhookId = webhookId;
        this.token = token;
        this.event = event;
        this.data1 = data1;
        this.data2 = data2;
        this.data3 = data3;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getWebhookId() {
        return webhookId;
    }

    public void setWebhookId(String webhookId) {
        this.webhookId = webhookId;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public String getEvent() {
        return event;
    }

    public void setEvent(String event) {
        this.event = event;
    }

    public String getData1() {
        return data1;
    }

    public void setData1(String data1) {
        this.data1 = data1;
    }

    public String getData2() {
        return data2;
    }

    public void setData2(String data2) {
        this.data2 = data2;
    }

    public String getData3() {
        return data3;
    }

    public void setData3(String data3) {
        this.data3 = data3;
    }
}