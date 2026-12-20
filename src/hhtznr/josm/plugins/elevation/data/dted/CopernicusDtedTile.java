package hhtznr.josm.plugins.elevation.data.dted;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.openstreetmap.josm.data.coor.ILatLon;

import hhtznr.josm.plugins.elevation.data.coordinate.LatLonEle;
import hhtznr.josm.plugins.elevation.data.srtm.SrtmTile;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationGridTile;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationGridTileId;
import hhtznr.josm.plugins.elevation.io.CopernicusDtedFiles;
import hhtznr.josm.plugins.elevation.math.BiLinearInterpolation;

/**
 * This class provides an in-memory representation of elevation data from
 * Copernicus DTED files and methods to work with the data.<br>
 * Copernicus DTED tiles are sampled as pixel-is-point with shared edges:<br>
 * - For both the DGED (GeoTIFF) and the DTED format, GTRasterTypeGeoKey is
 * RasterPixelIsPoint.<br>
 * - The coordinates of the centre of the corner pixels of a DEM tile always
 * refer to integer values in latitude and longitude.<br>
 * - The number of grid posts per geocell is equal to the number of intervals
 * per geocell plus one", with overlapping posts at the tile edges. For GLO-30
 * that is 3601 rows.<br>
 * - The overlapping posts only have identical elevations where the pixel
 * centres coincide. The handbook says this is not ensured where the longitude
 * spacing changes between latitude bands.<br>
 * <br>
 * See section 1.2.2 in
 * https://dataspace.copernicus.eu/sites/default/files/media/files/2026-10/geo1988-copernicusdem-spe-002_producthandbook_i6.1.pdf
 *
 * @author Harald Hetzner
 */
public class CopernicusDtedTile extends LatLonElevationGridTile {

    /**
     * Regular expression pattern for matching the components of an Copernicus DTED
     * tile ID denoting the latitude and longitude of its south west corner. The
     * designation schema is used when searching for data files in the Copernicus
     * catalog.
     */
    public static final Pattern COPERNICUS_DTED_TILE_ID_PATTERN = Pattern.compile("^(([NS])(\\d{2})_([EW])(\\d{3}))$");

    /**
     * Copernicus DTED no-data value.<br>
     * See
     * https://ec.europa.eu/eurostat/documents/7116161/21574904/geo1988-copernicusdem-spe-002_producthandbook_i5.0.pdf/3e3ef7f3-4032-01b5-fd3a-546b0b966d78?t=1747752838735#page=13
     */
    public static final short COPERNICUS_DTED_DATA_VOID = -32767;

    /**
     * The geographic vertical and horizontal dimensions of a Copernicus DTED tile:
     * 1°.
     */
    public static final double COPERNICUS_DTED_TILE_ARC_DEGREES = 1.0;

    private final CopernicusDtedFiles.DtedProductType productType;
    private final double latitudeInterval;
    private final double longitudeInterval;
    private short[] elevationData = null;
    private volatile boolean valid = false;
    private final Object lifeCycleLock = new Object();

    /**
     * Creates a new Copernicus DTED tile.
     *
     * @param tileId            The generic ID of the Copernicus DTED tile.
     * @param elevationData     The elevation data points or {@code null} if no data
     *                          is available.
     * @param tileLatLength     The number of elevation samples in latitude
     *                          direction as retrieved from the DTED file. The
     *                          number of elevation samples in latitude direction
     *                          will internally be reduced by {@code 1} because DTED
     *                          has shared edges.
     * @param tileLonLength     The number of elevation samples in longitude
     *                          direction as retrieved from the DTED file. The
     *                          number of elevation samples in longitude direction
     *                          will internally be reduced by {@code 1} because DTED
     *                          has shared edges.
     * @param latitudeInterval  Angular interval between adjacent latitude samples,
     *                          in degrees.
     * @param longitudeInterval Angular interval between adjacent longitude samples,
     *                          in degrees.
     * @param dataSource        The original source of this Copernicus DTED tile.
     */
    public CopernicusDtedTile(LatLonElevationGridTileId tileId, short[] elevationData, int tileLatLength,
            int tileLonLength, double latitudeInterval, double longitudeInterval, CopernicusDtedDataSource dataSource) {
        super(tileId, dataSource, tileLatLength - 1, tileLonLength - 1, PIXEL_IS_POINT_SAMPLE_OFFSET);

        this.productType = dataSource.getDtedProductType();
        this.latitudeInterval = latitudeInterval;
        this.longitudeInterval = longitudeInterval;
        this.elevationData = elevationData;
        // TODO: Throw an exception instead
        // Invalid flag should be for intentionally invalid tiles
        valid = hasValidRasterData();
    }

    /**
     * Creates an invalid Copernicus DTED tile.
     *
     * @param tileId      The generic ID of the Copernicus DTED tile.
     * @param productType The Copernicus DTED product type.
     */
    private CopernicusDtedTile(LatLonElevationGridTileId tileId, CopernicusDtedFiles.DtedProductType productType) {
        super(tileId, null, PIXEL_IS_POINT_SAMPLE_OFFSET);

        this.productType = productType;
        this.latitudeInterval = 0;
        this.longitudeInterval = 0;
        this.elevationData = null;
        this.valid = false;
    }

    private boolean hasValidRasterData() {
        if (elevationData == null || getLatLength() < 2 || getLonLength() < 2
                || elevationData.length != (long) (getLatLength() + 1) * (getLonLength() + 1)
                || !Double.isFinite(latitudeInterval) || !Double.isFinite(longitudeInterval) || latitudeInterval <= 0
                || longitudeInterval <= 0) {
            return false;
        }

        double extentTolerance = 1e-6;
        return Math.abs(getLatLength() * latitudeInterval - COPERNICUS_DTED_TILE_ARC_DEGREES) <= extentTolerance
                && Math.abs(getLonLength() * longitudeInterval - COPERNICUS_DTED_TILE_ARC_DEGREES) <= extentTolerance;
    }

    @Override
    public double getLatitudeInterval() {
        return latitudeInterval;
    }

    @Override
    public double getLongitudeInterval() {
        return longitudeInterval;
    }

    /**
     * Creates an invalid Copernicus DTED tile without data.
     *
     * @param tileId      The generic ID of the Copernicus DTED tile.
     * @param productType The Copernicus DTED product type.
     * @return A Copernicus DTED tile with the provided parameters, but without
     *         data.
     */
    public static CopernicusDtedTile createInvalidTile(LatLonElevationGridTileId tileId,
            CopernicusDtedFiles.DtedProductType productType) {
        return new CopernicusDtedTile(tileId, productType);
    }

    /**
     * Returns the spatial resolution of the specified Copernicus DTED product.
     *
     * @param productType The Copernicus DTED product type.
     * @return The spatial resolution.
     */
    public static SpatialResolution getSpatialResolution(CopernicusDtedFiles.DtedProductType productType) {
        if (productType == CopernicusDtedFiles.DtedProductType.COPERNICUS_GLO_30_DTED_PRODUCT) {
            return SpatialResolution.ARC_SECOND_1;
        }
        return SpatialResolution.ARC_SECOND_3;
    }

    @Override
    public SpatialResolution getSpatialResolution() {
        return getSpatialResolution(productType);
    }

    @Override
    public String getType() {
        return CopernicusDtedFiles.getPrettyDatasetId(productType);
    }

    @Override
    @Deprecated
    public LatLonEle getLatLonEle(ILatLon latLon, Interpolation interpolation) {
        // TODO: Code could be shared with SrtmTile because mostly identical
        if (!isValid()) {
            // Return a LatLonEle without valid elevation
            return new LatLonEle(latLon);
        }

        int idLat = getId().getLatitude();
        int idLon = getId().getLongitude();

        // Determine the array index at which to retrieve the elevation at the given
        // location
        double lat = latLon.lat();
        double lon = latLon.lon();
        // Accept idLat <= lat < idLat + 1
        // For idLat + 1 next tile to the north is used
        if (lat < idLat || lat > idLat + COPERNICUS_DTED_TILE_ARC_DEGREES) {
            throw new IllegalArgumentException("Given latitude " + lat
                    + " is not within latitude range of Copernicus DTED tile from " + idLat + " to " + (idLat + 1));
        }
        // Accept idLon <= lon < idLon + 1
        // For idLon + 1 next tile to the east is used
        if (lon < idLon || lon > idLon + COPERNICUS_DTED_TILE_ARC_DEGREES) {
            throw new IllegalArgumentException("Given longitude " + lon
                    + " is not within longitude range of Copernicus DTED tile from " + idLon + " to " + (idLon + 1));
        }

        double latEleIndexD = (lat - idLat) / latitudeInterval;
        double lonEleIndexD = (lon - idLon) / longitudeInterval;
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

    /**
     * Returns whether this STED tile actually contains elevation data of the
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
            return COPERNICUS_DTED_DATA_VOID;
        }

        // Copernicus DTED has eastern column overlapping with adjacent tile
        int storedLonLength = getLonLength() + 1;

        // short elevation = getElevationAsShort(latIndex, lonIndex);
        short elevation = elevationData[latIndex * storedLonLength + lonIndex];
        if (elevation == COPERNICUS_DTED_DATA_VOID) {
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
    public double getRasterLat(int latIndex) {
        return getId().getLatitude() + latIndex * latitudeInterval;
    }

    @Override
    public double getRasterLon(int lonIndex) {
        return getId().getLongitude() + lonIndex * longitudeInterval;
    }

    /**
     * Parses the latitude and longitude values from a Copernicus DTED tile ID.
     *
     * @param tileID The Copernicus tile ID to parse.
     * @return The latitude-longitude elevation grid tile ID that corresponds to the
     *         SRTM tile ID.
     */
    public static LatLonElevationGridTileId parseLatLonFromTileId(String tileID) {
        Matcher matcher = COPERNICUS_DTED_TILE_ID_PATTERN.matcher(tileID);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Copernicus DTED tile ID '" + tileID + "' is malformed");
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
            throw new IllegalArgumentException("Latitude or longitude of Copernicus DTED tile ID '" + tileID
                    + "' are outside bounds -90 <= lat < 90, -180 <= lon < 180.");
        }
        return new LatLonElevationGridTileId(lat, lon);
    }

    /**
     * Returns whether the provided text is a valid Copernicus DTED tile ID.
     *
     * @param text The text to check.
     * @return {@code true} if the text is a valid Copernicus DTED tile ID.
     */
    public static boolean isValidCopernicusDtedTileId(String text) {
        try {
            SrtmTile.parseLatLonFromTileId(text);
        } catch (IllegalArgumentException e) {
            return false;
        }
        return true;
    }

    /**
     * Disposes the DTED tile by setting its data to {@code null} and flagging it as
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
