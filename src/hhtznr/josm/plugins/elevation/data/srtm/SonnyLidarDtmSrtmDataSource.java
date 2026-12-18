package hhtznr.josm.plugins.elevation.data.srtm;

import java.net.URL;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationGridTileId;

/**
 * Class for elevation data sources providing SRTM elevation data from Sonny's
 * LiDAR DTM.
 *
 * @author Harald Hetzner
 */
public class SonnyLidarDtmSrtmDataSource extends SrtmDataSource {

    /**
     * Creates a new SRTM elevation data source for Sonny's LiDAR DTM.
     *
     * @param name            The name of the elevation data source.
     * @param srtmType        The type of SRTM data, SRTM1 or SRTM3.
     * @param dataDirectory   The local directory where elevation data files are
     *                        stored.
     * @param downloadBaseUrl The URL where SRTM files from Sonny's LiDAR DTM can be
     *                        downloaded.
     */
    public SonnyLidarDtmSrtmDataSource(String name, SrtmTile.Type srtmType, Path dataDirectory, URL downloadBaseUrl) {
        super(name, srtmType, dataDirectory, downloadBaseUrl, null);
    }

    @Override
    public String getElevationFileName(LatLonElevationGridTileId tileId) throws InvalidPathException {
        String srtmTileId = tileId.toSrtmId();
        return srtmTileId + ".zip";
    }
}
