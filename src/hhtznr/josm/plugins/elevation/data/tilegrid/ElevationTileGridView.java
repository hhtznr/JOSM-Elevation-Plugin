package hhtznr.josm.plugins.elevation.data.tilegrid;

import org.openstreetmap.josm.data.Bounds;
import org.openstreetmap.josm.data.coor.ILatLon;
import org.openstreetmap.josm.data.coor.LatLon;

import hhtznr.josm.plugins.elevation.concurrent.AsyncOperationException;
import hhtznr.josm.plugins.elevation.data.ElevationGrid;
import hhtznr.josm.plugins.elevation.data.ElevationGridView;
import hhtznr.josm.plugins.elevation.data.coordinate.LatLonEle;
import hhtznr.josm.plugins.elevation.gui.paintables.ContourLines;
import hhtznr.josm.plugins.elevation.gui.paintables.ElevationRaster;
import hhtznr.josm.plugins.elevation.gui.paintables.HillshadeImageTile;
import hhtznr.josm.plugins.elevation.gui.paintables.LowestAndHighestPoints;

/**
 * Abstract superclass for different implementations of views on elevation tile
 * grids.
 *
 * @author Harald Hetzner
 */
public abstract class ElevationTileGridView implements ElevationGridView {

    /**
     * The elevation tile grid this view is based on.
     */
    protected final LatLonElevationTileGrid tileGrid;

    /**
     * The coordinate bounds corresponding to this view.
     */
    protected final Bounds bounds;

    /**
     * Raster height of this view (height = latitude direction).
     */
    protected final int latLength;

    /**
     * Raster width of this view (width = longitude direction).
     */
    protected final int lonLength;

    /**
     * The lowest and highest points within this view.
     */
    private LowestAndHighestPoints lowestAndHighestPoints = null;

    /**
     * Creates a new view on an elevation tile grid.
     *
     * @param tileGrid  The tile grid this view is based on.
     * @param bounds    The bounds of this view.
     * @param latLength The number of elevation samples in latitude direction
     *                  exposed by this view.
     * @param lonLength The number of elevation samples in longitude direction
     *                  exposed by this view.
     */
    public ElevationTileGridView(LatLonElevationTileGrid tileGrid, Bounds bounds, int latLength, int lonLength) {
        this.tileGrid = tileGrid;
        this.bounds = bounds;
        this.latLength = latLength;
        this.lonLength = lonLength;
    }

    @Override
    public ElevationGrid getElevationGrid() {
        return tileGrid;
    }

    @Override
    public Bounds getBounds() {
        return bounds;
    }

    @Override
    public int getLatLength() {
        return latLength;
    }

    @Override
    public int getLonLength() {
        return lonLength;
    }

    @Override
    public LatLon toLatLon(int latIndex, int lonIndex) {
        return toLatLon((double) latIndex, (double) lonIndex);
    }

    @Override
    public LatLonEle toLatLonEle(int latIndex, int lonIndex) {
        LatLon latLon = toLatLon(latIndex, lonIndex);
        double ele = getElevation(latIndex, lonIndex);
        return new LatLonEle(latLon, ele);
    }

    @Override
    public boolean isNoDataValue(int latIndex, int lonIndex) {
        double elevation = getElevation(latIndex, lonIndex);
        return isNoDataValue(elevation);
    }

    @Override
    public boolean isNoDataValue(double ele) {
        return !LatLonEle.isValidEle(ele);
    }

    /**
     * Returns the latitude interval between two adjacent samples in the same column
     * of the raster.
     *
     * @return The sample interval in latitude direction.
     */
    public abstract double getLatSampleInterval();

    /**
     * Returns the longitude interval between two adjacent samples in the same
     * column of the raster.
     *
     * @return The sample interval in longitude direction.
     */
    public abstract double getLonSampleInterval();

    /**
     * Returns the indices of the elevation sample at the view raster coordinate
     * that is nearest to the given coordinate.
     *
     * @param latLon The coordinate for which to determine the indices of the
     *               elevation sample at the nearest raster position.
     * @return An array of {@code length = 2} which contains the indices of the
     *         elevation sample of interest. The sample's index in latitude
     *         dimension is stored at array index {@code 0}. The sample's index in
     *         longitude dimension is stored at array index {@code 1}.
     */
    public abstract int[] getNearestViewRasterIndices(ILatLon latLon);

    /**
     * Returns whether all elevation tiles required to form the underlying grid are
     * available and in memory. See
     * {@link LatLonElevationTileGrid#areAllTilesCached}.
     *
     *
     * @return {@code true} if all elevation tiles required to form the underlying
     *         grid are available and in memory.
     */
    public boolean areAllTilesCached() {
        return tileGrid.areAllTilesCached();
    }

    /**
     * Blocks the calling thread until all elevation tiles for the underlying grid
     * have been cached. See {@link LatLonElevationTileGrid#waitForTilesCached}.
     *
     * @throws AsyncOperationException if the {@code CompletableFuture} was
     *                                 completed exceptionally or canceled
     *
     * @throws InterruptedException    if the thread was interrupted.
     */
    public void waitForTilesCached() throws AsyncOperationException, InterruptedException {
        tileGrid.waitForTilesCached();
    }

    /**
     * Returns an object with two lists providing the coordinate points from the
     * elevation raster, which have the lowest and highest elevation within the
     * bounds of this elevation tile grid view, respectively.
     *
     * @return An object with two lists providing the coordinate points with the
     *         lowest and highest elevation within the given bounds. {@code null} is
     *         returned if not all elevation tiles are cached yet.
     */
    @Override
    public LowestAndHighestPoints getLowestAndHighestPoints() {
        if (!tileGrid.areAllTilesCached() || tileGrid.isDisposed()) {
            return null;
        }
        if (lowestAndHighestPoints == null) {
            lowestAndHighestPoints = new LowestAndHighestPoints(this);
        }
        return lowestAndHighestPoints;
    }

    /**
     * Returns a list of isoline segments defining elevation contour lines within
     * the bounds of this elevation tile grid view. The segments do not have a
     * useful order. This method will slightly adjust the bounds to the closest
     * coordinates of the elevation raster.
     *
     * @param isostep              Step between two adjacent elevation contour
     *                             lines.
     * @param rasterStepLat        The step in latitude direction when iterating
     *                             over the pixel raster of the elevation grid upon
     *                             computing the contour lines. If the step is
     *                             {@code 1}, each grid point will be considered. If
     *                             the step is {@code 2}, only each 2nd grid point
     *                             will be conidered, etc. Value must be
     *                             {@code >= 1}.
     * @param rasterStepLon        The step in longitude direction when iterating
     *                             over the pixel raster of the elevation grid upon
     *                             computing the contour lines. Value must be
     *                             {@code >= 1}.
     * @param lowerCutoffElevation The elevation value below which contour lines
     *                             will not be returned.
     * @param upperCutoffElevation The elevation value above which contour lines
     *                             will not be returned.
     * @return A list of isoline segments defining elevation contour lines within
     *         the bounds or {@code null} if not all of the elevation tiles have the
     *         same type (i.e. different raster dimensions) or if at least one of
     *         the tiles is not valid (i.e. the data was not loaded yet or is not
     *         available at all).
     * @throws AsyncOperationException if asynchronous computation of the contour
     *                                 lines is rejected
     * @throws InterruptedException    if the thread computing the contour lines is
     *                                 interrupted.
     */
    public ContourLines getContourLines(int isostep, int rasterStepLat, int rasterStepLon, int lowerCutoffElevation,
            int upperCutoffElevation) throws AsyncOperationException, InterruptedException {
        if (!tileGrid.areAllTilesCached() || tileGrid.isDisposed()) {
            return null;
        }
        return new ContourLines(this, isostep, rasterStepLat, rasterStepLon, lowerCutoffElevation,
                upperCutoffElevation);
    }

    /**
     * Creates a buffered image with the computed hillshade ARGB values for the
     * elevation values within the bounds this elevation tile grid view.
     *
     * @param altitudeDeg   The altitude is the angle of the illumination source
     *                      above the horizon. The units are in degrees, from 0 (on
     *                      the horizon) to 90 (overhead).
     * @param azimuthDeg    The azimuth is the angular direction of the sun,
     *                      measured from north in clockwise degrees from 0 to 360.
     * @param withPerimeter If {@code} true, the a first and last row as well as the
     *                      a first and last column without computed values will be
     *                      added such that the size of the 2D array corresponds to
     *                      that of the input data. If {@code false}, these rows and
     *                      columns will be omitted.
     * @return An image with the computed hillshade values or {@code null} if this
     *         elevation tile grid cannot deliver elevation values or there are less
     *         than 3 elevation values in one of the two dimensions.
     * @throws AsyncOperationException if an exception occured during asynchronous
     *                                 computation of the hillshade image.
     * @throws InterruptedException    if computation of the hillshade image was
     *                                 interrupted.
     */
    public HillshadeImageTile getHillshadeImageTile(double altitudeDeg, double azimuthDeg, boolean withPerimeter)
            throws AsyncOperationException, InterruptedException {
        if (!tileGrid.areAllTilesCached() || tileGrid.isDisposed()) {
            return null;
        }
        return new HillshadeImageTile(this, altitudeDeg, azimuthDeg, withPerimeter);
    }

    /**
     * Returns all raster coordinates and the associated elevation values within the
     * bounds of this elevation tile grid view.
     *
     * @return All raster coordinates and the associated elevation values within the
     *         bounds or {@code null} if not all of the elevation tiles have the
     *         same type (i.e. different raster dimensions) or if at least one of
     *         the tiles is not valid (i.e. the data was not loaded yet or is not
     *         available at all).
     */
    public ElevationRaster getElevationRaster() {
        if (!tileGrid.areAllTilesCached() || tileGrid.isDisposed()) {
            return null;
        }
        return new ElevationRaster(this);
    }
}
