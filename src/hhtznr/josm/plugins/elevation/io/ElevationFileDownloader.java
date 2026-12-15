package hhtznr.josm.plugins.elevation.io;

import java.net.PasswordAuthentication;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Optional;

import org.openstreetmap.josm.data.oauth.OAuth20Token;
import org.openstreetmap.josm.tools.HttpClient;

import hhtznr.josm.plugins.elevation.data.ElevationDataSource;
import hhtznr.josm.plugins.elevation.data.LatLonElevationGridTileId;

/**
 * Abstract superclass of download managers used to retrieve elevation data
 * files from various sources.
 *
 * @author Harald Hetzner
 */
public abstract class ElevationFileDownloader {

    private String authRedirectLocation = null;

    private String basicAuthHeader = null;
    private OAuth20Token oAuthToken = null;

    /**
     * Type of authentication at the elevation data download server.
     */
    public static enum AuthType {
        /**
         * Basic authentication.
         */
        BASIC("Basic authentication"),

        /**
         * Authorization bearer token.
         */
        BEARER_TOKEN("Authorization bearer token");

        private final String typeName;

        AuthType(String typeName) {
            this.typeName = typeName;
        }

        /**
         * Returns the name associated with this interpolation type.
         *
         * @return The name of the type.
         */
        @Override
        public String toString() {
            return typeName;
        }

        /**
         * Returns the authentication type associated with a given name.
         *
         * @param name The name associated with the authentication type.
         * @return The authentication type associated with the name or {@code BASIC} if
         *         the name does not match a defined type.
         */
        public static AuthType fromString(String name) {
            for (AuthType type : AuthType.values()) {
                if (type.toString().equals(name)) {
                    return type;
                }
            }
            return BASIC;
        }
    }

    /**
     * Returns the basic authentication header, if the method {@link AuthType#BASIC}
     * is used.<br>
     * See {@link #setPasswordAuthentication(PasswordAuthentication, String)}.
     *
     * @return The basic authentication header or {@code null} if basic
     *         authentication is not used.
     */
    protected String getBasicAuthHeader() {
        return basicAuthHeader;
    }

    /**
     * Returns the OAuth token to be used for authentication, if the method the
     * method {@link AuthType#BEARER_TOKEN} is used.<br>
     * See {@link #setOAuthToken(OAuth20Token)}.
     *
     * @return The OAuth token or {@code null} if bearer token authentication is not
     *         used.
     */
    protected OAuth20Token getOAuthToken() {
        return oAuthToken;
    }

    /**
     * Returns the expected redirect location where authentication will take place.
     *
     * @return The redirect location URL as {@code String} or {@code null} if no
     *         redirect location is used.
     */
    protected String getAuthRedirectLocation() {
        return authRedirectLocation;
    }

    /**
     * Sets new Earthdata credentials for authorization at the download server. At
     * the same time disables authentication based on an authorization bearer token
     * if it was enabled.
     *
     * @param passwordAuth         The new Earthdata credentials.
     * @param authRedirectLocation The location where we will be redirected for
     *                             authentication.
     */
    public void setPasswordAuthentication(PasswordAuthentication passwordAuth, String authRedirectLocation) {
        String userName = passwordAuth.getUserName();
        String password = "";
        if (passwordAuth.getPassword() != null) {
            password = String.valueOf(passwordAuth.getPassword());
        }
        if (userName != null) {
            basicAuthHeader = "Basic "
                    + Base64.getEncoder().encodeToString((userName + ":" + password).getBytes(StandardCharsets.UTF_8));
        } else {
            basicAuthHeader = null;
        }
        this.authRedirectLocation = authRedirectLocation;
        oAuthToken = null;
    }

    /**
     * Sets the JOSM {@code OAuth20Token} holding the Earthdata authorization bearer
     * token to a new token. At the same time disables password authentication if it
     * was enabled.
     *
     * @param oAuthToken JOSM {@code OAuth20Token} holding the Earthdata
     *                   authorization bearer token to use for authentication. The
     *                   bearer token can be obtained in the {@code Generate Token}
     *                   tab at
     *                   <a href="https://urs.earthdata.nasa.gov/home">Earthdata
     *                   Login</a>.
     */
    public void setOAuthToken(OAuth20Token oAuthToken) {
        this.oAuthToken = oAuthToken;
        basicAuthHeader = null;
        authRedirectLocation = null;
    }

    /**
     * Tries to download an elevation data file for the specified tile ID from the
     * specified source.
     *
     * @param tileId              The generic ID of the elevation tile ID for which
     *                            to download the elevation data file.
     * @param elevationDataSource The elevation data source from which to download.
     * @return An optional either holding the downloaded path of the downloaded file
     *         if download succeeded or being empty if it failed.
     * @throws InterruptedException if the thread was interrupted while downloading.
     */
    public abstract Optional<Path> download(LatLonElevationGridTileId tileId, ElevationDataSource elevationDataSource)
            throws InterruptedException;

    /**
     * Exception class for treating HTTP errors as exceptions.
     */
    public static class HTTPException extends Exception {

        private static final long serialVersionUID = 1L;
        private final URL url;
        private final HttpClient.Response response;
        private final String advice;

        /**
         * Creates a new HTTP exception.
         *
         * @param url      The URL for which the exception occurred.
         * @param response The HTTP error response of the host.
         * @param advice   Advice how to resolve the error.
         */
        public HTTPException(URL url, HttpClient.Response response, String advice) {
            super("Host " + url.getHost() + " responded: " + response.getResponseCode() + " - "
                    + response.getResponseMessage());
            this.url = url;
            this.response = response;
            this.advice = advice;
        }

        /**
         * Returns the URL for which the exception occurred.
         *
         * @return The URL.
         */
        public URL getURL() {
            return url;
        }

        /**
         * Returns the HTTP error response of the host.
         *
         * @return The HTTP error response.
         */
        public HttpClient.Response getResponse() {
            return response;
        }

        /**
         * Returns advice how to resolve the HTTP error.
         *
         * @return The advice or {@code null} if no advice is available.
         */
        public String getAdvice() {
            return advice;
        }
    }
}
