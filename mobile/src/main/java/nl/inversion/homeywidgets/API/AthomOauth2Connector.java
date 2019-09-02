package nl.inversion.homeywidgets.API;

import ca.mimic.oauth2library.OAuth2Client;

public class AthomOauth2Connector {

    public void auth() {
        OAuth2Client client = new OAuth2Client
                .Builder(
                    "username",
                    "password",
                    "client-id",
                    "client-secret",
                    "site")
                .build();
    }

}