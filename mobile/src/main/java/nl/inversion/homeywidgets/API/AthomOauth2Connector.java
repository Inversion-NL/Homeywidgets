package nl.inversion.homeywidgets.API;

import ca.mimic.oauth2library.OAuth2Client;
import ca.mimic.oauth2library.OAuthResponse;
import ca.mimic.oauth2library.OAuthResponseCallback;
import timber.log.Timber;

public class AthomOauth2Connector {

    private OAuth2Client client;
    private String refreshAccessToken;

    public AthomOauth2Connector(String username, String password, String clientId, String clientSecret, String site) {
        client = new OAuth2Client
            .Builder(username, password, clientId, clientSecret, site)
            .build();
    }

    public void getAccessToken() {
        client.requestAccessToken(new OAuthResponseCallback() {
            @Override
            public void onResponse(OAuthResponse response) {
                Timber.d(response.toString());
                refreshAccessToken = response.getRefreshToken();
            }
        });
    }

    public void getRefreshToken() {
        client.refreshAccessToken(refreshAccessToken, new OAuthResponseCallback() {
            @Override
            public void onResponse(OAuthResponse response) {
                Timber.d(response.toString());
            }
        });
    }

}