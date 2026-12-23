package hhtznr.josm.plugins.elevation.data.tilegrid;

import java.awt.Dimension;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.openstreetmap.josm.data.Bounds;
import org.openstreetmap.josm.tools.Logging;

import hhtznr.josm.plugins.elevation.concurrent.AsyncOperationException;
import hhtznr.josm.plugins.elevation.data.DummyElevationDataConsumer;
import hhtznr.josm.plugins.elevation.data.ElevationDataProvider;
import hhtznr.josm.plugins.elevation.data.ElevationGrid;
import hhtznr.josm.plugins.elevation.data.ElevationGridException;
import hhtznr.josm.plugins.elevation.data.coordinate.LatLonEle;
import hhtznr.josm.plugins.elevation.data.srtm.SrtmTile;
import hhtznr.josm.plugins.elevation.util.IncrementalNumberedNameCreator;

/**
 * A 2D grid of elevation tiles arranged in their geographic order to cover
 * given latitude-longitude bounds with elevation data. This class provides a
 * method to generate isolines from the elevation data within the bounds using
 * the Marching Squares algorithm.
 *
 * @author Harald Hetzner
 */
public class LatLonElevationTileGrid extends LatLonElevationTileConsumer
        implements ElevationGrid, LatLonElevationTileCacheListener {

    private static final IncrementalNumberedNameCreator namer = new IncrementalNumberedNameCreator(
            "Elevation tile grid");

    private final Bounds gridBounds;
    private final int gridIntLatSouth;
    private final int gridIntLatNorth;
    private final int gridIntLonWest;
    private final int gridIntLonEast;
    private final int gridWidth;
    private final int gridHeight;

    private final LatLonElevationGridTile.SpatialResolution spatialResolution;
    // Stores the elevation tiles of this grid in row-major order. Southernmost tile
    // first, within a row from west to east.
    private volatile LatLonElevationGridTile[] elevationTiles = null;

    /**
     * Creates a new 2D grid of elevation tiles to cover the given
     * latitude-longitude bound with elevation data.
     *
     * @param elevationDataProvider The elevation data provider providing tiles for
     *                              this grid.
     * @param bounds                The bounds of the map view in latitude-longitude
     *                              coordinate space.
     * @throws AsyncOperationException if the {@code CompletableFuture} was
     *                                 completed exceptionally or canceled or the
     *                                 thread was interrupted.
     */
    public LatLonElevationTileGrid(ElevationDataProvider elevationDataProvider, Bounds bounds)
            throws AsyncOperationException {
        super(namer.nextName(), elevationDataProvider);

        // Set a dummy consumer to prevent disposal of this grid
        // prior to the first real consumer being added
        // Constructor will automatically add the dummy consumer to this grid
        new DummyElevationDataConsumer(this);

        spatialResolution = elevationDataProvider.getSpatialResolution();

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
                    LatLonElevationTileCacheEntry entry = elevationDataProvider.getElevationTileCacheEntryFor(tileId,
                            this);
                    addCacheEntry(entry);
                }
            }
        }
        // Across 180th meridian
        else {
            for (int gridLat = gridIntLatSouth; gridLat < gridIntLatNorth; gridLat++) {
                for (int gridLon = gridIntLonWest; gridLon <= 179; gridLon++) {
                    LatLonElevationGridTileId tileId = new LatLonElevationGridTileId(gridLat, gridLon);
                    LatLonElevationTileCacheEntry entry = elevationDataProvider.getElevationTileCacheEntryFor(tileId,
                            this);
                    addCacheEntry(entry);
                }
            }
            for (int gridLat = gridIntLatSouth; gridLat < gridIntLatNorth; gridLat++) {
                for (int gridLon = -180; gridLon < gridIntLonEast; gridLon++) {
                    LatLonElevationGridTileId tileId = new LatLonElevationGridTileId(gridLat, gridLon);
                    LatLonElevationTileCacheEntry entry = elevationDataProvider.getElevationTileCacheEntryFor(tileId,
                            this);
                    addCacheEntry(entry);
                }
            }
        }

        Logging.info("Elevation: Created new " + toString());

        elevationDataProvider.addTileCacheListener(this);
        // Assembles the grid
        areAllTilesCached();
    }

    /**
     * Returns the dimensions of this elevation tile grid.
     *
     * @return An array of length {@code 2}, which provides the dimensions of this
     *         elevation tile grid: grid height (index {@code 0}) and grid width
     *         (index {@code 1}).
     */
    public synchronized int[] getGridDimensions() {
        int[] dimensions = new int[2];
        dimensions[0] = 0;
        dimensions[1] = 0;
        if (!isDisposed()) {
            dimensions[0] = gridHeight;
            dimensions[1] = gridWidth;
        }
        return dimensions;
    }

    @Override
    public ElevationTileGridView getView(Bounds bounds) throws ElevationGridException {
        // TODO: Update method to provide a view for the intersection of provided bounds
        // and grid bounds
        if (!gridBounds.contains(bounds)) {
            String message = "Bounds " + gridBounds.toString()
                    + " of this elevation tile grid do not contain the request view bounds " + bounds.toString();
            throw new ElevationGridException(message);
        }

        int idLat0 = (int) Math.floor(bounds.getMinLat());
        int idLon0 = (int) Math.floor(bounds.getMinLon());
        int idLat1 = Math.max(idLat0, (int) Math.ceil(bounds.getMaxLat()) - 1); // inclusive
        int idLon1 = Math.max(idLon0, (int) Math.ceil(bounds.getMaxLon()) - 1);

        int blockLatLength = idLat1 - idLat0 + 1;
        int blockLonLength = idLon1 - idLon0 + 1;
        if (blockLatLength < 1 || blockLonLength < 1) {
            String message = "SHOULD NOT HAPPEN: Bounds " + gridBounds.toString()
                    + " of this elevation tile grid do not contain the requested view bounds " + bounds.toString();
            throw new ElevationGridException(message);
        }

        int[] blockTilesGridIndices = new int[blockLatLength * blockLonLength];

        int gridLatIndex0 = idLat0 - gridIntLatSouth;
        int gridLonIndex0 = idLon0 - gridIntLonWest;

        for (int blockLatIndex = 0; blockLatIndex < blockLatLength; blockLatIndex++) {
            for (int blockLonIndex = 0; blockLonIndex < blockLonLength; blockLonIndex++) {
                int linearGridIndex = linearGridIndex(gridLatIndex0 + blockLatIndex, gridLonIndex0 + blockLonIndex);
                blockTilesGridIndices[blockLatIndex * blockLonLength + blockLonIndex] = linearGridIndex;
            }
        }

        // TODO: Implement clean solution
        int maxPossibleLatTileLength = SrtmTile.SRTM1_SAMPLES_PER_DEGREE;
        int maxPossibleLonTileLength = SrtmTile.SRTM1_SAMPLES_PER_DEGREE;

        return new LatLonElevationTileGridView(this, bounds, blockTilesGridIndices, blockLatLength, blockLonLength,
                idLat0, idLon0, maxPossibleLatTileLength, maxPossibleLonTileLength);
    }

    /**
     * Returns the overall bounds of the elevation tiles of this grid.
     *
     * @return The bounds of this elevation tile grid.
     */
    @Override
    public Bounds getBounds() {
        return gridBounds;
    }

    /**
     * Returns the elevation value from the nearest sample location.
     *
     * @param lat The geographical latitude where to retrieve the elevation.
     * @param lon The geographical longitude where to retrieve the elevation.
     * @return The retrieved elevation value.
     */
    public double getNearestSampleElevation(double lat, double lon) {
        Optional<LatLonElevationGridTile> tile = getTile(lat, lon);
        if (tile.isEmpty()) {
            return LatLonEle.NO_VALID_ELEVATION;
        }
        return tile.get().getNearestSampleElevation(lat, lon);
    }

    /**
     * Returns an elevation value via bilinear interpolation of the four nearest
     * sample locations.<br>
     * Falls back to {@link #getNearestSampleElevation(double, double)} if at least
     * one of the four elevation values is a no-data value because bilinear
     * interpolation does not provide a meaningful result in this case.
     *
     * @param lat The geographical latitude where to retrieve the elevation.
     * @param lon The geographical longitude where to retrieve the elevation.
     * @return The interpolated elevation value or the nearest elevation value in
     *         the fallback case.
     */
    public double getBilinearSampleElevation(double lat, double lon) {
        Optional<LatLonElevationGridTile> tile = getTile(lat, lon);
        if (tile.isEmpty()) {
            return LatLonEle.NO_VALID_ELEVATION;
        }
        // TODO: Does not consider adjacent tiles when sampling at tile edge
        return tile.get().getBilinearSampleElevation(lat, lon);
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
        // TODO: Clamping Does not work with bounds across 180th meridian
        // Bounds across 180th meridian: minLon > maxLon!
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
     * Returns the dimension (tiles in latidude direction x tiles in longitude
     * direction) of an elevation tile grid covering the specified bounds.
     *
     * @param bounds The bounds.
     * @return The dimension of a tile grid covering the bounds. {@code height}
     *         corresponds to the number of tiles in latitude direction.
     *         {@code with} corresponds to the number of tiles in longitude
     *         direction.
     */
    public static Dimension getGridDimension(Bounds bounds) {
        int[] intBounds = getGridIntBounds(bounds);
        int height = intBounds[2] - intBounds[0];
        int width = intBounds[3] - intBounds[1];
        return new Dimension(width, height);
    }

    /**
     * Checks whether this elevation tile grid is exactly suitable to cover the
     * provided bounds with elevation tiles. This is the case if this grid contains
     * elevation tiles to cover the bounds and, at the same time, it does not
     * contain unneeded elevation tiles.
     *
     * @param bounds The bounds for which to check whether this elevation tile grid
     *               matches them.
     * @return {@code true} if this elevation tile grid is neither too small nor too
     *         large for covering the provided bounds with elevation tiles.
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
     *         this grid and the spatial resolution of the tile corresponds to this
     *         grid's spatial resolution.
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
        // TODO: Replace by cleaner solution also working for DTED
        double latLonStep;
        if (resolution == LatLonElevationGridTile.SpatialResolution.ARC_SECOND_1) {
            latLonStep = SrtmTile.SRTM1_SAMPLE_INTERVAL;
        } else {
            latLonStep = SrtmTile.SRTM3_SAMPLE_INTERVAL;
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
     * Returns all tiles of this grid within the specified rectangular
     * latitude-longitude bounds.
     *
     * @param south The latitude of the southern edge of the bounds.
     * @param north The latitude of the northern edge of the bounds.
     * @param west  The longitude of the western edge of the bounds.
     * @param east  The longitude of the eastern edge of the bounds.
     * @return A list containing all tiles of this grid within the specified bounds.
     */
    public List<LatLonElevationGridTile> getTilesInBounds(double south, double north, double west, double east) {
        int lat0 = (int) Math.floor(south), lat1 = Math.max(lat0, (int) Math.ceil(north) - 1);
        int lon0 = (int) Math.floor(west), lon1 = Math.max(lon0, (int) Math.ceil(east) - 1);
        List<LatLonElevationGridTile> tiles = new ArrayList<>();
        for (int lat = lat0; lat <= lat1; lat++) {
            for (int lon = lon0; lon <= lon1; lon++) {
                Optional<LatLonElevationGridTile> tile = getTile(lat, lon);
                if (tile.isPresent()) {
                    tiles.add(tile.get());
                }
            }
        }
        return tiles;
    }

    /**
     * Blocks the calling thread until all elevation tiles for this grid have been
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
        List<LatLonElevationTileCacheEntry> cacheEntries = getCacheEntryList();
        if (cacheEntries == null) {
            return;
        }
        for (int gridLatIndex = 0; gridLatIndex < gridHeight; gridLatIndex++) {
            for (int gridLonIndex = 0; gridLonIndex < gridWidth; gridLonIndex++) {
                int linearIndex = linearGridIndex(gridLatIndex, gridLonIndex);
                LatLonElevationTileCacheEntry entry = cacheEntries.get(linearIndex);
                // Blocks until the tile is cached or caching is interrupted
                // May throw AsyncOperationException
                entry.waitUntilLoadingCompleted();
            }
        }
    }

    /**
     * Cancels incomplete tile loads that are not being used by another grid.
     */
    public void cancelPendingTileLoads() {
        List<LatLonElevationTileCacheEntry> entries = getCacheEntryList();
        if (entries == null) {
            return;
        }
        ArrayList<LatLonElevationTileCacheEntry> entrySnapshot;
        synchronized (entries) {
            entrySnapshot = new ArrayList<>(entries);
        }
        for (LatLonElevationTileCacheEntry entry : entrySnapshot) {
            if (!entry.isLoadingCompleted()) {
                elevationDataProvider.cancelElevationTileLoadingIfOnlyConsumer(entry, this);
            }
        }
    }

    /**
     * Replaces canceled cache entries with fresh entries, preserving tiles that
     * completed loading before cancellation.
     */
    public void restartCanceledTileLoads() {
        List<LatLonElevationTileCacheEntry> entries = getCacheEntryList();
        if (entries == null) {
            return;
        }
        for (int i = 0; i < entries.size(); i++) {
            LatLonElevationTileCacheEntry entry;
            synchronized (entries) {
                entry = entries.get(i);
            }
            if (entry.getStatus() == LatLonElevationTileCacheEntry.Status.LOADING_CANCELED) {
                LatLonElevationTileCacheEntry replacement = elevationDataProvider
                        .getElevationTileCacheEntryFor(entry.getId(), this);
                entry.removeTileConsumer(this);
                synchronized (entries) {
                    if (entries.get(i) == entry) {
                        entries.set(i, replacement);
                    }
                }
            }
        }
        areAllTilesCached();
    }

    /**
     * Returns whether all elevation tiles required to form this grid are available
     * and in memory.
     *
     * @return {@code true} if this grid is active and all elevation tiles required
     *         to form it are available and in memory.
     */
    public boolean areAllTilesCached() {
        if (!acquireLease()) {
            return false;
        }

        try {
            if (elevationTiles != null) {
                return true;
            }

            List<LatLonElevationTileCacheEntry> cacheEntries = getCacheEntryList();
            synchronized (cacheEntries) {
                for (int gridLatIndex = 0; gridLatIndex < gridHeight; gridLatIndex++) {
                    for (int gridLonIndex = 0; gridLonIndex < gridWidth; gridLonIndex++) {
                        int linearIndex = linearGridIndex(gridLatIndex, gridLonIndex);
                        LatLonElevationTileCacheEntry entry = cacheEntries.get(linearIndex);
                        // Note: "Done" does not necessarily mean that the tiles hold valid data
                        // However, we can deal with no-data tiles by treating them like big data voids
                        if (!entry.isLoadingCompleted()) {
                            return false;
                        }
                    }
                }
                return assembleGrid(cacheEntries);
            }
        } finally {
            releaseLease();
        }
    }

    private synchronized boolean assembleGrid(List<LatLonElevationTileCacheEntry> cacheEntries) {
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

                        int linearIndex = linearGridIndex(gridLatIndex, gridLonIndex);
                        // The futures are stored in the same linear order as the tiles
                        Optional<LatLonElevationGridTile> optionalTile = cacheEntries.get(linearIndex)
                                .getTileIfLoaded();
                        if (optionalTile.isEmpty()) {
                            return false;
                        }
                        LatLonElevationGridTile tile = optionalTile.get();
                        tiles[linearIndex] = tile;
                    }
                }
            }
            // Across 180th meridian
            else {
                for (int gridLat = gridIntLatSouth; gridLat < gridIntLatNorth; gridLat++) {
                    int gridLatIndex = gridLat - gridIntLatSouth;
                    for (int gridLon = gridIntLonWest; gridLon <= 179; gridLon++) {
                        int gridLonIndex = gridLon - gridIntLonWest;

                        int linearIndex = linearGridIndex(gridLatIndex, gridLonIndex);
                        // The futures are stored in the same linear order as the tiles
                        Optional<LatLonElevationGridTile> optionalTile = cacheEntries.get(linearIndex)
                                .getTileIfLoaded();
                        if (optionalTile.isEmpty()) {
                            return false;
                        }
                        LatLonElevationGridTile tile = optionalTile.get();
                        tiles[linearIndex] = tile;
                    }
                }
                for (int gridLat = gridIntLatSouth; gridLat < gridIntLatNorth; gridLat++) {
                    int gridLatIndex = gridLat - gridIntLatSouth;
                    for (int gridLon = -180; gridLon < gridIntLonEast; gridLon++) {
                        int gridLonIndex = 180 - gridIntLonWest + gridLon - gridIntLonEast;

                        int linearIndex = linearGridIndex(gridLatIndex, gridLonIndex);
                        // The futures are stored in the same linear order as the tiles
                        Optional<LatLonElevationGridTile> optionalTile = cacheEntries.get(linearIndex)
                                .getTileIfLoaded();
                        if (optionalTile.isEmpty()) {
                            return false;
                        }
                        LatLonElevationGridTile tile = optionalTile.get();
                        tiles[linearIndex] = tile;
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

    private int linearGridIndex(int gridLatIndex, int gridLonIndex) {
        return gridLatIndex * gridWidth + gridLonIndex;
    }

    /**
     * Retrieves an elevation tile from the grid based on its linear index in the
     * array holding all tiles of the grid.
     *
     * @param linearGridIndex The linear index.
     * @return An {@code Optional} holding the requested tile or being empty in case
     *         that the tile has not been cached yet.
     */
    protected Optional<LatLonElevationGridTile> getTileByGridIndex(int linearGridIndex) {
        if (elevationTiles == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(elevationTiles[linearGridIndex]);
    }

    /**
     * Retrieves an elevation tile from the grid based on its grid indices.
     *
     * @param gridLatIndex The grid index in latitude direction ({@code 0} = south).
     * @param gridLonIndex The grid index in longitude direction ({@code 0} = west).
     * @return An {@code Optional} holding the requested tile or being empty in case
     *         that the tile has not been cached yet.
     */
    protected Optional<LatLonElevationGridTile> getTileByIndex(int gridLatIndex, int gridLonIndex) {
        int linearGridIndex = linearGridIndex(gridLatIndex, gridLonIndex);
        return getTileByGridIndex(linearGridIndex);
    }

    /**
     * Returns the elevation tile which provides elevation data at the specified
     * coordinate.<br>
     * The tile lookup is performed with closed outer edges (northern edge, eastern
     * edge). Coordinates immediately on the outer edges are considered outside the
     * grid.
     *
     * @param lat The latitude of the coordinate.
     * @param lon The longitude of the coordinate.
     * @return An {@code Optional} holding the requested tile or {@code null} if the
     *         tile is not cached yet.
     */
    private Optional<LatLonElevationGridTile> getTile(double lat, double lon) {
        if (elevationTiles == null) {
            return Optional.empty();
        }

        // TODO: Check to prevent index out of bounds
        int intLat = (int) Math.floor(lat);
        int intLon = (int) Math.floor(lon);

        // closed outer edge: a coordinate exactly on the north/east border
        // of the grid belongs to the last tile in that direction
        if (intLat == gridIntLatNorth) {
            intLat = gridIntLatNorth - 1;
        }
        if (intLon == gridIntLonEast) {
            intLon = gridIntLonEast - 1;
        }

        int gridLatIndex = intLat - gridIntLatSouth;
        int gridLonIndex = intLon - gridIntLonWest;
        int linearIndex = linearGridIndex(gridLatIndex, gridLonIndex);
        return Optional.ofNullable(elevationTiles[linearIndex]);
    }

    /**
     * Returns a string with information on the bounds and dimensions of this
     * elevation tile grid.
     *
     * @return The info string.
     */
    public String getInfoString() {
        StringBuilder sb = new StringBuilder();
        sb.append("[").append(gridIntLatSouth).append(", ").append(gridIntLonWest).append(", ");
        sb.append(gridIntLatNorth).append(", ").append(gridIntLonEast).append("]; ");
        sb.append(gridHeight).append(" x ").append(gridWidth).append(" tiles; ");
        sb.append(this.getElevationDataConsumerCount()).append(" consumers");
        return sb.toString();
    }

    @Override
    public String toString() {
        return getName() + ": " + gridHeight + " x " + gridWidth + " for " + gridBounds.toString();
    }

    @Override
    public void elevationTileCached(LatLonElevationGridTile tile, LatLonElevationTileCacheEntry.Status status) {
        if (contains(tile)) {
            areAllTilesCached();
        }
    }

    @Override
    protected void onDispose() {
        elevationDataProvider.removeTileCacheListener(this);
    }
}
