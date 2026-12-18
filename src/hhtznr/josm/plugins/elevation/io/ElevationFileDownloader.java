package hhtznr.josm.plugins.elevation.io;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Path;
import java.util.Optional;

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
