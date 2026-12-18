package hhtznr.josm.plugins.elevation.data;

import java.util.concurrent.CancellationException;

import org.openstreetmap.josm.data.coor.ILatLon;

import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationGridTileId;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationTileGrid;
import hhtznr.josm.plugins.elevation.util.IncrementalNumberedNameCreator;

/**
 * This class implements an elevation tile consumer that uses only a single
 * elevation tile. It can be used in cases where no
 * {@link LatLonElevationTileGrid} is need. For example to obtain the elevation
 * at a specified coordinate location.
 *
 * @author Harald Hetzner
 */
public class SingleElevationTileConsumer extends ElevationTileConsumer {

    private static final IncrementalNumberedNameCreator namer = new IncrementalNumberedNameCreator(
            "Single elevation tile consumer");

    /**
     * Creates a new single elevation tile consumer.
     *
     * @param elevationDataProvider The elevation data provider that will provide
     *                              the elevation tile.
     * @param latLon                The coordinate location for which the
     *                              corresponding elevation tile shall be obtained.
     * @throws CancellationException if loading of the elevation tile was canceled.
     */
    public SingleElevationTileConsumer(ElevationDataProvider elevationDataProvider, ILatLon latLon)
            throws CancellationException {
        super(namer.nextName(), elevationDataProvider);
        LatLonElevationGridTileId tileId = LatLonElevationGridTileId.fromCoordinates(latLon);
        // May throw CancellationException
        ElevationTileCacheEntry entry = elevationDataProvider.getElevationTileCacheEntryFor(tileId, this);
        synchronized (entry) {
            addCacheEntry(entry);
        }

    }

    /**
     * Returns the elevation tile cache entry that holds the elevation tile of this
     * single elevation tile consumer.
     *
     * @return The elevation tile cache entry.
     */
    public ElevationTileCacheEntry getCacheEntry() {
        return getCacheEntryList().get(0);
    }
}
