package hhtznr.josm.plugins.elevation.data;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.lang.ref.Cleaner;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicReference;

import org.openstreetmap.josm.tools.Logging;

import hhtznr.josm.plugins.elevation.ElevationPlugin;
import hhtznr.josm.plugins.elevation.concurrent.AsyncOperationException;
import hhtznr.josm.plugins.elevation.io.EarthdataSrtmFileDownloader;
import hhtznr.josm.plugins.elevation.io.ElevationFileDownloader;
import hhtznr.josm.plugins.elevation.io.InvalidElevationDataException;

/**
 * This class implements a cache entry for the {@link ElevationTileCache}.
 *
 * @author Harald Hetzner
 */
public class ElevationTileCacheEntry {

    // TODO: Remove again
    private static final Cleaner CLEANER = Cleaner.create();

    private final LatLonElevationGridTileId tileId;
    // Direct reference to the tile, if it is loaded
    private LatLonElevationGridTile tile = null;
    private volatile Status status;

    private final CompletableFuture<LatLonElevationGridTile> tileFuture = new CompletableFuture<>();
    private CompletableFuture<Void> asyncLoadFuture = null;
    private final AtomicReference<Future<?>> fileFetchFuture = new AtomicReference<>();

    private volatile long accessTime;

    private final ArrayList<ElevationTileConsumer> tileConsumers = new ArrayList<>();

    /**
     * Life cycle status of elevation tiles.
     */
    public static enum Status {
        /**
         * Status indicating that the cache entry is new.
         */
        NEW("new"),

        /**
         * Status indicating that reading of the elevation tile from disk has been
         * scheduled.
         */
        READING_SCHEDULED("reading scheduled"),

        /**
         * Status indicating that the elevation tile is currently being read from disk.
         */
        READING("reading"),

        /**
         * Status indicating that the elevation tile holds valid elevation data.
         */
        VALID("valid"),

        /**
         * Status indicating that elevation data type and data do not match.
         */
        DATA_INVALID("data invalid"),

        /**
         * Status indicating that the elevation data file that should contain the
         * elevation data of the SRTM tile was considered for reading, but was found to
         * be invalid.
         */
        FILE_INVALID("file invalid"),

        /**
         * Status indicating that the elevation data file that should contain the
         * elevation data of the elevation tile is missing on disk and cannot be
         * obtained (auto-download disabled).
         */
        FILE_MISSING("file missing"),

        /**
         * Status indicating that downloading of the elevation tile has been scheduled.
         */
        DOWNLOAD_SCHEDULED("download scheduled"),

        /**
         * Status indicating that the elevation tile is currently being downloaded from
         * the SRTM server.
         */
        DOWNLOADING("downloading"),

        /**
         * Status indicating that downloading the elevation tile failed.
         */
        DOWNLOAD_FAILED("download failed"),

        /**
         * Status indicating that loading of the elevation tile was canceled.
         */
        LOADING_CANCELED("loading canceled");

        private final String statusName;

        Status(String statusName) {
            this.statusName = statusName;
        }

        /**
         * Returns the name associated with this SRTM status.
         *
         * @return The name of the status.
         */
        @Override
        public String toString() {
            return statusName;
        }
    }

    /**
     * Creates a new cache entry for an elevation tile with the specified ID.
     *
     * @param tileId The ID of the associated elevation tile.
     */
    public ElevationTileCacheEntry(LatLonElevationGridTileId tileId) {
        this.tileId = tileId;
        status = Status.NEW;
        accessTime = System.currentTimeMillis();

        CLEANER.register(this,
                () -> Logging.info("Elevation: DEBUG: GC reclaimed elevation tile cache entry: " + tileId.toString()));
    }

    /**
     * Returns the generic ID of the elevation tile associated with this cache
     * entry.
     *
     * @return The ID of the elevation tile.
     */
    public LatLonElevationGridTileId getId() {
        return tileId;
    }

    /**
     * Returns the status of this cache entry.
     *
     * @return The status.
     */
    public synchronized Status getStatus() {
        return status;
    }

    /**
     * Sets the status of this cache entry.
     *
     * @param status The status to set.
     */
    public synchronized void setStatus(Status status) {
        this.status = status;
    }

    /**
     * Waits until loading of the elevation tile completed normally or exceptionally
     * by calling {@code get()} on the internal {@code CompletableFuture} of this
     * cache entry. Returns immediately if loading is already completed.
     *
     * @throws AsyncOperationException if the {@code CompletableFuture} was
     *                                 completed exceptionally or canceled
     * @throws InterruptedException    if the thread was interrupted.
     */
    public void waitUntilLoadingCompleted() throws AsyncOperationException, InterruptedException {
        try {
            // May throw CancellationException, ExecutionException or InterruptedException
            tileFuture.get();
        } catch (CancellationException e) {
            String message = "Loading of SRTM tile " + tileId.toString() + " canceled while waiting for it.";
            Logging.info("Elevation: " + message);
            throw new AsyncOperationException(message, e);
        } catch (ExecutionException e) {
            String message = "An exception occurred while loading SRTM tile " + tileId.toString();
            Logging.warn("Elevation: " + message);
            throw new AsyncOperationException(message, e);
        }
    }

    /**
     * Waits until loading of the elevation tile completed normally or exceptionally
     * by calling {@code get()} on the internal {@code CompletableFuture} of this
     * cache entry and then returns the elevation tile of this cache entry. Returns
     * immediately if loading is already completed.
     *
     * @return The elevation tile of this cache entry.
     * @throws AsyncOperationException if the {@code CompletableFuture} was
     *                                 completed exceptionally or canceled.
     * @throws InterruptedException    if the thread was interrupted.
     */
    public LatLonElevationGridTile getTileOrWait() throws AsyncOperationException, InterruptedException {
        synchronized (this) {
            this.accessTime = System.currentTimeMillis();
        }
        try {
            // May throw CancellationException, ExecutionException or InterruptedException
            return tileFuture.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Logging.info("Loading of elevation tile " + tileId.toString()
                    + " interrupted while waiting for it in order to get it.");
            throw e;
        } catch (CancellationException e) {
            String message = "Loading of elevation tile " + tileId.toString() + " canceled while waiting for it.";
            Logging.info("Elevation: " + message);
            throw new AsyncOperationException(message, e);
        } catch (ExecutionException e) {
            String message = "An exception occurred while loading elevation tile " + tileId.toString();
            Logging.warn("Elevation: " + message);
            throw new AsyncOperationException(message, e);
        }
    }

    /**
     * Returns whether the elevation tile held by this elevation tile cache entry is
     * loaded into memory or alternatively was found not to be available (e.g.
     * permanently missing). In this state, the elevation tile is immediately
     * accessible. Otherwise, it might be necessary to read the elevation tile from
     * disk or even download it.
     *
     * @return {@code true} if the elevation tile is loaded into memory.
     */
    public boolean isLoadingCompleted() {
        return tileFuture.isDone();
    }

    /**
     * Returns {@code true} if loading of the elevation tile was completed with an
     * exception.
     *
     * @return {@code true} if loading of the elevation tile was completed
     *         exceptionally.
     */
    public boolean isCompletedExceptionally() {
        return tileFuture.isCompletedExceptionally();
    }

    /**
     * Completes the internal {@code CompletableFuture} if this cache entry with an
     * elevation tile. To be executed after asynchronous loading of the tile to make
     * this cache entry effectively usable.
     *
     * @param tile The elevation tile to complete this cache entry.
     * @return {@code true} if the internal {@code CompletableFuture} could be
     *         completed.
     */
    private synchronized boolean complete(LatLonElevationGridTile tile) {
        boolean completed = tileFuture.complete(tile);
        if (completed) {
            this.tile = tile;
        }
        return completed;
    }

    private synchronized boolean completeExceptionally(Throwable ex) {
        return tileFuture.completeExceptionally(ex);
    }

    /**
     * Cancels loading of the elevation tile by canceling its internal internal
     * {@code CompletableFuture}.
     *
     * @return {@code true} if the task of the internal {@code CompletableFuture} is
     *         now canceled.
     */
    protected synchronized boolean cancelLoading() {
        boolean canceled = tileFuture.cancel(true);

        CompletableFuture<?> loadFuture = asyncLoadFuture;
        if (loadFuture != null) {
            loadFuture.cancel(true);
            asyncLoadFuture = null;
        }

        Future<?> ioFuture = fileFetchFuture.get();
        if (ioFuture != null) {
            ioFuture.cancel(true);
            fileFetchFuture.set(null);
        }

        // Note: For CompletableFuture, the boolean mayInterruptIfRunning has no effect
        return canceled;
    }

    /**
     * Returns the time of last attempted access to the data of this elevation tile.
     *
     * @return The access time stamp.
     */
    public long getAccessTime() {
        return accessTime;
    }

    /**
     * Returns the data size of the associated elevation tile.
     *
     * @return The data size of the associated elevation tile in bytes or {@code 0}
     *         if the tile is not available.
     */
    public synchronized int getDataSize() {
        Optional<LatLonElevationGridTile> optional = getTileIfLoaded();
        if (optional.isEmpty()) {
            return 0;
        }
        return optional.get().getDataSize();
    }

    /**
     * Returns the elevation tile if it was already loaded.
     *
     * @return An {@code Optional} with the elevation tile if it was already loaded
     *         or an empty {@code Optional} otherwise.
     */
    public Optional<LatLonElevationGridTile> getTileIfLoaded() {
        synchronized (this) {
            this.accessTime = System.currentTimeMillis();
        }
        return Optional.ofNullable(tile);
    }

    /**
     * Registers a tile consumer of this tile.
     *
     * @param consumer The tile consumer.
     * @return {@code true} if the tile consumer is not already registered.
     */
    public boolean addTileConsumer(ElevationTileConsumer consumer) {
        synchronized (tileConsumers) {
            if (tileConsumers.contains(consumer)) {
                return false;
            }
            tileConsumers.add(consumer);
            return true;
        }
    }

    /**
     * Unregisters a tile consumer of this tile.
     *
     * @param consumer The tile consumer.
     * @return {@code true} if the tile consumer was actually registered.
     */
    public boolean removeTileConsumer(ElevationTileConsumer consumer) {
        synchronized (tileConsumers) {
            return tileConsumers.remove(consumer);
        }
    }

    /**
     * Returns the current number of registered tile consumers.
     *
     * @return The number of tile consumers.
     */
    public int getTileConsumerCount() {
        synchronized (tileConsumers) {
            return tileConsumers.size();
        }
    }

    protected void loadAsync(ElevationTileCache cache) {
        asyncLoadFuture = CompletableFuture.runAsync(() -> {
            List<ElevationDataSource> dataSources = cache.getElevationDataSources();
            if (dataSources.isEmpty()) {
                return;
            }
            try {
                LatLonElevationGridTile tile = null;
                for (ElevationDataSource dataSource : dataSources) {
                    if (tileFuture.isCancelled() || tileFuture.isCompletedExceptionally()) {
                        throw new CancellationException("Loading of SRTM tile " + tileId.toString() + " was canceled.");
                    }
                    if (dataSource.isTilePermanentlyMissing(tileId)) {
                        Logging.info("Elevation: SRTM tile with ID " + tileId.toString()
                                + " is permanently missing for source " + dataSource.toString());
                        continue;
                    }
                    Path elevationFile = null;
                    try {
                        elevationFile = dataSource.getLocalElevationDataFile(tileId);
                    } catch (FileNotFoundException e) {
                        status = ElevationTileCacheEntry.Status.FILE_MISSING;
                    }
                    // If an SRTM file with the data exists on disk, read it in
                    if (elevationFile != null) {
                        Logging.info("Elevation: Caching data of SRTM tile " + tileId.toSrtmId() + " from file "
                                + elevationFile.toString());
                        // Read the SRTM file as task in a separate thread
                        status = ElevationTileCacheEntry.Status.READING_SCHEDULED;
                        try {
                            Future<LatLonElevationGridTile> readFuture = readElevationFile(dataSource);
                            fileFetchFuture.set(readFuture);
                            tile = readFuture.get();
                            fileFetchFuture.set(null);
                            if (tileFuture.isCancelled() || tileFuture.isCompletedExceptionally()) {
                                throw new CancellationException(
                                        "Loading of SRTM tile " + tileId.toSrtmId() + " was canceled.");
                            }
                            break;
                        } catch (ExecutionException e) {
                            if (e.getCause() instanceof IOException) {
                                status = ElevationTileCacheEntry.Status.FILE_INVALID;
                            }
                            if (e.getCause() instanceof InvalidElevationDataException) {
                                status = ElevationTileCacheEntry.Status.DATA_INVALID;
                            }
                        }
                    }
                    // If auto-downloading of SRTM files is enabled, try to download the missing
                    // file
                    else if (cache.isAutoDownloadEnabled() && dataSource.canAutoDownload()) {
                        // TODO: Move downloader into ElevationDataSource
                        EarthdataSrtmFileDownloader downloader = cache.getSRTMFileDownloader();
                        if (downloader == null) {
                            continue;
                        }
                        status = ElevationTileCacheEntry.Status.DOWNLOAD_SCHEDULED;
                        Future<Optional<Path>> downloadFuture = downloadElevationFile(dataSource, downloader);
                        fileFetchFuture.set(downloadFuture);
                        Optional<Path> optionalFile = downloadFuture.get();
                        fileFetchFuture.set(null);
                        if (tileFuture.isCancelled() || tileFuture.isCompletedExceptionally()) {
                            throw new CancellationException(
                                    "Loading of SRTM tile " + tileId.toSrtmId() + " was canceled.");
                        }
                        if (optionalFile.isPresent()) {
                            elevationFile = optionalFile.get();
                            try {
                                Future<LatLonElevationGridTile> readFuture = readElevationFile(dataSource);
                                fileFetchFuture.set(readFuture);
                                tile = readFuture.get();
                                fileFetchFuture.set(null);
                                if (tileFuture.isCancelled() || tileFuture.isCompletedExceptionally()) {
                                    throw new CancellationException(
                                            "Loading of SRTM tile " + tileId.toSrtmId() + " was canceled.");
                                }
                                break;
                            } catch (ExecutionException e) {
                                if (e.getCause() instanceof IOException) {
                                    status = ElevationTileCacheEntry.Status.FILE_INVALID;
                                }
                                if (e.getCause() instanceof InvalidElevationDataException) {
                                    status = ElevationTileCacheEntry.Status.DATA_INVALID;
                                }
                            }
                        } else {
                            status = ElevationTileCacheEntry.Status.DOWNLOAD_FAILED;
                        }
                    }
                }

                if (tileFuture.isCancelled() || tileFuture.isCompletedExceptionally()) {
                    throw new CancellationException("Loading of SRTM tile " + tileId.toSrtmId() + " was canceled.");
                }

                if (status == null) {
                    status = ElevationTileCacheEntry.Status.FILE_MISSING;
                }

                if (tile == null) {
                    tile = dataSources.get(dataSources.size() - 1).createInvalidTile(tileId);
                } else {
                    status = ElevationTileCacheEntry.Status.VALID;
                }
                complete(tile); // Wakes up all waiters
                cache.srtmTileCached(this);
                Logging.info("Elevation: SRTM tile " + tileId.toSrtmId() + " loaded with status " + status.toString());
            } catch (Exception e) {
                if (e instanceof CancellationException) {
                    status = ElevationTileCacheEntry.Status.LOADING_CANCELED;
                } else {
                    status = ElevationTileCacheEntry.Status.DATA_INVALID;
                }
                completeExceptionally(e);
                if (!(e instanceof CancellationException)) {
                    Logging.error(
                            "Elevation: Exception retrieving SRTM tile " + tileId.toSrtmId() + ": " + e.toString());
                    e.printStackTrace();
                }
                cache.srtmTileCached(this);
            }
            asyncLoadFuture = null;
        });
    }

    private Future<LatLonElevationGridTile> readElevationFile(ElevationDataSource dataSource)
            throws InterruptedException, AsyncOperationException {
        Callable<LatLonElevationGridTile> fileReadTask = () -> {
            if (Thread.currentThread().isInterrupted()) {
                Path elevationFile = dataSource.getLocalElevationDataFile(tileId);
                status = ElevationTileCacheEntry.Status.LOADING_CANCELED;
                throw new InterruptedException("Reading of elevation file '" + elevationFile.toAbsolutePath().toString()
                        + "' interrupted prior to execution");
            }
            status = ElevationTileCacheEntry.Status.READING;
            try {
                return dataSource.readElevationTile(tileId);
            } catch (InterruptedException e) {
                status = ElevationTileCacheEntry.Status.LOADING_CANCELED;
                Thread.currentThread().interrupt();
                throw e;
            } catch (IOException | InvalidElevationDataException e) {
                Path elevationFile = dataSource.getLocalElevationDataFile(tileId);
                String message = "Exception reading elevation file '" + elevationFile.toAbsolutePath().toString() + "'";
                Logging.error("Elevation: " + message + ": " + e.toString());
                status = ElevationTileCacheEntry.Status.DATA_INVALID;
                throw new AsyncOperationException(message, e);
            }
        };
        try {
            status = ElevationTileCacheEntry.Status.READING_SCHEDULED;
            return ElevationPlugin.getSerialFileReadExecutor().submit(fileReadTask);
        } catch (RejectedExecutionException e) {
            status = ElevationTileCacheEntry.Status.LOADING_CANCELED;
            String message;
            try {
                Path elevationFile = dataSource.getLocalElevationDataFile(tileId);
                message = "Task for reading elevation file " + elevationFile.toAbsolutePath().toString()
                        + "' rejected by thread executor";
            } catch (IOException ex) {
                message = "Task for reading elevation file for tile ID " + tileId.toSrtmId()
                        + "' rejected by thread executor";
            }
            throw new AsyncOperationException(message, e);
        }
    }

    private Future<Optional<Path>> downloadElevationFile(ElevationDataSource elevationDataSource,
            ElevationFileDownloader elevationFileDownloader) throws InterruptedException, RejectedExecutionException {
        Callable<Optional<Path>> downloadTask = () -> {
            status = ElevationTileCacheEntry.Status.DOWNLOADING;
            return elevationFileDownloader.download(tileId, elevationDataSource);
        };
        return ElevationTileCache.fileDownloadExecutor.submit(downloadTask);
    }

    /**
     * Disposes this SRTM tile cache entry by canceling the asynchronous tile
     * loading operation if still running and disposing the SRTM tile if already
     * loaded. <br>
     * Disposing is intended to free memory.
     */
    protected synchronized void disposeTile() {
        if (!tileFuture.isDone()) {
            cancelLoading();
        }
        if (tile != null) {
            tile.dispose();
            tile = null;
        }
    }
}
