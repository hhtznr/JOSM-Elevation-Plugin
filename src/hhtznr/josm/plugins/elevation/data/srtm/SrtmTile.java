package hhtznr.josm.plugins.elevation.data.srtm;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.openstreetmap.josm.data.coor.ILatLon;

import hhtznr.josm.plugins.elevation.data.ElevationDataSource;
import hhtznr.josm.plugins.elevation.data.coordinate.LatLonEle;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationGridTile;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationGridTileId;
import hhtznr.josm.plugins.elevation.io.SrtmFileReader;
import hhtznr.josm.plugins.elevation.math.BiLinearInterpolation;

/**
 * Class {@link SrtmTile} provides an in-memory representation of elevation data
 * from SRTM files and methods to work with the data.
 *
 * <b>SRTM tiles</b>
 *
 * Source: https://lpdaac.usgs.gov/documents/179/SRTM_User_Guide_V3.pdf
 *
 * The names of individual data tiles refer to the latitude and longitude of the
 * south west (lower left) corner of the tile. For example, N37W105 has its
 * lower left corner at 37°N latitude and 105°W longitude and covers (slightly
 * more than) the area 37-38°N and 104-105°W. To be more exact, the file name
 * coordinates refer to the geometric center of the lower-left pixel, and all
 * edge pixels of the tile are centered on whole-degree lines of latitude and/or
 * longitude. The unit of elevation is meters as referenced to the WGS84/EGM96
 * geoid (NGA, 1997; Lemoine, 1998).
 *
 * SRTM1 data are sampled at 1 arc-second of latitude and longitude and each
 * file contains 3,601 lines and 3,601 samples. The rows at the north and south
 * edges, as well as the columns at the east and west edges of each tile,
 * overlap, and are identical to, the edge rows and columns in the adjacent
 * tile. SRTM3 data are sampled at 3 arc-seconds and contain 1,201 lines and
 * 1,201 samples with similar overlapping rows and columns.
 *
 * The data are in "geographic " projection (also known as Equirectangular or
 * Plate Carrée), which means the data is presented with respectively equal
 * intervals of latitude and longitude in the vertical and horizontal
 * dimensions. More technically, the projection maps meridians to vertical
 * straight lines of constant spacing, and circles of latitude (“parallels”) to
 * horizontal straight lines of constant spacing. This might be thought of as no
 * projection at all, but simply a latitude-longitude data array.
 *
 * [...]
 *
 * Voids in Versions 1.0 and 2.1 are flagged with the value -32,768. There are
 * no voids in Version 3.0.
 *
 * <b>Geographic latitude and longitude</b>
 *
 * Source: https://en.wikipedia.org/wiki/Decimal_degrees
 *
 * Positive latitudes are north of the equator, negative latitudes are south of
 * the equator. Positive longitudes are east of the Prime Meridian; negative
 * longitudes are west of the Prime Meridian. Latitude and longitude are usually
 * expressed in that sequence, latitude before longitude.
 *
 * @author Harald Hetzner
 */
public class SrtmTile extends LatLonElevationGridTile {

    /**
     * Value indicating voids in SRTM data. It would only be needed for version 1.0
     * and 2.1 since there are no voids in version 3.0 data. However, it is also
     * used to indicate missing data if elevation data cannot be obtained for other
     * reasons.
     *
     * See https://lpdaac.usgs.gov/documents/179/SRTM_User_Guide_V3.pdf
     */
    public static final short SRTM_DATA_VOID = -32768;

    /**
     * The number of rows and columns of elevation data points in an SRTM1 file.
     *
     * See https://lpdaac.usgs.gov/documents/179/SRTM_User_Guide_V3.pdf
     */
    public static final int SRTM1_TILE_LENGTH = 3601;

    /**
     * The number of elevation samples per degree of latitude or longitude in an
     * SRTM1 tile.
     */
    public static final int SRTM1_SAMPLES_PER_DEGREE = SRTM1_TILE_LENGTH - 1;

    /**
     * The number of rows and columns of elevation data points in an SRTM3 file.
     *
     * See https://lpdaac.usgs.gov/documents/179/SRTM_User_Guide_V3.pdf
     */
    public static final int SRTM3_TILE_LENGTH = 1201;

    /**
     * The number of elevation samples per degree of latitude or longitude in an
     * SRTM3 tile.
     */
    public static final int SRTM3_SAMPLES_PER_DEGREE = SRTM3_TILE_LENGTH - 1;

    /**
     * The geographic vertical and horizontal dimensions of an SRTM tile: 1°.
     */
    public static final double SRTM_TILE_ARC_DEGREES = 1.0;

    /**
     * The angular step in latitude and longitude in between two adjacent SRTM1 data
     * points.
     */
    public static final double SRTM1_SAMPLE_INTERVAL = SRTM_TILE_ARC_DEGREES / SRTM1_SAMPLES_PER_DEGREE;

    /**
     * The angular step in latitude and longitude in between two adjacent SRTM3 data
     * points.
     */
    public static final double SRTM3_SAMPLE_INTERVAL = SRTM_TILE_ARC_DEGREES / SRTM3_SAMPLES_PER_DEGREE;

    /**
     * Regular expression pattern for matching the components of an SRTM tile ID
     * denoting the latitude and longitude of its south west corner.
     */
    public static final Pattern SRTM_TILE_ID_PATTERN = Pattern.compile("^(([NS])(\\d{2})([EW])(\\d{3}))");

    private final Type type;
    private short[] elevationData = null;
    private volatile boolean valid = false;
    private final Object lifeCycleLock = new Object();

    /**
     * SRTM file types (SRTM1, SRTM3).
     */
    public static enum Type {
        /**
         * SRTM1: elevation sampled at 1 arc-second
         */
        SRTM1("SRTM1"),

        /**
         * SRTM3: elevation sampled at 3 arc-seconds
         */
        SRTM3("SRTM3");

        private final String typeName;

        Type(String typeName) {
            this.typeName = typeName;
        }

        /**
         * Returns the name associated with this SRTM type.
         *
         * @return The name of the type.
         */
        @Override
        public String toString() {
            return typeName;
        }

        /**
         * Returns the SRTM type associated with a given name.
         *
         * @param name The name associated with the SRTM type.
         * @return The SRTM type associated with the name or {@code SRTM1} otherwise.
         */
        public static Type fromString(String name) {
            for (Type type : Type.values()) {
                if (type.toString().equals(name)) {
                    return type;
                }
            }
            return SRTM1;
        }
    }

    /**
     * Creates a new SRTM tile.<br>
     * SRTM is sampled as pixel-is-point.
     *
     * @param tileId        The generic ID of the SRTM tile.
     * @param elevationData The elevation data points or {@code null} if no data is
     *                      available.
     * @param dataSource    The original source of this SRTM tile.
     */
    public SrtmTile(LatLonElevationGridTileId tileId, short[] elevationData, SrtmDataSource dataSource) {
        super(tileId, dataSource, getSamplesPerDegree(dataSource.getSrtmTileType()),
                getSamplesPerDegree(dataSource.getSrtmTileType()), PIXEL_IS_POINT_SAMPLE_OFFSET);
        this.type = dataSource.getSrtmTileType();
        this.elevationData = elevationData;

        if (elevationData == null) {
            valid = false;
        } else if (type == Type.SRTM1) {
            valid = elevationData.length == SRTM1_TILE_LENGTH * SRTM1_TILE_LENGTH;
        } else {
            valid = elevationData.length == SRTM3_TILE_LENGTH * SRTM3_TILE_LENGTH;
        }
    }

    /**
     * Creates an invalid SRTM tile.
     *
     * @param tileId The generic ID of the SRTM tile.
     * @param type   The SRTM type.
     */
    private SrtmTile(LatLonElevationGridTileId tileId, Type type) {
        super(tileId, null, PIXEL_IS_POINT_SAMPLE_OFFSET);
        this.type = type;
        this.elevationData = null;
        this.valid = false;
    }

    private static int getSamplesPerDegree(Type type) {
        if (type == Type.SRTM1) {
            return SRTM1_SAMPLES_PER_DEGREE;
        }
        if (type == Type.SRTM3) {
            return SRTM3_SAMPLES_PER_DEGREE;
        }
        throw new IllegalArgumentException("Unhandled SRTM type: " + type.toString());
    }

    /**
     * Creates an invalid SRTM tile without data.
     *
     * @param tileId The generic ID of the SRTM tile.
     * @param type   The type of the SRTM tile.
     * @return An SRTM tile with the provided parameters, but without data.
     */
    public static SrtmTile createInvalidTile(LatLonElevationGridTileId tileId, Type type) {
        return new SrtmTile(tileId, type);
    }

    /**
     * Returns the spatial resolution of the specified SRTM type.
     *
     * @param srtmType The SRTM type.
     * @return The spatial resolution.
     */
    public static SpatialResolution getSpatialResolution(Type srtmType) {
        if (srtmType == Type.SRTM1) {
            return SpatialResolution.ARC_SECOND_1;
        }
        return SpatialResolution.ARC_SECOND_3;
    }

    @Override
    public SpatialResolution getSpatialResolution() {
        return getSpatialResolution(type);
    }

    @Override
    public String getType() {
        return type.toString();
    }

    /**
     * Returns the tile type.
     *
     * @return The type of the tile.
     */
    public Type getSrtmType() {
        return type;
    }

    /**
     * Returns whether this SRTM tile actually contains elevation data of the
     * expected data length.
     *
     * @return {@code true} if elevation data is present and the data size
     *         corresponds to the expected size.
     */
    @Override
    public boolean isValid() {
        synchronized (lifeCycleLock) {
            return valid;
        }
    }

    @Override
    public double getElevation(int latIndex, int lonIndex) {
        if (elevationData == null) {
            return LatLonEle.NO_VALID_ELEVATION;
        }

        // SRTM has eastern column overlapping with adjacent tile
        int storedLonLength = getLonLength() + 1;

        short elevation = elevationData[latIndex * storedLonLength + lonIndex];
        if (elevation == SRTM_DATA_VOID) {
            return LatLonEle.NO_VALID_ELEVATION;
        }
        return elevation;
    }

    @Override
    public int getDataSize() {
        if (elevationData == null) {
            return 0;
        }
        // Data size in bytes
        return elevationData.length * Short.BYTES;
    }

    @Override
    public double getLatitudeInterval() {
        if (type == Type.SRTM1) {
            return SRTM1_SAMPLE_INTERVAL;
        }
        return SRTM3_SAMPLE_INTERVAL;
    }

    @Override
    public double getLongitudeInterval() {
        if (type == Type.SRTM1) {
            return SRTM1_SAMPLE_INTERVAL;
        }
        return SRTM3_SAMPLE_INTERVAL;
    }

    /**
     * Returns an interpolated elevation value ({@link Interpolation#BILINEAR}) or
     * the elevation value of the tile raster location that is closest to the given
     * location ({@link Interpolation#NONE}) along with the coordinate the
     * corresponds to the interpolation coordinate or the raster coordinate where
     * the elevation value was obtained.
     *
     * see
     * {@link SrtmFileReader#readElevationFile(LatLonElevationGridTileId, ElevationDataSource)}
     *
     * <b>Data order of an uncompressed SRTM file</b>
     *
     * Source: https://lpdaac.usgs.gov/documents/179/SRTM_User_Guide_V3.pdf
     *
     * <i>The data are stored in row major order, meaning all the data for the
     * northernmost row, row 1, are followed by all the data for row 2, and so
     * on.</i>
     *
     * <b>Latitude and longitude</b>
     *
     * Source: https://en.wikipedia.org/wiki/Decimal_degrees
     *
     * Positive latitudes are north of the equator, negative latitudes are south of
     * the equator. Positive longitudes are east of the Prime Meridian; negative
     * longitudes are west of the Prime Meridian.
     *
     * <b>Schematic for four "symmetrical" tiles in quadrants defined by Equator and
     * Prime Meridian</b>
     *
     * <pre>{@code
     *                 Prime Meridian
     *            Q2        lat         Q1
     *                       ^
     *  ->N04W008---N04W007  | ->N04E007---N04E008
     *    |               |  |   |               |
     *    |   N3+ / W7+   |  |   |   N3+ / E7+   |
     *    |               |  |   |               |
     *   *N03W008---N03W007  |  *N03E007---N03E008
     *                       |
     *  <--------------------+---------------------> lon / Equator
     *                       |
     *  ->S03W008---S03W007  | ->S03E007---S03E008
     *    |               |  |   |               |
     *    |   S3+ / W7+   |  |   |   S3+ / E7+   |
     *    |               |  |   |               |
     *   *S04W008---S04W007  |  *S04E007---S04E008
     *                       v
     *           Q3                     Q4
     *
     *   -> 1st data row: northernmost row
     *    * tile name: south west (lower left) corner
     * }</pre>
     *
     * @param latLon        The coordinate for which to obtain the elevation.
     * @param interpolation The type of interpolation to use.
     * @return The elevation for the given location or {@code SRTM_DATA_VOID} if no
     *         data is available.
     */
    @Override
    @Deprecated
    public LatLonEle getLatLonEle(ILatLon latLon, Interpolation interpolation) {
        if (!isValid()) {
            // Return a LatLonEle without valid elevation
            return new LatLonEle(latLon);
        }

        double idLat = getId().getLatitude();
        double idLon = getId().getLongitude();

        // Determine the array index at which to retrieve the elevation at the given
        // location
        double lat = latLon.lat();
        double lon = latLon.lon();
        // Accept idLat <= lat < idLat + 1
        // For idLat + 1 next tile to the north is used
        if (lat < idLat || lat > idLat + SRTM_TILE_ARC_DEGREES) {
            throw new IllegalArgumentException("Given latitude " + lat
                    + " is not within latitude range of SRTM tile from " + idLat + " to " + (idLat + 1));
        }
        // Accept idLon <= lon < idLon + 1
        // For idLon + 1 next tile to the east is used
        if (lon < idLon || lon > idLon + SRTM_TILE_ARC_DEGREES) {
            throw new IllegalArgumentException("Given longitude " + lon
                    + " is not within longitude range of SRTM tile from " + idLon + " to " + (idLon + 1));
        }

        // latLength and lonLength are already reduced by 1
        // Tile length is greater by 1 because it contains edge overlap
        int maxLatIndex = getLatLength();
        int maxLonIndex = getLonLength();
        double latEleIndexD = (lat - idLat) * maxLatIndex;
        double lonEleIndexD = (lon - idLon) * maxLonIndex;
        int latEleIndex = (int) Math.round(latEleIndexD);
        int lonEleIndex = (int) Math.round(lonEleIndexD);

        // Compute the tile raster coordinates of the elevation value
        if (interpolation == Interpolation.NONE) {
            lat = getRasterLat(latEleIndex);
            lon = getRasterLon(lonEleIndex);
            double ele = getElevation(latEleIndex, lonEleIndex);
            return new LatLonEle(lat, lon, ele);
        }

        // Compute 4 indices of the raster cell, the given coordinate is located in
        int indexSouth;
        int indexNorth;
        int indexWest;
        int indexEast;

        // The case where the coordinate point latitude corresponds to the smallest
        // latitude covered by the tile requires special consideration, because
        // otherwise we would decide for the case, where interpolation would take place
        // out of bounds of the tile
        if (lat == idLat || latEleIndex < latEleIndexD) {
            indexSouth = latEleIndex;
            indexNorth = latEleIndex + 1;
        } else {
            indexSouth = latEleIndex - 1;
            indexNorth = latEleIndex;
        }

        // The case where the coordinate point longitude corresponds to the smallest
        // longitude covered by the tile requires special consideration, because
        // otherwise we would decide for the case, where interpolation would take place
        // out of bounds of the tile
        if (lon == idLon || lonEleIndex < lonEleIndexD) {
            indexWest = lonEleIndex;
            indexEast = lonEleIndex + 1;
        } else {
            indexWest = lonEleIndex - 1;
            indexEast = lonEleIndex;
        }

        LatLonEle southWest = new LatLonEle(getRasterLat(indexSouth), getRasterLon(indexWest),
                getElevation(indexSouth, indexWest));
        LatLonEle northWest = new LatLonEle(getRasterLat(indexNorth), getRasterLon(indexWest),
                getElevation(indexNorth, indexWest));
        LatLonEle southEast = new LatLonEle(getRasterLat(indexSouth), getRasterLon(indexEast),
                getElevation(indexSouth, indexEast));
        LatLonEle northEast = new LatLonEle(getRasterLat(indexNorth), getRasterLon(indexEast),
                getElevation(indexNorth, indexEast));

        double ele = BiLinearInterpolation.interpolate(southWest, northWest, southEast, northEast, latLon);
        return new LatLonEle(lat, lon, ele);
    }

    @Override
    public double getRasterLat(int latIndex) {
        return getId().getLatitude() + latIndex / (double) getLatLength(); // * SRTM_TILE_ARC_DEGREES
    }

    @Override
    public double getRasterLon(int lonIndex) {
        return getId().getLongitude() + lonIndex / (double) getLonLength(); // * SRTM_TILE_ARC_DEGREES
    }

    /**
     * Computes the indices of the elevation sample at the tile raster coordinate
     * that is nearest to the given coordinate.
     *
     * @param latLon     The coordinate for which to determine the indices of the
     *                   elevation sample at the closest raster position.
     * @param resolution The spatial resolution for which to compute the indices.
     * @return An array of {@code length = 2} which contains the indices of the
     *         elevation sample of interest. The sample's index in latitude
     *         dimension is stored at array index {@code 0}. The sample's index in
     *         longitude dimension is stored at array index {@code 1}.
     */
    public static int[] getNearestIndices(ILatLon latLon, SpatialResolution resolution) {
        return getNearestIndices(latLon.lat(), latLon.lon(), resolution);
    }

    /**
     * Computes the indices of the elevation sample at the tile raster coordinate
     * that is nearest to the given coordinate.
     *
     * @param lat        The latitude.
     * @param lon        The longitude.
     * @param resolution The spatial resolution for which to compute the indices.
     * @return An array of {@code length = 2} which contains the indices of the
     *         elevation sample of interest. The sample's index in latitude
     *         dimension is stored at array index {@code 0}. The sample's index in
     *         longitude dimension is stored at array index {@code 1}.
     */
    public static int[] getNearestIndices(double lat, double lon, SpatialResolution resolution) {
        int tileLatLength;
        if (resolution == SpatialResolution.ARC_SECOND_1) {
            tileLatLength = SRTM1_SAMPLES_PER_DEGREE;
        } else if (resolution == SpatialResolution.ARC_SECOND_3) {
            tileLatLength = SRTM3_SAMPLES_PER_DEGREE;
        } else {
            throw new IllegalArgumentException("Unhandled SRTM type: " + resolution.toString());
        }
        // SRTM has the same sample count in both directions
        int tileLonLength = tileLatLength;

        int idLat = (int) Math.floor(lat);
        int idLon = (int) Math.floor(lon);
        // Map lat and lon decimal parts = [0, 1] to lat and lon indices = [0,
        // tileLength - 1]
        int maxLatIndex = tileLatLength - 1;
        int maxLonIndex = tileLonLength - 1;
        int latIndex = (int) Math.round((lat - idLat) * maxLatIndex);
        int lonIndex = (int) Math.round((lon - idLon) * maxLonIndex);
        return new int[] { latIndex, lonIndex };
    }

    /**
     * Returns the appropriate SRTM tile ID for the given coordinate. The format of
     * the ID is <code>[N|S]nn[W|E]mmm</code> where <code>nn</code> is the integral
     * latitude without decimal places and <code>mmm</code> is the integral
     * longitude of the south west (lower left) corner of the tile.
     *
     * @param latLon The coordinate to get the SRTM tile ID for.
     * @return The ID of the SRTM tile.
     */
    public static String getTileId(ILatLon latLon) {
        // Integer part of latitude and longitude
        // https://stackoverflow.com/questions/54629033/cast-to-int-vs-math-floor
        int integerLat = (int) Math.floor(latLon.lat());
        int integerLon = (int) Math.floor(latLon.lon());

        return getTileId(integerLat, integerLon);
    }

    /**
     * Returns the SRTM tile ID that corresponds to the given integer coordinates
     * (full degrees) that denote the south west (lower left) corner of the SRTM
     * tile.
     *
     * @param lat The integer latitude of the lower left corner of the SRTM tile.
     * @param lon The integer longitude of the lower left corner of the SRTM tile.
     * @return The ID of the SRTM tile.
     */
    public static String getTileId(int lat, int lon) {
        String latPrefix = "N";
        // Negative latitudes are south of the equator
        if (lat < 0) {
            latPrefix = "S";
            lat = -lat;
        }

        String lonPrefix = "E";
        // Negative longitudes are west of the Prime Meridian
        if (lon < 0) {
            lonPrefix = "W";
            lon = -lon;
        }

        return String.format("%s%02d%s%03d", latPrefix, lat, lonPrefix, lon);
    }

    @Override
    public String getIdString() {
        return getId().toSrtmId();
    }

    /**
     * Parses the latitude and longitude values from an SRTM tile ID.
     *
     * @param srtmTileId The SRTM tile ID to parse.
     * @return The latitude-longitude elevation grid tile ID that corresponds to the
     *         SRTM tile ID.
     */
    public static LatLonElevationGridTileId parseLatLonFromTileId(String srtmTileId) {
        Matcher matcher = SRTM_TILE_ID_PATTERN.matcher(srtmTileId);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("SRTM tile ID '" + srtmTileId + "' is malformed");
        }
        String latPrefix = matcher.group(2);
        int lat = Integer.parseInt(matcher.group(3));
        String lonPrefix = matcher.group(4);
        int lon = Integer.parseInt(matcher.group(5));
        if (latPrefix.equals("S")) {
            lat = -lat;
        }
        if (lonPrefix.equals("W")) {
            lon = -lon;
        }
        if (lat >= 90 || lat < -90 || lon >= 180 || lon < -180) {
            throw new IllegalArgumentException("Latitude or longitude of SRTM tile ID '" + srtmTileId
                    + "' are outside bounds -90 <= lat < 90, -180 <= lon < 180.");
        }
        return new LatLonElevationGridTileId(lat, lon);
    }

    /**
     * Returns whether the provided text is a valid SRTM tile ID.
     *
     * @param text The text to check.
     * @return {@code true} if the text is a valid SRTM tile ID.
     */
    public static boolean isValidSrtmTileId(String text) {
        try {
            SrtmTile.parseLatLonFromTileId(text);
        } catch (IllegalArgumentException e) {
            return false;
        }
        return true;
    }

    /**
     * Returns whether the size of SRTM data corresponds to a specified type.
     *
     * @param type The SRTM data type (SRTM1 or SRTM3).
     * @param data The SRTM data
     * @return {@code true} if the size of the data array corresponds to SRTM type.
     *         {@code false} otherwise or if {@code null} is provided as input.
     */
    public static boolean isTypeMatchingDataSize(Type type, short[] data) {
        if (data == null) {
            return false;
        }
        if (type == Type.SRTM1) {
            return data.length == SRTM1_TILE_LENGTH * SRTM1_TILE_LENGTH;
        }
        if (type == Type.SRTM3) {
            return data.length == SRTM3_TILE_LENGTH * SRTM3_TILE_LENGTH;
        }
        return false;
    }

    /**
     * Disposes the SRTM tile by setting its data to {@code null} and flagging it as
     * invalid.
     */
    @Override
    public void dispose() {
        synchronized (lifeCycleLock) {
            valid = false;
            elevationData = null;
            super.dispose();
        }
    }
}
