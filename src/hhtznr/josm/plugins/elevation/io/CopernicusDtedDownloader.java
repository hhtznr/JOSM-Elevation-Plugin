package hhtznr.josm.plugins.elevation.io;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.StringReader;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.PasswordAuthentication;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.NoSuchAlgorithmException;
import java.util.Optional;
import java.util.UUID;

import org.openstreetmap.josm.gui.progress.ProgressMonitor;
import org.openstreetmap.josm.tools.HttpClient;
import org.openstreetmap.josm.tools.Logging;

import hhtznr.josm.plugins.elevation.data.ElevationDataSource;
import hhtznr.josm.plugins.elevation.data.dted.CopernicusDtedDataSource;
import hhtznr.josm.plugins.elevation.data.dted.CopernicusTileSourceInfo;
import hhtznr.josm.plugins.elevation.data.dted.CopernicusTileSourceInfoStore;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationGridTileId;
import jakarta.json.Json;
import jakarta.json.JsonArray;
import jakarta.json.JsonObject;
import jakarta.json.JsonReader;

/**
 * An instance of this class downloads files with elevation data in the DTED
 * format from Copernicus Data Space Ecosystem (CDSE).
 *
 * @author Harald Hetzner
 */
public class CopernicusDtedDownloader extends ElevationFileDownloader {

    /**
     * The CDSE URL from which the IDs and other metadata of data products available
     * for download can be requested.
     */
    public static final String CATALOG_URL = "https://catalogue.dataspace.copernicus.eu/odata/v1/Products";

    private static CopernicusDtedDownloader instance = null;

    private static final int MAX_ATTEMPTS = 3;

    private final CopernicusAuth copernicusAuth;

    private PasswordAuthentication passwordAuth = null;
    private final Object passwordAuthLock = new Object();

    /**
     * Creates a new Copernicus DTED file downloader.
     */
    private CopernicusDtedDownloader() {
        copernicusAuth = new CopernicusAuth();
    }

    /**
     * Returns the singleton Copernicus DTED file downloader instance.
     *
     * @return The Copernicus DTED file downloader.
     */
    public static CopernicusDtedDownloader getInstance() {
        if (instance == null) {
            instance = new CopernicusDtedDownloader();
        }
        return instance;
    }

    /**
     * Sets the credentials to be used for authentication at Copernicus Data Space
     * Ecosystem (CDSE) servers. If {@code null} is provided,
     * {@link #download(LatLonElevationGridTileId, ElevationDataSource)} log a
     * warning and return and empty download result.
     *
     * @param passwordAuth The credentials to use for authentication.
     */
    public void setCredentials(PasswordAuthentication passwordAuth) {
        // Objects.requireNonNull(passwordAuth, PasswordAuthentication.class.toString()
        // + " must not be null");
        synchronized (passwordAuthLock) {
            this.passwordAuth = passwordAuth;
        }
    }

    /**
     * Test whether authentication at the CDSE identity server succeeds using the
     * provided credentials. Does not set the credentials.<br>
     * In order to verify authentication, it is attempted to retrieve an access
     * token using the credentials.
     *
     * @see CopernicusAuth#requestAccessTokenViaLogin(PasswordAuthentication)
     * @param passwordAuth The credentials.
     * @throws IOException if the connection attempt fails, the request fails or the
     *                     hardcoded token URL should be malformed.
     */
    public void testAuth(PasswordAuthentication passwordAuth) throws IOException {
        copernicusAuth.requestAccessTokenViaLogin(passwordAuth);
    }

    /**
     * Tries to download a file for the specified tile ID from the specified source.
     *
     * @param tileId     The generic ID of the elevation file to download.
     * @param dataSource The elevation data source from which to download.
     * @return An optional either holding the downloaded path of the downloaded file
     *         if download succeeded or being empty if it failed.
     * @throws InterruptedException if the thread was interrupted while downloading.
     */
    @Override
    public Optional<Path> download(LatLonElevationGridTileId tileId, ElevationDataSource dataSource)
            throws InterruptedException {
        String copernicusTileId = tileId.toCopernicusId();
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException(
                    "Download of Copernicus tile " + copernicusTileId + " from source " + dataSource + " interrupted.");
        }

        PasswordAuthentication credentials;
        synchronized (passwordAuthLock) {
            if (passwordAuth == null) {
                Logging.warn("Elevation: Attempting to download Copernicus DTED tile " + copernicusTileId
                        + ", but no credentials for authentication at Copernicus Data Space Ecosystem (CDSE) were provided.");
                return Optional.empty();
            }
            credentials = passwordAuth;
        }

        if (!(dataSource instanceof CopernicusDtedDataSource)) {
            throw new IllegalArgumentException("Data source must be an instance of "
                    + CopernicusDtedDataSource.class.toString() + ", not " + dataSource.getClass().toString());
        }
        CopernicusDtedDataSource copernicusDtedDataSource = (CopernicusDtedDataSource) dataSource;

        String copernicusDatasetId = copernicusDtedDataSource.getDtedProductType().toString();

        // Try to find the most recent online product ID of the tile
        Optional<CopernicusTileSourceInfo> tileInfo;
        try {
            tileInfo = findProduct(copernicusTileId, copernicusDatasetId, credentials);
        } catch (IllegalArgumentException e) {
            Logging.error("Elevation: Downloading Copernicus DTED tile " + copernicusTileId
                    + " failed due to an exception when parsing the response from the CDSE product catalog: "
                    + e.toString());
            downloadFailed(tileId, copernicusDtedDataSource, e);
            return Optional.empty();
        } catch (IOException e) {
            Logging.error("Elevation: Downloading Copernicus DTED tile " + copernicusTileId
                    + " failed due to I/O Exception attempting to find Copernicus product: " + e.toString());
            downloadFailed(tileId, copernicusDtedDataSource, e);
            return Optional.empty();
        }

        // If no product info was returned
        if (tileInfo.isEmpty()) {
            Logging.error("Elevation: Downloading Copernicus DTED tile " + copernicusTileId
                    + " failed because no Copernicus product could be found for it");
            downloadFailed(tileId, copernicusDtedDataSource,
                    new CopernicusNoSuchTileException(tileId, copernicusDtedDataSource.getDtedProductType()));
            return Optional.empty();
        }

        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException("Download of Copernicus DTED tile " + copernicusTileId + " from source "
                    + copernicusDtedDataSource + " interrupted.");
        }

        Path zipFileTargetPath;
        Path zipFileTempPath;
        try {
            zipFileTargetPath = copernicusDtedDataSource.getLocalElevationDataFilePath(tileId);
            zipFileTempPath = zipFileTargetPath.resolveSibling(zipFileTargetPath.getFileName() + ".tmp");
        } catch (InvalidPathException e) {
            Logging.error("Elevation: Downloading Copernicus DTED tile " + copernicusTileId
                    + " failed because the download file path could not be created");
            downloadFailed(tileId, copernicusDtedDataSource, e);
            return Optional.empty();
        }
        try {
            // Download the file
            // May also throw InterruptedException
            downloadProduct(tileId, copernicusDtedDataSource, tileInfo.get().getId(), zipFileTempPath, null,
                    credentials);

            CopernicusTileSourceInfoStore.install(zipFileTargetPath, zipFileTempPath, tileInfo.get());

            Logging.info("Elevation: Successfully downloaded DTED file " + zipFileTargetPath.getFileName().toString()
                    + " to directory: " + dataSource.getDataDirectory().toString());
            downloadSucceeded(tileId, zipFileTargetPath, dataSource);
            return Optional.of(zipFileTargetPath);
        } catch (IllegalArgumentException e) {
            Logging.error("Elevation: Downloading Copernicus DTED tile " + copernicusTileId
                    + " failed due to invalid product UUID: " + tileInfo.get().getId());
            downloadFailed(tileId, copernicusDtedDataSource, e);
            return Optional.empty();
        } catch (HttpException e) {
            int code = e.getResponse().getResponseCode();
            String advice = null;
            switch (code) {
            case HttpURLConnection.HTTP_UNAUTHORIZED:
                // Error code 404 is probably not used by CDSE
                advice = "You may need to set up or correct your Copernicus Data Space Ecosystem credentials";
                break;
            case HttpURLConnection.HTTP_FORBIDDEN:
                // CDSE seems to return 403 error in this case
                // Catalog could be queried (access token), but access to files is not granted
                advice = "Request and await access to \"General Public Copernicus Contributing Mission\" on CDSE. Your account credentials work, but you do not seem to have access to DTED data products.";
                break;
            default:
                break;
            }
            Logging.warn("Elevation: Copernicus Data Space Ecosystem server responded: " + code + " "
                    + e.getResponse().getResponseMessage());
            if (advice != null) {
                Logging.info("Elevation: " + advice);
            }
            return Optional.empty();
        } catch (IOException e) {
            Logging.error("Elevation: Downloading Copernicus DTED tile " + copernicusTileId
                    + " failed due to I/O Exception: " + e.toString());
            downloadFailed(tileId, copernicusDtedDataSource, e);
            return Optional.empty();
        } catch (NoSuchAlgorithmException e) {
            Logging.error("Elevation: Downloading Copernicus DTED tile " + copernicusTileId
                    + " failed because its checksum could not be verified: " + e.toString());
            downloadFailed(tileId, copernicusDtedDataSource, e);
            return Optional.empty();
        }
    }

    private Optional<CopernicusTileSourceInfo> findProduct(String copernicusTileId, String copernicusDatasetId,
            PasswordAuthentication credentials) throws IllegalArgumentException, IOException {
        String filter = "Attributes/OData.CSC.StringAttribute/any(att:att/Name eq 'gridId'"
                + " and att/OData.CSC.StringAttribute/Value eq '" + copernicusTileId + "')"
                + " and Attributes/OData.CSC.StringAttribute/any(att:att/Name eq 'productType'"
                + " and att/OData.CSC.StringAttribute/Value eq '" + copernicusDatasetId + "')" + " and Online eq true";

        String query = "$filter=" + encode(filter) + "&$select="
                + encode("Id,Name,ModificationDate,PublicationDate,ContentLength,Checksum") + "&$orderby="
                + encode("PublicationDate desc") + "&$top=1";

        String accessToken = copernicusAuth.getValidAccessToken(credentials);

        HttpClient client = HttpClient.create(new URL(CATALOG_URL + "?" + query), "GET")
                .setHeader("Authorization", "Bearer " + accessToken).setHeader("Accept", "application/json");

        HttpClient.Response response = client.connect();
        try {
            String content = response.fetchContent();
            if (response.getResponseCode() != HttpURLConnection.HTTP_OK) {
                throw new IOException("Catalog request failed: " + response.getResponseCode() + " " + content);
            }
            try (JsonReader reader = Json.createReader(new StringReader(content))) {
                JsonObject jsonObject = reader.readObject();

                JsonArray entries = jsonObject.getJsonArray("value");
                if (entries == null) {
                    throw new IllegalArgumentException("Catalog response has no 'value' array: " + content);
                }
                if (entries.isEmpty()) {
                    // no product for this cell (e.g. open sea) or it is offline
                    return Optional.empty();
                }

                // $top=1 with $orderby=PublicationDate desc
                // -> the first entry is the latest published product
                // May throw IllegalArgumentException if catalog response cannot be parsed
                CopernicusTileSourceInfo infoRecord = CopernicusTileSourceInfo
                        .fromCatalogJson(entries.getJsonObject(0));
                return Optional.of(infoRecord);
            }
        } finally {
            response.disconnect();
        }
    }

    private void downloadProduct(LatLonElevationGridTileId tileId, CopernicusDtedDataSource dataSource,
            String productId, Path targetFilePath, ProgressMonitor monitor, PasswordAuthentication credentials)
            throws IllegalArgumentException, IOException, InterruptedException {
        // The id ends up in a URL, so make sure it really is a UUID
        // may throw IllegalArgumentException
        UUID.fromString(productId);

        Path tempFilePath = targetFilePath.resolveSibling(targetFilePath.getFileName() + ".part");
        IOException last = null;

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                fetchToFile(tileId, dataSource, productId, tempFilePath, monitor, credentials);
                Files.move(tempFilePath, targetFilePath, StandardCopyOption.REPLACE_EXISTING);
                return;
            } catch (IOException e) {
                last = e;
                Files.deleteIfExists(tempFilePath);
                if ((monitor != null && monitor.isCanceled())
                        || (e instanceof HttpException && !((HttpException) e).isRetryable())) {
                    throw e;
                }
                // May throw InterruptedException
                Thread.sleep(2000L * attempt);
            }
        }
        throw last;
    }

    private void fetchToFile(LatLonElevationGridTileId tileId, CopernicusDtedDataSource dataSource, String productId,
            Path tempFilePath, ProgressMonitor monitor, PasswordAuthentication credentials) throws IOException {
        URL url = getDownloadURL(productId);
        // fetch the token per attempt, so a refresh or re-login happens if needed
        String accessToken = copernicusAuth.getValidAccessToken(credentials);
        HttpClient client = HttpClient.create(url, "GET").setHeader("Authorization", "Bearer " + accessToken)
                .setConnectTimeout(30_000).setReadTimeout(60_000);

        HttpClient.Response response = client.connect();
        try {
            int code = response.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                throw new HttpException(url, response, "");
            }
            long total = response.getContentLength(); // -1 if unknown
            if (monitor != null && total > 0) {
                monitor.setTicksCount((int) Math.min(Integer.MAX_VALUE, total / 1024));
            }
            try (InputStream in = response.getContent(); OutputStream out = Files.newOutputStream(tempFilePath)) {
                downloadStarted(tileId, dataSource);
                byte[] buf = new byte[64 * 1024];
                long done = 0;
                int n;
                while ((n = in.read(buf)) >= 0) {
                    if (monitor != null && monitor.isCanceled()) {
                        throw new IOException("Download cancelled");
                    }
                    out.write(buf, 0, n);
                    done += n;
                    if (monitor != null && total > 0) {
                        monitor.setTicks((int) Math.min(Integer.MAX_VALUE, done / 1024));
                    }
                }
            }
        } finally {
            response.disconnect();
        }
    }

    private static String encode(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private static URL getDownloadURL(String productId) throws MalformedURLException {
        String url = String.format("https://download.dataspace.copernicus.eu/odata/v1/Products(%s)/$value", productId);
        return new URL(url);
    }
}
