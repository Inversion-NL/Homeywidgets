package nl.inversion.homeytools.HomeyIntegration;

import org.json.JSONException;
import org.json.JSONObject;

import java.net.URI;

/**
 * Supplies deterministic offline responses for the PoC, including authentication
 * rejection. Responses pass through the same protocol validator as live responses.
 */
final class HomeySimulationTransport implements HomeyRestClient.Transport {
    static final URI ORIGIN = URI.create("https://simulation.invalid");
    static final String KEY = "simulation-only";
    static final String PHONE = "11111111-1111-4111-8111-111111111111";

    @Override
    public HomeyRestClient.Reply send(URI origin, String key, HomeyRestClient.Operation operation,
                                      String body, int deadlineMs) {
        if (!KEY.equals(key)) return new HomeyRestClient.Reply(401, "");
        switch (operation) {
            case INFO:
                return new HomeyRestClient.Reply(200, "{\"protocolVersion\":1,\"appId\":\"nl.inversion.homeytools\","
                        + "\"appVersion\":\"0.0.0\",\"homeyId\":\"simulation\",\"features\":[\"poc.echo\"]}");
            case PHONE:
                return new HomeyRestClient.Reply(200, "{\"protocolVersion\":1,\"accepted\":true,"
                        + "\"deviceId\":\"" + PHONE + "\",\"authorization\":\"single-phone-poc\"}");
            case ECHO:
                return new HomeyRestClient.Reply(200, "{\"protocolVersion\":1,\"echo\":" + body + "}");
            case INVALID_ECHO:
                return new HomeyRestClient.Reply(400, "");
            case BATTERY:
                try {
                    return new HomeyRestClient.Reply(200, new JSONObject().put("protocolVersion", 1)
                            .put("accepted", true).put("messageId", new JSONObject(body).getString("messageId"))
                            .put("duplicate", false).toString());
                } catch (JSONException invalid) {
                    return new HomeyRestClient.Reply(400, "");
                }
            default:
                throw new AssertionError(operation);
        }
    }
}
