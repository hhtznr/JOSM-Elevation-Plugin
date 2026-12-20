package hhtznr.josm.plugins.elevation.io;

import java.io.BufferedInputStream;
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
    private static final int DSI_SIZE = 648;
    private static final int ACC_SIZE = 2700;
    private static final int UHL_LONGITUDE_ORIGIN_OFFSET = 4;
    private static final int UHL_LATITUDE_ORIGIN_OFFSET = 12;
    private static final int UHL_LONGITUDE_INTERVAL_OFFSET = 20;
    private static final int UHL_LATITUDE_INTERVAL_OFFSET = 24;
    private static final int UHL_COLUMNS_OFFSET = 47;
    private static final int UHL_ROWS_OFFSET = 51;
    private static final double TENTHS_OF_ARCSECONDS_PER_DEGREE = 36000.0;
    private static final double TILE_EXTENT_TOLERANCE = 1e-6;
    private static final double ORIGIN_TOLERANCE = 1e-8;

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
     * stream.<br>
     * DTED stores longitude profiles west to east, with each profile's latitude
     * samples running south to north.
     *
     * @param inputStream    The input stream.
     * @param tileId         The generic ID of the DTED tile.
     * @param dtedDataSource The original data source of the DTED data.
     * @return An in-memory tile containing the elevation data read from the input
     *         stream. The tile data is organized in latitude-major order.
     * @throws IOException                   the stream has been closed and the
     *                                       contained input stream does not support
     *                                       reading after close, or another I/O
     *                                       error occurs.
     * @throws InterruptedException          if the thread was interrupted while
     *                                       reading from the input stream.
     * @throws InvalidElevationDataException if the data in the DTED file has a
     *                                       wrong format or length.
     */
    public CopernicusDtedTile readElevationFile(InputStream inputStream, LatLonElevationGridTileId tileId,
            CopernicusDtedDataSource dtedDataSource)
            throws IOException, InterruptedException, InvalidElevationDataException {
        DataInputStream dataInputStream = new DataInputStream(new BufferedInputStream(inputStream));

        // Read User Header Label
        byte[] uhl = new byte[UHL_SIZE];
        dataInputStream.readFully(uhl);

        if (uhl[0] != 'U' || uhl[1] != 'H' || uhl[2] != 'L') {
            throw new InvalidElevationDataException("Not a valid DTED file: missing UHL");
        }

        byte[] dsi = new byte[DSI_SIZE];
        dataInputStream.readFully(dsi);
        if (dsi[0] != 'D' || dsi[1] != 'S' || dsi[2] != 'I') {
            throw new InvalidElevationDataException("Not a valid DTED file: missing DSI");
        }

        byte[] acc = new byte[ACC_SIZE];
        dataInputStream.readFully(acc);
        if (acc[0] != 'A' || acc[1] != 'C' || acc[2] != 'C') {
            throw new InvalidElevationDataException("Not a valid DTED file: missing ACC");
        }

        // Validate alignment of the southwesternmost sample with the tile ID.
        double rasterOriginLon = parseCoordinate(uhl, UHL_LONGITUDE_ORIGIN_OFFSET, true);
        double rasterOriginLat = parseCoordinate(uhl, UHL_LATITUDE_ORIGIN_OFFSET, false);
        double longitudeInterval = parseInterval(uhl, UHL_LONGITUDE_INTERVAL_OFFSET);
        double latitudeInterval = parseInterval(uhl, UHL_LATITUDE_INTERVAL_OFFSET);

        // Number of longitude profiles and latitude samples. UHL field offsets
        // below are zero-based; the DTED specification numbers fields from one.
        int columns = parseInt(uhl, UHL_COLUMNS_OFFSET, 4);
        int rows = parseInt(uhl, UHL_ROWS_OFFSET, 4);
        if (columns < 2 || rows < 2) {
            throw new InvalidElevationDataException("Invalid DTED dimensions");
        }
        validateTileGeometry(tileId, rasterOriginLat, rasterOriginLon, latitudeInterval, longitudeInterval, rows,
                columns);

        short[] elevationData = new short[rows * columns];

        /**
         * For DTED, the file is stored as longitude profiles from west to east, with
         * each profile containing latitude samples from south to north data layout.<br>
         * {@code columns} is the number of longitude profiles and {@code rows} is the
         * number of latitude samples per profile, following the DTED header
         * terminology.
         */
        byte[] reservedBytes = new byte[7];
        byte[] profileData = new byte[rows * Short.BYTES];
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
            dataInputStream.readFully(profileData);

            for (int latIndex = 0, byteIndex = 0; latIndex < rows; latIndex++, byteIndex += Short.BYTES) {
                int value = ((profileData[byteIndex] & 0xFF) << 8) | (profileData[byteIndex + 1] & 0xFF);

                int magnitude = value & 0x7FFF;
                boolean negative = (value & 0x8000) != 0;

                short elevation = (short) (negative ? -magnitude : magnitude);

                elevationData[latIndex * columns + lonIndex] = elevation;
            }

            dataInputStream.readFully(reservedBytes, 0, 4);
        }

        int tileLonLength = columns;
        int tileLatLength = rows;

        return new CopernicusDtedTile(tileId, elevationData, tileLatLength, tileLonLength, latitudeInterval,
                longitudeInterval, dtedDataSource);
    }

    private static double parseCoordinate(byte[] data, int offset, boolean longitude)
            throws InvalidElevationDataException {
        String coordinate = new String(data, offset, 8, java.nio.charset.StandardCharsets.US_ASCII);
        int degrees = parseInt(data, offset, 3);
        int minutes = parseInt(data, offset + 3, 2);
        int seconds = parseInt(data, offset + 5, 2);
        char hemisphere = coordinate.charAt(7);
        boolean validHemisphere = longitude ? hemisphere == 'E' || hemisphere == 'W'
                : hemisphere == 'N' || hemisphere == 'S';
        int maxDegrees = longitude ? 180 : 90;
        if (!validHemisphere || minutes > 59 || seconds > 59 || degrees > maxDegrees
                || (degrees == maxDegrees && (minutes != 0 || seconds != 0))) {
            throw new InvalidElevationDataException(
                    "Invalid DTED " + (longitude ? "longitude" : "latitude") + " origin in UHL");
        }

        double value = degrees + minutes / 60.0 + seconds / 3600.0;
        return hemisphere == 'W' || hemisphere == 'S' ? -value : value;
    }

    private static double parseInterval(byte[] data, int offset) throws InvalidElevationDataException {
        int interval = parseInt(data, offset, 4);
        if (interval <= 0) {
            throw new InvalidElevationDataException("Invalid DTED raster interval in UHL: " + interval);
        }
        // UHL intervals are specified in tenths of an arc-second.
        return interval / TENTHS_OF_ARCSECONDS_PER_DEGREE;
    }

    private static void validateTileGeometry(LatLonElevationGridTileId tileId, double rasterOriginLat,
            double rasterOriginLon, double latitudeInterval, double longitudeInterval, int rows, int columns)
            throws InvalidElevationDataException {
        if (Math.abs(rasterOriginLat - tileId.getLatitude()) > ORIGIN_TOLERANCE
                || Math.abs(rasterOriginLon - tileId.getLongitude()) > ORIGIN_TOLERANCE) {
            throw new InvalidElevationDataException("DTED UHL origin (" + rasterOriginLat + ", " + rasterOriginLon
                    + ") does not match tile ID " + tileId.toCopernicusId());
        }

        double latitudeExtent = (rows - 1) * latitudeInterval;
        double longitudeExtent = (columns - 1) * longitudeInterval;
        if (Math.abs(latitudeExtent - CopernicusDtedTile.COPERNICUS_DTED_TILE_ARC_DEGREES) > TILE_EXTENT_TOLERANCE
                || Math.abs(longitudeExtent
                        - CopernicusDtedTile.COPERNICUS_DTED_TILE_ARC_DEGREES) > TILE_EXTENT_TOLERANCE) {
            throw new InvalidElevationDataException("DTED raster dimensions and intervals do not span one degree");
        }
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
