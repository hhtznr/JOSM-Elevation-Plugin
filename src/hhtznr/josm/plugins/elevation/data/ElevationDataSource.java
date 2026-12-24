package hhtznr.josm.plugins.elevation.data;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.openstreetmap.josm.tools.Logging;

import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationGridTile;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationGridTileId;
import hhtznr.josm.plugins.elevation.io.ElevationFileDownloader;
import hhtznr.josm.plugins.elevation.io.ElevationFileReader;
import hhtznr.josm.plugins.elevation.io.InvalidElevationDataException;
import hhtznr.josm.plugins.elevation.util.FileUtils;

/**
 * Abstract super class of elevation data source classes which implement various
 * elevation data sources with different elevation data types.
 *
 * @author Harald Hetzner
 */
public abstract class ElevationDataSource {

    private final String name;
    private final Path dataDirectory;
    private final LatLonElevationGridTile.SpatialResolution spatialResolution;
    private final ElevationFileReader fileReader;
    private final ElevationFileDownloader fileDownloader;
    private boolean autoDownloadEnabled = false;
    private final List<String> missingTilesIDs;

    /**
     * File name of a helper text file for storing information on permanently
     * missing elevation tiles of a generally continuous elevation raster. The
     * contents of this file should be used to avoid re-attempting to download files
     * that do not exist in the source location.
     */
    public static final String PERMANENTLY_MISSING_FILE_NAME = "Permanently missing.txt";

    /**
     * Creates a new elevation data source.
     *
     * @param name              The name of the elevation data source.
     * @param spatialResolution The spatial resolution of the elevation data.
     * @param dataDirectory     The local directory where elevation data files are
     *                          stored.
     * @param fileReader        The elevation file reader used to read elevation
     *                          files in the data directory.
     * @param fileDownloader    An elevation file downloader used to download
     *                          locally missing elevation files of this source or
     *                          {@code null} if this source cannot automatically
     *                          download files.
     */
    public ElevationDataSource(String name, LatLonElevationGridTile.SpatialResolution spatialResolution,
            Path dataDirectory, ElevationFileReader fileReader, ElevationFileDownloader fileDownloader) {
        this.name = name;
        this.dataDirectory = dataDirectory.toAbsolutePath();
        this.spatialResolution = spatialResolution;
        this.fileReader = fileReader;
        this.fileDownloader = fileDownloader;
        missingTilesIDs = loadMissingTiles();
    }

    /**
     * Returns the name of this elevation data source.
     *
     * @return The name of this elevation data source.
     */
    public String getName() {
        return name;
    }

    /**
     * Returns the spatial resolution of the elevation data.
     *
     * @return The spatial resolution.
     */
    public LatLonElevationGridTile.SpatialResolution getSpatialResolution() {
        return spatialResolution;
    }

    /**
     * Returns the data directory of this elevation data source.
     *
     * @return The data directory of this elevation data source.
     */
    public Path getDataDirectory() {
        return dataDirectory;
    }

    /**
     * Reads an elevation tile from a local elevation data file of this data source.
     *
     * @param tileId The generic ID of the elevation tile to read from this source.
     * @return An elevation tile holding the elevation data retrieved from the data
     *         file.
     * @throws IOException                   if the file cannot be read at all.
     * @throws InterruptedException          if the thread was interrupted while
     *                                       reading the file.
     * @throws InvalidElevationDataException if the data in the file has a wrong
     *                                       length.
     */
    public LatLonElevationGridTile readElevationTile(LatLonElevationGridTileId tileId)
            throws InterruptedException, InvalidElevationDataException, IOException {
        return fileReader.readElevationFile(tileId, this);
    }

    /**
     * Tries to download an elevation data file for the specified tile ID from this
     * source.
     *
     * @param tileId The generic ID of the elevation tile ID for which to download
     *               the elevation data file.
     * @return An optional either holding the downloaded path of the downloaded file
     *         if download succeeded or being empty if it failed.
     * @throws InterruptedException if the thread was interrupted while downloading.
     */
    public Optional<Path> downloadElevationFile(LatLonElevationGridTileId tileId) throws InterruptedException {
        if (fileDownloader == null) {
            throw new IllegalStateException("Data source " + name + " is not capable of downloading elevation files");
        }
        return fileDownloader.download(tileId, this);
    }

    /**
     * Returns whether automatic downloading of locally missing elevation data files
     * from this data source is enabled.
     *
     * @see #canAutoDownload()
     * @return If {@code true}, automatic download of elevation data files from the
     *         base URL of this elevation data source is enabled.
     */
    public boolean isAutoDownloadEnabled() {
        return autoDownloadEnabled;
    }

    /**
     * Enables or disables automatic downloading of locally missing elevation data
     * files from this elevation data source. Only updates the internal state if
     * automatic downloading is also technically possible.
     *
     * @param enabled The new enabled state for auto-downloading.
     */
    public void setAutoDownloadEnabled(boolean enabled) {
        if (fileDownloader != null) {
            autoDownloadEnabled = enabled;
        }
    }

    /**
     * Returns whether automatic file download of locally missing elevation data
     * files from this elevation data source is technically possible and enabled.
     *
     * @see #setAutoDownloadEnabled(boolean)
     * @return If {@code true}, automatic download of elevation data files from the
     *         base URL of this elevation data source is possible and enabled.
     */
    public boolean canAutoDownload() {
        return autoDownloadEnabled && fileDownloader != null;
    }

    /**
     * Returns the file name of the elevation file with the specified tile ID
     * adhering to the file name conventions of this elevation data source.
     *
     * @param tileId The generic ID of the elevation tile.
     * @return The file name of the elevation file with the specified tile ID.
     */
    public abstract String getElevationFileName(LatLonElevationGridTileId tileId);

    /**
     * Determines the path of the data file for the specified tile ID in the local
     * data directory, regardless whether the file exists or not.
     *
     * @param tileId The generic ID of the elevation tile.
     * @return The path of the data file.
     * @throws InvalidPathException if the path string cannot be converted to a
     *                              {@code Path}.
     */
    public Path getLocalElevationDataFilePath(LatLonElevationGridTileId tileId) throws InvalidPathException {
        String fileName = getElevationFileName(tileId);
        return getDataDirectory().resolve(fileName);
    }

    /**
     * Determines the elevation file for the specified tile ID from the data
     * directory of this data source if it exists.
     *
     * @param tileId The generic ID of the elevation tile.
     * @return The elevation file for the given tile ID from this source.
     * @throws IOException if no elevation file exists for the provided ID or
     *                     another I/O exception occurs.
     */
    public Path getLocalElevationDataFile(LatLonElevationGridTileId tileId) throws IOException {
        Path filePath = getLocalElevationDataFilePath(tileId);
        if (Files.exists(filePath)) {
            if (!Files.isRegularFile(filePath)) {
                throw new IOException(
                        "File '" + filePath.toAbsolutePath().toString() + "' exists, but is not a regular file");
            }
            return filePath;
        }
        throw new FileNotFoundException("File '" + filePath.toAbsolutePath().toString() + "' does not exist");
    }

    /**
     * Returns whether the elevation tile identified by the given ID is known to be
     * permanently missing from this elevation data source (e.g. tiles that are
     * located entirely over the sea are typically missing from elevation data
     * sources).
     *
     * @param tileId The ID of the elevation tile of interest.
     * @return {@code true} if the elevation tile is known to be permanently missing
     *         from this source.
     */
    public boolean isTilePermanentlyMissing(LatLonElevationGridTileId tileId) {
        synchronized (missingTilesIDs) {
            int index = Collections.binarySearch(missingTilesIDs, toSourceFormatString(tileId));
            // Binary search returns an index >= 0 if the ID is on the list
            // Binary search returns an index < 0 if the ID is not on the list
            return index >= 0;
        }
    }

    /**
     * Adds the specified elevation tile ID to the list of permanently missing
     * elevation tiles of this source and saves the list to the file of missing
     * tiles in the source's data directory.
     *
     * @param tileId The generic ID of the missing elevation tile.
     */
    public void addPermanentlyMissingTile(LatLonElevationGridTileId tileId) {
        String nativeTileId = toSourceFormatString(tileId);

        synchronized (missingTilesIDs) {
            int index = Collections.binarySearch(missingTilesIDs, nativeTileId);
            // Binary search returns a negative index if the ID is not on the list
            if (index < 0) {
                // Get the insertion point and add to the list
                index = -(index + 1);
                missingTilesIDs.add(index, nativeTileId);
                Logging.info("Elevation: Added permanently missing elevation tile " + nativeTileId + " for source "
                        + getName());
                // Save to file
                saveMissingTiles();
                return;
            }
        }
        Logging.info("Elevation: Elevation tile " + nativeTileId + " is known to be permanently missing for source "
                + getName());
    }

    private List<String> loadMissingTiles() {
        Path filePath = getDataDirectory().resolve(PERMANENTLY_MISSING_FILE_NAME);

        // Check if the file exists and is a regular file
        if (!Files.exists(filePath) || !Files.isRegularFile(filePath)) {
            return new ArrayList<>();
        }

        ElevationDataSource source = this;

        try (Stream<String> lineStream = Files.lines(filePath)) {
            List<String> missingTiles = lineStream.filter(tileId -> source.isValidElevationTileId(tileId))
                    .collect(Collectors.toCollection(ArrayList::new));
            // Sort the list
            Collections.sort(missingTiles);
            return missingTiles;
        } catch (IOException e) {
            Logging.error("Elevation: Cannot load list of missing elevation tiles from '" + filePath.toString() + "': "
                    + e.toString());
            return new ArrayList<>();
        }
    }

    private void saveMissingTiles() {
        Path targetFilePath = getDataDirectory().resolve(PERMANENTLY_MISSING_FILE_NAME).toAbsolutePath();

        try {
            // Write the list to file, one item per line, using UTF-8 by default
            synchronized (missingTilesIDs) {
                // Write to a temporary file
                Path tempFilePath = targetFilePath.resolveSibling(targetFilePath.getFileName() + ".tmp");
                Files.write(tempFilePath, missingTilesIDs);
                // Move the temporary file into the target location
                FileUtils.moveFile(tempFilePath, targetFilePath);
            }
            Logging.info("Elevation: Saved list of permanently missing elevation tiles to '" + targetFilePath.toString()
                    + "'");
        } catch (IOException e) {
            Logging.error("Elevation: Cannot save list of missing elevation tiles to '" + targetFilePath.toString()
                    + "': " + e.toString());
        }
    }

    /**
     * Returns whether the provided tile ID is a technically valid elevation tile ID
     * within the scope of this data source. Technically means following the naming
     * pattern and other conventions. It does not need to guarantee that a tile by
     * the provided ID is available from the source.
     *
     * @param tileId The tile ID to check.
     * @return {@code true} if the elevation tile ID is valid. {@code false}
     *         otherwise.
     */
    public abstract boolean isValidElevationTileId(String tileId);

    /**
     * Converts the provided generic tile ID to a string representation using the
     * format of the data source.
     *
     * @param tileId The generic tile ID.
     * @return A string representation of the provided tile ID using the format of
     *         the data source.
     */
    public abstract String toSourceFormatString(LatLonElevationGridTileId tileId);

    /**
     * Creates an elevation tile that is recognized as invalid by
     * {@link LatLonElevationGridTile#isValid()}.
     *
     * @param tileId The generic ID of the elevation tile.
     * @return An invalid tile.
     */
    public abstract LatLonElevationGridTile createInvalidTile(LatLonElevationGridTileId tileId);
}
