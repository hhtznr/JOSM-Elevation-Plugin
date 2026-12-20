package hhtznr.josm.plugins.elevation.data.srtm;

import java.net.URL;
import java.nio.file.Path;

import hhtznr.josm.plugins.elevation.data.ElevationDataSource;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationGridTile;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationGridTileId;
import hhtznr.josm.plugins.elevation.io.EarthdataSrtmFileDownloader;
import hhtznr.josm.plugins.elevation.io.SrtmFileReader;

/**
 * Class for elevation data sources providing SRTM elevation data.
 *
 * @author Harald Hetzner
 */
public abstract class SrtmDataSource extends ElevationDataSource {

    private final SrtmTile.Type srtmType;
    private final URL downloadBaseUrl;

    /**
     * Creates a new SRTM elevation data source.
     *
     * @param name            The name of the elevation data source.
     * @param srtmType        The type of SRTM data, SRTM1 or SRTM3.
     * @param dataDirectory   The local directory where elevation data files are
     *                        stored.
     * @param downloadBaseUrl A base URL, which can be extended by an SRTM file name
     *                        in order to download an SRTM file.
     * @param fileDownloader  An SRTM file downloader used to download locally
     *                        missing SRTM files of this source or {@code null} if
     *                        this source cannot automatically download files.
     */
    public SrtmDataSource(String name, SrtmTile.Type srtmType, Path dataDirectory, URL downloadBaseUrl,
            EarthdataSrtmFileDownloader fileDownloader) {
        super(name, SrtmTile.getSpatialResolution(srtmType), dataDirectory, SrtmFileReader.getInstance(),
                fileDownloader);
        this.srtmType = srtmType;
        this.downloadBaseUrl = downloadBaseUrl;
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
    public URL getDownloadBaseUrl() {
        return downloadBaseUrl;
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
        return SrtmTile.createInvalidTile(tileId, srtmType);
    }
}
