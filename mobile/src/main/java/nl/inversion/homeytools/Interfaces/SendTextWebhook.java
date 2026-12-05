package nl.inversion.homeytools.Interfaces;

public interface SendTextWebhook {

    void result(String result);

    void error(Exception e);

}