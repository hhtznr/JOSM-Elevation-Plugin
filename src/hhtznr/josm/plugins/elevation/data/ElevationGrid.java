package hhtznr.josm.plugins.elevation.data;

import org.openstreetmap.josm.data.Bounds;

/**
 * Interface for different types of elevation grids, where different types of
 * elevation data and therefore different approaches to evaluate it are used.
 * Implementing the interface ensures compatibility of different grid types with
 * common methods.
 *
 * @author Harald Hetzner
 */
public interface ElevationGrid {

    /**
     * Returns the geographic bounds of the elevation grid in JOSM's representation
     * {@code Bounds}.
     *
     * @return The geographic bounds of the elevation grid.
     */
    public Bounds getBounds();

    /**
     * Returns a view covering the raster cells that may intersect the provided
     * bounds.
     *
     * @param bounds The bounds, e.g. the bounds of the map view.
     * @return A view covering the raster cells that may intersect the map bounds.
     * @throws ElevationGridException if an error occurs while creating the view.
     */
    public ElevationGridView getView(Bounds bounds) throws ElevationGridException;
}
