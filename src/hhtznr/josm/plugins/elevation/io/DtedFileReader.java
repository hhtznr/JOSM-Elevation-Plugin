package hhtznr.josm.plugins.elevation.io;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import hhtznr.josm.plugins.elevation.data.ElevationDataSource;
import hhtznr.josm.plugins.elevation.data.dted.CopernicusDtedDataSource;
import hhtznr.josm.plugins.elevation.data.dted.CopernicusDtedTile;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationGridTileId;

/**
 * This class reads elevation data from DTED files as they are provided by
 * Copernicus. This reader reads raw DTED files. Since data is downloaded from
 * Copernicus as ZIP archives, {@link CopernicusDtedFileReader}, which
 * internally makes use of
 * {@link #readElevationFile(InputStream, LatLonElevationGridTileId, CopernicusDtedDataSource)},
 * is rather used in practice.
 *
 * @author Harald Hetzner
 */
public class DtedFileReader extends ElevationFileReader {

    private static final int UHL_SIZE = 80;
    // private static final int DSI_SIZE = 648;
    // private static final int ACC_SIZE = 2700;

    /**
     * Creates a new DTED file reader that reads raw DTED files.
     */
    public DtedFileReader() {
    }

    @Override
    public CopernicusDtedTile readElevationFile(LatLonElevationGridTileId tileId, ElevationDataSource dataSource)
            throws IOException, InterruptedException, InvalidElevationDataException {
        Path dtedFile = dataSource.getLocalElevationDataFile(tileId);
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException("Reading DTED file '" + dtedFile.toAbsolutePath().toString()
                    + "' was interrupted before it started.");
        }

        // TODO: Resolve legacy compatibility workaround
        if (!(dataSource instanceof CopernicusDtedDataSource)) {
            throw new IllegalArgumentException("Data source must be an instance of "
                    + CopernicusDtedDataSource.class.toString() + ", not " + dataSource.getClass().toString());
        }
        CopernicusDtedDataSource dtedDataSource = (CopernicusDtedDataSource) dataSource;

        try (InputStream inputStream = Files.newInputStream(dtedFile)) {
            return readElevationFile(inputStream, tileId, dtedDataSource);
        }
    }

    /**
     * Reads a DTED tile from an input stream. The caller retains ownership of the
     * stream.
     *
     * @param inputStream    The input stream.
     * @param tileId         The generic ID of the DTED tile.
     * @param dtedDataSource The original data source of the DTED data.
     * @return An in-memory tile containing the elevation data read from the input
     *         stream.
     * @throws IOException                   the stream has been closed and the
     *                                       contained input stream does not support
     *                                       reading after close, or another I/O
     *                                       error occurs.
     * @throws InterruptedException          if the thread was interrupted while
     *                                       reading from the input stream.
     * @throws InvalidElevationDataException if the data in the DTED file has a
     *                                       wrong format or length.
     */
    protected CopernicusDtedTile readElevationFile(InputStream inputStream, LatLonElevationGridTileId tileId,
            CopernicusDtedDataSource dtedDataSource)
            throws IOException, InterruptedException, InvalidElevationDataException {
        DataInputStream dataInputStream = new DataInputStream(inputStream);

        // Read User Header Label
        byte[] uhl = new byte[UHL_SIZE];
        dataInputStream.readFully(uhl);

        if (uhl[0] != 'U' || uhl[1] != 'H' || uhl[2] != 'L') {
            throw new InvalidElevationDataException("Not a valid DTED file: missing UHL");
        }

        // Number of longitude profiles and latitude samples
        int columns = parseInt(uhl, 46, 4);
        int rows = parseInt(uhl, 50, 4);

        if (columns <= 0 || rows <= 0) {
            throw new InvalidElevationDataException("Invalid DTED dimensions");
        }

        short[] elevationData = new short[rows * columns];

        /**
         * For DTED, the file is stored as longitude profiles, with each profile
         * containing latitude samples from south to north Data layout.<br>
         * {@code columns} is the number of longitude profiles and {@code rows} is the
         * number of latitude samples per profile, following the DTED header
         * terminology.
         */
        byte[] reservedBytes = new byte[7];
        for (int lonIndex = 0; lonIndex < columns; lonIndex++) {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException("DTED file reader interrupted while reading tile "
                        + dtedDataSource.toSourceFormatString(tileId));
            }

            int sentinel = dataInputStream.readUnsignedByte();
            if (sentinel != 0xAA) {
                throw new InvalidElevationDataException("Invalid DTED data record at profile " + lonIndex);
            }

            dataInputStream.readFully(reservedBytes);

            for (int latIndex = 0; latIndex < rows; latIndex++) {
                int value = dataInputStream.readUnsignedShort();

                int magnitude = value & 0x7FFF;
                boolean negative = (value & 0x8000) != 0;

                short elevation = (short) (negative ? -magnitude : magnitude);

                // Place elevation sample at row-major destination
                elevationData[lonIndex * rows + latIndex] = elevation;
            }

            dataInputStream.readFully(reservedBytes, 0, 4);
        }

        int tileWidth = columns;
        int tileHeight = rows;

        return new CopernicusDtedTile(tileId, elevationData, tileWidth, tileHeight, dtedDataSource);
    }

    private static int parseInt(byte[] data, int offset, int length) throws InvalidElevationDataException {
        try {
            return Integer
                    .parseInt(new String(data, offset, length, java.nio.charset.StandardCharsets.US_ASCII).trim());
        } catch (NumberFormatException e) {
            throw new InvalidElevationDataException("Invalid DTED header field", e);
        }
    }
}
