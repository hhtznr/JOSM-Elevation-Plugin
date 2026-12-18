package hhtznr.josm.plugins.elevation.data.tilegrid;

/**
 * Listener interface to be implemented by classes with instances that should be
 * informed if elevation data from an elevation tile is available.
 *
 * @author Harald Hetzner
 */
public interface LatLonElevationTileCacheListener {

    /**
     * Informs the implementing class that elevation data from an elevation tile is
     * available.
     *
     * @param tile   The available elevation tile.
     * @param status The final cache status of the tile.
     */
    public void elevationTileCached(LatLonElevationGridTile tile, LatLonElevationTileCacheEntry.Status status);
}
