package hhtznr.josm.plugins.elevation.data.srtm;

import java.net.URL;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationGridTileId;
import hhtznr.josm.plugins.elevation.io.EarthdataSrtmFileDownloader;

/**
 * Class for elevation data sources providing SRTM elevation data from NASA
 * Earthdata.
 *
 * @author Harald Hetzner
 */
public class EarthdataSrtmDataSource extends SrtmDataSource {

    private final String ssoHost;

    /**
     * Creates a new SRTM elevation data source for NASA Earthdata
     *
     * @param name            The name of the elevation data source.
     * @param srtmType        The type of SRTM data, SRTM1 or SRTM3.
     * @param dataDirectory   The local directory where elevation data files are
     *                        stored.
     * @param downloadBaseUrl A base URL, which can be extended by an SRTM file name
     *                        in order to download an SRTM file.
     * @param ssoHost         A single sign-on host where to authorize file
     *                        downloads.
     * @param fileDownloader  An SRTM file downloader used to download locally
     *                        missing SRTM files of this source or {@code null} if
     *                        this source cannot automatically download files.
     */
    public EarthdataSrtmDataSource(String name, SrtmTile.Type srtmType, Path dataDirectory, URL downloadBaseUrl,
            String ssoHost, EarthdataSrtmFileDownloader fileDownloader) {
        super(name, srtmType, dataDirectory, downloadBaseUrl, fileDownloader);
        this.ssoHost = ssoHost;
    }

    @Override
    public String getElevationFileName(LatLonElevationGridTileId tileId) {
        String srtmTileId = tileId.toSrtmId();
        String productId;
        SrtmTile.Type srtmType = getSrtmTileType();
        if (srtmType == SrtmTile.Type.SRTM1) {
            productId = "SRTMGL1";
        } else if (srtmType == SrtmTile.Type.SRTM3) {
            productId = "SRTMGL3";
        } else {
            throw new IllegalArgumentException("Unhandled SRTM type: " + srtmType.toString());
        }
        return String.format("%s.%s.hgt.zip", srtmTileId, productId);
    }

    @Override
    public Path getLocalElevationDataFilePath(LatLonElevationGridTileId tileId) throws InvalidPathException {
        String fileName = getElevationFileName(tileId);
        return getDataDirectory().resolve(fileName);
    }

    /**
     * A single sign-on host where to authorize prior to downloading SRTM files from
     * NASA Earthdata.
     *
     * @return The hostname of a single sign-on host.
     */
    public String getSSOHost() {
        return ssoHost;
    }
}
