package hhtznr.josm.plugins.elevation.io;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Path;
import java.util.LinkedList;
import java.util.Optional;

import org.openstreetmap.josm.tools.HttpClient;

import hhtznr.josm.plugins.elevation.data.ElevationDataSource;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationGridTileId;

/**
 * Abstract superclass of download managers used to retrieve elevation data
 * files from various sources.
 *
 * @author Harald Hetzner
 */
public abstract class ElevationFileDownloader {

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

    private final LinkedList<ElevationFileDownloadListener> downloadListeners = new LinkedList<>();

    /**
     * Creates a new elevation file downloader.
     */
    public ElevationFileDownloader() {
    }

    /**
     * Adds a download listener to this elevation file downloader. All listeners are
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
     * Removes a download listener from this elevation file downloader.
     *
     * @param listener The download listener to be removed.
     */
    public void removeDownloadListener(ElevationFileDownloadListener listener) {
        synchronized (downloadListeners) {
            downloadListeners.remove(listener);
        }
    }

    /**
     * Informs all listeners that the download of an elevation data file has
     * started.
     *
     * @param tileId     The generic ID of the elevation tile provided by the
     *                   elevation data file.
     * @param dataSource The elevation data source from which the elevation data
     *                   file is to be downloaded.
     */
    protected void downloadStarted(LatLonElevationGridTileId tileId, ElevationDataSource dataSource) {
        synchronized (downloadListeners) {
            for (ElevationFileDownloadListener listener : downloadListeners) {
                listener.elevationFileDownloadStarted(tileId, dataSource);
            }
        }
    }

    /**
     * Informs all listeners that the download of an elevation data file has failed.
     *
     * @param tileId     The generic ID of the elevation tile provided by the
     *                   elevation data file.
     * @param dataSource The elevation data source from which the elevation data
     *                   file was to be downloaded.
     * @param exception  The exception that caused the download attempt to fail.
     */
    protected void downloadFailed(LatLonElevationGridTileId tileId, ElevationDataSource dataSource,
            Exception exception) {
        synchronized (downloadListeners) {
            for (ElevationFileDownloadListener listener : downloadListeners) {
                listener.elevationFileDownloadFailed(tileId, dataSource, exception);
            }
        }
    }

    /**
     * Informs all listeners that the download of an elevation data file has
     * succeeded.
     *
     * @param tileId     The generic ID of the elevation tile provided by the
     *                   elevation data file.
     * @param filePath   The local path of the downloaded file.
     * @param dataSource The elevation data source from which the elevation data
     *                   file was downloaded.
     */
    protected void downloadSucceeded(LatLonElevationGridTileId tileId, Path filePath, ElevationDataSource dataSource) {
        synchronized (downloadListeners) {
            for (ElevationFileDownloadListener listener : downloadListeners) {
                listener.elevationFileDownloadSucceeded(tileId, filePath, dataSource);
            }
        }
    }

    /**
     * Exception class for treating HTTP errors as exceptions.
     */
    public static class HttpException extends IOException {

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
        public HttpException(URL url, HttpClient.Response response, String advice) {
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
         * Returns whether a retry makes sense.
         *
         * @return {@code true} if a retry makes sense, {@code false} otherwise.
         */
        public boolean isRetryable() {
            int code = response.getResponseCode();
            // 401, 429, > =500
            return code == HttpURLConnection.HTTP_UNAUTHORIZED || code == 429
                    || code >= HttpURLConnection.HTTP_INTERNAL_ERROR;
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
