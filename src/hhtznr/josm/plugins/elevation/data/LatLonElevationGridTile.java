package hhtznr.josm.plugins.elevation.data;

import org.openstreetmap.josm.data.coor.ILatLon;
import org.openstreetmap.josm.data.coor.LatLon;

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
     * Value indicating that the data point length of the tile is not valid.
     */
    public static final int INVALID_TILE_LENGTH = 0;

    private final String id;
    private final int idLat;
    private final int idLon;
    private final int tileWidth;
    private final int tileHeight;
    private final ElevationDataSource dataSource;
    private volatile boolean disposed = false;

    /**
     * Creates a new elevation grid tile, which is aligned along latitude-longitude
     * coordinates and has an equal tile length in both dimensions.
     *
     * @param id         The identifier of the tile.
     * @param dataSource The original data source of the tile.
     * @param tileWidth  The number of data points in longitude direction.
     * @param tileHeight The number of data points in latitude direction.
     */
    public LatLonElevationGridTile(String id, ElevationDataSource dataSource, int tileWidth, int tileHeight) {
        this.id = id;
        this.dataSource = dataSource;
        this.tileWidth = tileWidth;
        this.tileHeight = tileHeight;

        int[] latLonID = toLatLonID(id);
        if (latLonID == null) {
            throw new IllegalStateException("toLatLonID() must not return null");
        }
        if (latLonID.length != 2) {
            throw new IllegalStateException(
                    "toLatLonID() must return an array with exactly 2 integers, but is has length = "
                            + latLonID.length);
        }
        idLat = latLonID[0];
        idLon = latLonID[1];
    }

    /**
     * Returns the tile ID.
     *
     * @return The tile ID.
     */
    public String getID() {
        return id;
    }

    /**
     * Returns the signed integer latitude of the tile ID used to identify the tile.
     *
     * @return The identifier latitude of the tile ID.
     */
    public int getLatID() {
        return idLat;
    }

    /**
     * Returns the signed integer longitude of the tile ID used to identify the
     * tile.
     *
     * @return The identifier longitude of the tile ID.
     */
    public int getLonID() {
        return idLon;
    }

    /**
     * This method converts an elevation tile ID into a latitude and a longitude
     * identifying this tile.
     *
     * @param id The identifier string.
     * @return An array of length 2, with the identifying integer latitude at index
     *         0 and the identifying integer longitude at index 1.
     */
    protected abstract int[] toLatLonID(String id);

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
     * Returns the number of data points longitude dimension of the tile.
     *
     * @return The number of data points in longitude tile dimension or
     *         {@link #INVALID_TILE_LENGTH} if the tile length determined from the
     *         source data is inappropriate for the respective tile type.
     */
    public int getTileWidth() {
        return tileWidth;
    }

    /**
     * Returns the number of data points latitude dimension of the tile.
     *
     * @return The number of data points in latitude tile dimension or
     *         {@link #INVALID_TILE_LENGTH} if the tile length determined from the
     *         source data is inappropriate for the respective tile type.
     */
    public int getTileHeight() {
        return tileHeight;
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
    public abstract LatLonEle getLatLonEle(ILatLon latLon, Interpolation interpolation);

    /**
     * Returns whether this tile is valid, i.e. the layout and the data size meet
     * expectations.
     *
     * @return {@code true} if this tile is valid, {@code false} otherwise.
     */
    public abstract boolean isValid();

    /**
     * Returns the elevation at the provided raster indices in latitude and
     * longitude coordinate direction.
     *
     * @param latIndex The index in latitude direction. Range {@code 0} to
     *                 {@link #getTileHeight}{@code - 1}.
     * @param lonIndex The index in longitude direction. Range {@code 0} to
     *                 {@link #getTileWidth}{@code - 1}.
     * @return The elevation value stored at the indices.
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
     * Returns the indices of the elevation value at the tile raster coordinate that
     * is closest to the given coordinate.
     *
     * @param latLon The coordinate for which to determine the indices of the
     *               elevation value at the closest raster position.
     * @return An array of {@code length = 2} which contains the indices of the
     *         elevation value of interest. The value's index in latitude dimension
     *         is stored at array index {@code 0}. The value's index in longitude
     *         dimension is stored at array index {@code 1}.
     */
    protected int[] getClosestIndices(ILatLon latLon) {
        return getClosestIndices(latLon.lat(), latLon.lon());
    }

    /**
     * Returns the indices of the elevation value at the tile raster coordinate that
     * is closest to the given coordinate.
     *
     * @param lat The latitude.
     * @param lon The longitude.
     * @return An array of {@code length = 2} which contains the indices of the
     *         elevation value of interest. The value's index in latitude dimension
     *         is stored at array index {@code 0}. The value's index in longitude
     *         dimension is stored at array index {@code 1}.
     */
    protected int[] getClosestIndices(double lat, double lon) {
        // Determine the array index at which to retrieve the elevation at the given
        // location
        // Accept idLat <= lat <= idLat + 1
        // For idLat + 1 next tile to the north is used
        if (lat < idLat || lat > idLat + 1) {
            throw new IllegalArgumentException("Given latitude " + lat
                    + " is not within latitude range of SRTM tile from " + idLat + " to " + (idLat + 1));
        }
        // Accept idLon <= lon <= idLon + 1
        // For idLon + 1 next tile to the east is used
        if (lon < idLon || lon > idLon + 1) {
            throw new IllegalArgumentException("Given longitude " + lon
                    + " is not within longitude range of SRTM tile from " + idLon + " to " + (idLon + 1));
        }

        // Map lat and lon decimal parts = [0, 1] to lat and lon indices = [0,
        // tileLength - 1]
        int maxLatIndex = tileHeight - 1;
        int maxLonIndex = tileWidth - 1;
        int latIndex = (int) Math.round((lat - idLat) * maxLatIndex);
        int lonIndex = (int) Math.round((lon - idLon) * maxLonIndex);
        return new int[] { latIndex, lonIndex };
    }

    public boolean isDisposed() {
        return disposed;
    }

    /**
     * Disposes the elevation tile.
     */
    protected void dispose() {
        disposed = true;
    }
}
