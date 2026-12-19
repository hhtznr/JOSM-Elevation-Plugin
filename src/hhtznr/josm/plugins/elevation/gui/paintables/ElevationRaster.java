package hhtznr.josm.plugins.elevation.gui.paintables;

import hhtznr.josm.plugins.elevation.data.ElevationGridView;
import hhtznr.josm.plugins.elevation.data.coordinate.LatLonEle;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationTileGridView;
import hhtznr.josm.plugins.elevation.util.IncrementalNumberedNameCreator;

/**
 * Class implementing an elevation raster composed of individual
 * latitude-longitude-elevation data points which cover specified bounds.
 *
 * This type of elevation visualization is currently intended for debugging.
 *
 * @author Harald Hetzner
 */
public class ElevationRaster extends AbstractElevationGridPaintable {

    private static final IncrementalNumberedNameCreator namer = new IncrementalNumberedNameCreator("Elevation raster");

    /**
     * Creates a new elevation raster which covers the specified bounds with
     * elevation data points.
     *
     * @param elevationGridView The view on an elevation grid from which elevation
     *                          data should be obtained.
     */
    public ElevationRaster(ElevationGridView elevationGridView) {
        super(namer.nextName(), elevationGridView);
    }

    /**
     * Returns the height of this raster.
     *
     * @return The height of this raster, i.e. the number of data points in latitude
     *         dimension.
     */
    public int getHeight() {
        // TODO: Resolve this temporary compatibility workaround
        // This is safe as long as the constructor requires LatLonElevationTileGridView
        if (elevationGridView instanceof LatLonElevationTileGridView) {
            LatLonElevationTileGridView elevationTileGridView = (LatLonElevationTileGridView) elevationGridView;
            if (!elevationTileGridView.areAllTilesCached() || elevationTileGridView.getTileGrid().isDisposed()) {
                return 0;
            }
        }
        return elevationGridView.getLatLength();
    }

    /**
     * Returns the width of this raster.
     *
     * @return The width of this raster, i.e. the number of data points in longitude
     *         dimension.
     */
    public int getWidth() {
        // TODO: Resolve this temporary compatibility workaround
        // This is safe as long as the constructor requires LatLonElevationTileGridView
        if (elevationGridView instanceof LatLonElevationTileGridView) {
            LatLonElevationTileGridView elevationTileGridView = (LatLonElevationTileGridView) elevationGridView;
            if (!elevationTileGridView.areAllTilesCached() || elevationTileGridView.getTileGrid().isDisposed()) {
                return 0;
            }
        }
        return elevationGridView.getLonLength();
    }

    /**
     * Returns a latitude-longitude-elevation point of this raster.
     *
     * @param latIndex The index of the data point in latitude dimension.
     * @param lonIndex The index of the data point in longitude dimension.
     * @return The latitude-longitude-elevation point of interest.
     */
    public LatLonEle getLatLonEle(int latIndex, int lonIndex) {
        return elevationGridView.toLatLonEle(latIndex, lonIndex);
    }

    /**
     * Returns the step between two adjacent raster points in latitude or longitude
     * direction.
     *
     * @return The step in arc-seconds between two adjacent raster points in
     *         latitude or longitude direction.
     */
    public double getLatLonStep() {
        // TODO: Resolve this temporary compatibility workaround
        // This is safe as long as the constructor requires LatLonElevationTileGridView
        if (elevationGridView instanceof LatLonElevationTileGridView) {
            // TODO: Resolve this temporary compatibility workaround
            // This is safe as long as the constructor requires LatLonElevationTileGridView
            LatLonElevationTileGridView elevationTileGridView = (LatLonElevationTileGridView) elevationGridView;
            return elevationTileGridView.getLatLonStep();
        }
        throw new IllegalStateException(
                "Method is only applicable to an instance of " + LatLonElevationTileGridView.class.toString());
    }
}
