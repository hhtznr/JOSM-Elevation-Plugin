package hhtznr.josm.plugins.elevation.data.srtm;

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
import hhtznr.josm.plugins.elevation.data.LatLonElevationGridTileId;
import hhtznr.josm.plugins.elevation.io.EarthdataSrtmFileDownloader;
import hhtznr.josm.plugins.elevation.io.InvalidElevationDataException;
import hhtznr.josm.plugins.elevation.io.SrtmFileReader;

/**
 * This class implements a cache entry for the {@link SrtmTileCache}.
 *
 * @author Harald Hetzner
 */
public class SrtmTileCacheEntry {

    // TODO: Remove again
    private static final Cleaner CLEANER = Cleaner.create();

    private final LatLonElevationGridTileId tileId;
    // Direct reference to the tile, if it is loaded
    private SrtmTile tile = null;
    private volatile Status status;

    private final CompletableFuture<SrtmTile> tileFuture = new CompletableFuture<>();
    private CompletableFuture<Void> asyncLoadFuture = null;
    private final AtomicReference<Future<?>> fileFetchFuture = new AtomicReference<>();

    private volatile long accessTime;

    private final ArrayList<SrtmTileConsumer> tileConsumers = new ArrayList<>();

    /**
     * Status of SRTM tiles (loading, valid, missing, download scheduled,
     * downloading, download failed).
     */
    public static enum Status {
        /**
         * Status indicating that the cache entry is new.
         */
        NEW("new"),

        /**
         * Status indicating that reading of the SRTM tile from disk has been scheduled.
         */
        READING_SCHEDULED("reading scheduled"),

        /**
         * Status indicating that the SRTM tile is currently being read from disk.
         */
        READING("reading"),

        /**
         * Status indicating that the SRTM tile holds valid elevation data.
         */
        VALID("valid"),

        /**
         * Status indicating that SRTM type and data do not match.
         */
        DATA_INVALID("data invalid"),

        /**
         * Status indicating that the SRTM file that should contain the elevation data
         * of the SRTM tile was considered for reading, but was found to be invalid.
         */
        FILE_INVALID("file invalid"),

        /**
         * Status indicating that the SRTM file that should contain the elevation data
         * of the SRTM tile is missing on disk and cannot be obtained (auto-download
         * disabled).
         */
        FILE_MISSING("file missing"),

        /**
         * Status indicating that downloading of the SRTM tile has been scheduled.
         */
        DOWNLOAD_SCHEDULED("download scheduled"),

        /**
         * Status indicating that the SRTM tile is currently being downloaded from the
         * SRTM server.
         */
        DOWNLOADING("downloading"),

        /**
         * Status indicating that downloading the SRTM tile failed.
         */
        DOWNLOAD_FAILED("download failed"),

        /**
         * Status indicating that loading of the SRTM tile was canceled.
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
     * Creates a new cache entry for an SRTM tile with the specified ID.
     *
     * @param tileId The ID of the associated SRTM tile.
     */
    public SrtmTileCacheEntry(LatLonElevationGridTileId tileId) {
        this.tileId = tileId;
        status = Status.NEW;
        accessTime = System.currentTimeMillis();

        CLEANER.register(this,
                () -> Logging.info("Elevation: DEBUG: GC reclaimed SRTM tile cache entry: " + tileId));
    }

    /**
     * Returns the ID of the SRTM tile associated with this cache entry.
     *
     * @return The ID of the SRTM tile.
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
     * Waits until loading of the SRTM tile completed normally or exceptionally by
     * calling {@code get()} on the internal {@code CompletableFuture} of this cache
     * entry. Returns immediately if loading is already completed.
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
     * Waits until loading of the SRTM tile completed normally or exceptionally by
     * calling {@code get()} on the internal {@code CompletableFuture} of this cache
     * entry and then returns the SRTM tile of this cache entry. Returns immediately
     * if loading is already completed.
     *
     * @return The SRTM tile of this cache entry.
     * @throws AsyncOperationException if the {@code CompletableFuture} was
     *                                 completed exceptionally or canceled.
     * @throws InterruptedException    if the thread was interrupted.
     */
    public SrtmTile getTileOrWait() throws AsyncOperationException, InterruptedException {
        synchronized (this) {
            this.accessTime = System.currentTimeMillis();
        }
        try {
            // May throw CancellationException, ExecutionException or InterruptedException
            return tileFuture.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Logging.info(
                    "Loading of SRTM tile " + tileId.toString() + " interrupted while waiting for it in order to get it.");
            throw e;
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
     * Returns whether the SRTM tile held by this SRTM tile cache entry is loaded
     * into memory or alternatively was found not to be available (e.g. permanently
     * missing). In this state, the SRTM tile is immediately accessible. Otherwise,
     * it might be necessary to read the SRTM tile from disk or even download it.
     *
     * @return {@code true} if the SRTM tile is loaded into memory
     */
    public boolean isLoadingCompleted() {
        return tileFuture.isDone();
    }

    /**
     * Returns {@code true} if loading of the SRTM tile was completed with an
     * exception.
     *
     * @return {@code true} if loading of the SRTM tile was completed exceptionally.
     */
    public boolean isCompletedExceptionally() {
        return tileFuture.isCompletedExceptionally();
    }

    /**
     * Completes the internal {@code CompletableFuture} if this cache entry with an
     * SRTM tile. To be executed after asynchronous loading of the tile to make this
     * cache entry effectively usable.
     *
     * @param tile The SRTM tile to complete this cache entry.
     * @return {@code true} if the internal {@code CompletableFuture} could be
     *         completed.
     */
    private synchronized boolean complete(SrtmTile tile) {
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
     * Cancels loading of the SRTM tile by canceling its internal internal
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
     * Returns the time of last attempted access to the data of this SRTM tile.
     *
     * @return The access time stamp.
     */
    public long getAccessTime() {
        return accessTime;
    }

    /**
     * Returns the data size of the associated SRTM tile.
     *
     * @return The data size of the associated SRTM tiles in bytes or {@code 0} if
     *         the tile is not available.
     */
    public synchronized int getDataSize() {
        Optional<SrtmTile> optional = getTileIfLoaded();
        if (optional.isEmpty()) {
            return 0;
        }
        return optional.get().getDataSize();
    }

    /**
     * Returns the SRTM tile if it was already loaded.
     *
     * @return An {@code Optional} with the SRTM tile if it was already loaded or an
     *         empty {@code Optional} otherwise.
     */
    public Optional<SrtmTile> getTileIfLoaded() {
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
    public boolean addTileConsumer(SrtmTileConsumer consumer) {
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
    public boolean removeTileConsumer(SrtmTileConsumer consumer) {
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

    protected void loadAsync(SrtmTileCache cache) {
        asyncLoadFuture = CompletableFuture.runAsync(() -> {
            List<SrtmDataSource> dataSources = cache.getElevationDataSources();
            if (dataSources.isEmpty()) {
                return;
            }
            SrtmTile.Type srtmType = dataSources.get(0).getSRTMTileType();
            try {
                SrtmTile srtmTile = null;
                for (SrtmDataSource dataSource : dataSources) {
                    if (tileFuture.isCancelled() || tileFuture.isCompletedExceptionally()) {
                        throw new CancellationException("Loading of SRTM tile " + tileId.toString() + " was canceled.");
                    }
                    if (dataSource.isTilePermanentlyMissing(tileId)) {
                        Logging.info("Elevation: SRTM tile with ID " + tileId.toString()
                                + " is permanently missing for source " + dataSource.toString());
                        continue;
                    }
                    Path srtmFile = null;
                    try {
                        // TODO: Convert SRTM-specific to generic
                        srtmFile = dataSource.getLocalSRTMFile(tileId.toSrtmId());
                    } catch (FileNotFoundException e) {
                        status = SrtmTileCacheEntry.Status.FILE_MISSING;
                    }
                    // If an SRTM file with the data exists on disk, read it in
                    if (srtmFile != null) {
                        Logging.info("Elevation: Caching data of SRTM tile " + tileId.toSrtmId() + " from file "
                                + srtmFile.toString());
                        // Read the SRTM file as task in a separate thread
                        status = SrtmTileCacheEntry.Status.READING_SCHEDULED;
                        try {
                            Future<SrtmTile> readFuture = readSRTMFile(srtmFile, dataSource, cache.getSRTMFileReader());
                            fileFetchFuture.set(readFuture);
                            srtmTile = readFuture.get();
                            fileFetchFuture.set(null);
                            if (tileFuture.isCancelled() || tileFuture.isCompletedExceptionally()) {
                                throw new CancellationException(
                                        "Loading of SRTM tile " + tileId.toSrtmId() + " was canceled.");
                            }
                            break;
                        } catch (ExecutionException e) {
                            if (e.getCause() instanceof IOException) {
                                status = SrtmTileCacheEntry.Status.FILE_INVALID;
                            }
                            if (e.getCause() instanceof InvalidElevationDataException) {
                                status = SrtmTileCacheEntry.Status.DATA_INVALID;
                            }
                        }
                    }
                    // If auto-downloading of SRTM files is enabled, try to download the missing
                    // file
                    else if (cache.isAutoDownloadEnabled() && dataSource.canAutoDownload()) {
                        EarthdataSrtmFileDownloader downloader = cache.getSRTMFileDownloader();
                        if (downloader == null) {
                            continue;
                        }
                        status = SrtmTileCacheEntry.Status.DOWNLOAD_SCHEDULED;
                        Future<Optional<Path>> downloadFuture = downloadSrtmFile(dataSource, downloader);
                        fileFetchFuture.set(downloadFuture);
                        Optional<Path> optionalFile = downloadFuture.get();
                        fileFetchFuture.set(null);
                        if (tileFuture.isCancelled() || tileFuture.isCompletedExceptionally()) {
                            throw new CancellationException("Loading of SRTM tile " + tileId.toSrtmId() + " was canceled.");
                        }
                        if (optionalFile.isPresent()) {
                            srtmFile = optionalFile.get();
                            try {
                                Future<SrtmTile> readFuture = readSRTMFile(srtmFile, dataSource,
                                        cache.getSRTMFileReader());
                                fileFetchFuture.set(readFuture);
                                srtmTile = readFuture.get();
                                fileFetchFuture.set(null);
                                if (tileFuture.isCancelled() || tileFuture.isCompletedExceptionally()) {
                                    throw new CancellationException(
                                            "Loading of SRTM tile " + tileId.toSrtmId() + " was canceled.");
                                }
                                break;
                            } catch (ExecutionException e) {
                                if (e.getCause() instanceof IOException) {
                                    status = SrtmTileCacheEntry.Status.FILE_INVALID;
                                }
                                if (e.getCause() instanceof InvalidElevationDataException) {
                                    status = SrtmTileCacheEntry.Status.DATA_INVALID;
                                }
                            }
                        } else {
                            status = SrtmTileCacheEntry.Status.DOWNLOAD_FAILED;
                        }
                    }
                }

                if (tileFuture.isCancelled() || tileFuture.isCompletedExceptionally()) {
                    throw new CancellationException("Loading of SRTM tile " + tileId.toSrtmId() + " was canceled.");
                }

                if (status == null) {
                    status = SrtmTileCacheEntry.Status.FILE_MISSING;
                }

                if (srtmTile == null) {
                    // TODO: Convert from SRTM-specific to generic
                    srtmTile = SrtmTile.createInvalidTile(tileId.toSrtmId(), srtmType);
                } else {
                    status = SrtmTileCacheEntry.Status.VALID;
                }
                complete(srtmTile); // Wakes up all waiters
                cache.srtmTileCached(this);
                Logging.info("Elevation: SRTM tile " + tileId.toSrtmId() + " loaded with status " + status.toString());
            } catch (Exception e) {
                if (e instanceof CancellationException) {
                    status = SrtmTileCacheEntry.Status.LOADING_CANCELED;
                } else {
                    status = SrtmTileCacheEntry.Status.DATA_INVALID;
                }
                completeExceptionally(e);
                if (!(e instanceof CancellationException)) {
                    Logging.error("Elevation: Exception retrieving SRTM tile " + tileId.toSrtmId() + ": " + e.toString());
                    e.printStackTrace();
                }
                cache.srtmTileCached(this);
            }
            asyncLoadFuture = null;
        });
    }

    private Future<SrtmTile> readSRTMFile(Path srtmFile, SrtmDataSource dataSource, SrtmFileReader srtmFileReader)
            throws InterruptedException, AsyncOperationException {
        Callable<SrtmTile> fileReadTask = () -> {
            if (Thread.currentThread().isInterrupted()) {
                status = SrtmTileCacheEntry.Status.LOADING_CANCELED;
                throw new InterruptedException("Reading of SRTM file '" + srtmFile.toAbsolutePath().toString()
                        + "' interrupted prior to execution");
            }
            status = SrtmTileCacheEntry.Status.READING;
            try {
                return srtmFileReader.readElevationFile(srtmFile, dataSource);
            } catch (InterruptedException e) {
                status = SrtmTileCacheEntry.Status.LOADING_CANCELED;
                Thread.currentThread().interrupt();
                throw e;
            } catch (IOException | InvalidElevationDataException e) {
                String message = "Exception reading SRTM file '" + srtmFile.toAbsolutePath().toString() + "'";
                Logging.error("Elevation: " + message + ": " + e.toString());
                status = SrtmTileCacheEntry.Status.DATA_INVALID;
                throw new AsyncOperationException(message, e);
            }
        };
        try {
            status = SrtmTileCacheEntry.Status.READING_SCHEDULED;
            return ElevationPlugin.getSerialFileReadExecutor().submit(fileReadTask);
        } catch (RejectedExecutionException e) {
            status = SrtmTileCacheEntry.Status.LOADING_CANCELED;
            String message = "Task for reading SRTM file " + srtmFile.toAbsolutePath().toString() + "' rejected by thread executor";
            throw new AsyncOperationException(message, e);
        }
    }

    private Future<Optional<Path>> downloadSrtmFile(SrtmDataSource elevationDataSource,
            EarthdataSrtmFileDownloader srtmFileDownloader) throws InterruptedException, RejectedExecutionException {
        Callable<Optional<Path>> downloadTask = () -> {
            status = SrtmTileCacheEntry.Status.DOWNLOADING;
            return srtmFileDownloader.download(tileId.toSrtmId(), elevationDataSource);
        };
        return SrtmTileCache.fileDownloadExecutor.submit(downloadTask);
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
