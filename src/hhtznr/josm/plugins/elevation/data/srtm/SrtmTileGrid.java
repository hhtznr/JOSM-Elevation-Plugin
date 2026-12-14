package hhtznr.josm.plugins.elevation.data.srtm;

import java.util.List;
import java.util.Optional;

import org.openstreetmap.josm.data.Bounds;
import org.openstreetmap.josm.data.coor.ILatLon;
import org.openstreetmap.josm.data.coor.LatLon;
import org.openstreetmap.josm.tools.Logging;

import hhtznr.josm.plugins.elevation.concurrent.AsyncOperationException;
import hhtznr.josm.plugins.elevation.data.DummyElevationDataConsumer;
import hhtznr.josm.plugins.elevation.data.ElevationDataProvider;
import hhtznr.josm.plugins.elevation.data.ElevationGrid;
import hhtznr.josm.plugins.elevation.data.ElevationGridException;
import hhtznr.josm.plugins.elevation.data.ElevationTileCacheEntry;
import hhtznr.josm.plugins.elevation.data.ElevationTileCacheListener;
import hhtznr.josm.plugins.elevation.data.ElevationTileConsumer;
import hhtznr.josm.plugins.elevation.data.LatLonElevationGridTile;
import hhtznr.josm.plugins.elevation.data.LatLonElevationGridTileId;
import hhtznr.josm.plugins.elevation.data.coordinate.LatLonEle;
import hhtznr.josm.plugins.elevation.util.IncrementalNumberedNameCreator;

/**
 * A 2D grid of SRTM tiles arranged in their geographic order to cover given
 * latitude-longitude bounds with elevation data. This class provides a method
 * to generate isolines from the elevation data within the bounds using the
 * Marching Squares algorithm.
 *
 * @author Harald Hetzner
 */
public class SrtmTileGrid extends ElevationTileConsumer implements ElevationGrid, ElevationTileCacheListener {

    private static final IncrementalNumberedNameCreator namer = new IncrementalNumberedNameCreator("SRTM tile grid");

    private final Bounds gridBounds;
    private final int gridIntLatSouth;
    private final int gridIntLatNorth;
    private final int gridIntLonWest;
    private final int gridIntLonEast;
    private final int gridWidth;
    private final int gridHeight;

    private final LatLonElevationGridTile.SpatialResolution spatialResolution;
    // Stores the SRTM tiles of this grid in row-major order. Southernmost tile
    // first, within a row from west to east.
    private LatLonElevationGridTile[] elevationTiles = null;
    private final int rasterWidth;
    private final int rasterHeight;

    private final double latLonStep;
    // TODO: Replace by tileWidth and tileHeight; allow to be adaptive
    private final int tileLength;

    /**
     * Creates a new 2D grid of SRTM tiles to cover the given latitude-longitude
     * bound with elevation data.
     *
     * @param elevationDataProvider The elevation data provider providing tiles for
     *                              this grid.
     * @param bounds                The bounds of the map view in latitude-longitude
     *                              coordinate space.
     * @throws AsyncOperationException if the {@code CompletableFuture} was
     *                                 completed exceptionally or canceled or the
     *                                 thread was interrupted.
     */
    public SrtmTileGrid(ElevationDataProvider elevationDataProvider, Bounds bounds) throws AsyncOperationException {
        super(namer.nextName(), elevationDataProvider);

        // Set a dummy consumer to prevent disposal of this grid
        // prior to the first real consumer being added
        // Constructor will automatically add the dummy consumer to this grid
        new DummyElevationDataConsumer(this);

        spatialResolution = elevationDataProvider.getSpatialResolution();
        if (spatialResolution == LatLonElevationGridTile.SpatialResolution.ARC_SECOND_1) {
            latLonStep = SrtmTile.SRTM1_ANGULAR_STEP;
            tileLength = SrtmTile.SRTM1_TILE_LENGTH;
        } else {
            latLonStep = SrtmTile.SRTM3_ANGULAR_STEP;
            tileLength = SrtmTile.SRTM3_TILE_LENGTH;
        }

        int[] intBounds = getGridIntBounds(bounds);
        gridIntLatSouth = intBounds[0];
        gridIntLonWest = intBounds[1];
        gridIntLatNorth = intBounds[2];
        gridIntLonEast = intBounds[3];

        // If bounds cross the 180th meridian, minLon is greater than maxLon
        // see org.openstreetmap.josm.data.Bounds.crosses180thMeridian()
        gridBounds = new Bounds(gridIntLatSouth, gridIntLonWest, gridIntLatNorth, gridIntLonEast);

        gridHeight = gridIntLatNorth - gridIntLatSouth;
        gridWidth = gridIntLonEast - gridIntLonWest;

        // Not across 180th meridian
        if (gridIntLonWest < gridIntLonEast) {
            for (int gridLat = gridIntLatSouth; gridLat < gridIntLatNorth; gridLat++) {
                for (int gridLon = gridIntLonWest; gridLon < gridIntLonEast; gridLon++) {
                    LatLonElevationGridTileId tileId = new LatLonElevationGridTileId(gridLat, gridLon);
                    // May throw CancellationException
                    ElevationTileCacheEntry entry = elevationDataProvider.getSRTMTileCacheEntryFor(tileId, this);
                    addCacheEntry(entry);
                }
            }
        }
        // Across 180th meridian
        else {
            for (int gridLat = gridIntLatSouth; gridLat < gridIntLatNorth; gridLat++) {
                for (int gridLon = gridIntLonWest; gridLon <= 179; gridLon++) {
                    LatLonElevationGridTileId tileId = new LatLonElevationGridTileId(gridLat, gridLon);
                    // May throw CancellationException
                    ElevationTileCacheEntry entry = elevationDataProvider.getSRTMTileCacheEntryFor(tileId, this);
                    addCacheEntry(entry);
                }
            }
            for (int gridLat = gridIntLatSouth; gridLat < gridIntLatNorth; gridLat++) {
                for (int gridLon = -180; gridLon < gridIntLonEast; gridLon++) {
                    LatLonElevationGridTileId tileId = new LatLonElevationGridTileId(gridLat, gridLon);
                    // May throw CancellationException
                    ElevationTileCacheEntry entry = elevationDataProvider.getSRTMTileCacheEntryFor(tileId, this);
                    addCacheEntry(entry);
                }
            }
        }

        // With the exception of the northernmost and easternmost tiles,
        // the SRTM tiles overlap by one row and column
        int effectiveTileLength = tileLength - 1;
        rasterHeight = gridHeight * effectiveTileLength + 1;
        rasterWidth = gridWidth * effectiveTileLength + 1;

        Logging.info("Elevation: Created new " + toString() + ", raster width x height = " + rasterWidth + " x "
                + rasterHeight);

        elevationDataProvider.addTileCacheListener(this);
        // Assembles the grid
        areAllTilesCached();
    }

    /**
     * Returns the width of this SRTM tile grid, i.e. its number of SRTM tiles in
     * longitude direction.
     *
     * @return The width of this SRTM tile grid.
     */
    public int getGridWidth() {
        return gridWidth;
    }

    /**
     * Returns the height of this SRTM tile grid, i.e. its number of SRTM tiles in
     * latitude direction.
     *
     * @return The height of this SRTM tile grid.
     */
    public int getGridHeight() {
        return gridHeight;
    }

    /**
     * Returns the dimensions of the SRTM tile grid used by this elevation data
     * provider.
     *
     * @return An array of length {@code 2}, which provides the dimensions of the
     *         SRTM tile grid: grid width (index {@code 0}) and grid height (index
     *         {@code 1}).
     */
    public synchronized int[] getSRTMTileGridDimensions() {
        int[] dimensions = new int[2];
        dimensions[0] = 0;
        dimensions[1] = 0;
        if (!isDisposed()) {
            dimensions[0] = gridHeight;
            dimensions[1] = gridWidth;
        }
        return dimensions;
    }

    /**
     * Returns the dimensions of the elevation raster of the SRTM tile grid used by
     * this elevation data provider.
     *
     * @return An array of length {@code 2}, which provides the dimensions of the
     *         elevation raster of the SRTM tile grid: raster width (index
     *         {@code 0}) and raster height (index {@code 1}).
     */
    public synchronized int[] getSRTMTileGridRasterDimensions() {
        int[] dimensions = new int[2];
        dimensions[0] = 0;
        dimensions[1] = 0;
        if (!isDisposed()) {
            dimensions[0] = rasterHeight;
            dimensions[1] = rasterWidth;
        }
        return dimensions;
    }

    /**
     * Returns the width of the elevation data raster of this SRTM tile grid.
     *
     * @return The width of the elevation data raster of this SRTM tile grid across
     *         all SRTM tiles covered by this grid.
     */
    @Override
    public int getWidth() {
        return rasterWidth;
    }

    /**
     * Returns the height of the elevation data raster of this SRTM tile grid.
     *
     * @return The height of the elevation data raster of this SRTM tile grid across
     *         all SRTM tiles covered by this grid.
     */
    @Override
    public int getHeight() {
        return rasterHeight;
    }

    /**
     * Returns a view for convenient index-based access to a subarea of this SRTM
     * tile grid.
     *
     * @param bounds The coordinate bounds of the subarea.
     * @return The tile grid view corresponding to the specified subarea.
     * @throws
     */
    @Override
    public SrtmTileGridView getView(Bounds bounds) throws ElevationGridException {
        // TODO: Update method to provide a view for the intersection of provided bounds
        // and grid bounds
        if (!gridBounds.contains(bounds)) {
            String message = "Bounds " + gridBounds.toString()
                    + " of this SRTM tile grid do not contain the request view bounds " + bounds.toString();
            throw new ElevationGridException(message);
        }

        double minLat = bounds.getMinLat();
        double minLon = bounds.getMinLon();
        double maxLat = bounds.getMaxLat();
        double maxLon = bounds.getMaxLon();

        double minLatFloor = Math.floor(minLat);
        double minLonFloor = Math.floor(minLon);
        double maxLatFloor = Math.floor(maxLat);
        double maxLonFloor = Math.floor(maxLon);

        int intLatSouth = (int) minLatFloor;
        int intLonWest = (int) minLonFloor;
        int intLatNorth = (int) maxLatFloor;
        if (maxLatFloor == maxLat) {
            intLatNorth -= 1;
        }
        int intLonEast = (int) maxLonFloor;
        if (maxLonFloor == maxLon) {
            intLonEast -= 1;
        }

        int gridIndexSouth = intLatSouth - gridIntLatSouth;
        int gridIndexNorth = intLatNorth - gridIntLatSouth;
        int gridIndexWest = intLonWest - gridIntLonWest;
        int gridIndexEast = intLonEast - gridIntLonWest;

        int[] tileIndicesSouthWest = SrtmTile.getClosestIndices(minLat, minLon, spatialResolution);
        int[] tileIndicesNorthEast = SrtmTile.getClosestIndices(maxLat, maxLon, spatialResolution);
        int tileIndexSouth = tileIndicesSouthWest[0];
        int tileIndexWest = tileIndicesSouthWest[1];
        int tileIndexNorth = tileIndicesNorthEast[0];
        int tileIndexEast = tileIndicesNorthEast[1];

        // Tiles overlap by one row or column
        int effectiveTileLength = tileLength - 1;
        int rasterIndexSouth = gridIndexSouth * effectiveTileLength + tileIndexSouth;
        int rasterIndexNorth = gridIndexNorth * effectiveTileLength + tileIndexNorth;
        int rasterIndexWest = gridIndexWest * effectiveTileLength + tileIndexWest;
        int rasterIndexEast = gridIndexEast * effectiveTileLength + tileIndexEast;

        Bounds viewBounds = getBounds(rasterIndexSouth, rasterIndexNorth, rasterIndexWest, rasterIndexEast);
        return new SrtmTileGridView(this, rasterIndexSouth, rasterIndexNorth, rasterIndexWest, rasterIndexEast,
                viewBounds);
    }

    /**
     * Returns coordinate bounds which correspond to the given raster index bounds.
     *
     * @param latIndexSouth The raster index of the southernmost raster points
     *                      ({@code 0 <= latIndexSouth <= getHeight()}).
     * @param latIndexNorth The raster index of the northernmost raster points
     *                      ({@code 0 <= latIndexNorth <= getHeight(); latIndexSouth < latIndexNorth}).
     * @param lonIndexWest  The raster index of the westernmost raster points
     *                      ({@code 0 <= lonIndexWest <= getWidth()}).
     * @param lonIndexEast  The raster index of the easternmost raster points
     *                      ({@code 0 <= lonIndexEast <= getWidth(); lonIndexWest < lonIndexEast}).
     * @return The corresponding coordinate bounds
     */
    private Bounds getBounds(int latIndexSouth, int latIndexNorth, int lonIndexWest, int lonIndexEast) {
        double latRange = gridBounds.getHeight();
        double lonRange = gridBounds.getWidth();
        double latScale = latRange / (rasterHeight - 1);
        double lonScale = lonRange / (rasterWidth - 1);
        double minLat = gridIntLatSouth + latScale * latIndexSouth;
        double maxLat = gridIntLatSouth + latScale * latIndexNorth;
        double minLon = gridIntLonWest + lonScale * lonIndexWest;
        double maxLon = gridIntLonWest + lonScale * lonIndexEast;
        return new Bounds(minLat, minLon, maxLat, maxLon);
    }

    /**
     * Returns the indices of the grid raster point which is closest to the given
     * coordinate.
     *
     * @param latLon The coordinate for which to determine the indices of the
     *               closest point in the grid raster.
     * @return The indices of the grid raster point which is closest to the given
     *         point.
     */
    public int[] getClosestGridRasterIndices(ILatLon latLon) {
        // Determine the array index at which to retrieve the elevation at the given
        // location
        double lat = latLon.lat();
        if (lat < gridIntLatSouth || lat > gridIntLatNorth) {
            throw new IllegalArgumentException(
                    "Given latitude " + lat + " is not within latitude range of SRTM tile grid from " + gridIntLatSouth
                            + " to " + gridIntLatNorth);
        }

        double lon = latLon.lon();
        if (lon < gridIntLonWest || lon > gridIntLonEast) {
            throw new IllegalArgumentException(
                    "Given longitude " + lon + " is not within longitude range of SRTM tile grid from " + gridIntLonWest
                            + " to " + gridIntLonEast);
        }

        // gridHeight = gridIntLatNorth - gridIntLatSouth
        int latIndex = (int) Math.round((lat - gridIntLatSouth) / gridHeight * (rasterHeight - 1));
        // gridWidth = gridIntLonEast - gridIntLonWest
        int lonIndex = (int) Math.round((lon - gridIntLonWest) / gridWidth * (rasterWidth - 1));
        return new int[] { latIndex, lonIndex };
    }

    /**
     * Returns the bounds of the SRTM tiles of this grid.
     *
     * @return The bounds of this SRTM tile grid.
     */
    @Override
    public Bounds getBounds() {
        return gridBounds;
    }

    /**
     * Returns the step between two adjacent raster points in latitude or longitude
     * direction.
     *
     * @return The step in arc-seconds between two adjacent raster points in
     *         latitude or longitude direction.
     */
    public double getLatLonStep() {
        return latLonStep;
    }

    @Override
    public double getElevation(int latIndex, int lonIndex) {
        return getElevationAsShort(latIndex, lonIndex);
    }

    /**
     * Returns elevation based on global raster indices.
     *
     * @param latIndex The global raster index in latitude direction.
     * @param lonIndex The global raster index in longitude direction.
     * @return The elevation at the provided global raster indices or
     *         {@link SrtmTile#SRTM_DATA_VOID} if no elevation data is cached yet.
     */
    public short getElevationAsShort(int latIndex, int lonIndex) {
        if (elevationTiles == null) {
            return SrtmTile.SRTM_DATA_VOID;
        }
        if (latIndex < 0) {
            throw new IllegalArgumentException("Latitude index " + latIndex + " < min.index = 0");
        }
        if (lonIndex < 0) {
            throw new IllegalArgumentException("Longitude index " + lonIndex + " < min. index = 0");
        }
        int maxLatIndex = rasterHeight - 1;
        if (latIndex > maxLatIndex) {
            throw new IllegalArgumentException("Latitude index " + latIndex + " > max. index = " + maxLatIndex);
        }
        int maxLonIndex = rasterWidth - 1;
        if (lonIndex > maxLonIndex) {
            throw new IllegalArgumentException("Longitude index " + lonIndex + " > max. index = " + maxLonIndex);
        }

        return getElevationNoCheck(latIndex, lonIndex);
    }

    private short getElevationNoCheck(int latIndex, int lonIndex) {
        // Add the offsets into the first tiles to the south and to the west

        // Tiles overlap by one row or column
        int effectiveTileLength = tileLength - 1;

        int gridLatIndex;
        int tileLatIndex;
        int gridLonIndex;
        int tileLonIndex;

        // Last tile to the north
        if (latIndex >= rasterHeight - tileLength) {
            gridLatIndex = gridHeight - 1;
            tileLatIndex = latIndex - (gridHeight - 1) * effectiveTileLength;
        } else {
            gridLatIndex = latIndex / effectiveTileLength;
            tileLatIndex = latIndex % effectiveTileLength;
        }

        // Last tile to the east
        if (lonIndex >= rasterWidth - tileLength) {
            gridLonIndex = gridWidth - 1;
            tileLonIndex = lonIndex - (gridWidth - 1) * effectiveTileLength;
        } else {
            gridLonIndex = lonIndex / effectiveTileLength;
            tileLonIndex = lonIndex % effectiveTileLength;
        }

        if (elevationTiles == null) {
            return SrtmTile.SRTM_DATA_VOID;
        }

        LatLonElevationGridTile tile = elevationTiles[gridLatIndex * gridWidth + gridLonIndex];
        // TODO: Resolve legacy compatibility workaround
        if (tile instanceof SrtmTile) {
            SrtmTile srtmTile = (SrtmTile) tile;
            return srtmTile.getElevationAsShort(tileLatIndex, tileLonIndex);
        }
        double elevation = tile.getElevation(tileLatIndex, tileLonIndex);
        if (isNoDataValue(elevation)) {
            return SrtmTile.SRTM_DATA_VOID;
        }
        return (short) Math.round(elevation);
    }

    @Override
    public boolean isNoDataValue(int latIndex, int lonIndex) {
        short ele = getElevationAsShort(latIndex, lonIndex);
        return ele == SrtmTile.SRTM_DATA_VOID;
    }

    @Override
    public boolean isNoDataValue(double ele) {
        return !LatLonEle.isValidEle(ele);
    }

    @Override
    public LatLon toLatLon(int latIndex, int lonIndex) {
        return toLatLon((double) latIndex, (double) lonIndex);
    }

    /**
     * Returns the geographic coordinate at fractional raster indices.
     *
     * @param latIndex The fractional index in latitude direction.
     * @param lonIndex The fractional index in longitude direction.
     * @return The geographic coordinate at the specified raster location.
     */
    public LatLon toLatLon(double latIndex, double lonIndex) {
        int maxLatIndex = rasterHeight - 1;
        int maxLonIndex = rasterWidth - 1;
        double lat = gridBounds.getMinLat() + (latIndex / maxLatIndex) * gridBounds.getHeight();
        double lon = gridBounds.getMinLon() + (lonIndex / maxLonIndex) * gridBounds.getWidth();
        return new LatLon(lat, lon);
    }

    /**
     * Returns the coordinates, which correspond to the point at the given raster
     * indices, and its elevation value.
     *
     * @param latIndex The index of the point in latitude direction within this tile
     *                 grid's elevation raster spanning across all included SRTM
     *                 tiles.
     * @param lonIndex The index of the point in longitude direction within this
     *                 tile grid's elevation raster spanning across all included
     *                 SRTM tiles.
     * @return The coordinates of the raster point and its elevation.
     */
    @Override
    public LatLonEle toLatLonEle(int latIndex, int lonIndex) {
        LatLon latLon = toLatLon(latIndex, lonIndex);
        short ele = getElevationNoCheck(latIndex, lonIndex);
        return new LatLonEle(latLon.lat(), latLon.lon(), ele);
    }

    /**
     * Returns whether the given bounds are covered by the bounds of this grid.
     *
     * @param bounds The bounds for which to check if they are covered by this grid.
     * @return {@code true} if the given bounds are contained in this grid's full
     *         bounds, {@code false} otherwise.
     */
    public boolean covers(Bounds bounds) {
        return gridBounds.contains(bounds);
    }

    private static int[] getGridIntBounds(Bounds bounds) {
        double latMin = Math.max(bounds.getMinLat(), -90.0);
        double latMax = Math.min(bounds.getMaxLat(), 90.0);
        double lonMin = Math.max(bounds.getMinLon(), -180.0);
        double lonMax = Math.min(bounds.getMaxLon(), 180.0);

        // Determine south west and north east corner coordinate from bounds
        int intLatSouth = (int) Math.floor(latMin);
        int intLatNorth = (int) Math.floor(latMax) + 1;
        int intLonWest;
        int intLonEast;
        // Not across 180th meridian
        if (lonMin <= lonMax) {
            intLonWest = (int) Math.floor(lonMin);
            intLonEast = (int) Math.floor(lonMax) + 1;
        }
        // Across 180th meridian
        else {
            intLonWest = (int) Math.floor(lonMax);
            intLonEast = (int) Math.floor(lonMin);
        }
        return new int[] { intLatSouth, intLonWest, intLatNorth, intLonEast };
    }

    /**
     * Checks whether this SRTM tile grid is exactly suitable to cover the provided
     * bounds with SRTM tiles. This is the case if this grid contains SRTM tiles to
     * cover the bounds and, at the same time, it does not contain unneeded SRTM
     * tiles.
     *
     * @param bounds The bounds for which to check whether this SRTM tile grid
     *               matches them.
     * @return {@code true} if this SRTM tile grid is neither too small nor too
     *         large for covering the provided bounds with SRTM tiles.
     */
    public boolean matchesGridBounds(Bounds bounds) {
        int[] intBounds = getGridIntBounds(bounds);
        int boundsIntLatSouth = intBounds[0];
        int boundsIntLonWest = intBounds[1];
        int boundsIntLatNorth = intBounds[2];
        int boundsIntLonEast = intBounds[3];
        return boundsIntLatSouth == gridIntLatSouth && boundsIntLonWest == gridIntLonWest
                && boundsIntLatNorth == gridIntLatNorth && boundsIntLonEast == gridIntLonEast;
    }

    /**
     * Returns whether this tile grid technically contains an elevation tile.
     *
     * @param tile The tile for which to check if it is technically contained in
     *             this grid.
     * @return {@code true} if the coordinates of the tile are within the bounds of
     *         this grid and the SRTM type of the tile corresponds to this grid's
     *         SRTM type.
     */
    public boolean contains(LatLonElevationGridTile tile) {
        int idLat = tile.getId().getLatitude();
        int idLon = tile.getId().getLongitude();
        LatLonElevationGridTile.SpatialResolution resolution = tile.getSpatialResolution();
        return idLat >= gridIntLatSouth && idLat < gridIntLatNorth && idLon >= gridIntLonWest && idLon < gridIntLonEast
                && resolution == spatialResolution;
    }

    /**
     * Returns bounds, which are smaller by the given number of raster steps.
     *
     * @param bounds              The bounds, from which smaller bounds shall be
     *                            derived.
     * @param rasterStepDecrement The number of raster steps by which to decrease
     *                            the size of the bounds.
     * @param resolution          The spatial resolution of the elevation tile for
     *                            which to perform scaling.
     * @return Bounds, which are smaller than the given bounds by the given number
     *         of raster steps.
     */
    public static Bounds getViewBoundsScaledByRasterStep(Bounds bounds, int rasterStepDecrement,
            LatLonElevationGridTile.SpatialResolution resolution) {
        if (rasterStepDecrement < 0) {
            throw new IllegalArgumentException("Raster decrement must be >= 0. Given: " + rasterStepDecrement);
        }
        return scaleBoundsByRasterStep(bounds, -rasterStepDecrement, resolution);
    }

    /**
     * Returns bounds, which are bigger by the given number of raster steps.
     *
     * @param bounds              The bounds, from which smaller bounds shall be
     *                            derived.
     * @param rasterStepIncrement The number of raster steps by which to increase
     *                            the size of the bounds.
     * @param resolution          The spatial resolution of the elevation tile for
     *                            which to perform scaling.
     * @return Bounds, which are bigger than the given bounds by the given number of
     *         raster steps.
     */
    public static Bounds getRenderingBoundsScaledByRasterStep(Bounds bounds, int rasterStepIncrement,
            LatLonElevationGridTile.SpatialResolution resolution) {
        if (rasterStepIncrement < 0) {
            throw new IllegalArgumentException("Raster increment must be >= 0. Given: " + rasterStepIncrement);
        }
        return scaleBoundsByRasterStep(bounds, rasterStepIncrement, resolution);
    }

    private static Bounds scaleBoundsByRasterStep(Bounds bounds, int rasterStep,
            LatLonElevationGridTile.SpatialResolution resolution) {
        double latLonStep;
        if (resolution == LatLonElevationGridTile.SpatialResolution.ARC_SECOND_1) {
            latLonStep = SrtmTile.SRTM1_ANGULAR_STEP;
        } else {
            latLonStep = SrtmTile.SRTM3_ANGULAR_STEP;
        }
        // Increase or decreases the bounds by the amount of raster steps. But in case
        // of increase not more as the maximum
        // possible coordinate range (-90 <= lat <= 90, -180 <= lon <= 180)
        // This will ensure that computed contour lines actually cover the bounds
        double latMin = Math.max(bounds.getMinLat() - rasterStep * latLonStep, -90.0);
        double latMax = Math.min(bounds.getMaxLat() + rasterStep * latLonStep, 90.0);
        double lonMin = Math.max(bounds.getMinLon() - rasterStep * latLonStep, -180.0);
        double lonMax = Math.min(bounds.getMaxLon() + rasterStep * latLonStep, 180.0);
        return new Bounds(latMin, lonMin, latMax, lonMax);
    }

    /**
     * Blocks the calling thread until all SRTM tiles for this grid have been
     * cached.
     * <p>
     * This method should be used by threads that require the grid to be fully
     * initialized before proceeding. It will return immediately if all tiles are
     * already cached.
     * </p>
     *
     * @throws AsyncOperationException if the {@code CompletableFuture} was
     *                                 completed exceptionally or canceled
     * @throws InterruptedException    if the thread was interrupted.
     */
    public void waitForTilesCached() throws AsyncOperationException, InterruptedException {
        List<ElevationTileCacheEntry> cacheEntries = getCacheEntryList();
        if (cacheEntries == null) {
            return;
        }
        for (int gridLatIndex = 0; gridLatIndex < gridHeight; gridLatIndex++) {
            for (int gridLonIndex = 0; gridLonIndex < gridWidth; gridLonIndex++) {
                ElevationTileCacheEntry entry = cacheEntries.get(gridLatIndex * gridWidth + gridLonIndex);
                // Blocks until the tile is cached or caching is interrupted
                // May throw AsyncOperationException
                entry.waitUntilLoadingCompleted();
            }
        }
    }

    /**
     * Returns whether all SRTM tiles required to form this grid are available and
     * in memory.
     *
     * @return {@code true} if all SRTM tiles required to form this grid are
     *         available and in memory.
     */
    public boolean areAllTilesCached() {
        if (isDisposed()) {
            Logging.info("Elevation: " + toString() + " is already disposed.");
            return true;
        }
        List<ElevationTileCacheEntry> cacheEntries = getCacheEntryList();
        synchronized (cacheEntries) {
            for (int gridLatIndex = 0; gridLatIndex < gridHeight; gridLatIndex++) {
                for (int gridLonIndex = 0; gridLonIndex < gridWidth; gridLonIndex++) {
                    ElevationTileCacheEntry entry = cacheEntries.get(gridLatIndex * gridWidth + gridLonIndex);
                    // Note: "Done" does not necessarily mean that the tiles hold valid data
                    // However, we can deal with no-data tiles by treating them like big data voids
                    if (!entry.isLoadingCompleted()) {
                        return false;
                    }
                }
            }
            return assembleGrid(cacheEntries);
        }
    }

    private synchronized boolean assembleGrid(List<ElevationTileCacheEntry> cacheEntries) {
        // We only assemble the grid once
        if (elevationTiles != null) {
            return true;
        }
        synchronized (cacheEntries) {
            int gridSize = gridHeight * gridWidth;
            LatLonElevationGridTile[] tiles = new LatLonElevationGridTile[gridSize];

            // Not across 180th meridian
            if (gridIntLonWest < gridIntLonEast) {
                for (int gridLat = gridIntLatSouth; gridLat < gridIntLatNorth; gridLat++) {
                    int gridLatIndex = gridLat - gridIntLatSouth;
                    for (int gridLon = gridIntLonWest; gridLon < gridIntLonEast; gridLon++) {
                        int gridLonIndex = gridLon - gridIntLonWest;

                        int linearIndex = gridLatIndex * gridWidth + gridLonIndex;
                        // The futures are stored in the same linear order as the tiles
                        Optional<LatLonElevationGridTile> optionalTile = cacheEntries.get(linearIndex)
                                .getTileIfLoaded();
                        if (optionalTile.isEmpty()) {
                            return false;
                        }
                        tiles[linearIndex] = optionalTile.get();
                    }
                }
            }
            // Across 180th meridian
            else {
                for (int gridLat = gridIntLatSouth; gridLat < gridIntLatNorth; gridLat++) {
                    int gridLatIndex = gridLat - gridIntLatSouth;
                    for (int gridLon = gridIntLonWest; gridLon <= 179; gridLon++) {
                        int gridLonIndex = gridLon - gridIntLonWest;

                        int linearIndex = gridLatIndex * gridWidth + gridLonIndex;
                        // The futures are stored in the same linear order as the tiles
                        Optional<LatLonElevationGridTile> optionalTile = cacheEntries.get(linearIndex)
                                .getTileIfLoaded();
                        if (optionalTile.isEmpty()) {
                            return false;
                        }
                        tiles[linearIndex] = optionalTile.get();
                    }
                }
                for (int gridLat = gridIntLatSouth; gridLat < gridIntLatNorth; gridLat++) {
                    int gridLatIndex = gridLat - gridIntLatSouth;
                    for (int gridLon = -180; gridLon < gridIntLonEast; gridLon++) {
                        int gridLonIndex = 180 - gridIntLonWest + gridLon - gridIntLonEast;

                        int linearIndex = gridLatIndex * gridWidth + gridLonIndex;
                        // The futures are stored in the same linear order as the tiles
                        Optional<LatLonElevationGridTile> optionalTile = cacheEntries.get(linearIndex)
                                .getTileIfLoaded();
                        if (optionalTile.isEmpty()) {
                            return false;
                        }
                        tiles[linearIndex] = optionalTile.get();
                    }
                }
            }
            // When all tiles of this grid are cached, we do no longer need to listen
            elevationDataProvider.removeTileCacheListener(this);
            elevationTiles = tiles;
            Logging.info("Elevation: " + toString() + " assembled.");
            return true;
        }
    }

    /**
     * Returns a string with information on the bounds and dimensions of this SRTM
     * tile grid.
     *
     * @return The info string.
     */
    public String getInfoString() {
        StringBuilder sb = new StringBuilder();
        sb.append("[").append(gridIntLatSouth).append(", ").append(gridIntLonWest).append(", ");
        sb.append(gridIntLatNorth).append(", ").append(gridIntLonEast).append("]; ");
        sb.append(gridHeight).append(" x ").append(gridWidth).append(" tiles; ");
        sb.append(rasterHeight).append(" x ").append(rasterWidth).append(" points; used by ");
        sb.append(this.getElevationDataConsumerCount()).append(" consumers");
        return sb.toString();
    }

    @Override
    public String toString() {
        return getName() + ": " + gridHeight + " x " + gridWidth + " for " + gridBounds.toString();
    }

    @Override
    public void elevationTileCached(LatLonElevationGridTile tile, ElevationTileCacheEntry.Status status) {
        if (contains(tile)) {
            areAllTilesCached();
        }
    }

    @Override
    protected void onDispose() {
        elevationDataProvider.removeTileCacheListener(this);
    }
}
