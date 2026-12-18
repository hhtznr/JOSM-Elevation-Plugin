package hhtznr.josm.plugins.elevation.data;

import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationGridTile;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationTileGrid;

/**
 * Listener interface to be implemented by classes with instances that should be
 * informed if elevation data from an elevation tile grid is available.
 *
 * @author Harald Hetzner
 */
public interface ElevationDataProviderListener {

    /**
     * Informs the implementing class that elevation data from a elevation tile grid
     * is available.
     *
     * @param tileGrid The elevation tile grid with available elevation data.
     */
    public void elevationDataAvailable(LatLonElevationTileGrid tileGrid);

    /**
     * Informs the implementing class that the spatial resolution of the provided
     * elevation data has changed.
     *
     * @param oldResolution The old spatial resolution of the elevation data.
     * @param newResolution The new spatial resolution of the elevation data.
     */
    public void spatialResolutionChanged(LatLonElevationGridTile.SpatialResolution oldResolution,
            LatLonElevationGridTile.SpatialResolution newResolution);
}
