package nl.inversion.homeywidgets.API;

import ca.mimic.oauth2library.OAuth2Client;
import timber.log.Timber;

@SuppressWarnings("unused")
public class AthomOauth2Connector {

    private final OAuth2Client client;
    private String refreshAccessToken;

    public AthomOauth2Connector(String username, String password, String clientId, String clientSecret, String site) {
        client = new OAuth2Client
            .Builder(username, password, clientId, clientSecret, site)
            .build();
    }

    public void getAccessToken() {
        client.requestAccessToken(response -> {
            Timber.d(response.toString());
            refreshAccessToken = response.getRefreshToken();
        });
    }

    public void getRefreshToken() {
        client.refreshAccessToken(refreshAccessToken, response -> Timber.d(response.toString()));
    }

}