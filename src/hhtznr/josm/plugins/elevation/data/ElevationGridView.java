package hhtznr.josm.plugins.elevation.data;

import org.openstreetmap.josm.data.Bounds;
import org.openstreetmap.josm.data.coor.LatLon;

import hhtznr.josm.plugins.elevation.data.coordinate.LatLonEle;
import hhtznr.josm.plugins.elevation.gui.paintables.LowestAndHighestPoints;

/**
 * Interface for views on different types of elevation grids, where the
 * underlying grids use different types of elevation data and therefore
 * different approaches to evaluate it. Implementing the interface ensures
 * compatibility of different grid types with common methods like determination
 * of contour lines using the marching squares algorithm.
 *
 * @author Harald Hetzner
 */
public interface ElevationGridView {

    /**
     * Returns a reference to the underlying elevation grid.
     *
     * @return The underlying elevation grid, this view is based on.
     */
    public ElevationGrid getElevationGrid();

    /**
     * Returns the width of this grid view. The width is the number of grid raster
     * samples in longitude direction exposed by this view.
     *
     * @return The width of this grid view in grid raster samples.
     */
    public int getLonLength();

    /**
     * Returns the height of this grid view. The height is the number of grid raster
     * samples in latitude direction exposed by this view.
     *
     * @return The height of this grid view in grid raster samples.
     */
    public int getLatLength();

    /**
     * Returns the elevation value at the provided grid indices.
     *
     * @param latIndex The index in latitude direction of the grid view.
     * @param lonIndex The index in longitude direction of the grid view.
     * @return The elevation value.
     */
    public double getElevation(int latIndex, int lonIndex);

    /**
     * Returns whether the elevation value at the provided grid indices is not a
     * valid data value.
     *
     * @param latIndex The index in latitude direction of the grid view.
     * @param lonIndex The index in longitude direction of the grid view.
     * @return {@code true} if the elevation value is not a valid data value,
     *         {@code false} otherwise.
     */
    public boolean isNoDataValue(int latIndex, int lonIndex);

    /**
     * Returns whether the provided elevation value is not a valid data value.
     *
     * @param ele The elevation value.
     * @return {@code true} if the elevation value is not a valid data value,
     *         {@code false} otherwise.
     */
    public boolean isNoDataValue(double ele);

    /**
     * Returns the coordinate for the provided indices of the grid view in latitude
     * and longitude direction.
     *
     * @param latIndex The index in latitude direction of the grid view.
     * @param lonIndex The index in longitude direction of the grid view.
     * @return The coordinate corresponding to the provided grid view indices.
     */
    public LatLon toLatLon(int latIndex, int lonIndex);

    /**
     * Returns the coordinate for fractional indices of the grid view in latitude
     * and longitude direction.
     *
     * @param latIndex The fractional grid view index in latitude direction.
     * @param lonIndex The fractional grid view index in longitude direction.
     * @return The coordinate corresponding to the provided grid view indices.
     */
    public LatLon toLatLon(double latIndex, double lonIndex);

    /**
     * Returns the coordinate for the provided indices of the grid view in latitude
     * and longitude direction along with the elevation. Combines
     * {@link #toLatLon(int, int)} with {@link #getElevation(int, int)}.
     *
     * @param latIndex The grid view index in latitude direction.
     * @param lonIndex The grid view index in longitude direction.
     * @return The coordinate corresponding to the provided grid view indices along
     *         with the elevation in this location.
     */
    public LatLonEle toLatLonEle(int latIndex, int lonIndex);

    /**
     * Returns the coordinate bounds of this view on an elevation grid.
     *
     * @return The coordinate bounds of this elevation grid view.
     */
    public Bounds getBounds();

    /**
     * Returns the lowest and highest points in this grid view.
     * <p>
     * The result is a detached snapshot. Implementations backed by a disposable
     * grid require the caller to keep that grid protected by a lease or consumer
     * until this method returns.
     *
     * @return An object with two lists holding the coordinates and elevations of
     *         the lowest and highest points respectively.
     */
    public LowestAndHighestPoints getLowestAndHighestPoints();
}
