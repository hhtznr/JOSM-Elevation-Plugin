package hhtznr.josm.plugins.elevation.data.tilegrid;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.openstreetmap.josm.tools.Logging;

import hhtznr.josm.plugins.elevation.ElevationPreferences;
import hhtznr.josm.plugins.elevation.concurrent.AsyncOperationException;
import hhtznr.josm.plugins.elevation.data.ElevationDataSource;

/**
 * In-memory cache for elevation tiles which can be limited in size. If the
 * cache size is limited, the last recently tiles will be removed if new tiles
 * are added exceeding the cache size.
 *
 * @author Harald Hetzner
 */
public class LatLonElevationTileCache {

    private final ConcurrentHashMap<LatLonElevationGridTileId, LatLonElevationTileCacheEntry> cache = new ConcurrentHashMap<>();

    private final Object previousTileLock = new Object();
    private LatLonElevationGridTile previousTile = null;

    private LatLonElevationGridTile.SpatialResolution spatialResolution;

    /**
     * Current size of the cache in bytes.
     */
    private int cacheSize = 0;

    /**
     * Maximum size of the cache in bytes.
     */
    private int cacheSizeLimit;

    private final CopyOnWriteArrayList<LatLonElevationTileCacheListener> listeners = new CopyOnWriteArrayList<>();

    private boolean earthdataAutoDownloadEnabled = false;

    // TODO: Consider relocating / per-source download executor?
    protected static ExecutorService fileDownloadExecutor = Executors.newFixedThreadPool(2);

    private final Object elevationDataSourcesLock = new Object();
    private List<ElevationDataSource> elevationDataSources;

    /**
     * Creates a new cache for elevation tiles forming a continuous grid.
     *
     * @param elevationDataSources The list of sources from which elevation data can
     *                             be obtained. The list must contain at least one
     *                             source. All sources must have the same type.
     * @param cacheSizeLimit       The maximum size of the cache in MiB.
     */
    public LatLonElevationTileCache(List<ElevationDataSource> elevationDataSources, int cacheSizeLimit) {
        if (elevationDataSources == null) {
            throw new NullPointerException("The list of elevation data sources cannot be null");
        }

        if (elevationDataSources.isEmpty()) {
            throw new IllegalArgumentException("The list of elevation data sources cannot be empty.");
        }

        spatialResolution = elevationDataSources.get(0).getSpatialResolution();
        if (elevationDataSources.size() > 1) {
            for (int i = 1; i < elevationDataSources.size(); i++) {
                LatLonElevationGridTile.SpatialResolution resolution = elevationDataSources.get(i)
                        .getSpatialResolution();
                if (spatialResolution != resolution) {
                    throw new IllegalArgumentException(
                            "The list of elevation data sources cannot contain diferent spatial resolutions: "
                                    + spatialResolution.toString() + " and " + resolution.toString());
                }
            }
        }
        this.elevationDataSources = elevationDataSources;

        setCacheSizeLimit(cacheSizeLimit);
    }

    /**
     * Returns the list of elevation data sources.
     *
     * @return The list of elevation data sources.
     */
    public List<ElevationDataSource> getElevationDataSources() {
        return elevationDataSources;
    }

    /**
     * Returns the spatial resolution of the cached tiles.
     *
     * @return The spatial resolution.
     */
    public LatLonElevationGridTile.SpatialResolution getSpatialResolution() {
        return spatialResolution;
    }

    /**
     * Sets the specified spatial resolution and sets the elevation data sources
     * accordingly. If the resolution is not equal to the current resolution,
     * flushes the tile grid cache and sets the current elevation tile grid to
     * {@code null} to enforce that it will be regenerated upon the next elevation
     * query or elevation layer paint operation.
     *
     * @param resolution The spatial resolution to set.
     * @return {@code true} if the resolution was changed, {@code false} the
     *         resolution was already set.
     */
    public boolean setSpatialResolution(LatLonElevationGridTile.SpatialResolution resolution) {
        if (spatialResolution == resolution) {
            return false;
        }

        // Set the elevation data sources according to the spatial resolution
        synchronized (elevationDataSourcesLock) {
            if (resolution == LatLonElevationGridTile.SpatialResolution.ARC_SECOND_1) {
                // TODO: Update field name
                elevationDataSources = ElevationPreferences.ELEVATION_DATA_SOURCES_ARC_SECOND_1;
            } else {
                // TODO: Update field name
                elevationDataSources = ElevationPreferences.ELEVATION_DATA_SOURCES_ARC_SECOND_3;
            }
            spatialResolution = resolution;
            flush();
            return true;
        }
    }

    /**
     * Returns an info string on current cache utilization.
     *
     * @return An info string on current cache utilization: Number of cached tiles,
     *         cache size and maximum cache size.
     */
    public synchronized String getInfo() {
        String info = "";
        int numberOfTiles = cache.size();
        info += numberOfTiles + (numberOfTiles == 1 ? " tile, " : " tiles, ");
        info += getSizeString(cacheSize) + " of max. ";
        info += getSizeString(cacheSizeLimit);
        return info;
    }

    /**
     * Returns a map that provides information on the currently cached elevation
     * tiles. The tiles are ordered by their name.
     *
     * @return A map providing information on the currently cached elevation tiles:
     *         Tile IDs, type, status, size and source.
     */
    public synchronized Map<String, String> getCachedTilesInfo() {
        Map<String, String> tileInfo = new TreeMap<>();
        synchronized (cache) {
            for (Entry<LatLonElevationGridTileId, LatLonElevationTileCacheEntry> entry : cache.entrySet()) {
                LatLonElevationTileCacheEntry cacheEntry = entry.getValue();
                Optional<LatLonElevationGridTile> optionalTile = cacheEntry.getTileIfLoaded();
                if (optionalTile.isPresent()) {
                    LatLonElevationGridTile tile = optionalTile.get();
                    synchronized (cacheEntry) {
                        String info = "Type: " + tile.getType().toString();
                        info += ", status: " + cacheEntry.getStatus().toString();
                        info += ", size: " + getSizeString(tile.getDataSize());
                        info += ", source: " + (tile.getDataSource() == null ? "none" : tile.getDataSource().getName());
                        tileInfo.put("Elevation tile " + tile.getIdString(), info);
                    }
                }
            }
        }
        return tileInfo;
    }

    /**
     * Sets the maximum cache size to a new value and cleans the cache if required
     * to adopt to the new size limit.
     *
     * @param limit The maximum size of the cache in MiB.
     */
    public synchronized void setCacheSizeLimit(int limit) {
        if (limit == cacheSizeLimit) {
            return;
        }
        if (limit < ElevationPreferences.MIN_TILE_CACHE_SIZE_LIMIT) {
            limit = ElevationPreferences.MIN_TILE_CACHE_SIZE_LIMIT;
        } else if (limit > ElevationPreferences.MAX_TILE_CACHE_SIZE_LIMIT) {
            limit = ElevationPreferences.MAX_TILE_CACHE_SIZE_LIMIT;
        }
        cacheSizeLimit = limit * 1024 * 1024;
        Logging.info("Elevation: Maximum size of the elevation tile cache set to " + getSizeString(cacheSizeLimit));
        if (cacheSize > cacheSizeLimit) {
            clean();
        }
    }

    /**
     * Initiates caching of the elevation tiles needed to cover the specified bounds
     * with elevation data.
     *
     * @param intLatSouth The southernmost coordinate of the bounds, as full arc
     *                    degrees aligning with elevation tile bounds.
     * @param intLonWest  The westernmost coordinate of the bounds, as full arc
     *                    degrees aligning with elevation tile bounds.
     * @param intLatNorth The northernmost coordinate of the bounds, as full arc
     *                    degrees aligning with elevation tile bounds.
     * @param intLonEast  The easternmost coordinate of the bounds, as full arc
     *                    degrees aligning with elevation tile bounds.
     * @param consumer    The elevation tile consumer for which to cache the bounds.
     *                    Registering the consumer with the tiles will ensure that
     *                    these are not cleaned up.
     */
    public synchronized void cacheElevationTiles(int intLatSouth, int intLonWest, int intLatNorth, int intLonEast,
            LatLonElevationTileConsumer consumer) {
        // Not across 180th meridian
        if (intLonWest <= intLonEast) {
            for (int lon = intLonWest; lon <= intLonEast; lon++) {
                for (int lat = intLatSouth; lat <= intLatNorth; lat++) {
                    // Calling the getter method will ensure that tiles are being read or downloaded
                    try {
                        getTileCacheEntryFor(LatLonElevationGridTileId.fromCoordinates(lat, lon), consumer);
                    } catch (CancellationException e) {
                        continue;
                    }
                }
            }
        }
        // Across 180th meridian
        else {
            for (int lon = intLonWest; lon <= 179; lon++) {
                for (int lat = intLatSouth; lat <= intLatNorth; lat++) {
                    try {
                        getTileCacheEntryFor(LatLonElevationGridTileId.fromCoordinates(lat, lon), consumer);
                    } catch (CancellationException e) {
                        continue;
                    }
                }
            }
            for (int lon = -180; lon <= intLonEast; lon++) {
                for (int lat = intLatSouth; lat <= intLatNorth; lat++) {
                    try {
                        getTileCacheEntryFor(LatLonElevationGridTileId.fromCoordinates(lat, lon), consumer);
                    } catch (CancellationException e) {
                        continue;
                    }
                }
            }
        }
    }

    /**
     * Returns the elevation tile with the respective ID as soon as it has been
     * cached. Caching can involve downloading. Blocks the executing thread for as
     * long as it takes and as long as loading is not interrupted.
     *
     * @param tileId The ID of the elevation tile to retrieve.
     * @return The elevation tile as a valid tile with data if the tile exists and
     *         the data is valid or otherwise as an invalid tile without data.
     * @throws AsyncOperationException if the {@code CompletableFuture} was
     *                                 completed exceptionally or canceled.
     * @throws InterruptedException    if the thread was interrupted.
     */
    public LatLonElevationGridTile getTileOrWait(LatLonElevationGridTileId tileId, LatLonElevationTileConsumer consumer)
            throws AsyncOperationException, InterruptedException {
        // Map editing is often done in the very same place for a while.
        // Therefore consider the previous tile first of all.
        synchronized (previousTileLock) {
            if (previousTile != null && previousTile.getId().equals(tileId)) {
                return previousTile;
            }
        }
        // Otherwise wait for the tile to be available with data
        // May throw CancellationException
        LatLonElevationTileCacheEntry entry = getTileCacheEntryFor(tileId, consumer);
        // May throw AsyncOperationException
        LatLonElevationGridTile tile = entry.getTileOrWait();
        synchronized (previousTileLock) {
            previousTile = tile;
        }
        return tile;
    }

    /**
     * Returns the elevation tile with the respective ID or being empty if the tile
     * is not cached (or cannot be cached, e.g. because it does not exist).
     *
     * @param tileId The ID of the elevation tile to retrieve.
     * @return An {@code Optional} holding the elevation tile or being empty.
     */
    public Optional<LatLonElevationGridTile> getTileIfPresent(LatLonElevationGridTileId tileId) {
        // Map editing is often done in the very same place for a while.
        // Therefore consider the previous tile first of all.
        synchronized (previousTileLock) {
            if (previousTile != null && previousTile.getId().equals(tileId)) {
                return Optional.of(previousTile);
            }
        }

        LatLonElevationTileCacheEntry entry = cache.get(tileId);
        if (entry != null) {
            return entry.getTileIfLoaded();
        }

        return Optional.empty();
    }

    /**
     * Returns an elevation tile cache entry enabling access to the requested SRMT
     * tile as soon as it is loaded. Asynchronously loads the elevation tile if it
     * is not cached yet. Registers the provided elevation tile consumer with the
     * cache entry. This ensures that the cache entry is not cleaned up as long as
     * the consumer is registered.
     *
     * @param tileId   The generic ID of the requested elevation tile.
     * @param consumer The elevation tile consumer to register with the cache entry
     *                 of the requested elevation tile.
     * @return An elevation tile cache entry that enables access to the elevation
     *         tile as soon as it is loaded.
     * @throws CancellationException if loading of the elevation tile was canceled.
     */
    public synchronized LatLonElevationTileCacheEntry getTileCacheEntryFor(LatLonElevationGridTileId tileId,
            LatLonElevationTileConsumer consumer) throws CancellationException {
        synchronized (cache) {
            LatLonElevationTileCacheEntry entry = cache.get(tileId);
            if (entry != null) {
                synchronized (entry) {
                    if (entry.getStatus() == LatLonElevationTileCacheEntry.Status.LOADING_CANCELED) {
                        cache.remove(tileId);
                        throw new CancellationException(
                                "Loading of elevation tile " + tileId.toString() + " was canceled.");
                    } else {
                        entry.addTileConsumer(consumer);
                        return entry;
                    }
                }
            }
            entry = cache.computeIfAbsent(tileId, id -> {
                LatLonElevationTileCacheEntry newEntry = new LatLonElevationTileCacheEntry(id);
                newEntry.addTileConsumer(consumer);
                newEntry.loadAsync(this);
                return newEntry;
            });
            entry.addTileConsumer(consumer);
            return entry;
        }
    }

    /**
     * Flushes the cache by removing all tiles and sets the cache size to zero.
     */
    private synchronized void flush() {
        // Cancel all currently running/queued file download tasks
        fileDownloadExecutor.shutdownNow();
        fileDownloadExecutor = Executors.newFixedThreadPool(2);
        synchronized (cache) {
            ArrayList<LatLonElevationTileCacheEntry> allEntries = new ArrayList<>(cache.values());
            for (LatLonElevationTileCacheEntry entry : allEntries) {
                synchronized (entry) {
                    if (!entry.isLoadingCompleted()) {
                        entry.cancelLoading();
                    }
                }
            }
            cache.clear();
            cacheSize = 0;
            synchronized (previousTileLock) {
                previousTile = null;
            }
        }

        Logging.info("Elevation: Elevation tile cache flushed");
    }

    /**
     * Removes least recently used elevation tiles actually holding elevation data
     * from the cache ensuring that the cache size limit is not exceeded.
     */
    public synchronized void clean() {
        if (cacheSize <= cacheSizeLimit) {
            return;
        }
        synchronized (cache) {
            ArrayList<LatLonElevationTileCacheEntry> allEntries = new ArrayList<>(cache.values());
            allEntries.sort(Comparator.comparingLong(LatLonElevationTileCacheEntry::getAccessTime));
            for (LatLonElevationTileCacheEntry entry : allEntries) {
                synchronized (entry) {
                    // Skip tiles that are known but have no size
                    if (entry.getDataSize() == 0) {
                        continue;
                    }
                    considerRemoveEntry(entry);
                }

                if (cacheSize <= cacheSizeLimit) {
                    break;
                }
            }
        }
    }

    private synchronized boolean considerRemoveEntry(LatLonElevationTileCacheEntry entry) {
        if (entry == null) {
            return false;
        }

        LatLonElevationGridTileId tileId;
        int dataSize;
        synchronized (cache) {
            synchronized (entry) {
                if (entry.getTileConsumerCount() != 0) {
                    return false;
                }
                tileId = entry.getId();
                if (!cache.remove(tileId, entry)) {
                    return false;
                }
                if (!entry.isLoadingCompleted()) {
                    entry.cancelLoading();
                }
                dataSize = entry.getDataSize();
                entry.disposeTile();
                if (dataSize > 0) {
                    updateCacheSize(-dataSize);
                }
                Logging.info("Elevation: Removed elevation tile " + tileId.toString() + " with status '"
                        + entry.getStatus().toString() + "' and size " + getSizeString(dataSize)
                        + " from cache; cache size: " + getSizeString(cacheSize));
            }
        }

        return true;
    }

    private synchronized void updateCacheSize(int dataSizeToAdd) {
        cacheSize += dataSizeToAdd;
        if (cacheSize > cacheSizeLimit) {
            clean();
        }
    }

    private static String getSizeString(int size) {
        return "" + size + " bytes (" + size / 1024 / 1024 + " MiB)";
    }

    /**
     * Adds an elevation tile cache listener to this elevation tile cache. All
     * listeners are informed if elevation data for a particular elevation tile is
     * available.
     *
     * @param listener The listener to add.
     */
    public void addElevationTileCacheListener(LatLonElevationTileCacheListener listener) {
        listeners.addIfAbsent(listener);
    }

    /**
     * Removes a listener from this elevation tile cache.
     *
     * @param listener The listener to be removed.
     */
    public void removeElevationTileCacheListener(LatLonElevationTileCacheListener listener) {
        listeners.remove(listener);
    }

    /**
     * Returns whether automatic downloading of missing elevation files from NASA
     * Earthdata is enabled.
     *
     * @return {@code true} if enabled, {@code false} otherwise.
     */
    public boolean isEarthdataAutoDownloadEnabled() {
        return earthdataAutoDownloadEnabled;
    }

    /**
     * Enables or disables automatic downloading of missing SRTM tiles from NASA
     * Earthdata.
     *
     * @param enabled {@code true} enables auto-download, {@code false} disables it.
     */
    public void setEarthdataAutoDownloadEnabled(boolean enabled) {
        // Nothing else to do if the enabled status is unchanged
        if (earthdataAutoDownloadEnabled == enabled) {
            return;
        }
        earthdataAutoDownloadEnabled = enabled;

        if (earthdataAutoDownloadEnabled) {
            // TODO: If auto-downloading was (re-)enabled, try to download all SRTM tiles
            // that are missing or previously failed to download.
            Logging.info("Elevation: Enabled auto-downloading of SRTM files from NASA Earthdata");
        }
    }

    /**
     * Removes the provided elevation tile consumer from the provided tile cache
     * entry. Empty entries are removed when they have no consumers.
     *
     * @param entry    The cache entry from which to remove the consumer.
     * @param consumer The consumer to remove.
     */
    public synchronized void removeElevationTileConsumer(LatLonElevationTileCacheEntry entry,
            LatLonElevationTileConsumer consumer) {
        synchronized (entry) {
            if (!entry.removeTileConsumer(consumer) || entry.getTileConsumerCount() != 0) {
                return;
            }
        }
        boolean entryRemoved = considerRemoveEntry(entry);
        if (!entryRemoved && cacheSize > cacheSizeLimit) {
            clean();
        }
    }

    /**
     * Informs all elevation tile cache listeners registered with this tile cache
     * about caching of an elevation tile and updates the cache size.
     *
     * @param entry The cache entry holding the cached tile.
     */
    protected void elevationTileCached(LatLonElevationTileCacheEntry entry) {
        LatLonElevationGridTile tile;
        LatLonElevationTileCacheEntry.Status status;

        synchronized (entry) {
            if (!entry.getTileIfLoaded().isPresent()) {
                return;
            }

            tile = entry.getTileIfLoaded().get();
            status = entry.getStatus();
            updateCacheSize(tile.getDataSize());

            if (entry.getTileConsumerCount() == 0) {
                considerRemoveEntry(entry);
            }
        }

        for (LatLonElevationTileCacheListener listener : listeners) {
            listener.elevationTileCached(tile, status);
        }
    }
}
