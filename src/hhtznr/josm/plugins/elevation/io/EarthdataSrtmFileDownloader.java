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

    private final LinkedList<SrtmFileDownloadListener> downloadListeners = new LinkedList<>();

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
    public Optional<Path> download(String srtmTileID, SrtmDataSource elevationDataSource) throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException(
                    "Download of SRTM tile " + srtmTileID + " from source " + elevationDataSource + " interrupted.");
        }
        SrtmTile.Type srtmType = elevationDataSource.getSrtmTileType();
        // Earthdata URLs look like this:
        // https://data.lpdaac.earthdatacloud.nasa.gov/lp-prod-protected/SRTMGL1.003/N00E013.SRTMGL1.hgt/N00E013.SRTMGL1.hgt.zip
        String srtmFileBaseName = SrtmFiles.getEarthdataSRTMFileName(srtmTileID, srtmType);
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
        downloadSucceeded(srtmFile, elevationDataSource.getSrtmTileType(), elevationDataSource);
        return Optional.of(srtmFile);
    }

    private void downloadStarted(String srtmTileID, SrtmTile.Type type, SrtmDataSource dataSource) {
        synchronized (downloadListeners) {
            for (SrtmFileDownloadListener listener : downloadListeners) {
                listener.srtmFileDownloadStarted(srtmTileID, type, dataSource);
            }
        }
    }

    private void downloadFailed(String srtmTileID, SrtmTile.Type type, SrtmDataSource dataSource, Exception exception) {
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
}
