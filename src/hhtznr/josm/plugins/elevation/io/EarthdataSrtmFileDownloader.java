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

import hhtznr.josm.plugins.elevation.data.ElevationDataSource;
import hhtznr.josm.plugins.elevation.data.LatLonElevationGridTileId;
import hhtznr.josm.plugins.elevation.data.srtm.EarthdataSrtmDataSource;
import hhtznr.josm.plugins.elevation.data.srtm.SrtmDataSource;
import hhtznr.josm.plugins.elevation.data.srtm.SrtmTile;

/**
 * An instance of this class downloads files with elevation data from SRTM
 * (Shuttle Radar Topography Mission Height) from NASA's servers. It can
 * download SRTM1 and SRTM3 files.
 *
 * @author Harald Hetzner
 */
public class EarthdataSrtmFileDownloader extends ElevationFileDownloader {

    private final LinkedList<ElevationFileDownloadListener> downloadListeners = new LinkedList<>();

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
     * Creates a new Earthdata SRTM file downloader.
     *
     */
    public EarthdataSrtmFileDownloader() {
        super();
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
     * Adds a download listener to this SRTM file downloader. All listeners are
     * informed if a download starts, succeeds or fails.
     *
     * @param listener The download listener to add.
     */
    public void addDownloadListener(ElevationFileDownloadListener listener) {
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
    public void removeDownloadListener(ElevationFileDownloadListener listener) {
        synchronized (downloadListeners) {
            downloadListeners.remove(listener);
        }
    }

    /**
     * Tries to download an SRTM file for the specified tile ID from the specified
     * source.
     *
     * @param tileId              The generic ID of the SRTM tile ID for which to
     *                            download the SRTM file.
     * @param elevationDataSource The elevation data source from which to download.
     * @return An optional either holding the downloaded path of the downloaded file
     *         if download succeeded or being empty if it failed.
     * @throws InterruptedException if the thread was interrupted while downloading.
     */
    @Override
    public Optional<Path> download(LatLonElevationGridTileId tileId, ElevationDataSource elevationDataSource)
            throws InterruptedException {
        String srtmTileId = tileId.toSrtmId();
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException(
                    "Download of SRTM tile " + srtmTileId + " from source " + elevationDataSource + " interrupted.");
        }
        if (!(elevationDataSource instanceof EarthdataSrtmDataSource)) {
            throw new IllegalArgumentException("Data source must be an instance of " + EarthdataSrtmDataSource.class.toString()
                    + ", not " + elevationDataSource.getClass().toString());
        }
        EarthdataSrtmDataSource earthdataSrtmDataSource = (EarthdataSrtmDataSource) elevationDataSource;

        SrtmTile.Type srtmType = earthdataSrtmDataSource.getSrtmTileType();
        // Earthdata URLs look like this:
        // https://data.lpdaac.earthdatacloud.nasa.gov/lp-prod-protected/SRTMGL1.003/N00E013.SRTMGL1.hgt/N00E013.SRTMGL1.hgt.zip
        // TODO: Consider replacing by name generator method from data source
        String srtmFileBaseName = SrtmFiles.getEarthdataSrtmFileName(tileId, srtmType);
        String srtmFileName = srtmFileBaseName + ".zip";
        String urlComponent = String.join("/", srtmFileBaseName, srtmFileName);

        String basicAuthHeader = getBasicAuthHeader();
        OAuth20Token oAuthToken = getOAuthToken();

        if (basicAuthHeader != null) {
            Logging.info("Elevation: Trying to download SRTM file " + srtmFileName + " using password authentication.");
        } else if (oAuthToken != null) {
            Logging.info(
                    "Elevation: Tyring to download SRTM file " + srtmFileName + " using authorization bearer token.");
        } else {
            Logging.info("Elevation: Tyring to download SRTM file " + srtmFileName + " without authentication.");
        }
        downloadStarted(tileId, earthdataSrtmDataSource);
        Path srtmFile = null;

        URL url = null;
        try {
            url = new URL(earthdataSrtmDataSource.getDownloadBaseUrl(), urlComponent);
        } catch (MalformedURLException e) {
            downloadFailed(tileId, earthdataSrtmDataSource, e);
            return Optional.empty();
        }
        HttpClient httpClient = HttpClient.create(url);
        // Add the authorization bearer token to the HTTP header
        if (oAuthToken != null) {
            try {
                oAuthToken.sign(httpClient);
            } catch (OAuthException e) {
                Logging.error("Elevation: " + e.toString());
                downloadFailed(tileId, earthdataSrtmDataSource, e);
                return Optional.empty();
            }
        }
        try {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException("Download of SRTM tile " + srtmTileId + " from source "
                        + elevationDataSource + " interrupted.");
            }

            if (basicAuthHeader != null) {
                httpClient.connect(null, getAuthRedirectLocation(), basicAuthHeader);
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
                    advice = "It is possible that no elevation data is available for " + srtmTileId;
                    break;
                default:
                    break;
                }
                Logging.warn("Elevation: SRTM server responded: " + responseCode + " "
                        + httpClient.getResponse().getResponseMessage());
                if (advice != null) {
                    Logging.info("Elevation: " + advice);
                }
                downloadFailed(tileId, earthdataSrtmDataSource, new HttpException(url, httpClient.getResponse(), advice));
                return Optional.empty();
            }
            InputStream in = httpClient.getResponse().getContent();
            Path downloadedZipFile = Paths.get(elevationDataSource.getDataDirectory().toString(), srtmFileName);
            Files.copy(in, downloadedZipFile, StandardCopyOption.REPLACE_EXISTING);
            srtmFile = downloadedZipFile;
        } catch (IOException e) {
            Logging.error("Elevation: Downloading SRTM file " + srtmFileName + " failed due to I/O Exception: "
                    + e.toString());
            downloadFailed(tileId, earthdataSrtmDataSource, e);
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
            downloadFailed(tileId, earthdataSrtmDataSource, new IOException(errorMessage));
            return Optional.empty();
        }

        Logging.info("Elevation: Successfully downloaded SRTM file " + srtmFile.getFileName().toString()
                + " to SRTM directory: " + elevationDataSource.getDataDirectory().toString());
        downloadSucceeded(tileId, srtmFile, earthdataSrtmDataSource);
        return Optional.of(srtmFile);
    }

    private void downloadStarted(LatLonElevationGridTileId tileId, SrtmDataSource dataSource) {
        synchronized (downloadListeners) {
            for (ElevationFileDownloadListener listener : downloadListeners) {
                listener.elevationFileDownloadStarted(tileId, dataSource);
            }
        }
    }

    private void downloadFailed(LatLonElevationGridTileId tileId, SrtmDataSource dataSource, Exception exception) {
        synchronized (downloadListeners) {
            for (ElevationFileDownloadListener listener : downloadListeners) {
                listener.elevationFileDownloadFailed(tileId, dataSource, exception);
            }
        }
    }

    private void downloadSucceeded(LatLonElevationGridTileId tileId, Path srtmFile, SrtmDataSource dataSource) {
        synchronized (downloadListeners) {
            for (ElevationFileDownloadListener listener : downloadListeners) {
                listener.elevationFileDownloadSucceeded(tileId, srtmFile, dataSource);
            }
        }
    }
}
