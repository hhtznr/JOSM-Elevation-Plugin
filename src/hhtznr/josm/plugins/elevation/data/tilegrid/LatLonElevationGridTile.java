package hhtznr.josm.plugins.elevation.data.tilegrid;

import org.openstreetmap.josm.data.coor.ILatLon;
import org.openstreetmap.josm.data.coor.LatLon;

import hhtznr.josm.plugins.elevation.data.ElevationDataSource;
import hhtznr.josm.plugins.elevation.data.coordinate.LatLonEle;

/**
 * Abstract super class for elevation tiles aligned with latitude-longitude
 * coordinates and forming a regular grid.
 *
 * @author Harald Hetzner
 */
public abstract class LatLonElevationGridTile {

    /**
     * Type of elevation data interpolation.
     */
    public static enum Interpolation {
        /**
         * No interpolation.
         */
        NONE("None"),

        /**
         * Bilinear interpolation
         */
        BILINEAR("Bilinear");

        private final String typeName;

        Interpolation(String typeName) {
            this.typeName = typeName;
        }

        /**
         * Returns the name associated with this interpolation type.
         *
         * @return The name of the type.
         */
        @Override
        public String toString() {
            return typeName;
        }

        /**
         * Returns the interpolation type associated with a given name.
         *
         * @param name The name associated with the interpolation type.
         * @return The interpolation type associated with the name or {@code NONE}
         *         otherwise.
         */
        public static Interpolation fromString(String name) {
            for (Interpolation type : Interpolation.values()) {
                if (type.toString().equals(name)) {
                    return type;
                }
            }
            return NONE;
        }
    }

    /**
     * Spatial elevation resolutions.
     */
    public static enum SpatialResolution {
        /**
         * Elevation sampled at 1 arc-second (e.g. SRTM1, GLO-30).
         */
        ARC_SECOND_1("1 arc-second"),

        /**
         * Elevation sampled at 3 arc-seconds (e.g. SRTM3, GLO-90).
         */
        ARC_SECOND_3("3 arc-seconds");

        private final String name;

        /**
         * Creates a new spatial resolution enum item.
         *
         * @param name The name of the spatial resolution.
         */
        SpatialResolution(String name) {
            this.name = name;
        }

        /**
         * Returns the name associated with this SRTM type.
         *
         * @return The name of the type.
         */
        @Override
        public String toString() {
            return name;
        }

        /**
         * Returns the elevation resolution associated with a given name.
         *
         * @param name The name associated with the elevation resolution.
         * @return The spatial resolution associated with the name or
         *         {@code ARC_SECOND_1} otherwise.
         */
        public static SpatialResolution fromString(String name) {
            for (SpatialResolution type : SpatialResolution.values()) {
                if (type.toString().equals(name)) {
                    return type;
                }
            }
            return ARC_SECOND_1;
        }
    }

    /**
     * Value indicating that the data point length of the tile is not valid.
     */
    public static final int INVALID_TILE_LENGTH = 0;

    /**
     * Sample offset for rasters following the <em>pixel-is-point</em> convention.
     * <p>
     * Each sample represents the elevation at a single point. Sample index
     * {@code k} of a tile with {@code n} sample intervals per degree is located at
     * {@code origin + k / n}, where {@code origin} is the integer-degree coordinate
     * of the tile's southern or western edge. The offset is therefore {@code 0.0}
     * samples, and the corner samples lie exactly on integer degrees.
     * <p>
     * Such rasters store one more sample row and column than there are intervals,
     * so adjacent tiles share their edge samples. Examples are SRTM {@code .hgt}
     * files, files in DTED format and the Copernicus DEM in DGED (GeoTIFF) and DTED
     * format ({@code GTRasterTypeGeoKey = RasterPixelIsPoint}). The overlapping
     * samples of adjacent tiles are only guaranteed to be identical if the sample
     * positions coincide, which is not the case if the longitude spacing changes
     * between latitude bands.
     * <p>
     * The value is the fraction of a sample spacing by which sample positions are
     * shifted from the lattice lines. It is used in the conversion between
     * coordinates and fractional sample indices:
     * {@code index = (coordinate - origin) * samplesPerDegree - offset}.
     *
     * @see #PIXEL_IS_AREA_SAMPLE_OFFSET
     */
    public static final double PIXEL_IS_POINT_SAMPLE_OFFSET = 0.0;

    /**
     * Sample offset for rasters following the <em>pixel-is-area</em> convention.
     * <p>
     * Each sample represents the elevation of a cell whose area is bounded by
     * lattice lines, and the sample position is the center of that cell. Sample
     * index {@code k} of a tile with {@code n} samples per degree is located at
     * {@code origin + (k + 0.5) / n}. The offset is therefore half a sample spacing
     * ({@code 0.5} samples), about 15 m at a spacing of 1 arc-second. The cells of
     * adjacent tiles do not overlap, so there is no shared edge sample.
     * <p>
     * Whether a raster uses this convention must be determined from its metadata
     * (for example the GDAL item {@code AREA_OR_POINT} or the GeoTIFF raster-type
     * key), not from the name of the data product. Tiles with a different offset do
     * not share an index lattice, even if their width and height are equal, so
     * index arithmetic across such tiles is not valid.
     *
     * @see #PIXEL_IS_POINT_SAMPLE_OFFSET
     */
    public static final double PIXEL_IS_AREA_SAMPLE_OFFSET = 0.5;

    protected final LatLonElevationGridTileId tileId;
    private final int tileLatLength;
    private final int tileLonLength;

    private final double sampleOffset;
    private final ElevationDataSource dataSource;
    private volatile boolean disposed = false;

    /**
     * Creates a new elevation grid tile, which is aligned along latitude-longitude
     * coordinates and has an equal tile length in both dimensions.
     *
     * @param tileId        The identifier of the tile.
     * @param dataSource    The original data source of the tile.
     * @param tileLatLength The number of elevation samples in latitude direction.
     * @param tileLonLength The number of elevation samples in longitude direction.
     * @param sampleOffset  Sample offset of the tile raster.
     */
    public LatLonElevationGridTile(LatLonElevationGridTileId tileId, ElevationDataSource dataSource, int tileLatLength,
            int tileLonLength, double sampleOffset) {
        this.tileId = tileId;
        this.dataSource = dataSource;
        this.tileLatLength = tileLatLength;
        this.tileLonLength = tileLonLength;
        this.sampleOffset = sampleOffset;
    }

    /**
     * Creates an invalid tile with zero tile length.
     *
     * @param tileId       The identifier of the tile.
     * @param dataSource   The original data source of the tile.
     * @param sampleOffset Sample offset of the tile raster.
     */
    protected LatLonElevationGridTile(LatLonElevationGridTileId tileId, ElevationDataSource dataSource,
            double sampleOffset) {
        this(tileId, dataSource, INVALID_TILE_LENGTH, INVALID_TILE_LENGTH, sampleOffset);
    }

    /**
     * Returns the tile ID.
     *
     * @return The tile ID.
     */
    public LatLonElevationGridTileId getId() {
        return tileId;
    }

    /**
     * Returns a generic string representation of the ID.
     *
     * @return The generic string representation of the ID.
     */
    public String getGenericIdString() {
        return tileId.toString();
    }

    /**
     * Returns a string representation of the ID using the format common for an
     * implementing subclass.
     *
     * @return The native string representation of the ID.
     */
    public abstract String getNativeIdString();

    /**
     * Returns the name of this tile object using the generic ID representation.
     *
     * @see #getGenericIdString()
     * @return The generic name of this tile object.
     */
    public final String getGenericName() {
        return "Elevation tile " + getGenericIdString();
    }

    /**
     * Returns the name of this tile object using the native ID representation.
     *
     * @see #getNativeIdString()
     * @return The native name of this tile object.
     */
    public final String getNativeName() {
        return "Elevation tile " + getNativeIdString();
    }

    /**
     * Returns the sample offset of this elevation tile.
     *
     * @see #PIXEL_IS_POINT_SAMPLE_OFFSET
     * @see #PIXEL_IS_AREA_SAMPLE_OFFSET
     * @return The sample offset.
     */
    public double getSampleOffset() {
        return sampleOffset;
    }

    /**
     * Returns the spatial resolution of the elevation grid tile.
     *
     * @return The spatial resolution of the tile.
     */
    public abstract SpatialResolution getSpatialResolution();

    /**
     * Returns the type designation of the elevation grid tile.
     *
     * @return The type designation (e.g. "SRTM1" or "GLO-30").
     */
    public abstract String getType();

    /**
     * Returns the original source of this elevation tile.
     *
     * @return The original source of this elevation tile or {@code null} if the
     *         tile is invalid.
     */
    public ElevationDataSource getDataSource() {
        return dataSource;
    }

    /**
     * Returns the number of elevation data samples latitude dimension of the tile.
     *
     * @return The number of elevation data samples in latitude tile dimension or
     *         {@link #INVALID_TILE_LENGTH} if the tile length determined from the
     *         source data is inappropriate for the respective tile type.
     */
    public int getLatLength() {
        return tileLatLength;
    }

    /**
     * Returns the number of elevation data samples longitude dimension of the tile.
     *
     * @return The number of elevation data samples in longitude tile dimension or
     *         {@link #INVALID_TILE_LENGTH} if the tile length determined from the
     *         source data is inappropriate for the respective tile type.
     */
    public int getLonLength() {
        return tileLonLength;
    }

    /**
     * Returns the angular interval between adjacent latitude samples, in degrees.
     *
     * @return The latitude interval.
     */
    public abstract double getLatitudeInterval();

    /**
     * Returns the angular interval between adjacent longitude samples, in degrees.
     *
     * @return The longitude interval.
     */
    public abstract double getLongitudeInterval();

    /**
     * Determines whether another elevation tile has the same index lattice as this
     * tile. If so, the same index arithmetic can be used across both tiles.
     *
     * @param otherTile The other elevation tile.
     * @return {@code true} if both tiles have the same sample lengths in latitude
     *         and longitude direction as well as the same sample offset.
     */
    public boolean hasSameLattice(LatLonElevationGridTile otherTile) {
        return getLatLength() == otherTile.getLatLength() && getLonLength() == otherTile.getLonLength()
                && getSampleOffset() == otherTile.getSampleOffset();
    }

    /**
     * Returns an interpolated elevation value ({@link Interpolation#BILINEAR}) or
     * the elevation value of the tile raster location that is closest to the given
     * location ({@link Interpolation#NONE}) along with the coordinate the
     * corresponds to the interpolation coordinate or the raster coordinate where
     * the elevation value was obtained.
     *
     * @param latLon        The coordinate for which to obtain the elevation.
     * @param interpolation The type of interpolation to use.
     * @return The elevation for the given location added to the coordinate.
     */
    public LatLonEle getLatLonEle(ILatLon latLon, Interpolation interpolation) {
        double lat = latLon.lat();
        double lon = latLon.lon();
        double ele;
        if (interpolation == LatLonElevationGridTile.Interpolation.NONE) {
            ele = getNearestSampleElevation(lat, lon);
        } else {
            ele = getBilinearSampleElevation(lat, lon);
        }
        return new LatLonEle(lat, lon, ele);
    }

    /**
     * Converts the provided geographical latitude to the corresponding fractional
     * latitude index of this elevation tile.
     *
     * @param lat The geographical latitude.
     * @return The fractional latitude index.
     */
    protected double latToIndex(double lat) {
        return (lat - tileId.getLatitude()) * getLatLength() - sampleOffset;
    }

    /**
     * Converts the provided geographical longitude to the corresponding fractional
     * longitude index of this elevation tile.
     *
     * @param lon The geographical longitude.
     * @return The fractional longitude index.
     */
    protected double lonToIndex(double lon) {
        return (lon - tileId.getLongitude()) * getLonLength() - sampleOffset;
    }

    /**
     * Returns the elevation value from the nearest sample location.
     *
     * @param lat The geographical latitude where to retrieve the elevation.
     * @param lon The geographical longitude where to retrieve the elevation.
     * @return The retrieved elevation value.
     */
    public double getNearestSampleElevation(double lat, double lon) {
        int latIndex = clamp((int) Math.round(latToIndex(lat)), getLatLength());
        int lonIndex = clamp((int) Math.round(lonToIndex(lon)), getLonLength());
        return getElevation(latIndex, lonIndex);
    }

    /**
     * Returns an elevation value via bilinear interpolation of the four nearest
     * sample locations.<br>
     * Falls back to {@link #getNearestSampleElevation(double, double)} if a sample
     * contributing to the interpolation is a no-data value because interpolation
     * does not provide a meaningful result in this case.
     *
     * @param lat The geographical latitude where to retrieve the elevation.
     * @param lon The geographical longitude where to retrieve the elevation.
     * @return The interpolated elevation value or the nearest elevation value in
     *         the fallback case.
     */
    public double getBilinearSampleElevation(double lat, double lon) {
        double fracLatIndex = latToIndex(lat);
        double fracLonIndex = lonToIndex(lon);

        int latIndex0 = (int) Math.floor(fracLatIndex);
        int lonIndex0 = (int) Math.floor(fracLonIndex);
        double deltaLatIndex = fracLatIndex - latIndex0;
        double deltaLonIndex = fracLonIndex - lonIndex0;

        // Clamp the four corner indices; this collapses to nearest-like
        // behavior in the half-pixel margin at the tile border.
        int latIndex1 = clamp(latIndex0 + 1, getLatLength());
        int lonIndex1 = clamp(lonIndex0 + 1, getLonLength());
        latIndex0 = clamp(latIndex0, getLatLength());
        lonIndex0 = clamp(lonIndex0, getLonLength());

        double ele00 = getElevation(latIndex0, lonIndex0);
        double ele01 = getElevation(latIndex0, lonIndex1);
        double ele10 = getElevation(latIndex1, lonIndex0);
        double ele11 = getElevation(latIndex1, lonIndex1);

        // Perform linear interpolation if coordinate is located on an edge
        // Fall back to nearest sample in case of no-data values
        if (deltaLatIndex == 0) {
            if (deltaLonIndex == 0) {
                return LatLonEle.isValidEle(ele00) ? ele00 : getNearestSampleElevation(lat, lon);
            }
            if (!LatLonEle.isValidEle(ele00) || !LatLonEle.isValidEle(ele01)) {
                return getNearestSampleElevation(lat, lon);
            }
            return ele00 * (1 - deltaLonIndex) + ele01 * deltaLonIndex;
        }
        if (deltaLonIndex == 0) {
            if (!LatLonEle.isValidEle(ele00) || !LatLonEle.isValidEle(ele10)) {
                return getNearestSampleElevation(lat, lon);
            }
            return ele00 * (1 - deltaLatIndex) + ele10 * deltaLatIndex;
        }

        // All four corners contribute when both fractional indices are nonzero.
        if (!LatLonEle.isValidEle(ele00) || !LatLonEle.isValidEle(ele01) || !LatLonEle.isValidEle(ele10)
                || !LatLonEle.isValidEle(ele11)) {
            return getNearestSampleElevation(lat, lon);
        }

        double south = ele00 * (1 - deltaLonIndex) + ele01 * deltaLonIndex;
        double north = ele10 * (1 - deltaLonIndex) + ele11 * deltaLonIndex;
        return south * (1 - deltaLatIndex) + north * deltaLatIndex;
    }

    private static int clamp(int value, int size) {
        return value < 0 ? 0 : (value >= size ? size - 1 : value);
    }

    /**
     * Returns whether this tile is valid, i.e. the layout and the data size meet
     * expectations.
     *
     * @return {@code true} if this tile is valid, {@code false} otherwise.
     */
    public abstract boolean isValid();

    /**
     * Returns the elevation at the provided raster indices in latitude and
     * longitude coordinate direction.<br>
     * {@code latIndex = 0} corresponds to southern edge<br>
     * {@code lonIndex = 0} corresponds to western edge
     *
     * @param latIndex The index in latitude direction. Range {@code 0} to
     *                 {@link #getLatLength}{@code - 1}.
     * @param lonIndex The index in longitude direction. Range {@code 0} to
     *                 {@link #getLonLength}{@code - 1}.
     * @return The elevation value stored at the indices. No-data values are
     *         provided as {@link LatLonEle#NO_VALID_ELEVATION}.
     */
    public abstract double getElevation(int latIndex, int lonIndex);

    /**
     * Returns the size of the tile's elevation data.
     *
     * @return Size of the elevation data in bytes.
     */
    public abstract int getDataSize();

    /**
     * Computes the latitude of a tile raster location specified by its index.
     *
     * @param latIndex The index in latitude dimension.
     * @return The latitude that corresponds with the given raster index.
     */
    public abstract double getRasterLat(int latIndex);

    /**
     * Computes the longitude of a tile raster location specified by its index.
     *
     * @param lonIndex The index in longitude dimension.
     * @return The longitude that corresponds with the given raster index.
     */
    public abstract double getRasterLon(int lonIndex);

    /**
     * Computes the coordinate of a tile raster location specified by its indices.
     *
     * @param latIndex The index in latitude dimension.
     * @param lonIndex The index in longitude dimension.
     * @return The latitude-longitude coordinate that corresponds with the given
     *         raster indices.
     */
    public LatLon getRasterLatLon(int latIndex, int lonIndex) {
        return new LatLon(getRasterLat(latIndex), getRasterLon(lonIndex));
    }

    /**
     * Returns the indices of the elevation sample at the tile raster coordinate
     * that is nearest to the given coordinate.
     *
     * @param latLon The coordinate for which to determine the indices of the
     *               elevation sample at the nearest raster position.
     * @return An array of {@code length = 2} which contains the indices of the
     *         elevation sample of interest. The sample's index in latitude
     *         dimension is stored at array index {@code 0}. The sample's index in
     *         longitude dimension is stored at array index {@code 1}.
     */
    protected int[] getNearestIndices(ILatLon latLon) {
        return getNearestIndices(latLon.lat(), latLon.lon());
    }

    /**
     * Returns the indices of the elevation sample at the tile raster coordinate
     * that is nearest to the given coordinate.
     *
     * @param lat The latitude.
     * @param lon The longitude.
     * @return An array of {@code length = 2} which contains the indices of the
     *         elevation sample of interest. The sample's index in latitude
     *         dimension is stored at array index {@code 0}. The sample's index in
     *         longitude dimension is stored at array index {@code 1}.
     */
    protected int[] getNearestIndices(double lat, double lon) {
        int idLat = tileId.getLatitude();
        // Determine the array index at which to retrieve the elevation at the given
        // location
        // Accept idLat <= lat <= idLat + 1
        // For idLat + 1 next tile to the north is used
        if (lat < idLat || lat > idLat + 1) {
            throw new IllegalArgumentException("Given latitude " + lat
                    + " is not within latitude range of SRTM tile from " + idLat + " to " + (idLat + 1));
        }
        int idLon = tileId.getLongitude();
        // Accept idLon <= lon <= idLon + 1
        // For idLon + 1 next tile to the east is used
        if (lon < idLon || lon > idLon + 1) {
            throw new IllegalArgumentException("Given longitude " + lon
                    + " is not within longitude range of SRTM tile from " + idLon + " to " + (idLon + 1));
        }

        // Map lat and lon decimal parts = [0, 1] to lat and lon indices = [0,
        // tileLength - 1]
        int maxLatIndex = tileLatLength - 1;
        int maxLonIndex = tileLonLength - 1;
        int latIndex = (int) Math.round((lat - idLat) * maxLatIndex);
        int lonIndex = (int) Math.round((lon - idLon) * maxLonIndex);
        return new int[] { latIndex, lonIndex };
    }

    /**
     * Returns whether this tile has been disposed.
     *
     * @return {@code true} if this tile has been disposed, {@code false} otherwise.
     */
    public boolean isDisposed() {
        return disposed;
    }

    /**
     * Disposes the elevation tile.
     */
    public void dispose() {
        disposed = true;
    }
}
