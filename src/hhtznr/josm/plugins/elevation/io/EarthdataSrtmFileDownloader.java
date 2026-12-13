package hhtznr.josm.plugins.elevation.io;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.PasswordAuthentication;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Base64;
import java.util.LinkedList;
import java.util.Optional;

import org.openstreetmap.josm.data.oauth.OAuth20Token;
import org.openstreetmap.josm.data.oauth.OAuthException;
import org.openstreetmap.josm.tools.HttpClient;
import org.openstreetmap.josm.tools.Logging;

import hhtznr.josm.plugins.elevation.data.srtm.SrtmDataSource;
import hhtznr.josm.plugins.elevation.data.srtm.SrtmTile;

/**
 * Class {@code SRTMFileDownloader} downloads files with elevation data from
 * SRTM (Shuttle Radar Topography Mission Height) from NASA's servers. It can
 * download SRTM1 and SRTM3 files.
 *
 * @author Harald Hetzner
 */
public class EarthdataSrtmFileDownloader {

    private String authRedirectLocation = null;

    private String basicAuthHeader = null;
    private OAuth20Token oAuthToken = null;

    private final LinkedList<SrtmFileDownloadListener> downloadListeners = new LinkedList<>();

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
     * Creates a new SRTM file downloader.
     *
     */
    public EarthdataSrtmFileDownloader() {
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
     * Adds a download listener to this SRTM file downloader. All listeners are
     * informed if a download starts, succeeds or fails.
     *
     * @param listener The download listener to add.
     */
    public void addDownloadListener(SrtmFileDownloadListener listener) {
        synchronized (downloadListeners) {
            if (!downloadListeners.contains(listener)) {
                downloadListeners.add(listener);
            }
        }
    }

    /**
     * Removes a download listener.
     *
     * @param listener The download listener to be removed;
     */
    public void removeDownloadListener(SrtmFileDownloadListener listener) {
        synchronized (downloadListeners) {
            downloadListeners.remove(listener);
        }
    }

    /**
     * Tries to download an SRTM file for the specified tile ID from the specified
     * source.
     *
     * @param srtmTileID          The SRTM tile ID for which to download the SRTM
     *                            file.
     * @param elevationDataSource The elevation data source from which to download.
     * @return An optional either holding the downloaded path of the downloaded file
     *         if download succeeded or being empty if it failed.
     * @throws InterruptedException if the thread was interrupted while downloading.
     */
    public Optional<Path> download(String srtmTileID, SrtmDataSource elevationDataSource)
            throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException(
                    "Download of SRTM tile " + srtmTileID + " from source " + elevationDataSource + " interrupted.");
        }
        SrtmTile.Type srtmType = elevationDataSource.getSRTMTileType();
        // Earthdata URLs look like this:
        // https://data.lpdaac.earthdatacloud.nasa.gov/lp-prod-protected/SRTMGL1.003/N00E013.SRTMGL1.hgt/N00E013.SRTMGL1.hgt.zip
        String srtmFileBaseName = SrtmFiles.getEarthdataSRTMFileName(srtmTileID, srtmType);
        String srtmFileName = srtmFileBaseName + ".zip";
        String urlComponent = String.join("/", srtmFileBaseName, srtmFileName);

        if (basicAuthHeader != null) {
            Logging.info("Elevation: Trying to download SRTM file " + srtmFileName + " using password authentication.");
        } else if (oAuthToken != null) {
            Logging.info(
                    "Elevation: Tyring to download SRTM file " + srtmFileName + " using authorization bearer token.");
        } else {
            Logging.info("Elevation: Tyring to download SRTM file " + srtmFileName + " without authentication.");
        }
        downloadStarted(srtmTileID, srtmType, elevationDataSource);
        Path srtmFile = null;

        URL url = null;
        try {
            url = new URL(elevationDataSource.getDownloadBaseURL(), urlComponent);
        } catch (MalformedURLException e) {
            downloadFailed(srtmTileID, srtmType, elevationDataSource, e);
            return Optional.empty();
        }
        HttpClient httpClient = HttpClient.create(url);
        // Add the authorization bearer token to the HTTP header
        if (oAuthToken != null) {
            try {
                oAuthToken.sign(httpClient);
            } catch (OAuthException e) {
                Logging.error("Elevation: " + e.toString());
                downloadFailed(srtmTileID, srtmType, elevationDataSource, e);
                return Optional.empty();
            }
        }
        try {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException("Download of SRTM tile " + srtmTileID + " from source "
                        + elevationDataSource + " interrupted.");
            }
            if (basicAuthHeader != null) {
                httpClient.connect(null, authRedirectLocation, basicAuthHeader);
            } else {
                httpClient.connect();
            }
            int responseCode = httpClient.getResponse().getResponseCode();
            // https://urs.earthdata.nasa.gov/documentation/for_users/data_access/java
            if (responseCode != HttpURLConnection.HTTP_OK) {
                String advice = null;
                switch (responseCode) {
                case HttpURLConnection.HTTP_UNAUTHORIZED:
                    if (oAuthToken != null) {
                        advice = "You may need to renew your Earthdata authorization bearer token";
                    } else if (basicAuthHeader != null) {
                        advice = "You may need to set up or correct your Earthdata credentials";
                    } else {
                        advice = "You may need to enter valid Earhtdata credentials or an authorization bearer token in the Elevation Data preferences";
                    }
                    break;
                case HttpURLConnection.HTTP_FORBIDDEN:
                    advice = "You need to authorize the application 'LP DAAC Data Pool' at Earthdata Login -> Applications";
                    break;
                case HttpURLConnection.HTTP_NOT_FOUND:
                    advice = "It is possible that no elevation data is available for " + srtmTileID;
                    break;
                default:
                    break;
                }
                Logging.warn("Elevation: SRTM server responded: " + responseCode + " "
                        + httpClient.getResponse().getResponseMessage());
                if (advice != null) {
                    Logging.info("Elevation: " + advice);
                }
                downloadFailed(srtmTileID, srtmType, elevationDataSource,
                        new HTTPException(url, httpClient.getResponse(), advice));
                return Optional.empty();
            }
            InputStream in = httpClient.getResponse().getContent();
            Path downloadedZipFile = Paths.get(elevationDataSource.getDataDirectory().toString(), srtmFileName);
            Files.copy(in, downloadedZipFile, StandardCopyOption.REPLACE_EXISTING);
            srtmFile = downloadedZipFile;
        } catch (IOException e) {
            Logging.error("Elevation: Downloading SRTM file " + srtmFileName + " failed due to I/O Exception: "
                    + e.toString());
            downloadFailed(srtmTileID, srtmType, elevationDataSource, e);
            return Optional.empty();
        } finally {
            httpClient.disconnect();
        }

        // This would happen, if the downloaded file was uncompressed, but it does not
        // contain an appropriately named file (prefixed with SRTM tile ID)
        if (srtmFile == null) {
            String errorMessage = "Elevation: Downloaded compressed SRTM file " + srtmFileName
                    + " did not contain a file with the expected SRTM tile ID!";
            Logging.error(errorMessage);
            downloadFailed(srtmTileID, srtmType, elevationDataSource, new IOException(errorMessage));
            return Optional.empty();
        }

        Logging.info("Elevation: Successfully downloaded SRTM file " + srtmFile.getFileName().toString()
                + " to SRTM directory: " + elevationDataSource.getDataDirectory().toString());
        downloadSucceeded(srtmFile, elevationDataSource.getSRTMTileType(), elevationDataSource);
        return Optional.of(srtmFile);
    }

    private void downloadStarted(String srtmTileID, SrtmTile.Type type, SrtmDataSource dataSource) {
        synchronized (downloadListeners) {
            for (SrtmFileDownloadListener listener : downloadListeners) {
                listener.srtmFileDownloadStarted(srtmTileID, type, dataSource);
            }
        }
    }

    private void downloadFailed(String srtmTileID, SrtmTile.Type type, SrtmDataSource dataSource,
            Exception exception) {
        synchronized (downloadListeners) {
            for (SrtmFileDownloadListener listener : downloadListeners) {
                listener.srtmFileDownloadFailed(srtmTileID, type, dataSource, exception);
            }
        }
    }

    private void downloadSucceeded(Path srtmFile, SrtmTile.Type type, SrtmDataSource dataSource) {
        synchronized (downloadListeners) {
            for (SrtmFileDownloadListener listener : downloadListeners) {
                listener.srtmFileDownloadSucceeded(srtmFile, type, dataSource);
            }
        }
    }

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
