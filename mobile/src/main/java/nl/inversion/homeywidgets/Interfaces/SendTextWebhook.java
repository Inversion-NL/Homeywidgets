package nl.inversion.homeywidgets.Interfaces;

public interface SendTextWebhook {

    void result(String result);

    void error(Exception e);

}
