package hhtznr.josm.plugins.elevation.data;

import java.awt.Point;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.geotools.api.referencing.operation.TransformException;
import org.openstreetmap.josm.data.Bounds;
import org.openstreetmap.josm.data.coor.ILatLon;
import org.openstreetmap.josm.gui.MainApplication;
import org.openstreetmap.josm.gui.MapFrame;
import org.openstreetmap.josm.gui.MapView;
import org.openstreetmap.josm.tools.Logging;

import hhtznr.josm.plugins.elevation.ElevationPreferences;
import hhtznr.josm.plugins.elevation.concurrent.AsyncOperationException;
import hhtznr.josm.plugins.elevation.data.coordinate.LatLonEle;
import hhtznr.josm.plugins.elevation.data.geotiff.GeoTiffElevationGrid;
import hhtznr.josm.plugins.elevation.data.geotiff.GeoTiffIndex;
import hhtznr.josm.plugins.elevation.data.geotiff.GeoTiffIndexListener;
import hhtznr.josm.plugins.elevation.data.tilegrid.ElevationTileGridView;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationGridTile;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationGridTile.Interpolation;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationGridTileId;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationTileCache;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationTileCacheEntry;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationTileCacheListener;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationTileConsumer;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationTileGrid;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationTileGridLease;
import hhtznr.josm.plugins.elevation.data.tilegrid.SingleLatLonElevationTileConsumer;
import hhtznr.josm.plugins.elevation.gui.layers.GeoTiffElevationLayer;
import hhtznr.josm.plugins.elevation.gui.layers.MapViewElevationDataConsumer;
import hhtznr.josm.plugins.elevation.gui.paintables.ContourLines;
import hhtznr.josm.plugins.elevation.gui.paintables.ElevationRaster;
import hhtznr.josm.plugins.elevation.gui.paintables.HillshadeImageTile;
import hhtznr.josm.plugins.elevation.gui.paintables.LowestAndHighestPoints;
import hhtznr.josm.plugins.elevation.gui.paintables.PendingElevationGridContourLines;

/**
 * Class {@code ElevationDataProvider} provides elevation tiles and elevation
 * data obtained from these tiles. The data is read from on-disk elevation data
 * files and cached in RAM. Optionally, missing SRTM files can be downloaded.
 *
 * @author Harald Hetzner
 */
public class ElevationDataProvider implements GeoTiffIndexListener, LatLonElevationTileCacheListener {

    /**
     * This elevation data provider's in-memory cache where elevation tiles read
     * from file are stored.
     */
    private final LatLonElevationTileCache tileCache;

    private final GeoTiffIndex geoTiffIndex;

    private final Set<LatLonElevationTileGrid> activeTileGrids = ConcurrentHashMap.newKeySet();

    private LatLonElevationGridTile.Interpolation eleInterpolation;

    private final LinkedList<ElevationDataProviderListener> elevationGridTileListeners = new LinkedList<>();
    private final LinkedList<GeoTiffElevationDataProviderListener> geotiffListeners = new LinkedList<>();

    /**
     * Creates a new elevation data provider based on preferences or defaults.
     */
    public ElevationDataProvider() {
        this(ElevationPreferences.getElevationDataSources(), ElevationPreferences.getElevationTileCacheSizeLimit(),
                ElevationPreferences.getSpatialResolution(), ElevationPreferences.getElevationInterpolation(),
                ElevationPreferences.getGeoTiffIndexDirectory(),
                ElevationPreferences.getGeoTiffIndexDirectoryRecursive());
    }

    /**
     * Creates a new elevation data provider.
     *
     * @param elevationDataSources      A list of data sources from which to obtain
     *                                  elevation data.
     * @param ramCacheMaxSize           The maximum size of the in-memory elevation
     *                                  tile cache in MiB.
     * @param resolution                The spatial resolution of the elevation grid
     *                                  tiles.
     * @param eleInterpolation          The type of elevation interpolation.
     * @param geoTiffDirectory          The directory from which to read the GeoTIFF
     *                                  files.
     * @param geoTiffDirectoryRecursive If {@code true}, the GeoTIFF directory and
     *                                  its subdirectories are traversed recursively
     *                                  searching for GeoTIFF files.
     */
    public ElevationDataProvider(List<ElevationDataSource> elevationDataSources, int ramCacheMaxSize,
            LatLonElevationGridTile.SpatialResolution resolution,
            LatLonElevationGridTile.Interpolation eleInterpolation, Path geoTiffDirectory,
            boolean geoTiffDirectoryRecursive) {
        tileCache = new LatLonElevationTileCache(elevationDataSources, ramCacheMaxSize);
        tileCache.addElevationTileCacheListener(this);
        setSpatialResolution(resolution);
        this.eleInterpolation = eleInterpolation;

        Path indexCacheFile = ElevationPreferences.GEOTIFF_INDEX_CACHE_FILE;
        geoTiffIndex = new GeoTiffIndex(geoTiffDirectory, geoTiffDirectoryRecursive, indexCacheFile, this);
    }

    /**
     * Returns a copy of the list of active elevation tile grids.
     *
     * @return The active elevation tile grids at the time of requesting them.
     */
    public Set<LatLonElevationTileGrid> getActiveElevationTileGrids() {
        Set<LatLonElevationTileGrid> grids = new HashSet<LatLonElevationTileGrid>();
        grids.addAll(activeTileGrids);
        return grids;
    }

    /**
     * Returns an info string on current cache utilization.
     *
     * @return An info string on current cache utilization: Number of cached tiles,
     *         cache size and maximum cache size.
     */
    public String getTileCacheInfo() {
        return tileCache.getInfo();
    }

    /**
     * Adds a listener to this elevation data provider's elevation tile cache. The
     * listener will be informed whenever a valid elevation tile is cached.
     *
     * @param listener The listener to add.
     */
    public void addTileCacheListener(LatLonElevationTileCacheListener listener) {
        tileCache.addElevationTileCacheListener(listener);
    }

    /**
     * Removes a listener to this elevation data provider's elevation tile cache.
     *
     * @param listener The listener to remove.
     */
    public void removeTileCacheListener(LatLonElevationTileCacheListener listener) {
        tileCache.removeElevationTileCacheListener(listener);
    }

    /**
     * Returns a map that provides information on the currently cached elevation
     * tiles. The tiles are ordered by their name.
     *
     * @return A map providing information on the currently cached elevation tiles:
     *         Tile IDs, type, status, size and source.
     */
    public Map<String, String> getCachedTilesInfo() {
        return tileCache.getCachedTilesInfo();
    }

    /**
     * Returns the list of elevation data sources.
     *
     * @return The list of elevation data sources.
     */
    public List<ElevationDataSource> getElevationDataSources() {
        return tileCache.getElevationDataSources();
    }

    /**
     * Returns the spatial resolution of the elevation data of this elevation file
     * provider.
     *
     * @return The spatial resolution.
     */
    public LatLonElevationGridTile.SpatialResolution getSpatialResolution() {
        return tileCache.getSpatialResolution();
    }

    /**
     * Sets the spatial resolution and sets the elevation data sources accordingly.
     * If the resolution is not equal to the current resolution, flushes the tile
     * grid cache and sets the current elevation tile grid to {@code null} to
     * enforce that it will be regenerated upon the next elevation query or
     * elevation layer paint operation.
     *
     * @param resolution The spatial resolution to set.
     */
    public boolean setSpatialResolution(LatLonElevationGridTile.SpatialResolution resolution) {
        synchronized (activeTileGrids) {
            LatLonElevationGridTile.SpatialResolution oldResolution = getSpatialResolution();
            // Only sets the type of the new type is not equal to the old type
            if (tileCache.setSpatialResolution(resolution)) {
                activeTileGrids.clear();
                synchronized (elevationGridTileListeners) {
                    for (ElevationDataProviderListener listener : elevationGridTileListeners) {
                        listener.spatialResolutionChanged(oldResolution, resolution);
                    }
                }
                return true;
            }
            return false;
        }
    }

    /**
     * Returns the type of elevation interpolation.
     *
     * @return The type of elevation interpolation.
     */
    public LatLonElevationGridTile.Interpolation getElevationInterpolation() {
        return eleInterpolation;
    }

    /**
     * Sets the type of elevation interpolation.
     *
     * @param eleInterpolation The type of elevation interpolation to set.
     */
    public void setElevationInterpolation(LatLonElevationGridTile.Interpolation eleInterpolation) {
        this.eleInterpolation = eleInterpolation;
    }

    /**
     * Returns the elevation at the given location immediately, if an appropriate
     * elevation data file is available and the data is already loaded into memory.
     * Otherwise, a {@link LatLonEle} with elevation set to
     * {@link LatLonEle#NO_VALID_ELEVATION} is returned. If interpolation is
     * disabled, the raster location that is closest to the provided location and
     * the corresponding elevation is returned. Otherwise, the elevation is
     * interpolated for the provided location.
     *
     * @param latLon The coordinate where the elevation is of interest.
     * @return The coordinate (interpolation enabled) or the closest raster
     *         coordinate (interpolation disabled) and the corresponding elevation.
     */
    public LatLonEle getLatLonEleNoWait(ILatLon latLon) {
        LatLonElevationGridTileId tileId = LatLonElevationGridTileId.fromCoordinates(latLon);
        Optional<LatLonElevationGridTile> optionalTile = tileCache.getTileIfPresent(tileId);
        return optionalTile.map(elevationTile -> elevationTile.getLatLonEle(latLon, eleInterpolation))
                .orElse(new LatLonEle(latLon));
    }

    /**
     * Returns the elevation at the given location immediately, if an appropriate
     * elevation data file is available and the data is already loaded into memory.
     * Otherwise, waits until data is available. If interpolation is disabled, the
     * raster location that is closest to the provided location and the
     * corresponding elevation is returned. Otherwise, the elevation is interpolated
     * for the provided location.
     *
     * @param latLon The coordinates, where elevation should be retrieved.
     * @return The coordinate (interpolation enabled) or the closest raster
     *         coordinate (interpolation disabled) and the corresponding elevation.
     * @throws AsyncOperationException if the {@code CompletableFuture} was
     *                                 completed exceptionally or canceled
     * @throws InterruptedException    if the thread was interrupted.
     */
    public LatLonEle getLatLonEleOrWait(ILatLon latLon) throws AsyncOperationException, InterruptedException {
        // Calls ElevationDataProvider.getTileCacheEntryFor()
        // May throw CancellationException
        SingleLatLonElevationTileConsumer tileConsumer = new SingleLatLonElevationTileConsumer(this, latLon);

        LatLonElevationTileCacheEntry entry = tileConsumer.getCacheEntry();
        try {
            // may throw CancellationException, ExecutionException and InterruptedException
            LatLonElevationGridTile tile = entry.getTileOrWait();
            return tile.getLatLonEle(latLon, eleInterpolation);
        } finally {
            tileConsumer.considerDispose();
        }
    }

    /**
     * Returns the elevation at the specified location if it can be obtained from a
     * currently visible GeoTIFF layer.
     *
     * @param mapFrame A map frame from which the applicable view bounds shall be
     *                 retrieved or {@code null} if the default map frame from the
     *                 main application shall be used.
     * @param latLon   The coordinates, where elevation should be retrieved.
     * @return The provided coordinate, supplemented by an elevation value from a
     *         visible GeoTIFF layer, if an elevation value could be retrieved.
     */
    public LatLonEle getElevationFromVisibleGeoTiffLayers(MapFrame mapFrame, ILatLon latLon) {
        if (mapFrame == null) {
            mapFrame = MainApplication.getMap();
            if (mapFrame == null) {
                return new LatLonEle(latLon);
            }
        }

        List<GeoTiffElevationLayer> geoTiffLayers = GeoTiffElevationLayer.getGeoTiffLayers();
        OptionalDouble elevation = OptionalDouble.empty();
        GeoTiffElevationGrid elevationGrid = null;
        for (GeoTiffElevationLayer layer : geoTiffLayers) {
            // Only consider layers which are currently visible
            if (!layer.isVisible()) {
                continue;
            }
            elevationGrid = layer.getGeoTiffElevationGrid();
            if (elevationGrid == null) {
                continue;
            }
            Bounds mapViewBounds = mapFrame.mapView.getLatLonBounds(mapFrame.mapView.getBounds());
            if (elevationGrid.getBounds().intersects(mapViewBounds)) {
                try {
                    if (eleInterpolation == Interpolation.NONE) {
                        elevation = elevationGrid.getNearestSampleElevation(latLon);
                    } else {
                        elevation = elevationGrid.getBilinearSampleElevation(latLon);
                    }
                    if (!elevation.isEmpty() && LatLonEle.isValidEle(elevation.getAsDouble())) {
                        return new LatLonEle(latLon, elevation.getAsDouble());
                    }
                } catch (TransformException e) {
                    continue;
                }
            }
        }
        return new LatLonEle(latLon);
    }

    /**
     * Returns an elevation tile grid covering the specified bounds. If possible, a
     * grid matching the bounds, which is already used by other consumers, is
     * returned. <br>
     * Note: An {@link ElevationDataConsumer} needs to register itself to the
     * returned grid. This method creates a new {@link DummyElevationDataConsumer},
     * which registers itself with the grid. This protects the
     * {@link LatLonElevationTileGrid} from preliminary disposal. As soon as an
     * {@link ElevationDataConsumer} is added to the grid, it will remove the
     * {@link DummyElevationDataConsumer}. The code receiving the returned
     * {@link LatLonElevationTileGrid} needs to call
     * {@link LatLonElevationTileGrid#release()} if no real consumer is added in
     * order to remove the {@link DummyElevationDataConsumer} permitting disposal of
     * the grid.
     *
     * This method should only be used direcly if
     * {@link #getGridMatchingLease(Bounds)} cannot be used, e.g. when passing this
     * method in a constructor to its superclass constructor.
     *
     * @param bounds The bounds.
     * @return An elevation tile grid covering the bounds, but not bigger than
     *         needed.
     * @throws AsyncOperationException if the {@code CompletableFuture} was
     *                                 completed exceptionally or canceled or the
     *                                 thread was interrupted.
     */
    public synchronized LatLonElevationTileGrid getGridMatching(Bounds bounds) throws AsyncOperationException {
        synchronized (activeTileGrids) {
            Iterator<LatLonElevationTileGrid> iterator = activeTileGrids.iterator();
            while (iterator.hasNext()) {
                LatLonElevationTileGrid nextGrid = iterator.next();
                // Creating a dummy consumer for the grid ensures that it is not disposed before
                // the actual consumer has been added
                if (nextGrid.matchesGridBounds(bounds)) {
                    try {
                        new DummyElevationDataConsumer(nextGrid);
                        return nextGrid;
                    } catch (IllegalStateException e) {
                        if (!nextGrid.isDisposed()) {
                            throw e;
                        }
                        activeTileGrids.remove(nextGrid);
                    }
                }
            }
            // May throw AsyncOperationException
            // The new tile grid will protect itself from preliminary disposal by creating a
            // dummy consumer
            LatLonElevationTileGrid tileGrid = new LatLonElevationTileGrid(this, bounds);
            activeTileGrids.add(tileGrid);
            return tileGrid;
        }
    }

    /**
     * Returns a temporary lease of an elevation tile grid covering the specified
     * bounds and which must be closed. Closing the temporary lease should prefe
     *
     * @param bounds The bounds.
     * @return A temporary elevation tile grid covering the specified bounds.
     * @throws AsyncOperationException if the {@code CompletableFuture} was
     *                                 completed exceptionally or canceled or the
     *                                 thread was interrupted.
     */
    public LatLonElevationTileGridLease getGridMatchingLease(Bounds bounds) throws AsyncOperationException {
        synchronized (activeTileGrids) {
            Iterator<LatLonElevationTileGrid> iterator = activeTileGrids.iterator();
            while (iterator.hasNext()) {
                LatLonElevationTileGrid nextGrid = iterator.next();
                if (nextGrid.matchesGridBounds(bounds)) {
                    try {
                        return new LatLonElevationTileGridLease(nextGrid);
                    } catch (IllegalStateException e) {
                        if (!nextGrid.isDisposed()) {
                            throw e;
                        }
                        activeTileGrids.remove(nextGrid);
                    }
                }
            }

            // The constructor's dummy consumer protects the new grid until its lease
            // has been acquired.
            LatLonElevationTileGrid tileGrid = new LatLonElevationTileGrid(this, bounds);
            activeTileGrids.add(tileGrid);
            LatLonElevationTileGridLease lease = new LatLonElevationTileGridLease(tileGrid);
            tileGrid.release();
            return lease;
        }
    }

    /**
     * Returns an object with two lists providing the coordinate points from the
     * elevation raster, which have the lowest and highest elevation within the
     * given map bounds, respectively.
     *
     * @param bounds The bounds in latitude-longitude coordinate space.
     * @return An object with two lists providing the coordinate points with the
     *         lowest and highest elevation within the given bounds. {@code null} is
     *         returned if not all elevation tiles are cached yet.
     */
    public LowestAndHighestPoints getLowestAndHighestPoints(Bounds bounds) {
        try (LatLonElevationTileGridLease lease = getGridMatchingLease(bounds)) {
            LatLonElevationTileGrid tileGrid = lease.getTileGrid();
            LowestAndHighestPoints points = tileGrid.getView(bounds).getLowestAndHighestPoints();
            return points;
        } catch (AsyncOperationException | ElevationGridException e) {
            Logging.error("Elevation: Cannot create lowest and highest points: " + e.toString());
            return null;
        }
    }

    /**
     * Returns all raster coordinates and the associated elevation values within the
     * bounds. If this method does not return {@code null}, the raster coordinates
     * will always cover the bounds. However, the method may return a larger raster
     * as is needed.
     *
     * @param bounds The bounds in latitude-longitude coordinate space.
     * @return A list with raster coordinates and associated elevation values or
     *         {@code null} if insufficient cached elevation data is available.
     */
    public ElevationRaster getElevationRaster(Bounds bounds) {
        try (LatLonElevationTileGridLease lease = getGridMatchingLease(bounds)) {
            LatLonElevationTileGrid tileGrid = lease.getTileGrid();
            ElevationRaster raster = tileGrid.getView(bounds).getElevationRaster();
            return raster;
        } catch (AsyncOperationException | ElevationGridException e) {
            Logging.error("Elevation: Cannot create elevation raster: " + e.toString());
            return null;
        }
    }

    /**
     * Returns a task, which can be executed to compute elevation contour lines and
     * retrieve a future for obtaining the contour line result.
     *
     * @param mapView              The map view used to determine the ratio of grid
     *                             points to screen pixels to decide the appropriate
     *                             grid step for computing the contour lines.
     * @param bounds               The bounds in latitude-longitude coordinate
     *                             space.
     * @param isostep              Step between adjacent elevation contour lines.
     * @param lowerCutoffElevation The elevation value below which contour lines
     *                             will not be drawn.
     * @param upperCutoffElevation The elevation value above which contour lines
     *                             will not be drawn.
     * @param repaintTask          A task executed after successful computation of
     *                             the contour lines. This task should be used to
     *                             initiate a repaint of the map view.
     * @return A contour line computation task from which the contour lines can be
     *         retrieved as soon as these have been computed and which executed the
     *         repaint task upon successful computation.
     * @throws AsyncOperationException if it should not be possible to obtain an
     *                                 elevation tile grid lease.
     * @throws ElevationGridException  if it was not possible to retrieve a view for
     *                                 the used bounds from the used elevation tile
     *                                 grid (theoretical case).
     */
    public PendingElevationGridContourLines getPendingElevationGridContourLines(MapView mapView, Bounds bounds,
            int isostep, int lowerCutoffElevation, int upperCutoffElevation, Runnable repaintTask)
            throws AsyncOperationException, ElevationGridException {
        Bounds renderingBounds = LatLonElevationTileGrid.getRenderingBoundsScaledByRasterStep(bounds,
                ContourLines.BOUNDS_SCALE_RASTER_STEP, getSpatialResolution());
        // getGridMatchingLease() may throw AsyncOperationException
        try (LatLonElevationTileGridLease lease = getGridMatchingLease(renderingBounds)) {
            LatLonElevationTileGrid tileGrid = lease.getTileGrid();
            // May throw ElevationGridException
            ElevationTileGridView gridView = tileGrid.getView(renderingBounds);

            Point requestP1 = mapView.getPoint(bounds.getMin());
            Point requestP2 = mapView.getPoint(bounds.getMax());
            int requestPixelWidth = Math.abs(requestP2.x - requestP1.x);
            int requestPixelHeight = Math.abs(requestP2.y - requestP1.y);

            Bounds gridViewBounds = gridView.getBounds();
            Point p1 = mapView.getPoint(gridViewBounds.getMin());
            Point p2 = mapView.getPoint(gridViewBounds.getMax());
            int gridViewPixelWidth = Math.abs(p2.x - p1.x);
            int gridViewPixelHeight = Math.abs(p2.y - p1.y);

            PendingElevationGridContourLines pendingContourLines = new PendingElevationGridContourLines(tileGrid,
                    bounds, renderingBounds, requestPixelWidth, requestPixelHeight, gridViewPixelWidth,
                    gridViewPixelHeight, isostep, lowerCutoffElevation, upperCutoffElevation, repaintTask);
            return pendingContourLines;
        }
    }

    /**
     * Returns a buffered image with the computed hillshade ARGB values for the
     * elevation values within the given bounds. If this method does not return
     * {@code null}, the hillshade image will always cover the bounds. However, the
     * method may return an image for a larger area as needed.
     *
     * @param bounds        The bounds in latitude-longitude coordinate space.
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
     * @return An image with the computed hillshade values or {@code null} if no
     *         suitable elevation data is cached to compute the hillshades.
     * @throws AsyncOperationException if an exception occured during asynchronous
     *                                 computation of the hillshade image.
     * @throws InterruptedException    if computation of the hillshade image was
     *                                 interrupted.
     */
    public HillshadeImageTile getHillshadeImageTile(Bounds bounds, double altitudeDeg, double azimuthDeg,
            boolean withPerimeter) throws AsyncOperationException, InterruptedException {
        Bounds renderingBounds = LatLonElevationTileGrid.getRenderingBoundsScaledByRasterStep(bounds,
                ContourLines.BOUNDS_SCALE_RASTER_STEP, getSpatialResolution());
        try (LatLonElevationTileGridLease lease = getGridMatchingLease(renderingBounds)) {
            LatLonElevationTileGrid tileGrid = lease.getTileGrid();
            HillshadeImageTile hillshade = tileGrid.getView(renderingBounds).getHillshadeImageTile(altitudeDeg,
                    azimuthDeg, withPerimeter);
            return hillshade;
        } catch (ElevationGridException e) {
            Logging.error("Elevation: Cannot create hillshade: " + e.toString());
            return null;
        }
    }

    /**
     * Returns a new map view elevation data consumer. This special elevation data
     * consumer is used to ensure that elevation tiles covering the map view are
     * loaded into memory. This ensures that elevation data is available for e.g.
     * the local elevation label to be operational.
     *
     * @param mapFrame              The map frame to which the map view elevation
     *                              data consumer is bound.
     * @param switchOffMapDimension The maximum size of the map in the greater of
     *                              both dimensions, for which, if exceeded, reading
     *                              of elevation data shall be switched off to avoid
     *                              high CPU and memory usage.
     * @return The map view elevation ata consumer.
     * @throws AsyncOperationException if the {@code CompletableFuture} was
     *                                 completed exceptionally or canceled or the
     *                                 thread was interrupted.
     */
    public MapViewElevationDataConsumer getMapViewElevationDataConsumer(MapFrame mapFrame, double switchOffMapDimension)
            throws AsyncOperationException {
        return new MapViewElevationDataConsumer(mapFrame, this, switchOffMapDimension);
    }

    /**
     * Sets the maximum cache size to a new value and cleans the cache if required
     * to adopt to the new size limit.
     *
     * @param limit The maximum size of the cache in MiB.
     */
    public synchronized void setCacheSizeLimit(int limit) {
        tileCache.setCacheSizeLimit(limit);
    }

    /**
     * Cleans the elevation tile cache if the maximum cache size is currently
     * exceeded.
     */
    public synchronized void cleanCache() {
        tileCache.clean();
    }

    /**
     * Caches all elevation tiles required to cover the bounds described by the
     * specified coordinates.
     *
     * @param latSouth The southern most latitude of the bounds.
     * @param lonWest  The western most longitude of the bounds.
     * @param latNorth The northern most latitude of the bounds.
     * @param lonEast  The eastern most latitude of the bounds.
     * @param consumer The elevation tile consumer for which the tiles are to be
     *                 cached.
     */
    private void cacheElevationTiles(double latSouth, double lonWest, double latNorth, double lonEast,
            LatLonElevationTileConsumer consumer) {
        int intLatSouth = (int) Math.floor(latSouth);
        int intLonWest = (int) Math.floor(lonWest);
        int intLatNorth = (int) Math.floor(latNorth);
        int intLonEast = (int) Math.floor(lonEast);
        tileCache.cacheElevationTiles(intLatSouth, intLonWest, intLatNorth, intLonEast, consumer);
    }

    /**
     * Caches all elevation tiles required to cover the specified bounds.
     *
     * @param bounds   The map bounds.
     * @param consumer The elevation tile consumer for which the tiles are to be
     *                 cached.
     */
    public void cacheElevationTiles(Bounds bounds, LatLonElevationTileConsumer consumer) {
        double latSouth = bounds.getMinLat();
        double lonWest = bounds.getMinLon();
        double latNorth = bounds.getMaxLat();
        double lonEast = bounds.getMaxLon();
        cacheElevationTiles(latSouth, lonWest, latNorth, lonEast, consumer);
    }

    /**
     * Returns the elevation tile with the respective ID as soon as it has been
     * cached. Caching can involve downloading. Blocks the executing thread for as
     * long as it takes and as long as loading is not interrupted.
     *
     * @param tileId   The ID of the elevation tile to retrieve.
     * @param consumer The elevation tile consumer for which the tiles are to be
     *                 cached.
     * @return The elevation tile as a valid tile with data if the tile exists and
     *         the data is valid or otherwise as an invalid tile without data.
     * @throws AsyncOperationException if the {@code CompletableFuture} was
     *                                 completed exceptionally or canceled.
     * @throws InterruptedException    if the thread was interrupted.
     */
    public LatLonElevationGridTile getElevationTileOrWait(LatLonElevationGridTileId tileId,
            LatLonElevationTileConsumer consumer) throws AsyncOperationException, InterruptedException {
        return tileCache.getTileOrWait(tileId, consumer);
    }

    /**
     * Returns the elevation tile with the respective ID or being empty if the tile
     * is not cached (or cannot be cached, e.g. because it does not exist).
     *
     * @param tileId The ID of the elevation tile to retrieve.
     * @return An {@code Optional} holding the elevation tile or being empty.
     */
    public Optional<LatLonElevationGridTile> getElevationTileIfPresent(LatLonElevationGridTileId tileId) {
        return tileCache.getTileIfPresent(tileId);
    }

    /**
     * Returns an elevation tile cache entry enabling access to the requested
     * elevation tile as soon as it is loaded. Asynchronously loads the elevation
     * tile if it is not cached yet. Registers the provided elevation tile consumer
     * with the cache entry. This ensures that the cache entry is not cleaned up as
     * long as the consumer is registered.
     *
     * @param tileId   The generic ID of the elevation tile to retrieve.
     * @param consumer The elevation tile consumer for which the tiles are to be
     *                 cached.
     * @return An elevation tile cache entry that enables access to the elevation
     *         tile as soon as it is loaded.
     */
    public LatLonElevationTileCacheEntry getElevationTileCacheEntryFor(LatLonElevationGridTileId tileId,
            LatLonElevationTileConsumer consumer) {
        return tileCache.getTileCacheEntryFor(tileId, consumer);
    }

    /**
     * Cancels loading of a tile if the specified consumer is its only consumer.
     *
     * @param entry    The cache entry to cancel.
     * @param consumer The consumer requesting cancellation.
     * @return {@code true} if loading was canceled.
     */
    public boolean cancelElevationTileLoadingIfOnlyConsumer(LatLonElevationTileCacheEntry entry,
            LatLonElevationTileConsumer consumer) {
        return tileCache.cancelLoadingIfOnlyConsumer(entry, consumer);
    }

    /**
     * Returns the {@link GeoTiffIndex}, which allows to query which GeoTIFF images
     * are know to be located within specified bounds.
     *
     * @return The GeoTIFF index.
     */
    public GeoTiffIndex getGeoTiffIndex() {
        return geoTiffIndex;
    }

    /**
     * Adds an elevation data provider listener to this elevation data provider. All
     * listeners are informed if elevation data for a particular elevation tile is
     * available.
     *
     * @param listener The listener to add.
     */
    public void addElevationDataProviderListener(ElevationDataProviderListener listener) {
        synchronized (elevationGridTileListeners) {
            if (!elevationGridTileListeners.contains(listener)) {
                elevationGridTileListeners.add(listener);
            }
        }
    }

    /**
     * Removes an elevation elevation data provider listener from this elevation
     * data provider.
     *
     * @param listener The listener to be removed.
     */
    public void removeElevationDataProviderListener(ElevationDataProviderListener listener) {
        synchronized (elevationGridTileListeners) {
            elevationGridTileListeners.remove(listener);
        }
    }

    /**
     * Adds a GeoTIFF elevation data provider listener to this elevation data
     * provider. All listeners are informed if elevation data for a particular
     * GeoTIFF tile is available.
     *
     * @param listener The listener to add.
     */
    public void addGeoTiffElevationDataProviderListener(GeoTiffElevationDataProviderListener listener) {
        synchronized (geotiffListeners) {
            if (!geotiffListeners.contains(listener)) {
                geotiffListeners.add(listener);
            }
        }
    }

    /**
     * Removes a GeoTIFF elevation data provider listener from this elevation data
     * provider.
     *
     * @param listener The listener to be removed.
     */
    public void removeGeoTiffElevationDataProviderListener(GeoTiffElevationDataProviderListener listener) {
        synchronized (geotiffListeners) {
            geotiffListeners.remove(listener);
        }
    }

    @Override
    public void elevationTileCached(LatLonElevationGridTile tile, LatLonElevationTileCacheEntry.Status status) {
        // Check if all elevation tiles of most recently requested tile grid are cached
        // If so, inform listeners
        synchronized (activeTileGrids) {
            for (LatLonElevationTileGrid tileGrid : activeTileGrids) {
                if (!tileGrid.isDisposed() && tileGrid.contains(tile) && tileGrid.areAllTilesCached()) {
                    synchronized (elevationGridTileListeners) {
                        for (ElevationDataProviderListener listener : elevationGridTileListeners) {
                            listener.elevationDataAvailable(tileGrid);
                        }
                    }
                }
            }
        }
    }

    @Override
    public void geoTiffIndexUpdated() {
        synchronized (geotiffListeners) {
            for (GeoTiffElevationDataProviderListener listener : geotiffListeners) {
                listener.geoTiffIndexUpdated();
            }
        }
    }

    /**
     * Removes the specified elevation tile consumer from all elevation tile cache
     * entries from which it is consuming tiles.
     *
     * @param consumer The elevation tile consumer to remove.
     */
    public void removeElevationTileConsumer(LatLonElevationTileConsumer consumer) {
        synchronized (consumer) {
            if (consumer instanceof LatLonElevationTileGrid) {
                LatLonElevationTileGrid tileGrid = (LatLonElevationTileGrid) consumer;
                activeTileGrids.remove(tileGrid);
            }
            synchronized (tileCache) {
                List<LatLonElevationTileCacheEntry> cacheEntries = consumer.getCacheEntryList();
                synchronized (cacheEntries) {
                    for (LatLonElevationTileCacheEntry entry : cacheEntries) {
                        tileCache.removeElevationTileConsumer(entry, consumer);
                    }
                }
            }
        }
    }
}
