package nl.inversion.api.Containers;

public class Webhook {

    private String id;
    private String name;
    private String description;
    private String webhookId;
    private String token;

    public Webhook(String id, String name, String description, String webhookId, String token) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.webhookId = webhookId;
        this.token = token;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getWebhookId() { return webhookId; }
    public void setWebhookId(String webhookId) { this.webhookId = webhookId; }

    public String getToken() { return token; }
    public void setToken(String token) { this.token = token; }
}
