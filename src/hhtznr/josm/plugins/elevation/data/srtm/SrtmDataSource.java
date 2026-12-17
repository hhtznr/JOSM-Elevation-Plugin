package hhtznr.josm.plugins.elevation.data.srtm;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.openstreetmap.josm.tools.Logging;

import hhtznr.josm.plugins.elevation.data.ElevationDataSource;
import hhtznr.josm.plugins.elevation.data.LatLonElevationGridTile;
import hhtznr.josm.plugins.elevation.data.LatLonElevationGridTileId;
import hhtznr.josm.plugins.elevation.io.EarthdataSrtmFileDownloader;
import hhtznr.josm.plugins.elevation.io.SrtmFileReader;

/**
 * Class for elevation data sources providing SRTM elevation data.
 *
 * @author Harald Hetzner
 */
public class SrtmDataSource extends ElevationDataSource {

    private final SrtmTile.Type srtmType;
    private final URL downloadBaseURL;
    private final String ssoHost;

    /**
     * Creates a new SRTM elevation data source.
     *
     * @param name            The name of the elevation data source.
     * @param srtmType        The type of SRTM data, SRTM1 or SRTM3.
     * @param dataDirectory   The local directory where elevation data files are
     *                        stored.
     * @param downloadBaseURL A base URL, which can be extended by an SRTM file name
     *                        in order to download an SRTM file.
     * @param ssoHost         A single sign-on host where to authorize file
     *                        downloads.
     * @param fileDownloader  An SRTM file downloader used to download locally
     *                        missing SRTM files of this source or {@code null} if
     *                        this source cannot automatically download files.
     */
    public SrtmDataSource(String name, SrtmTile.Type srtmType, Path dataDirectory, URL downloadBaseURL, String ssoHost,
            EarthdataSrtmFileDownloader fileDownloader) {
        // TODO: Create distinct classes for generic SRTM and Earthdata specifics
        super(name, SrtmTile.getSpatialResolution(srtmType), dataDirectory, new SrtmFileReader(), fileDownloader);
        this.srtmType = srtmType;
        this.downloadBaseURL = downloadBaseURL;
        this.ssoHost = ssoHost;
    }

    /**
     * Determines the SRTM file for the given tile ID from the data directory of
     * this data source if it exists.
     *
     * @param tileId The generic ID of the SRTM file.
     * @return The SRTM file for the given tile ID.
     * @throws IOException if no SRTM file exists for the provided ID or another I/O
     *                     exception occurs.
     */
    @Override
    public Path getLocalElevationDataFile(LatLonElevationGridTileId tileId) throws IOException {
        String srtmTileId = tileId.toSrtmId();
        Logging.info("Elevation: Looking for on-disk SRTM file for tile ID " + srtmTileId);
        // List the SRTM directory and filter out files that start with the SRTM tile ID
        List<Path> paths;
        try (Stream<Path> stream = Files.find(getDataDirectory(), 1, (path, attrs) -> {
            if (!attrs.isRegularFile()) {
                return false;
            }
            String fileName = path.getFileName().toString();
            return fileName.startsWith(srtmTileId);
        })) {
            paths = stream.collect(Collectors.toList());
        }

        if (paths.size() == 0) {
            throw new FileNotFoundException(
                    "SRTM file for SRTM tile ID " + srtmTileId + " does not exist or is not a regular file.");
        }

        return paths.iterator().next().toAbsolutePath();
    }

    /**
     * Returns the SRTM type of this elevation data source.
     *
     * @return The SRTM type of this elevation data source, SRTM1 or SRTM3.
     */
    public SrtmTile.Type getSrtmTileType() {
        return srtmType;
    }

    /**
     * Returns the base URL where SRTM files of this elevation data source are
     * available for download.
     *
     * @return The base URL where SRTM files of this elevation data source are
     *         available for download.
     */
    public URL getDownloadBaseURL() {
        return downloadBaseURL;
    }

    /**
     * A single sign-on host where to authorize prior to downloading SRTM files.
     *
     * @return The hostname of a single sign-on host.
     */
    public String getSSOHost() {
        return ssoHost;
    }

    @Override
    public boolean isValidElevationTileId(String tileId) {
        return SrtmTile.isValidSrtmTileId(tileId);
    }

    @Override
    public String toSourceFormatString(LatLonElevationGridTileId tileId) {
        return tileId.toSrtmId();
    }

    @Override
    public LatLonElevationGridTile createInvalidTile(LatLonElevationGridTileId tileId) {
        String srtmTileId = tileId.toSrtmId();
        return SrtmTile.createInvalidTile(srtmTileId, srtmType);
    }
}
