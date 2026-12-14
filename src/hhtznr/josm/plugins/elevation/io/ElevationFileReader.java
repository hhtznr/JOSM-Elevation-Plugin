package hhtznr.josm.plugins.elevation.io;

import java.io.IOException;
import java.nio.file.Path;

import hhtznr.josm.plugins.elevation.data.ElevationDataSource;
import hhtznr.josm.plugins.elevation.data.LatLonElevationGridTile;

/**
 * Abstract super class of elevation file readers.
 *
 * @author Harald Hetzner
 */
public abstract class ElevationFileReader {

    /**
     * Reads an elevation file from disk.
     *
     * @param filePath   The path of the elevation file.
     * @param dataSource The original data source of the elevation file.
     * @return The elevation tile read from the file.
     * @throws IOException                   if the file cannot be read at all.
     * @throws InterruptedException          if the thread was interrupted while
     *                                       reading the file.
     * @throws InvalidElevationDataException if the data in the file has a wrong
     *                                       length.
     */
    public abstract LatLonElevationGridTile readElevationFile(Path filePath, ElevationDataSource dataSource)
            throws IOException, InterruptedException, InvalidElevationDataException;
}
