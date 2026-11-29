package hhtznr.josm.plugins.elevation.math;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;

import org.openstreetmap.josm.data.coor.LatLon;

import hhtznr.josm.plugins.elevation.ElevationPlugin;
import hhtznr.josm.plugins.elevation.concurrent.AsyncOperationException;
import hhtznr.josm.plugins.elevation.concurrent.ParallelExecutorService;
import hhtznr.josm.plugins.elevation.data.ElevationGridView;
import hhtznr.josm.plugins.elevation.data.coordinate.LatLonLine;
import hhtznr.josm.plugins.elevation.gui.paintables.ContourLines;

/**
 * Implementation of the Marching Squares algorithm to compute contour lines
 * from elevation raster data.
 *
 * @author Harald Hetzner
 */
public class MarchingSquares {

    private final ElevationGridView elevationGridView;
    private final short[] isovalues;
    private final int gridStepLat;
    private final int gridStepLon;

    /**
     * Creates a new instance of the Marching Squares algorithm dedicated to
     * computing contour lines from elevation raster data.
     *
     * @param elevationGridView The view on an elevation grid from which elevation
     *                          data should be obtained.
     * @param isovalues         An array of elevation values defining the isolevels,
     *                          i.e. the elevation values for which contour lines
     *                          should be generated, e.g.
     *                          {@code { 650, 660, 670, 680 }}. The isovalues should
     *                          be greater or equal to the minimum value of the
     *                          elevation raster and less or equal to the maximum
     *                          value of the elevation raster. Otherwise,
     *                          computation effort will be wasted.
     */
    public MarchingSquares(ElevationGridView elevationGridView, short[] isovalues) {
        this(elevationGridView, isovalues, 1, 1);
    }

    /**
     * Creates a new instance of the Marching Squares algorithm dedicated to
     * computing contour lines from elevation raster data.
     *
     * @param elevationGridView The view on an elevation grid from which elevation
     *                          data should be obtained.
     * @param isovalues         An array of elevation values defining the isolevels,
     *                          i.e. the elevation values for which contour lines
     *                          should be generated, e.g.
     *                          {@code { 650, 660, 670, 680 }}. The isovalues should
     *                          be greater or equal to the minimum value of the
     *                          elevation raster and less or equal to the maximum
     *                          value of the elevation raster. Otherwise,
     *                          computation effort will be wasted.
     * @param gridStepLat       The step in latitude direction when iterating over
     *                          the elevation grid upon computing the contour lines.
     *                          If the step is {@code 1}, each grid point will be
     *                          considered. If the step is {@code 2}, only each 2nd
     *                          grid point will be conidered, etc. Value must be
     *                          {@code >= 1}.
     * @param gridStepLon       The step in longitude direction when iterating over
     *                          the elevation grid upon computing the contour lines.
     *                          Value must be {@code >= 1}.
     */
    public MarchingSquares(ElevationGridView elevationGridView, short[] isovalues, int gridStepLat, int gridStepLon) {
        if (gridStepLat < 1) {
            throw new IllegalArgumentException("Grid step in latitude direction must be >= 1! Given: " + gridStepLat);
        }
        if (gridStepLon < 1) {
            throw new IllegalArgumentException("Grid step in longitude direction must be >= 1f! Given: " + gridStepLon);
        }
        this.elevationGridView = elevationGridView;
        this.isovalues = isovalues;
        this.gridStepLat = gridStepLat;
        this.gridStepLon = gridStepLon;
    }

    /**
     * Returns the array of isoline segments for the isovalues.
     *
     * @return The isoline segments.
     * @throws AsyncOperationException If the computation of the isoline segments
     *                                 fails for any reason.
     * @throws InterruptedException    If the computation of the isoline segments is
     *                                 interrupted.
     */
    public ContourLines.IsolineSegments[] getIsolineSegments() throws AsyncOperationException, InterruptedException {
        List<Callable<ContourLines.IsolineSegments>> tasks = new ArrayList<>(isovalues.length);
        for (short isovalue : isovalues) {
            tasks.add(() -> getIsolineSegments(isovalue));
        }

        ParallelExecutorService executor = ElevationPlugin.getParallelExecutor();
        List<Future<ContourLines.IsolineSegments>> futures = executor.submit(tasks);
        ContourLines.IsolineSegments[] isolineSegments = new ContourLines.IsolineSegments[futures.size()];

        try {
            for (int i = 0; i < futures.size(); i++) {
                isolineSegments[i] = futures.get(i).get();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw e;
        } catch (CancellationException e) {
            String message = "Marching squares was cancelled while computing contour lines";
            throw new AsyncOperationException(message, e);
        } catch (ExecutionException e) {
            String message = "Error in marching squares when computing contour lines";
            throw new AsyncOperationException(message, e.getCause());
        } finally {
            futures.forEach(future -> future.cancel(true));
        }

        return isolineSegments;
    }

    /**
     * Computes the segments of all isolines for the given isovalue based on the
     * Marching Squares algorithm. Starting and end points of the segments are
     * provided in latitude-longitude coordinate space.
     *
     * @param isovalue The isovalue for which to compute the isoline segments.
     * @return A list containing all computed isoline segments. The segments are
     *         ordered as computed. They are not sorted in a way that they could
     *         easily be joined.
     * @throws InterruptedException If the computation is interrupted by another
     *                              thread.
     */
    private ContourLines.IsolineSegments getIsolineSegments(short isovalue) throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException("Isoline computation interrupted");
        }

        ArrayList<LatLonLine> isolineSegments = new ArrayList<>();

        int rasterWidth = elevationGridView.getWidth();
        int rasterHeight = elevationGridView.getHeight();

        // Stores the currently processed row of cells so the northern edges can be
        // reused in the next iteration
        Cell[] previousCellRowToSouth = new Cell[rasterWidth];
        // Iterate through the grid, accessing the data as "square" 2 x 2 cells
        int lastLatIndex = rasterHeight - 1;
        int latIndexNorth = 0;
        for (int latIndexSouth = 0; latIndexSouth < lastLatIndex; latIndexSouth = latIndexNorth) {
            latIndexNorth = (int) Math.min(lastLatIndex, (long) latIndexSouth + gridStepLat);

            // The cell to the west of the currently processed cell
            Cell cellToWest = null;
            int lastLonIndex = rasterWidth - 1;
            int lonIndexEast = 0;
            for (int lonIndexWest = 0; lonIndexWest < lastLonIndex; lonIndexWest = lonIndexEast) {
                lonIndexEast = (int) Math.min(lastLonIndex, (long) lonIndexWest + gridStepLon);
                // The cell to the south of the currently processed cell
                Cell cellToSouth = previousCellRowToSouth[lonIndexWest];
                // Get the elevation values and the edge coordinates
                double eleNorthWest;
                double eleNorthEast;
                double eleSouthEast;
                double eleSouthWest;

                // If there is no previous cell to the west,
                // compute these values from the elevation raster
                if (cellToWest == null) {
                    eleNorthWest = elevationGridView.getElevation(latIndexNorth, lonIndexWest);
                    eleSouthWest = elevationGridView.getElevation(latIndexSouth, lonIndexWest);
                }
                // If there is a previous cell to the west,
                // copy values of shared edge and vertices instead
                else {
                    eleNorthWest = cellToWest.eleNorthEast;
                    eleSouthWest = cellToWest.eleSouthEast;
                }

                if (elevationGridView.isNoDataValue(eleNorthWest) || elevationGridView.isNoDataValue(eleSouthWest)) {
                    previousCellRowToSouth[lonIndexWest] = null;
                    cellToWest = null;
                    continue;
                }

                /**
                 * The elevation value at the northeast corner can never be obtained from a
                 * previous cell.
                 *
                 * <pre>
                 *                           +---+---+ NE
                 * previous cell to the west |   | x |
                 *                           +---+---+---+---+---+---+---+---+---+
                 * previous row to the south |   |   |   |   |   |   |   |   |   |
                 *                           +---+---+---+---+---+---+---+---+---+
                 * </pre>
                 */
                eleNorthEast = elevationGridView.getElevation(latIndexNorth, lonIndexEast);
                if (elevationGridView.isNoDataValue(eleNorthEast)) {
                    previousCellRowToSouth[lonIndexWest] = null;
                    cellToWest = null;
                    continue;
                }

                // Same under consideration of a previous cell to the south
                if (cellToSouth == null) {
                    eleSouthEast = elevationGridView.getElevation(latIndexSouth, lonIndexEast);
                } else {
                    eleSouthEast = cellToSouth.eleNorthEast;
                }

                if (elevationGridView.isNoDataValue(eleSouthEast)) {
                    previousCellRowToSouth[lonIndexWest] = null;
                    cellToWest = null;
                    continue;
                }

                Cell currentCell = new Cell(elevationGridView, latIndexSouth, lonIndexWest, latIndexNorth, lonIndexEast,
                        eleNorthWest, eleNorthEast, eleSouthEast, eleSouthWest);

                // Determine the Marching Squares cell case with respect to the given isoline
                int cellCase = currentCell.getCase(isovalue);

                switch (cellCase) {
                case 0:
                    /**
                     * 0-0-0-0 = 0
                     *
                     * <pre>
                     *    8    4
                     * NW 0--->0 NE
                     *    x    |
                     *    x    v
                     * SW 0<---0 SE
                     *    1    2
                     * </pre>
                     *
                     * Cell not intersected by isoline (all vertices below isovalue)
                     */
                    break;
                case 1:
                    /**
                     * 0-0-0-1 = 1
                     *
                     * <pre>
                     *    8    4
                     * NW 0--->0 NE
                     *    x    |
                     *    x    v
                     * SW 1<---0 SE
                     *    1    2
                     * </pre>
                     *
                     * Isoline intersects from western to southern edge
                     */
                    if (cellToWest == null) {
                        currentCell.setIntersectionWest(isovalue);
                    } else {
                        currentCell.edgeWest = cellToWest.edgeEast;
                    }
                    if (cellToSouth == null) {
                        currentCell.setIntersectionSouth(isovalue);
                    } else {
                        currentCell.edgeSouth = cellToSouth.edgeNorth;
                    }
                    isolineSegments
                            .add(new LatLonLine(currentCell.getIntersectionWest(), currentCell.getIntersectionSouth()));
                    break;
                case 2:
                    /**
                     * 0-0-1-0 = 2
                     *
                     * <pre>
                     *    8    4
                     * NW 0--->0 NE
                     *    x    |
                     *    x    v
                     * SW 0<---1 SE
                     *    1    2
                     * </pre>
                     *
                     * Isoline intersects from southern to eastern edge
                     */
                    if (cellToSouth == null) {
                        currentCell.setIntersectionSouth(isovalue);
                    } else {
                        currentCell.edgeSouth = cellToSouth.edgeNorth;
                    }
                    currentCell.setIntersectionEast(isovalue);
                    isolineSegments
                            .add(new LatLonLine(currentCell.getIntersectionSouth(), currentCell.getIntersectionEast()));
                    break;
                case 3:
                    /**
                     * 0-0-1-1 = 3
                     *
                     * <pre>
                     *    8    4
                     * NW 0--->0 NE
                     *    x    |
                     *    x    v
                     * SW 1<---1 SE
                     *    1    2
                     * </pre>
                     *
                     * Isoline intersects from western to eastern edge
                     */
                    if (cellToWest == null) {
                        currentCell.setIntersectionWest(isovalue);
                    } else {
                        currentCell.edgeWest = cellToWest.edgeEast;
                    }
                    currentCell.setIntersectionEast(isovalue);
                    isolineSegments
                            .add(new LatLonLine(currentCell.getIntersectionWest(), currentCell.getIntersectionEast()));
                    break;
                case 4:
                    /**
                     * 0-1-0-0 = 4
                     *
                     * <pre>
                     *    8    4
                     * NW 0--->1 NE
                     *    x    |
                     *    x    v
                     * SW 0<---0 SE
                     *    1    2
                     * </pre>
                     *
                     * Isoline intersects from eastern to northern edge
                     */
                    currentCell.setIntersectionEast(isovalue);
                    currentCell.setIntersectionNorth(isovalue);
                    isolineSegments
                            .add(new LatLonLine(currentCell.getIntersectionEast(), currentCell.getIntersectionNorth()));
                    break;
                case 5:
                    /**
                     * 0-1-0-1 = 5
                     *
                     * <pre>
                     *    8    4
                     * NW 0--->1 NE
                     *    x    |
                     *    x    v
                     * SW 1<---0 SE
                     *    1    2
                     * </pre>
                     *
                     * Saddle point case, two isolines intersect
                     *
                     * Solution 1: 1st isoline intersects from western to northern edge, 2nd isoline
                     * intersects from eastern to southern edge if average cell elevation is above
                     * or equal isovalue
                     *
                     * Solution 2: 1st isoline intersects from southern to western edge, 2nd isoline
                     * intersects from northern to eastern edge if average cell elevation is below
                     * isovalue
                     */
                    if (cellToWest == null) {
                        currentCell.setIntersectionWest(isovalue);
                    } else {
                        currentCell.edgeWest = cellToWest.edgeEast;
                    }
                    if (cellToSouth == null) {
                        currentCell.setIntersectionSouth(isovalue);
                    } else {
                        currentCell.edgeSouth = cellToSouth.edgeNorth;
                    }
                    currentCell.setIntersectionEast(isovalue);
                    currentCell.setIntersectionNorth(isovalue);
                    if (currentCell.isAverageElevationEqualOrAbove(isovalue)) {
                        isolineSegments.add(
                                new LatLonLine(currentCell.getIntersectionWest(), currentCell.getIntersectionNorth()));
                        isolineSegments.add(
                                new LatLonLine(currentCell.getIntersectionEast(), currentCell.getIntersectionSouth()));
                    } else {
                        isolineSegments.add(
                                new LatLonLine(currentCell.getIntersectionSouth(), currentCell.getIntersectionWest()));
                        isolineSegments.add(
                                new LatLonLine(currentCell.getIntersectionNorth(), currentCell.getIntersectionEast()));
                    }
                    break;
                case 6:
                    /**
                     * 0-1-1-0 = 6
                     *
                     * <pre>
                     *    8    4
                     * NW 0--->1 NE
                     *    x    |
                     *    x    v
                     * SW 0<---1 SE
                     *    1    2
                     * </pre>
                     *
                     * Isoline intersects from southern to northern edge
                     */
                    if (cellToSouth == null) {
                        currentCell.setIntersectionSouth(isovalue);
                    } else {
                        currentCell.edgeSouth = cellToSouth.edgeNorth;
                    }
                    currentCell.setIntersectionNorth(isovalue);
                    isolineSegments.add(
                            new LatLonLine(currentCell.getIntersectionSouth(), currentCell.getIntersectionNorth()));
                    break;
                case 7:
                    /**
                     * 0-1-1-1 = 7
                     *
                     * <pre>
                     *    8    4
                     * NW 0--->1 NE
                     *    x    |
                     *    x    v
                     * SW 1<---1 SE
                     *    1    2
                     * </pre>
                     *
                     * Isoline intersects from western to northern edge
                     */
                    if (cellToWest == null) {
                        currentCell.setIntersectionWest(isovalue);
                    } else {
                        currentCell.edgeWest = cellToWest.edgeEast;
                    }
                    currentCell.setIntersectionNorth(isovalue);
                    isolineSegments
                            .add(new LatLonLine(currentCell.getIntersectionWest(), currentCell.getIntersectionNorth()));
                    break;
                case 8:
                    /**
                     * 1-0-0-0 = 8
                     *
                     * <pre>
                     *    8    4
                     * NW 1--->0 NE
                     *    x    |
                     *    x    v
                     * SW 0<---0 SE
                     *    1    2
                     * </pre>
                     *
                     * Isoline intersects from northern to western edge
                     */
                    currentCell.setIntersectionNorth(isovalue);
                    if (cellToWest == null) {
                        currentCell.setIntersectionWest(isovalue);
                    } else {
                        currentCell.edgeWest = cellToWest.edgeEast;
                    }
                    isolineSegments
                            .add(new LatLonLine(currentCell.getIntersectionNorth(), currentCell.getIntersectionWest()));
                    break;
                case 9:
                    /**
                     * 1-0-0-1 = 9
                     *
                     * <pre>
                     *    8    4
                     * NW 1--->0 NE
                     *    x    |
                     *    x    v
                     * SW 1<---0 SE
                     *    1    2
                     * </pre>
                     *
                     * Isoline intersects from northern to southern edge
                     */
                    currentCell.setIntersectionNorth(isovalue);
                    if (cellToSouth == null) {
                        currentCell.setIntersectionSouth(isovalue);
                    } else {
                        currentCell.edgeSouth = cellToSouth.edgeNorth;
                    }
                    isolineSegments.add(
                            new LatLonLine(currentCell.getIntersectionNorth(), currentCell.getIntersectionSouth()));
                    break;
                case 10:
                    /**
                     * 1-0-1-0 = 10
                     *
                     * <pre>
                     *    8    4
                     * NW 1--->0 NE
                     *    x    |
                     *    x    v
                     * SW 0<---1 SE
                     *    1    2
                     * </pre>
                     *
                     * Saddle point case, two isolines intersect
                     *
                     * Solution 1: 1st isoline intersects from southern to western edge, 2nd isoline
                     * intersects from northern to eastern edge if average cell elevation is above
                     * or equal isovalue
                     *
                     * Solution 2: 1st isoline intersects from western to northern edge, 2nd isoline
                     * intersects from eastern to southern edge if average cell elevation is below
                     * isovalue
                     */
                    currentCell.setIntersectionNorth(isovalue);
                    currentCell.setIntersectionEast(isovalue);
                    if (cellToSouth == null) {
                        currentCell.setIntersectionSouth(isovalue);
                    } else {
                        currentCell.edgeSouth = cellToSouth.edgeNorth;
                    }
                    if (cellToWest == null) {
                        currentCell.setIntersectionWest(isovalue);
                    } else {
                        currentCell.edgeWest = cellToWest.edgeEast;
                    }
                    if (currentCell.isAverageElevationEqualOrAbove(isovalue)) {
                        isolineSegments.add(
                                new LatLonLine(currentCell.getIntersectionSouth(), currentCell.getIntersectionWest()));
                        isolineSegments.add(
                                new LatLonLine(currentCell.getIntersectionNorth(), currentCell.getIntersectionEast()));
                    } else {
                        isolineSegments.add(
                                new LatLonLine(currentCell.getIntersectionWest(), currentCell.getIntersectionNorth()));
                        isolineSegments.add(
                                new LatLonLine(currentCell.getIntersectionEast(), currentCell.getIntersectionSouth()));
                    }
                    break;
                case 11:
                    /**
                     * 1-0-1-1 = 11
                     *
                     * <pre>
                     *    8    4
                     * NW 1--->0 NE
                     *    x    |
                     *    x    v
                     * SW 1<---1 SE
                     *    1    2
                     * </pre>
                     *
                     * Isoline intersects from northern to eastern edge
                     */
                    currentCell.setIntersectionNorth(isovalue);
                    currentCell.setIntersectionEast(isovalue);
                    isolineSegments
                            .add(new LatLonLine(currentCell.getIntersectionNorth(), currentCell.getIntersectionEast()));
                    break;
                case 12:
                    /**
                     * 1-1-0-0 = 12
                     *
                     * <pre>
                     *    8    4
                     * NW 1--->1 NE
                     *    x    |
                     *    x    v
                     * SW 0<---0 SE
                     *    1    2
                     * </pre>
                     *
                     * Isoline intersects from eastern to western edge
                     */
                    currentCell.setIntersectionEast(isovalue);
                    if (cellToWest == null) {
                        currentCell.setIntersectionWest(isovalue);
                    } else {
                        currentCell.edgeWest = cellToWest.edgeEast;
                    }
                    isolineSegments
                            .add(new LatLonLine(currentCell.getIntersectionEast(), currentCell.getIntersectionWest()));
                    break;
                case 13:
                    /**
                     * 1-1-0-1 = 13
                     *
                     * <pre>
                     *    8    4
                     * NW 1--->1 NE
                     *    x    |
                     *    x    v
                     * SW 1<---0 SE
                     *    1    2
                     * </pre>
                     *
                     * Isoline intersects from eastern to southern edge
                     */
                    currentCell.setIntersectionEast(isovalue);
                    if (cellToSouth == null) {
                        currentCell.setIntersectionSouth(isovalue);
                    } else {
                        currentCell.edgeSouth = cellToSouth.edgeNorth;
                    }
                    isolineSegments
                            .add(new LatLonLine(currentCell.getIntersectionEast(), currentCell.getIntersectionSouth()));
                    break;
                case 14:
                    /**
                     * 1-1-1-0 = 14
                     *
                     * <pre>
                     *    8    4
                     * NW 1--->1 NE
                     *    x    |
                     *    x    v
                     * SW 0<---1 SE
                     *    1    2
                     * </pre>
                     *
                     * Isoline intersects from southern to western edge
                     */
                    if (cellToSouth == null) {
                        currentCell.setIntersectionSouth(isovalue);
                    } else {
                        currentCell.edgeSouth = cellToSouth.edgeNorth;
                    }
                    if (cellToWest == null) {
                        currentCell.setIntersectionWest(isovalue);
                    } else {
                        currentCell.edgeWest = cellToWest.edgeEast;
                    }
                    isolineSegments
                            .add(new LatLonLine(currentCell.getIntersectionSouth(), currentCell.getIntersectionWest()));
                    break;
                case 15:
                    /**
                     * 1-1-1-1 = 15
                     *
                     * <pre>
                     *    8    4
                     * NW 1--->1 NE
                     *    x    |
                     *    x    v
                     * SW 1<---1 SE
                     *    1    2
                     * </pre>
                     *
                     * Cell not intersected by isoline (all vertices above isovalue)
                     */
                    break;
                default:
                    break;
                }
                // Remember the cell to reuse data
                // when iterating over the next cell row to the north
                previousCellRowToSouth[lonIndexWest] = currentCell;
                // when handling the next cell to the east in the current row
                cellToWest = currentCell;
                // lonIndexWest = lonIndexEast;
            }
            cellToWest = null;
            // latIndexSouth = latIndexNorth;
        }
        return new ContourLines.IsolineSegments(isovalue, isolineSegments);
    }

    /**
     * Helper subclass to store the grid indices and elevation values of a cell
     * being processed by the algorithm, along with its edge intersections.
     */
    private static class Cell {
        /**
         * Bit value used to indicate that a cell vertex is equal to or above an
         * isovalue.
         */
        private static final byte ABOVE = 0x1;

        /**
         * Bit value used to indicate that a cell vertex is below an isovalue.
         */
        private static final byte BELOW = 0x0;

        private final ElevationGridView elevationGridView;
        public final double latIndexSouth;
        public final double lonIndexWest;
        public final double latIndexNorth;
        public final double lonIndexEast;
        public final double eleNorthWest;
        public final double eleNorthEast;
        public final double eleSouthEast;
        public final double eleSouthWest;

        public IntersectedEdge edgeNorth = null;
        public IntersectedEdge edgeEast = null;
        public IntersectedEdge edgeSouth = null;
        public IntersectedEdge edgeWest = null;

        public Cell(ElevationGridView elevationGridView, double latIndexSouth, double lonIndexWest,
                double latIndexNorth, double lonIndexEast, double eleNorthWest, double eleNorthEast,
                double eleSouthEast, double eleSouthWest) {
            this.elevationGridView = elevationGridView;
            this.latIndexSouth = latIndexSouth;
            this.lonIndexWest = lonIndexWest;
            this.latIndexNorth = latIndexNorth;
            this.lonIndexEast = lonIndexEast;

            this.eleNorthWest = eleNorthWest;
            this.eleNorthEast = eleNorthEast;
            this.eleSouthEast = eleSouthEast;
            this.eleSouthWest = eleSouthWest;
        }

        /**
         * Determines the Marching Squares cell case.
         *
         * @param isovalue The isovalue for which to determine the Marching Squares cell
         *                 case.
         * @return The integer code in the range {@code 0...15} which is associated with
         *         the appropriate Marching Squares Cell case.
         */
        public int getCase(short isovalue) {
            byte[] binaryVertexStates = getBinaryVertexStates(isovalue);
            int caseCode = 0;
            for (int i = 0; i < binaryVertexStates.length; i++) {
                caseCode = (caseCode << 1) | binaryVertexStates[i];
            }
            return caseCode;
        }

        /**
         * Determines whether the average elevation of the cell is above (or equal) or
         * below a given isovalue.
         *
         * @param isovalue The isovalue for which to decide whether the average
         *                 elevation of the cell is above (or equal) or below.
         * @return {@code true} if the arithmetic average elevation of the cell is
         *         greater or equal to the given isovalue, {@code false} otherwise.
         */
        public boolean isAverageElevationEqualOrAbove(short isovalue) {
            double averageElevation = getAverageElevation();
            return averageElevation >= isovalue;
        }

        /**
         * Computes the average elevation of the cell.
         *
         * @return The arithmetic average elevation of the cell.
         */
        private double getAverageElevation() {
            return 0.25 * (eleNorthWest + eleNorthEast + eleSouthEast + eleSouthWest);
        }

        /**
         * Determines and returns the binary vertex states for the given isovalue. The
         * cell is traversed clockwise:
         *
         * <pre>
         * {@code
         *    8    4
         * NW o--->o NE
         *         |
         *         v
         * SW o<---o SE
         *    1    2
         * }
         * </pre>
         *
         * @param isovalue The isovalue for which to determine the binary states
         *                 ({@code ABOVE} or {@code BELOW} of the elevation values at
         *                 the cell's vertices.
         * @return An array of {@code length = 4} which contains the binary vertex
         *         states in order {@code {NW, NE, SE, SW}}.
         */
        private byte[] getBinaryVertexStates(short isovalue) {
            byte[] binaryVertexStates = new byte[4];
            binaryVertexStates[0] = getVertexState(eleNorthWest, isovalue);
            binaryVertexStates[1] = getVertexState(eleNorthEast, isovalue);
            binaryVertexStates[2] = getVertexState(eleSouthEast, isovalue);
            binaryVertexStates[3] = getVertexState(eleSouthWest, isovalue);
            return binaryVertexStates;
        }

        /**
         * Determines the binary state of a cell vertex with respect to a given
         * isovalue, i.e. if the vertex is equal to or above the isovalue or below the
         * isovalue.
         *
         * @param value    The value at the vertex.
         * @param isovalue The isovalue.
         * @return {@link ABOVE} if the value is equal to or above the isovalue.
         *         {@link BELOW} if the value is below the isovalue.
         */
        private static byte getVertexState(double value, short isovalue) {
            return value >= isovalue ? ABOVE : BELOW;
        }

        /**
         * Computes the location where the isoline intersects the northern cell edge.
         *
         * @param isovalue The isovalue of the isoline.
         */
        public void setIntersectionNorth(short isovalue) {
            double lonIndex = interpolateIndex(lonIndexWest, lonIndexEast, eleNorthWest, eleNorthEast, isovalue);
            edgeNorth = new IntersectedEdge(elevationGridView.toLatLon(latIndexNorth, lonIndex));
        }

        /**
         * Computes the location where the isoline intersects the eastern cell edge.
         *
         * @param isovalue The isovalue of the isoline.
         */
        public void setIntersectionEast(short isovalue) {
            double latIndex = interpolateIndex(latIndexNorth, latIndexSouth, eleNorthEast, eleSouthEast, isovalue);
            edgeEast = new IntersectedEdge(elevationGridView.toLatLon(latIndex, lonIndexEast));
        }

        /**
         * Computes the location where the isoline intersects the southern cell edge.
         *
         * @param isovalue The isovalue of the isoline.
         */
        public void setIntersectionSouth(short isovalue) {
            double lonIndex = interpolateIndex(lonIndexWest, lonIndexEast, eleSouthWest, eleSouthEast, isovalue);
            edgeSouth = new IntersectedEdge(elevationGridView.toLatLon(latIndexSouth, lonIndex));
        }

        /**
         * Computes the location where the isoline intersects the western cell edge.
         *
         * @param isovalue The isovalue of the isoline.
         */
        public void setIntersectionWest(short isovalue) {
            double latIndex = interpolateIndex(latIndexNorth, latIndexSouth, eleNorthWest, eleSouthWest, isovalue);
            edgeWest = new IntersectedEdge(elevationGridView.toLatLon(latIndex, lonIndexWest));
        }

        /**
         * Returns the coordinate of the previously computed isoline intersection point
         * with the northern edge.
         *
         * @return The coordinate of the intersection point or {@code null} if the edge
         *         is not intersected by an isoline.
         */
        public LatLon getIntersectionNorth() {
            if (edgeNorth == null) {
                return null;
            }
            return edgeNorth.intersection;
        }

        /**
         * Returns the coordinate of the previously computed isoline intersection point
         * with the eastern edge.
         *
         * @return The coordinate of the intersection point or {@code null} if the edge
         *         is not intersected by an isoline.
         */
        public LatLon getIntersectionEast() {
            if (edgeEast == null) {
                return null;
            }
            return edgeEast.intersection;
        }

        /**
         * Returns the coordinate of the previously computed isoline intersection point
         * with the southern edge.
         *
         * @return The coordinate of the intersection point or {@code null} if the edge
         *         is not intersected by an isoline.
         */
        public LatLon getIntersectionSouth() {
            if (edgeSouth == null) {
                return null;
            }
            return edgeSouth.intersection;
        }

        /**
         * Returns the coordinate of the previously computed isoline intersection point
         * with the western edge.
         *
         * @return The coordinate of the intersection point or {@code null} if the edge
         *         is not intersected by an isoline.
         */
        public LatLon getIntersectionWest() {
            if (edgeWest == null) {
                return null;
            }
            return edgeWest.intersection;
        }

        private static double interpolateIndex(double index1, double index2, double ele1, double ele2,
                double isovalue) {
            double fraction = (isovalue - ele1) / (ele2 - ele1);
            return index1 + fraction * (index2 - index1);
        }
    }

    /**
     * Helper subclass representing a cell edge which is intersected by an isoline.
     */
    private static class IntersectedEdge {
        public final LatLon intersection;

        /**
         * Creates an intersected edge.
         *
         * @param intersection The geographic location where the edge is intersected by
         *                     an isoline.
         */
        public IntersectedEdge(LatLon intersection) {
            this.intersection = intersection;
        }
    }
}
