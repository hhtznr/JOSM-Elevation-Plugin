package hhtznr.josm.plugins.elevation.data.tilegrid;

import org.openstreetmap.josm.data.Bounds;
import org.openstreetmap.josm.data.coor.ILatLon;
import org.openstreetmap.josm.data.coor.LatLon;

import hhtznr.josm.plugins.elevation.data.coordinate.LatLonEle;

/**
 * This class implements a view for convenient direct index-based access to a
 * subarea of an elevation tile grid.
 *
 * @author Harald Hetzner
 */
public class LatLonElevationTileGridView extends ElevationTileGridView {

    // Raster shared by all tiles of the view
    private final int tileLatLength;
    private final int tileLonLength;
    // Sample offset shares by all tiles of the view
    private final double sampleOffset;

    // Tile block covering the view
    // blockTiles[row][col], row 0 = southernmost, col 0 = westernmost
    private final LatLonElevationGridTile[][] blockTiles;
    // Southwest corner of the block, integer degrees
    private final int blockIdLat;
    private final int blockIdLon;

    // 1st sample of the view, as raster index relative to the block's SW corner
    private final int blockLatIndexSouth;
    private final int blockLonIndexWest;

    /**
     * Creates a new view on an elevation tile grid. This view provides direct
     * index-based access to a subarea of the elevation tile grid. The prerequiste
     * is that all elevation tiles within the view have the same sample lengths in
     * both spatial directions and the same sample offset making their rasters
     * exactly compatible.
     *
     * @param tileGrid      The underlying tile grid for which this view is created.
     * @param bounds        The coordinate bounds corresponding to this elevation
     *                      tile grid view.
     * @param refTile       One of the elevation tiles, this view is directed on,
     *                      serving as reference for the sample lengths and sample
     *                      offset.
     * @param blockTiles    The block of elevation tiles covering the view.
     * @param blockIdLat    Latitude of the southwestern corner of the block of
     *                      elevation tiles in integer degrees.
     * @param blockIdLon    Longitude of the southwestern corner of the block of
     *                      elevation tiles in integer degrees.
     * @param latIndexSouth The minimum (southernmost) grid raster index in latitude
     *                      direction.
     * @param latIndexNorth The maximum (northernmost) grid raster index in latitude
     *                      direction.
     * @param lonIndexWest  The minimum (westernnmost) grid raster index in
     *                      longitude direction.
     * @param lonIndexEast  The maximum (easternmost) grid raster index in longitude
     *                      direction.
     */
    public LatLonElevationTileGridView(LatLonElevationTileGrid tileGrid, Bounds bounds, LatLonElevationGridTile refTile,
            LatLonElevationGridTile[][] blockTiles, int blockIdLat, int blockIdLon, int latIndexSouth,
            int latIndexNorth, int lonIndexWest, int lonIndexEast) {
        super(tileGrid, bounds, latIndexNorth - latIndexSouth + 1, lonIndexEast - lonIndexWest + 1);
        this.tileLatLength = refTile.getLatLength();
        this.tileLonLength = refTile.getLonLength();
        this.sampleOffset = refTile.getSampleOffset();
        this.blockTiles = blockTiles;
        this.blockIdLat = blockIdLat;
        this.blockIdLon = blockIdLon;
        this.blockLatIndexSouth = latIndexSouth;
        this.blockLonIndexWest = lonIndexWest;
    }

    @Override
    public double getElevation(int latIndex, int lonIndex) {
        // Raster index within the block
        int blockLatIndex = blockLatIndexSouth + latIndex;
        int blockLonIndex = blockLonIndexWest + lonIndex;

        int tileRow = Math.floorDiv(blockLatIndex, tileLatLength);
        int tileCol = Math.floorDiv(blockLonIndex, tileLonLength);
        // outside the block (e.g. perimeter overshoot)
        if (tileRow < 0 || tileRow >= blockTiles.length || tileCol < 0 || tileCol >= blockTiles[0].length) {
            return LatLonEle.NO_VALID_ELEVATION;
        }

        LatLonElevationGridTile tile = blockTiles[tileRow][tileCol];
        // Missing tile inside the block
        if (tile == null) {
            return LatLonEle.NO_VALID_ELEVATION;
        }

        return tile.getElevation(Math.floorMod(blockLatIndex, tileLatLength),
                Math.floorMod(blockLonIndex, tileLonLength));
    }

    @Override
    public LatLon toLatLon(double latIndex, double lonIndex) {
        double blockLatIndex = blockLatIndexSouth + latIndex;
        double blockLonIndex = blockLonIndexWest + lonIndex;
        return new LatLon(blockIdLat + (blockLatIndex + sampleOffset) / tileLatLength,
                blockIdLon + (blockLonIndex + sampleOffset) / tileLonLength);
    }

    @Override
    public int[] getNearestViewRasterIndices(ILatLon latLon) {
        if (!bounds.contains(latLon)) {
            throw new IllegalArgumentException("Given coordinate " + latLon.toString() + " is not within the bounds "
                    + bounds.toString() + " of this tile grid view");
        }
        int latIndex = (int) Math.round((latLon.lat() - blockIdLat) * tileLatLength - sampleOffset)
                - blockLatIndexSouth;
        int lonIndex = (int) Math.round((latLon.lon() - blockIdLon) * tileLonLength - sampleOffset) - blockLonIndexWest;
        return new int[] { Math.max(0, Math.min(latLength - 1, latIndex)),
                Math.max(0, Math.min(lonLength - 1, lonIndex)) };
    }

    /**
     * Returns the step between two adjacent raster points in latitude or longitude
     * direction.
     *
     * @return The step in arc-seconds between two adjacent raster points in
     *         latitude or longitude direction.
     */
    @Deprecated
    public double getLatLonStep() {
        return Math.max(getLatSampleInterval(), getLonSampleInterval());
    }

    @Override
    public double getLatSampleInterval() {
        return 1.0 / tileLatLength;
    }

    @Override
    public double getLonSampleInterval() {
        return 1.0 / tileLonLength;
    }

    /**
     * Returns the elevation tile grid this view is based on.
     *
     * @return The elevation tile grid.
     */
    public LatLonElevationTileGrid getTileGrid() {
        return tileGrid;
    }
}
