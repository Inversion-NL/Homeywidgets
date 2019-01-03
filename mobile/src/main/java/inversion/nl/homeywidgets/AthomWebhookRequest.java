package inversion.nl.homeywidgets;

public class AthomWebhookRequest {

    @Override
    public String toString() {
        return "{" +
                "event:" + event + ", " +
                "data1:" + data1 +
                "}";
    }

    private String event;
    private String data1;
    private String data2;
    private String data3;

    public AthomWebhookRequest(String event, String data1, String data2, String data3) {
        this.event = event;
        this.data1 = data1;
        this.data2 = data2;
        this.data3 = data3;
    }

    public AthomWebhookRequest(String event, String data1, String data2) {
        this.event = event;
        this.data1 = data1;
        this.data2 = data2;
    }

    AthomWebhookRequest(String event, String data1) {
        this.event = event;
        this.data1 = data1;
    }
}
