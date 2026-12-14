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
import hhtznr.josm.plugins.elevation.data.LatLonElevationGridTileId;

/**
 * Class for elevation data sources providing SRTM elevation data.
 *
 * @author Harald Hetzner
 */
public class SrtmDataSource extends ElevationDataSource {

    private final SrtmTile.Type srtmTileType;
    private final URL downloadBaseURL;
    private final String ssoHost;

    /**
     * Creates a new elevation data source.
     *
     * @param name            The name of the elevation data source.
     * @param dataDirectory   The local directory where elevation data files are
     *                        stored.
     * @param srtmTileType    The type of SRTM data, SRTM1 or SRTM3.
     * @param downloadBaseURL A base URL, which can be extended by an SRTM file name
     *                        in order to download an SRTM file.
     * @param ssoHost         A single sign-on host where to authorize file
     *                        downloads.
     * @param canAutoDownload If {@code true}, it is assumed that automatic download
     *                        of SRTM files from the given base URL is possible.
     */
    public SrtmDataSource(String name, Path dataDirectory, SrtmTile.Type srtmTileType, URL downloadBaseURL,
            String ssoHost, boolean canAutoDownload) {
        super(name, dataDirectory, canAutoDownload);
        this.srtmTileType = srtmTileType;
        this.downloadBaseURL = downloadBaseURL;
        this.ssoHost = ssoHost;
    }

    /**
     * Determines the SRTM file for the given tile ID from the data directory of
     * this data source if it exists.
     *
     * @param srtmTileID The SRTM tile ID.
     * @return The SRTM file for the given tile ID.
     * @throws IOException if no SRTM files exists for the provided ID or another
     *                     I/O exception occurs.
     */
    public Path getLocalSRTMFile(String srtmTileID) throws IOException {
        Logging.info("Elevation: Looking for on-disk SRTM file for tile ID " + srtmTileID);
        // List the SRTM directory and filter out files that start with the SRTM tile ID
        List<Path> paths;
        try (Stream<Path> stream = Files.find(getDataDirectory(), 1, (path, attrs) -> {
            if (!attrs.isRegularFile()) {
                return false;
            }
            String fileName = path.getFileName().toString();
            return fileName.startsWith(srtmTileID);
        })) {
            paths = stream.collect(Collectors.toList());
        }

        if (paths.size() == 0) {
            throw new FileNotFoundException(
                    "SRTM file for SRTM tile ID " + srtmTileID + " does not exist or is not a regular file.");
        }

        return paths.iterator().next().toAbsolutePath();
    }

    /**
     * Returns the SRTM type of this elevation data source.
     *
     * @return The SRTM type of this elevation data source, SRTM1 or SRTM3.
     */
    public SrtmTile.Type getSRTMTileType() {
        return srtmTileType;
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
}
