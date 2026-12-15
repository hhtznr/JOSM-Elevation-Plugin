package hhtznr.josm.plugins.elevation.io;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.LinkedList;
import java.util.Optional;

import org.openstreetmap.josm.data.oauth.OAuth20Token;
import org.openstreetmap.josm.data.oauth.OAuthException;
import org.openstreetmap.josm.tools.HttpClient;
import org.openstreetmap.josm.tools.Logging;

import hhtznr.josm.plugins.elevation.data.ElevationDataSource;
import hhtznr.josm.plugins.elevation.data.LatLonElevationGridTileId;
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

    /**
     * Creates a new Earthdata SRTM file downloader.
     *
     */
    public EarthdataSrtmFileDownloader() {
        super();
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
        if (!(elevationDataSource instanceof SrtmDataSource)) {
            throw new IllegalArgumentException("Data source must be an instance of " + SrtmDataSource.class.toString()
                    + ", not " + elevationDataSource.getClass().toString());
        }
        SrtmDataSource srtmDataSource = (SrtmDataSource) elevationDataSource;

        SrtmTile.Type srtmType = srtmDataSource.getSrtmTileType();
        // Earthdata URLs look like this:
        // https://data.lpdaac.earthdatacloud.nasa.gov/lp-prod-protected/SRTMGL1.003/N00E013.SRTMGL1.hgt/N00E013.SRTMGL1.hgt.zip
        String srtmFileBaseName = SrtmFiles.getEarthdataSRTMFileName(srtmTileId, srtmType);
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
        downloadStarted(tileId, srtmDataSource);
        Path srtmFile = null;

        URL url = null;
        try {
            url = new URL(srtmDataSource.getDownloadBaseURL(), urlComponent);
        } catch (MalformedURLException e) {
            downloadFailed(tileId, srtmDataSource, e);
            return Optional.empty();
        }
        HttpClient httpClient = HttpClient.create(url);
        // Add the authorization bearer token to the HTTP header
        if (oAuthToken != null) {
            try {
                oAuthToken.sign(httpClient);
            } catch (OAuthException e) {
                Logging.error("Elevation: " + e.toString());
                downloadFailed(tileId, srtmDataSource, e);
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
                downloadFailed(tileId, srtmDataSource, new HTTPException(url, httpClient.getResponse(), advice));
                return Optional.empty();
            }
            InputStream in = httpClient.getResponse().getContent();
            Path downloadedZipFile = Paths.get(elevationDataSource.getDataDirectory().toString(), srtmFileName);
            Files.copy(in, downloadedZipFile, StandardCopyOption.REPLACE_EXISTING);
            srtmFile = downloadedZipFile;
        } catch (IOException e) {
            Logging.error("Elevation: Downloading SRTM file " + srtmFileName + " failed due to I/O Exception: "
                    + e.toString());
            downloadFailed(tileId, srtmDataSource, e);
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
            downloadFailed(tileId, srtmDataSource, new IOException(errorMessage));
            return Optional.empty();
        }

        Logging.info("Elevation: Successfully downloaded SRTM file " + srtmFile.getFileName().toString()
                + " to SRTM directory: " + elevationDataSource.getDataDirectory().toString());
        downloadSucceeded(tileId, srtmFile, srtmDataSource);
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
