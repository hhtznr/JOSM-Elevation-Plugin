package hhtznr.josm.plugins.elevation.io;

import java.nio.file.Path;

import hhtznr.josm.plugins.elevation.data.ElevationDataSource;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationGridTileId;

/**
 * Listener interface to be implemented by classes with instances that should be
 * informed about elevation file download events being performed in separate
 * threads.
 *
 * @author Harald Hetzner
 */
public interface ElevationFileDownloadListener {

    /**
     * Informs the implementing class that downloading of the elevation data file
     * has started.
     *
     * To be called by the thread downloading as soon as downloading actually
     * started.
     *
     * @param tileId     The generic ID of the elevation tile for which the data
     *                   file is now being downloaded.
     * @param dataSource The original source of the elevation tile.
     */
    public void elevationFileDownloadStarted(LatLonElevationGridTileId tileId, ElevationDataSource dataSource);

    /**
     * Informs the implementing class that the elevation data file was downloaded
     * successfully.
     *
     * To be called by the thread downloading as soon as the download finished.
     *
     * @param tileId     The generic ID of the elevation tile for which the data
     *                   file is now being downloaded.
     * @param filePath   The path of the downloaded elevation data file.
     * @param dataSource The original source of the elevation tile.
     */
    public void elevationFileDownloadSucceeded(LatLonElevationGridTileId tileId, Path filePath,
            ElevationDataSource dataSource);

    /**
     * Informs the implementing class that downloading elevation data for the given
     * coordinates failed.
     *
     * To be called by the thread downloading as soon as downloading fails.
     *
     * @param tileId     The generic ID of the elevation tile for which the data
     *                   file is now being downloaded.
     * @param dataSource The original source of the elevation tile.
     * @param exception  The exception associated with the failed download.
     */
    public void elevationFileDownloadFailed(LatLonElevationGridTileId tileId, ElevationDataSource dataSource,
            Exception exception);
}
