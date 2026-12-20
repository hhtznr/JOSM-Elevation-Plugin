package hhtznr.josm.plugins.elevation.io;

import java.io.IOException;
import java.io.StringReader;
import java.net.HttpURLConnection;
import java.net.PasswordAuthentication;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Objects;

import org.openstreetmap.josm.tools.HttpClient;
import org.openstreetmap.josm.tools.Logging;

import jakarta.json.Json;
import jakarta.json.JsonObject;

/**
 * This class implements a Copernicus authentication helper. It ensures that a
 * valid access token is obtained and reused as required. It initially requests
 * the access token making use of a Copernicus Data Space Ecosystem (CDSE) user
 * name and password. Afterwards, use of a refresh token obtained along with the
 * access token is preferred to renew the access token if it has expired or is
 * about to expire.
 *
 * @author Harald Hetzner
 */
public class CopernicusAuth {
    private static final String TOKEN_URL = "https://identity.dataspace.copernicus.eu/auth/realms/CDSE/protocol/openid-connect/token";
    private static final String CLIENT_ID = "cdse-public";

    private String accessToken = null;
    private String refreshToken = null;
    private Instant accessExpiry = Instant.EPOCH;
    private Instant refreshExpiry = Instant.EPOCH;

    /**
     * Creates a new Copernicus authentication helper.
     */
    public CopernicusAuth() {
    }

    /**
     * Returns an access token for CDSE. Provides a previously obtained access token
     * if it is still valid. Uses a previously obtained refresh token to obtain a
     * new access token. Falls back to requesting an access token making use of CDSE
     * user name and password, which is also the initial token request method.<br>
     * CDSE user name and password are retrieved from the JOSM preferences.
     *
     * @param passwordAuth The CDSE credentials used to initially retrieve an access
     *                     token initially or if a previously obtained refresh token
     *                     has expired.
     * @return The access token.
     * @throws IOException if the connection attempt fails, the request fails or the
     *                     hardcoded token URL should be malformed.
     */
    public synchronized String getValidAccessToken(PasswordAuthentication passwordAuth) throws IOException {
        Objects.requireNonNull(passwordAuth, PasswordAuthentication.class.toString() + " must not be null");
        try {
            return getAccessToken();
        } catch (SessionExpiredException e) {
            requestAccessTokenViaLogin(passwordAuth);
            return accessToken;
        }
    }

    /**
     * Requests an access token making use of CDSE user name and password. This is
     * the initial request method.
     *
     * @param passwordAuth The CDSE user name and password.
     * @throws IOException if the connection attempt fails, the request fails or the
     *                     hardcoded token URL should be malformed.
     */
    protected void requestAccessTokenViaLogin(PasswordAuthentication passwordAuth) throws IOException {
        String userName = passwordAuth.getUserName();
        char[] password = passwordAuth.getPassword();

        Logging.info(
                "Elevation: Requesting access token from Copernicus Data Space Ecosystem (CDSE) via stored CDSE user name and password.");
        postAccessTokenRequest("grant_type=password" + "&client_id=" + encode(CLIENT_ID) + "&username="
                + encode(userName) + "&password=" + encode(new String(password)));
    }

    /**
     * Returns a valid access token, refreshing or failing as needed.
     *
     * @return The access token.
     * @throws IOException             if the connection attempt fails, the request
     *                                 fails or the hardcoded token URL should be
     *                                 malformed.
     * @throws SessionExpiredException if the refresh token has expired or is about
     *                                 to expire, requiring a fresh password login.
     */
    private String getAccessToken() throws IOException, SessionExpiredException {
        Instant now = Instant.now();
        if (accessToken != null && now.isBefore(accessExpiry.minusSeconds(30))) {
            return accessToken;
        }
        if (refreshToken != null && now.isBefore(refreshExpiry.minusSeconds(30))) {
            Logging.info(
                    "Elevation: Requesting access token from Copernicus Data Space Ecosystem (CDSE) via previously obtained refresh token.");
            postAccessTokenRequest("grant_type=refresh_token" + "&client_id=" + encode(CLIENT_ID) + "&refresh_token="
                    + encode(refreshToken));
            return accessToken;
        }
        throw new SessionExpiredException("Session expired, login required.");
    }

    /**
     * Posts a request for a new access token and internally updates stored access
     * token, refresh token and expiration times.
     *
     * @param body The request body.
     * @throws IOException if the connection attempt fails, the request fails or the
     *                     hardcoded token URL should be malformed.
     */
    private void postAccessTokenRequest(String body) throws IOException {
        URL tokenUrl = new URL(TOKEN_URL);
        HttpClient client = HttpClient.create(tokenUrl, "POST")
                .setHeader("Content-Type", "application/x-www-form-urlencoded")
                .setRequestBody(body.getBytes(StandardCharsets.UTF_8));
        HttpClient.Response response = client.connect();
        try {
            String content = response.fetchContent();
            if (response.getResponseCode() != HttpURLConnection.HTTP_OK) {
                String advice;
                if (response.getResponseCode() == HttpURLConnection.HTTP_BAD_REQUEST
                        || response.getResponseCode() == HttpURLConnection.HTTP_UNAUTHORIZED) {
                    advice = "Check whether credentials are correct and your access request to CDSE has already been confirmed";
                } else {
                    advice = "Retry later";
                }
                throw new HttpException(tokenUrl, response, advice);
            }
            JsonObject json = Json.createReader(new StringReader(content)).readObject();
            Instant now = Instant.now();
            accessToken = json.getString("access_token");
            refreshToken = json.getString("refresh_token", null);
            accessExpiry = now.plusSeconds(json.getInt("expires_in"));
            refreshExpiry = now.plusSeconds(json.getInt("refresh_expires_in", 0));
        } finally {
            response.disconnect();
        }
    }

    private static String encode(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private static class SessionExpiredException extends Exception {

        private static final long serialVersionUID = 1L;

        public SessionExpiredException(String message) {
            super(message);
        }
    }
}
