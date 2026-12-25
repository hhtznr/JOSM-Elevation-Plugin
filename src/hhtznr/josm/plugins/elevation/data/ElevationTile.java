package hhtznr.josm.plugins.elevation.data;

import org.openstreetmap.josm.data.Bounds;

/**
 * Abstract superclass of tiles providing a raster of elevation samples.
 *
 * @author Harald Hetzner
 */
public abstract class ElevationTile {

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

    /**
     * Returns the number of samples of this tile along its x axis.
     *
     * @return The sample width of this tile.
     */
    public abstract int getSampleWidth();

    /**
     * Returns the number of samples of this tile along its y axis.
     *
     * @return The sample height of this tile.
     */
    public abstract int getSampleHeight();

    /**
     * Returns the JOSM latitude-longitude bounds containing this tile.<br>
     * The bounds are identical to the bounds of the tile if its edges are aligned
     * along the latitude-longitude axes.<br>
     * The bounds are a bounding rectangle containing the tile envelope if the edges
     * are not aligned along the latitude-longitude axes.
     *
     * @return The JOSM bounds of this tile.
     */
    public abstract Bounds getBounds();
}
