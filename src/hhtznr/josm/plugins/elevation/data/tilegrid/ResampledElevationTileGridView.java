package hhtznr.josm.plugins.elevation.data.tilegrid;

import org.openstreetmap.josm.data.Bounds;
import org.openstreetmap.josm.data.coor.ILatLon;
import org.openstreetmap.josm.data.coor.LatLon;

/**
 * This class implements a view for convenient index-based access to a subarea
 * of an elevation tile grid which is composed of elevation tiles with different
 * sample count or sample offset. Uniform access is achieved at the cost of
 * resampling.
 *
 * @author Harald Hetzner
 */
public class ResampledElevationTileGridView extends ElevationTileGridView {

    /**
     * Raster height of this view (height = latitude direction).
     */
    private final int latLength;

    /**
     * Raster width of this view (width = longitude direction).
     */
    private final int lonLength;

    private final double latInterval;
    private final double lonInterval;

    /**
     * Creates a new view on an elevation tile grid for a subarea with elevation
     * tiles having different sample lengths or sample offsets.<br>
     * It provides index-based access to elevation data using the finest sample
     * spacing present in the viewport. This is achieved by resampling using
     * bilinear interpolation.
     *
     * @param tileGrid         The underlying tile grid for which this view is
     *                         created.
     * @param bounds           The coordinate bounds corresponding to this elevation
     *                         tile grid view.
     * @param maxLatTileLength The maximum sample count in latitude direction
     *                         present on an elevation tile within this view.
     * @param maxLonTileLength The maximum sample count in longitude direction
     *                         present on an elevation tile within this view.
     */
    ResampledElevationTileGridView(LatLonElevationTileGrid tileGrid, Bounds bounds, int maxLatTileLength,
            int maxLonTileLength) {
        super(tileGrid, bounds);
        this.latLength = (int) Math.floor(bounds.getHeight() / maxLatTileLength) + 1;
        this.lonLength = (int) Math.floor(bounds.getWidth() / maxLonTileLength) + 1;

        // Finest spacing present in the viewport
        this.latInterval = 1.0 / maxLatTileLength;
        this.lonInterval = 1.0 / maxLonTileLength;
    }

    @Override
    public int getLatLength() {
        return latLength;
    }

    @Override
    public int getLonLength() {
        return lonLength;
    }

    @Override
    public LatLon toLatLon(double latIndex, double lonIndex) {
        return new LatLon(bounds.getMinLat() + latIndex * latInterval, bounds.getMinLon() + lonIndex * lonInterval);
    }

    @Override
    public double getElevation(int latIndex, int lonIndex) {
        LatLon latLon = toLatLon(latIndex, lonIndex);
        return tileGrid.getBilinearSampleElevation(latLon.lat(), latLon.lon());
    }

    @Override
    public int[] getNearestViewRasterIndices(ILatLon latLon) {
        if (!bounds.contains(latLon)) {
            throw new IllegalArgumentException("Given coordinate " + latLon.toString() + " is not within the bounds "
                    + bounds.toString() + " of this tile grid view");
        }

        double viewLatSouth = bounds.getMinLat();
        double viewLonWest = bounds.getMinLon();
        double lat = latLon.lat();
        double lon = latLon.lon();

        int latIndex = (int) Math.round((lat - viewLatSouth) / latInterval);
        int lonIndex = (int) Math.round((lon - viewLonWest) / lonInterval);
        return new int[] { latIndex, lonIndex };
    }

    @Override
    public double getLatSampleInterval() {
        return latInterval;
    }

    @Override
    public double getLonSampleInterval() {
        return lonInterval;
    }
}
