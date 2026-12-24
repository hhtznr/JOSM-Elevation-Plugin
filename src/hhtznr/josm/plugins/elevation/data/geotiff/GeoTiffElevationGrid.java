package hhtznr.josm.plugins.elevation.data.geotiff;

import java.awt.Point;
import java.awt.Rectangle;
import java.awt.geom.Point2D;
import java.awt.image.Raster;
import java.awt.image.RenderedImage;
import java.util.OptionalDouble;

import org.geotools.api.metadata.spatial.PixelOrientation;
import org.geotools.api.referencing.FactoryException;
import org.geotools.api.referencing.crs.CoordinateReferenceSystem;
import org.geotools.api.referencing.operation.MathTransform;
import org.geotools.api.referencing.operation.TransformException;
import org.geotools.coverage.grid.GridCoverage2D;
import org.geotools.coverage.grid.InvalidGridGeometryException;
import org.geotools.geometry.jts.ReferencedEnvelope;
import org.geotools.referencing.CRS;
import org.openstreetmap.josm.data.Bounds;
import org.openstreetmap.josm.data.coor.ILatLon;
import org.openstreetmap.josm.data.coor.LatLon;

import hhtznr.josm.plugins.elevation.data.ElevationGrid;
import hhtznr.josm.plugins.elevation.data.ElevationGridException;
import hhtznr.josm.plugins.elevation.data.coordinate.LatLonEle;

/**
 * An elevation grid backed by the first band of a GeoTIFF coverage. Grid rows
 * (x direction/longitude direction) are indexed from west to east and grid
 * columns (y direction/latitude direction) are indexed from south to north to
 * match the SRTM elevation grid convention.
 *
 * @author Harald Hetzner
 */
public class GeoTiffElevationGrid implements ElevationGrid {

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

    private final GeoTiffImage geoTiffImage;
    private final RenderedImage image;
    private final int minX;
    private final int minY;
    private final int width;
    private final int height;
    private final double[] noDataValues;
    private final double[] elevations;
    private final double lowestElevation;
    private final double highestElevation;
    private final MathTransform gridToCrs;
    private final MathTransform crsToGeographic;
    private final MathTransform geographicToCrs;
    private final MathTransform crsToGrid;

    /**
     * Creates an in-memory elevation grid from a GeoTIFF image, caching its samples
     * and valid elevation range for repeated access.
     *
     * @param geoTiffImage source GeoTIFF image
     * @throws GeoTiffImageException if the coverage has no coordinate reference
     *                               system (CRS), its coordinate transforms cannot
     *                               be created, or its samples cannot be
     *                               represented by a Java array
     */
    public GeoTiffElevationGrid(GeoTiffImage geoTiffImage) throws GeoTiffImageException {
        this.geoTiffImage = geoTiffImage;
        GridCoverage2D coverage = geoTiffImage.getCoverage();
        this.image = coverage.getRenderedImage();
        this.minX = image.getMinX();
        this.minY = image.getMinY();
        this.width = image.getWidth();
        this.height = image.getHeight();
        double[] coverageNoDataValues = coverage.getSampleDimension(0).getNoDataValues();
        this.noDataValues = coverageNoDataValues == null ? null : coverageNoDataValues.clone();

        ReferencedEnvelope envelope = new ReferencedEnvelope(coverage.getEnvelope2D());
        CoordinateReferenceSystem sourceCrs = envelope.getCoordinateReferenceSystem();
        if (sourceCrs == null) {
            throw new GeoTiffImageException("GeoTIFF file '" + geoTiffImage.getAbsolutePath().toString()
                    + "' has no coordinate reference system");
        }

        try {
            this.gridToCrs = coverage.getGridGeometry().getGridToCRS2D(PixelOrientation.CENTER);
            this.crsToGrid = gridToCrs.inverse();
            CoordinateReferenceSystem geographicCrs = CRS.decode("EPSG:4326", true);
            this.crsToGeographic = CRS.findMathTransform(sourceCrs, geographicCrs, true);
            this.geographicToCrs = CRS.findMathTransform(geographicCrs, sourceCrs, true);
        } catch (FactoryException | InvalidGridGeometryException | TransformException e) {
            throw new GeoTiffImageException("Cannot create coordinate transforms for GeoTIFF file '"
                    + geoTiffImage.getAbsolutePath().toString() + "'", e);
        }

        int sampleCount;
        try {
            sampleCount = Math.multiplyExact(width, height);
        } catch (ArithmeticException e) {
            throw new GeoTiffImageException("GeoTIFF raster is too large to cache in memory: '"
                    + geoTiffImage.getAbsolutePath().toString() + "'", e);
        }
        this.elevations = new double[sampleCount];
        double minElevation = Double.POSITIVE_INFINITY;
        double maxElevation = Double.NEGATIVE_INFINITY;
        Rectangle imageBounds = new Rectangle(minX, minY, width, height);
        int minTileX = image.getMinTileX();
        int minTileY = image.getMinTileY();
        for (int tileY = minTileY; tileY < minTileY + image.getNumYTiles(); tileY++) {
            for (int tileX = minTileX; tileX < minTileX + image.getNumXTiles(); tileX++) {
                Raster tile = image.getTile(tileX, tileY);
                Rectangle tileBounds = tile.getBounds().intersection(imageBounds);
                for (int y = tileBounds.y; y < tileBounds.y + tileBounds.height; y++) {
                    int latIndex = height - 1 - (y - minY);
                    for (int x = tileBounds.x; x < tileBounds.x + tileBounds.width; x++) {
                        int lonIndex = x - minX;
                        double elevation = tile.getSampleDouble(x, y, 0);
                        if (isNoDataValue(elevation)) {
                            // Replace any no-data value with generic no-data value
                            elevation = LatLonEle.NO_VALID_ELEVATION;
                        } else {
                            minElevation = Math.min(minElevation, elevation);
                            maxElevation = Math.max(maxElevation, elevation);
                        }
                        elevations[latIndex * width + lonIndex] = elevation;
                    }
                }
            }
        }

        // The second check is effectively redundant
        if (minElevation == Double.POSITIVE_INFINITY || maxElevation == Double.NEGATIVE_INFINITY) {
            minElevation = LatLonEle.NO_VALID_ELEVATION;
            maxElevation = LatLonEle.NO_VALID_ELEVATION;
        }
        this.lowestElevation = minElevation;
        this.highestElevation = maxElevation;
    }

    public GeoTiffImage getGeoTiffImage() {
        return geoTiffImage;
    }

    public double getElevation(int latIndex, int lonIndex) {
        return elevations[linearIndex(latIndex, lonIndex)];
    }

    public boolean isNoDataValue(int latIndex, int lonIndex) {
        return isNoDataValue(elevations[linearIndex(latIndex, lonIndex)]);
    }

    public boolean isNoDataValue(double ele) {
        return !GeoTiffImage.isValidSample(ele, noDataValues);
    }

    private int linearIndex(int latIndex, int lonIndex) {
        checkGridCoordinate(latIndex, lonIndex);
        return latIndex * width + lonIndex;
    }

    private void checkGridCoordinate(int latIndex, int lonIndex) {
        if (lonIndex < 0 || lonIndex >= width || latIndex < 0 || latIndex >= height) {
            throw new IndexOutOfBoundsException("Grid coordinate (latIndex, lonIndex) = (" + latIndex + ", " + lonIndex
                    + ") is outside " + height + " x " + width + " raster");
        }
    }

    /**
     * Returns the geographic coordinate corresponding to the grid location
     * designated by the specified indices. <br>
     * Note: GeoTIFF raster indices designate pixel centers. For pixel edges, we
     * have to use <code>pixelIndex + 0.5</code> and <code>pixelIndex - 0.5</code>.
     *
     * @see #PIXEL_IS_AREA_SAMPLE_OFFSET
     * @param latIndex The latitude index as a {@code double}. It does not need to
     *                 correspond to an integer, but may also be a value between two
     *                 integer indices.
     * @param lonIndex The longitude index as a {@code double}. It does not need to
     *                 correspond to an integer, but may also be a value between two
     *                 integer indices.
     * @return The latitude and longitude corresponding to the specified indices.
     */
    public LatLon toLatLon(double latIndex, double lonIndex) {
        double[] gridPoint = { minX + lonIndex, minY + height - 1 - latIndex };
        double[] crsPoint = new double[2];
        double[] geographicPoint = new double[2];
        try {
            gridToCrs.transform(gridPoint, 0, crsPoint, 0, 1);
            crsToGeographic.transform(crsPoint, 0, geographicPoint, 0, 1);
        } catch (TransformException e) {
            throw new IllegalStateException("Cannot transform GeoTIFF grid coordinate to latitude/longitude", e);
        }
        return new LatLon(geographicPoint[1], geographicPoint[0]);
    }

    public LatLonEle toLatLonEle(int latIndex, int lonIndex) {
        LatLon latLon = toLatLon(latIndex, lonIndex);
        double ele = getElevation(latIndex, lonIndex);
        return new LatLonEle(latLon.lat(), latLon.lon(), ele);
    }

    @Override
    public Bounds getBounds() {
        // Determine enclosing bounds
        // Outline of a GeoTIFF envelope is not necessarily a rectangle
        // Edges are not necessarily straight
        // GeoTIFF raster can rotated or skewed relative to latitude and longitude
        LatLon southWest = toLatLon(0, 0);
        LatLon southEast = toLatLon(0, width - 1);
        LatLon northEast = toLatLon(height - 1, width - 1);
        LatLon northWest = toLatLon(height - 1, 0);
        double minLat = Math.min(Math.min(southWest.lat(), southEast.lat()),
                Math.min(northEast.lat(), northWest.lat()));
        double maxLat = Math.max(Math.max(southWest.lat(), southEast.lat()),
                Math.max(northEast.lat(), northWest.lat()));
        double minLon = Math.min(Math.min(southWest.lon(), southEast.lon()),
                Math.min(northEast.lon(), northWest.lon()));
        double maxLon = Math.max(Math.max(southWest.lon(), southEast.lon()),
                Math.max(northEast.lon(), northWest.lon()));
        return new Bounds(minLat, minLon, maxLat, maxLon);
    }

    /**
     * Returns the minimum and maximum valid values in the first coverage band.
     *
     * @return an array containing the minimum at index {@code 0} and maximum at
     *         index {@code 1}, or
     *         {{@link LatLonEle#NO_VALID_ELEVATION}{@code , }{@link LatLonEle#NO_VALID_ELEVATION}}
     *         if the raster contains no valid samples.
     */
    public double[] getLowestAndHighestElevation() {
        return new double[] { lowestElevation, highestElevation };
    }

    /**
     * Returns the elevation value at the grid point which is the closest to the
     * provided coordinate. An empty optional double is returned if the grid has no
     * valid elevation value at the coordinate or the coordinate is outside of the
     * grid bounds.
     *
     * @param coordinate The location for which to determine the elevation.
     * @return The optional double with the elevation value at the grid point
     *         closest to the coordinate or an empty optional double if no valid
     *         elevation could be determined.
     * @throws TransformException if the transformation of the coordinate to the
     *                            grid fails, e.g. because its format is invalid.
     */
    public OptionalDouble getNearestSampleElevation(ILatLon coordinate) throws TransformException {
        Point indices = getNearestGridIndices(coordinate);
        if (indices == null) {
            return OptionalDouble.empty();
        }
        int latIndex = indices.y;
        int lonIndex = indices.x;
        double elevation = getElevation(latIndex, lonIndex);
        return isNoDataValue(elevation) ? OptionalDouble.empty() : OptionalDouble.of(elevation);
    }

    /**
     * Returns an elevation value via bilinear interpolation of the four nearest
     * sample locations.<br>
     * Falls back to {@link #getNearestSampleElevation(double, double)} if a sample
     * contributing to the interpolation is a no-data value because interpolation
     * does not provide a meaningful result in this case.
     *
     * @param coordinate The location for which to determine the elevation.
     * @return The optional double with the interpolated elevation value or the
     *         nearest elevation value in the fallback case or an empty optional
     *         double if no valid elevation could be determined.
     * @throws TransformException if the transformation of the coordinate to the
     *                            grid fails, e.g. because its format is invalid.
     */
    public OptionalDouble getBilinearSampleElevation(ILatLon coordinate) throws TransformException {
        Point2D.Double fracGridIndices = getFractionalGridIndices(coordinate);
        if (fracGridIndices == null) {
            return OptionalDouble.empty();
        }

        double fracLatIndex = fracGridIndices.y;
        double fracLonIndex = fracGridIndices.x;

        int latIndex0 = (int) Math.floor(fracLatIndex);
        int lonIndex0 = (int) Math.floor(fracLonIndex);
        double deltaLatIndex = fracLatIndex - latIndex0;
        double deltaLonIndex = fracLonIndex - lonIndex0;

        // Clamp the four corner indices; this collapses to nearest-like
        // behavior in the half-pixel margin at the tile border.
        int latIndex1 = clamp(latIndex0 + 1, height);
        int lonIndex1 = clamp(lonIndex0 + 1, width);
        latIndex0 = clamp(latIndex0, height);
        lonIndex0 = clamp(lonIndex0, width);

        double ele00 = getElevation(latIndex0, lonIndex0);
        double ele01 = getElevation(latIndex0, lonIndex1);
        double ele10 = getElevation(latIndex1, lonIndex0);
        double ele11 = getElevation(latIndex1, lonIndex1);

        // Perform linear interpolation if coordinate is located on an edge
        // Fall back to nearest sample in case of no-data values
        if (deltaLatIndex == 0) {
            if (deltaLonIndex == 0) {
                return LatLonEle.isValidEle(ele00) ? OptionalDouble.of(ele00) : getNearestSampleElevation(coordinate);
            }
            if (!LatLonEle.isValidEle(ele00) || !LatLonEle.isValidEle(ele01)) {
                return getNearestSampleElevation(coordinate);
            }
            return OptionalDouble.of(ele00 * (1 - deltaLonIndex) + ele01 * deltaLonIndex);
        }
        if (deltaLonIndex == 0) {
            if (!LatLonEle.isValidEle(ele00) || !LatLonEle.isValidEle(ele10)) {
                return getNearestSampleElevation(coordinate);
            }
            return OptionalDouble.of(ele00 * (1 - deltaLatIndex) + ele10 * deltaLatIndex);
        }

        // All four corners contribute when both fractional indices are nonzero.
        if (!LatLonEle.isValidEle(ele00) || !LatLonEle.isValidEle(ele01) || !LatLonEle.isValidEle(ele10)
                || !LatLonEle.isValidEle(ele11)) {
            return getNearestSampleElevation(coordinate);
        }

        double south = ele00 * (1 - deltaLonIndex) + ele01 * deltaLonIndex;
        double north = ele10 * (1 - deltaLonIndex) + ele11 * deltaLonIndex;
        return OptionalDouble.of(south * (1 - deltaLatIndex) + north * deltaLatIndex);
    }

    private static int clamp(int value, int size) {
        return value < 0 ? 0 : (value >= size ? size - 1 : value);
    }

    /**
     * Returns the fractional grid indices corresponding to a specified coordinate
     * location.
     *
     * @param coordinate The coordinate.
     * @return The fractional grid indices (longitude index as {@code x}, latitude
     *         index as {@code y}) or {@code null} if the coordinate is outside the
     *         grid bounds
     * @throws TransformException if required coordinate system transformations are
     *                            not computable.
     */
    private Point2D.Double getFractionalGridIndices(ILatLon coordinate) throws TransformException {
        // EPSG:4326 was decoded with longitude-first axis order.
        double[] geographic = { coordinate.lon(), coordinate.lat() };
        double[] source = new double[2];
        double[] grid = new double[2];

        geographicToCrs.transform(geographic, 0, source, 0, 1);
        crsToGrid.transform(source, 0, grid, 0, 1);

        if (!Double.isFinite(grid[0]) || !Double.isFinite(grid[1])) {
            return null;
        }

        // gridToCrs uses PixelOrientation.CENTER, so integer coordinates identify
        // pixel centers. Keep the fractional coordinates to preserve the location
        // relative to those centers.
        double imageX = grid[0];
        double imageY = grid[1];
        double lonIndex = imageX - minX;
        double imageRow = imageY - minY;

        long nearestLonIndex = Math.round(imageX) - minX;
        long nearestImageRow = Math.round(imageY) - minY;
        if (nearestLonIndex < 0 || nearestLonIndex >= width || nearestImageRow < 0 || nearestImageRow >= height) {
            return null;
        }

        double latIndex = height - 1 - imageRow;
        return new Point2D.Double(lonIndex, latIndex);
    }

    /**
     * Returns the nearest grid indices corresponding to a specified coordinate
     * location.
     *
     * @param coordinate The coordinate.
     * @return The nearest grid indices (longitude index as {@code x}, latitude
     *         index as {@code y}) or {@code null} if the coordinate is outside the
     *         grid bounds
     * @throws TransformException if required coordinate system transformations are
     *                            not computable.
     */
    private Point getNearestGridIndices(ILatLon coordinate) throws TransformException {
        Point2D.Double indices = getFractionalGridIndices(coordinate);
        if (indices == null) {
            return null;
        }

        int lonIndex = (int) Math.round(indices.x);
        int latIndex = (int) Math.ceil(indices.y - PIXEL_IS_AREA_SAMPLE_OFFSET);
        return new Point(lonIndex, latIndex);
    }

    /**
     * The number of segments to use for each edge of the JOSM bounds when
     * determining the transformed envelope in pixel-center coordinates. A higher
     * number of segments increases the accuracy of the envelope but also increases
     * the computational cost. The default value of 64 provides a good balance
     * between accuracy and performance for most use cases.
     */
    private static final int MAP_EDGE_SEGMENTS = 64;

    /**
     * The number of pixels to expand the intersection envelope when determining the
     * raster cells that may intersect the map bounds. This margin is used to ensure
     * that all relevant raster cells are included in the view, even if they are
     * only partially covered by the map bounds. The default value of 1 pixel is
     * sufficient for most use cases.
     */
    private static final int INTERSECTION_MARGIN_PIXELS = 1;

    /**
     * Returns a view covering the raster cells that may intersect the map bounds.
     *
     * The transformed map-boundary envelope is conservative: the returned view may
     * include cells outside the exact map bounds. Clip rendered contours to the map
     * view, and filter points against the map bounds if they must be strictly
     * within the view.
     *
     * @param bounds The bounds, e.g. the bounds of the map view.
     * @return a candidate raster view, or {@code null} if there is no intersection
     *         or the bounds cross the 180th meridian
     * @throws if coordinate could not be transformed to the GeoTIFF envelope.
     */
    @Override
    public GeoTiffElevationGridView getView(Bounds bounds) throws ElevationGridException {
        if (bounds.crosses180thMeridian()) {
            return null;
        }

        // Envelope of the transformed map boundary in pixel-center coordinates:
        // [minX, maxX, minY, maxY].
        double[] gridEnvelope = { Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY,
                Double.NEGATIVE_INFINITY };
        // For repeated transformations, reuse temporary arrays to avoid repeated
        // allocation.
        double[] source = new double[2];
        double[] grid = new double[2];

        double minLon = bounds.getMinLon();
        double maxLon = bounds.getMaxLon();
        double minLat = bounds.getMinLat();
        double maxLat = bounds.getMaxLat();

        for (int i = 0; i <= MAP_EDGE_SEGMENTS; i++) {
            double t = (double) i / MAP_EDGE_SEGMENTS;
            double lon = minLon + t * (maxLon - minLon);
            double lat = minLat + t * (maxLat - minLat);

            // Temporary array to store current coordinate in case that exception handling
            // is needed
            double[] latLon = new double[2];
            try {
                // South and north edges.
                latLon[0] = minLat;
                latLon[1] = lon;
                includeGridCoordinateInEnvelope(latLon[1], latLon[0], source, grid, gridEnvelope);
                latLon[0] = maxLat;
                latLon[1] = lon;
                includeGridCoordinateInEnvelope(latLon[1], latLon[0], source, grid, gridEnvelope);

                // West and east edges.
                latLon[0] = lat;
                latLon[1] = minLon;
                includeGridCoordinateInEnvelope(latLon[1], latLon[0], source, grid, gridEnvelope);
                latLon[0] = lat;
                latLon[1] = maxLon;
                includeGridCoordinateInEnvelope(latLon[1], latLon[0], source, grid, gridEnvelope);
            } catch (TransformException e) {
                // thrown if a map-bound coordinate cannot be transformed
                throw new ElevationGridException(
                        "Could not transform coordinate " + new LatLon(latLon[0], latLon[1]) + " to GeoTIFF envelope",
                        e);
            }

        }

        // Pixel centers are integer grid coordinates, so the raster's outer edges
        // are half a pixel beyond its first and last centers.
        double rasterMinX = minX - PIXEL_IS_AREA_SAMPLE_OFFSET;
        double rasterMaxX = minX + width - PIXEL_IS_AREA_SAMPLE_OFFSET;
        double rasterMinY = minY - PIXEL_IS_AREA_SAMPLE_OFFSET;
        double rasterMaxY = minY + height - PIXEL_IS_AREA_SAMPLE_OFFSET;

        if (gridEnvelope[1] < rasterMinX || gridEnvelope[0] > rasterMaxX || gridEnvelope[3] < rasterMinY
                || gridEnvelope[2] > rasterMaxY) {
            return null;
        }

        // Find pixel cells overlapping the transformed envelope. Expand by a
        // pixel for contour calculations that need neighboring samples.
        int colWest = (int) Math.max(0, Math.min(width - 1,
                Math.ceil(gridEnvelope[0] - minX - PIXEL_IS_AREA_SAMPLE_OFFSET) - INTERSECTION_MARGIN_PIXELS));
        int colEast = (int) Math.max(0, Math.min(width - 1,
                Math.floor(gridEnvelope[1] - minX + PIXEL_IS_AREA_SAMPLE_OFFSET) + INTERSECTION_MARGIN_PIXELS));
        int rowNorth = (int) Math.max(0, Math.min(height - 1,
                Math.ceil(gridEnvelope[2] - minY - PIXEL_IS_AREA_SAMPLE_OFFSET) - INTERSECTION_MARGIN_PIXELS));
        int rowSouth = (int) Math.max(0, Math.min(height - 1,
                Math.floor(gridEnvelope[3] - minY + PIXEL_IS_AREA_SAMPLE_OFFSET) + INTERSECTION_MARGIN_PIXELS));

        // Convert from image row indices to latitude indices (south to north).
        int latIndexSouth = height - 1 - rowSouth;
        int latIndexNorth = height - 1 - rowNorth;
        int lonIndexWest = colWest;
        int lonIndexEast = colEast;

        // Determine the geographic bounds of the view.
        LatLon southWest = toLatLon(latIndexSouth, lonIndexWest);
        LatLon southEast = toLatLon(latIndexSouth, lonIndexEast);
        LatLon northEast = toLatLon(latIndexNorth, lonIndexEast);
        LatLon northWest = toLatLon(latIndexNorth, lonIndexWest);
        LatLon[] corners = { southWest, southEast, northEast, northWest };

        // Reutilize the existing variables
        minLat = Double.POSITIVE_INFINITY;
        maxLat = Double.NEGATIVE_INFINITY;
        minLon = Double.POSITIVE_INFINITY;
        maxLon = Double.NEGATIVE_INFINITY;

        // Since the corners of the GeoTIFF view may not be aligned with the latitude
        // and longitude axes, we need to determine the minimum and maximum latitude and
        // longitude values among the corners to define the bounds of the view.
        for (LatLon corner : corners) {
            minLat = Math.min(minLat, corner.lat());
            maxLat = Math.max(maxLat, corner.lat());
            minLon = Math.min(minLon, corner.lon());
            maxLon = Math.max(maxLon, corner.lon());
        }

        Bounds viewBounds = new Bounds(minLat, minLon, maxLat, maxLon);

        return new GeoTiffElevationGridView(this, latIndexSouth, latIndexNorth, lonIndexWest, lonIndexEast, viewBounds);
    }

    /**
     * Includes the grid coordinate of the provided geographic coordinate in the
     * provided grid envelope if the coordinate is within the grid bounds and it
     * expands the envelope. The grid envelope is updated in place.
     *
     * @param lon          The longitude of the geographic coordinate.
     * @param lat          The latitude of the geographic coordinate.
     * @param source       An array of length 2 to be used for the grid coordinate.
     *                     Provided to avoid repeated allocation of temporary
     *                     arrays.
     * @param grid         An array of length 2 to be used for the grid coordinate.
     *                     Provided to avoid repeated allocation of temporary
     *                     arrays.
     * @param gridEnvelope The grid envelope to update.
     * @throws TransformException if the transformation of the coordinate to the
     *                            grid fails, e.g. because its format is invalid.
     */
    private void includeGridCoordinateInEnvelope(double lon, double lat, double[] source, double[] grid,
            double[] gridEnvelope) throws TransformException {
        // EPSG:4326 was decoded longitude-first.
        double[] geographic = { lon, lat };
        geographicToCrs.transform(geographic, 0, source, 0, 1);
        crsToGrid.transform(source, 0, grid, 0, 1);

        if (!Double.isFinite(grid[0]) || !Double.isFinite(grid[1])) {
            throw new TransformException("Map bounds produced a non-finite GeoTIFF grid coordinate");
        }

        gridEnvelope[0] = Math.min(gridEnvelope[0], grid[0]);
        gridEnvelope[1] = Math.max(gridEnvelope[1], grid[0]);
        gridEnvelope[2] = Math.min(gridEnvelope[2], grid[1]);
        gridEnvelope[3] = Math.max(gridEnvelope[3], grid[1]);
    }
}
