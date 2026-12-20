package hhtznr.josm.plugins.elevation.gui.paintables;

import java.awt.Point;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;

import org.openstreetmap.josm.data.Bounds;
import org.openstreetmap.josm.data.coor.LatLon;

import hhtznr.josm.plugins.elevation.data.ElevationGridView;
import hhtznr.josm.plugins.elevation.data.LowestAndHighestElevation;
import hhtznr.josm.plugins.elevation.data.coordinate.LatLonEle;

/**
 * Snapshot of the lowest and highest points within an elevation grid view.
 *
 * @author Harald Hetzner
 */
public class LowestAndHighestPoints {

    private final Bounds bounds;
    private final List<LatLonEle> lowestPoints;
    private final List<LatLonEle> highestPoints;
    private final double lowestElevation;
    private final double highestElevation;
    private final boolean hasValidLowestElevation;
    private final boolean hasValidHighestElevation;

    /**
     * Creates a new lowest and highest points object for an elevation grid view.
     *
     * @param elevationGridView The elevation grid view from which elevation data
     *                          should be obtained.
     */
    public LowestAndHighestPoints(ElevationGridView elevationGridView) {
        bounds = elevationGridView.getBounds();

        int height = elevationGridView.getLatLength();
        int width = elevationGridView.getLonLength();

        double previousMinEle = Double.POSITIVE_INFINITY;
        double previousMaxEle = Double.NEGATIVE_INFINITY;

        List<Point> lowestPointIndices = new LinkedList<>();
        List<Point> highestPointIndices = new LinkedList<>();
        for (int latIndex = 0; latIndex < height; latIndex++) {

            for (int lonIndex = 0; lonIndex < width; lonIndex++) {

                double ele = elevationGridView.getElevation(latIndex, lonIndex);
                if (elevationGridView.isNoDataValue(ele)) {
                    continue;
                }

                if (ele < previousMinEle) {
                    lowestPointIndices.clear();
                    lowestPointIndices.add(new Point(lonIndex, latIndex));
                    previousMinEle = ele;
                } else if (ele == previousMinEle) {
                    lowestPointIndices.add(new Point(lonIndex, latIndex));
                }

                if (ele > previousMaxEle) {
                    highestPointIndices.clear();
                    highestPointIndices.add(new Point(lonIndex, latIndex));
                    previousMaxEle = ele;
                } else if (ele == previousMaxEle) {
                    highestPointIndices.add(new Point(lonIndex, latIndex));
                }
            }
        }
        lowestElevation = previousMinEle == Double.POSITIVE_INFINITY ? LatLonEle.NO_VALID_ELEVATION : previousMinEle;
        highestElevation = previousMaxEle == Double.NEGATIVE_INFINITY ? LatLonEle.NO_VALID_ELEVATION : previousMaxEle;
        hasValidLowestElevation = !elevationGridView.isNoDataValue(lowestElevation);
        hasValidHighestElevation = !elevationGridView.isNoDataValue(highestElevation);

        List<LatLonEle> lowestPointValues = new ArrayList<>(lowestPointIndices.size());
        for (Point point : lowestPointIndices) {
            int latIndex = point.y;
            int lonIndex = point.x;
            LatLon latLon = elevationGridView.toLatLon(latIndex, lonIndex);
            lowestPointValues.add(new LatLonEle(latLon.lat(), latLon.lon(), lowestElevation));
        }
        lowestPoints = Collections.unmodifiableList(lowestPointValues);

        List<LatLonEle> highestPointValues = new ArrayList<>(highestPointIndices.size());
        for (Point point : highestPointIndices) {
            int latIndex = point.y;
            int lonIndex = point.x;
            LatLon latLon = elevationGridView.toLatLon(latIndex, lonIndex);
            highestPointValues.add(new LatLonEle(latLon.lat(), latLon.lon(), highestElevation));
        }
        highestPoints = Collections.unmodifiableList(highestPointValues);
    }

    /**
     * Returns the bounds for which this snapshot was created.
     *
     * @return The snapshot bounds.
     */
    public Bounds getBounds() {
        return bounds;
    }

    /**
     * Returns the list of the lowest points in the tile grid view. The list will be
     * empty if the view does not contain valid elevation data.
     *
     * @return The list with the lowest points.
     */
    public List<LatLonEle> getLowestPoints() {
        return lowestPoints;
    }

    /**
     * Returns the list of the highest points in the tile grid view. The list will
     * be empty if the view does not contain valid elevation data.
     *
     * @return The list with the highest points.
     */
    public List<LatLonEle> getHighestPoints() {
        return highestPoints;
    }

    /**
     * Returns the lowest elevation value in the tile grid view.
     * {@link LatLonEle#NO_VALID_ELEVATION} will be returned if the view does not
     * contain valid elevation data.
     *
     * @return The lowest elevation value.
     */
    public double getLowestElevation() {
        return lowestElevation;
    }

    /**
     * Returns the highest elevation value in the tile grid view.
     * {@link LatLonEle#NO_VALID_ELEVATION} will be returned if the view does not
     * contain valid elevation data.
     *
     * @return The highest elevation value.
     */
    public double getHighestElevation() {
        return highestElevation;
    }

    /**
     * Returns whether the lowest elevation is a valid elevation value (see
     * {@link ElevationGridView#isNoDataValue(double)}).
     *
     * @return {@code true} if the lowest elevation is a valid elevation values,
     *         {@code false} otherwise.
     */
    public boolean hasValidLowestElevation() {
        return hasValidLowestElevation;
    }

    /**
     * Returns whether the highest elevation is a valid elevation value (see
     * {@link ElevationGridView#isNoDataValue(double)}).
     *
     * @return {@code true} if the highest elevation is a valid elevation values,
     *         {@code false} otherwise.
     */
    public boolean hasValidHighestElevation() {
        return hasValidHighestElevation;
    }

    /**
     * Returns whether both, lowest and highest elevation, are valid elevation
     * values (see {@link ElevationGridView#isNoDataValue(double)}).
     *
     * @return {@code true} if lowest and highest elevation are valid elevation
     *         values, {@code false} otherwise.
     */
    public boolean hasValidElevations() {
        return hasValidLowestElevation && hasValidHighestElevation;
    }

    /**
     * Returns the lowest and highest elevation value in the tile grid view.
     *
     * @return The lowest and highest elevation value.
     */
    public LowestAndHighestElevation getLowestAndHighestElevation() {
        return new LowestAndHighestElevation(lowestElevation, highestElevation);
    }
}
