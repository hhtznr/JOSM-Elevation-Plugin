package hhtznr.josm.plugins.elevation.data.tilegrid;

import java.util.Objects;

import org.openstreetmap.josm.data.coor.ILatLon;

/**
 * This class is used to identify tiles from latitude-longitude elevation grids
 * like SRTM and Copernicus DTED.
 *
 * @author Harald Hetzner
 */
public class LatLonElevationGridTileId {

    private final int lat;
    private final int lon;

    /**
     * Creates a new latitude-longitude elevation grid tile ID.
     *
     * @param lat The latitude identifier.
     * @param lon The longitude identifier.
     */
    public LatLonElevationGridTileId(int lat, int lon) {
        if (lat < -90 || lat >= 90) {
            throw new IllegalArgumentException("Invalid latitude: " + lat);
        }
        if (lon < -180 || lon >= 180) {
            throw new IllegalArgumentException("Invalid longitude: " + lon);
        }
        this.lat = lat;
        this.lon = lon;
    }

    /**
     * Returns the latitude identifier.
     *
     * @return The latitude identifier.
     */
    public int getLatitude() {
        return lat;
    }

    /**
     * Returns the longitude identifier.
     *
     * @return The longitude identifier.
     */
    public int getLongitude() {
        return lon;
    }

    /**
     * Creates a latitude-longitude elevation grid tile ID from a coordinate that is
     * located within the bounds of the tile.
     *
     * @param lat The latitude of the coordinate.
     * @param lon The longitude of the coordinate.
     * @return The latitude-longitude ID of the elevation grid tile containing the
     *         coordinate.
     */
    public static LatLonElevationGridTileId fromCoordinates(double lat, double lon) {
        return new LatLonElevationGridTileId((int) Math.floor(lat), (int) Math.floor(lon));
    }

    /**
     * Creates a latitude-longitude elevation grid tile ID from a coordinate that is
     * located within the bounds of the tile.
     *
     * @param latLon The coordinate.
     * @return The latitude-longitude ID of the elevation grid tile containing the
     *         coordinate.
     */
    public static LatLonElevationGridTileId fromCoordinates(ILatLon latLon) {
        return fromCoordinates(latLon.lat(), latLon.lon());
    }

    /**
     * Returns an SRTM tile ID (e.g. {@code N34E023}) that corresponds to this
     * generic latitude-longitude elevation grid tile ID.
     *
     * @return The SRTM tile ID.
     */
    public String toSrtmId() {
        return String.format("%c%02d%c%03d", lat >= 0 ? 'N' : 'S', Math.abs(lat), lon >= 0 ? 'E' : 'W', Math.abs(lon));
    }

    /**
     * Returns a Copernicus tile ID (e.g. {@code N34_E023}) that corresponds to this
     * generic latitude-longitude elevation grid tile ID.
     *
     * @return The Copernicus tile ID.
     */
    public String toCopernicusId() {
        return String.format("%c%02d_%c%03d", lat >= 0 ? 'N' : 'S', Math.abs(lat), lon >= 0 ? 'E' : 'W', Math.abs(lon));
    }

    @Override
    public String toString() {
        return String.format("(%d , %d)", lat, lon);
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof LatLonElevationGridTileId)) {
            return false;
        }

        LatLonElevationGridTileId other = (LatLonElevationGridTileId) obj;

        return lat == other.lat && lon == other.lon;
    }

    @Override
    public int hashCode() {
        return Objects.hash(lat, lon);
    }
}
