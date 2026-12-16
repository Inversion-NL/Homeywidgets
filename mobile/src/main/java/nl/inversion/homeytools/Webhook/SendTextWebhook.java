package nl.inversion.homeytools.Webhook;

public interface SendTextWebhook {

    void result(String result);

    void error(Exception e);

}