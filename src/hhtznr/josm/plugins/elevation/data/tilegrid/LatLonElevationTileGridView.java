package hhtznr.josm.plugins.elevation.data.tilegrid;

import org.openstreetmap.josm.data.Bounds;
import org.openstreetmap.josm.data.coor.ILatLon;
import org.openstreetmap.josm.data.coor.LatLon;
import org.openstreetmap.josm.tools.Logging;

import hhtznr.josm.plugins.elevation.data.coordinate.LatLonEle;

/**
 * This class implements a view for convenient direct index-based access to a
 * subarea of an elevation tile grid.
 *
 * @author Harald Hetzner
 */
public class LatLonElevationTileGridView extends ElevationTileGridView {

    // Raster shared by all tiles of the view
    private int tileLatLength;
    private int tileLonLength;

    // Sample offset shares by all tiles of the view
    private double sampleOffset = 0.0;

    private int latLength;
    private int lonLength;

    // Grid indices of tile block covering the view
    private final int[] blockTilesGridIndices;
    private LatLonElevationGridTile[] blockTiles;
    private final int blockLatLength;
    private final int blockLonLength;

    // Southwest corner of the block, integer degrees
    private final int blockIdLat;
    private final int blockIdLon;

    // 1st sample of the view, as raster index relative to the block's SW corner
    private int rasterLatIndexSouth = 0;
    private int rasterLonIndexWest = 0;

    // written last, read first
    private boolean layoutDecided = false;
    // Whether the original sample raster of this view is uniform
    private boolean uniform = false;

    private double latInterval;
    private double lonInterval;

    /**
     * Creates a new view on an elevation tile grid. This view provides direct
     * index-based access to a subarea of the elevation tile grid. The prerequiste
     * is that all elevation tiles within the view have the same sample lengths in
     * both spatial directions and the same sample offset making their rasters
     * exactly compatible.
     *
     * @param tileGrid                 The underlying tile grid for which this view
     *                                 is created.
     * @param bounds                   The coordinate bounds corresponding to this
     *                                 elevation tile grid view.
     * @param blockTilesGridIndices    Grid indices of the block of elevation tiles
     *                                 covering the view.
     * @param blockLatLength           The number of elevation tiles, this view is
     *                                 directed on, in latitude direction.
     * @param blockLonLength           The number of elevation tiles, this view is
     *                                 directed on, in longitude direction
     * @param blockIdLat               Latitude of the southwestern corner of the
     *                                 block of elevation tiles in integer degrees.
     * @param blockIdLon               Longitude of the southwestern corner of the
     *                                 block of elevation tiles in integer degrees.
     * @param maxPossibleLatTileLength The maximum technically possible tile length
     *                                 in latitude direction, e.g. 3600 for
     *                                 1-arc-second samples 1-degree tiles.
     * @param maxPossibleLonTileLength The maximum technically possible tile length
     *                                 in longitude direction.
     */
    public LatLonElevationTileGridView(LatLonElevationTileGrid tileGrid, Bounds bounds, int[] blockTilesGridIndices,
            int blockLatLength, int blockLonLength, int blockIdLat, int blockIdLon, int maxPossibleLatTileLength,
            int maxPossibleLonTileLength) {
        super(tileGrid, bounds);
        this.blockTilesGridIndices = blockTilesGridIndices;
        this.blockLatLength = blockLatLength;
        this.blockLonLength = blockLonLength;
        this.blockIdLat = blockIdLat;
        this.blockIdLon = blockIdLon;

        // For non-uniform raster
        this.tileLatLength = maxPossibleLatTileLength;
        this.tileLonLength = maxPossibleLonTileLength;
        // For non-uniform raster
        this.latLength = (int) Math.floor(bounds.getHeight() / maxPossibleLatTileLength) + 1;
        this.lonLength = (int) Math.floor(bounds.getWidth() / maxPossibleLonTileLength) + 1;

        if (blockTilesGridIndices.length <= 1) {
            uniform = true;
        }

        // Finest spacing present in the viewport
        this.latInterval = 1.0 / maxPossibleLatTileLength;
        this.lonInterval = 1.0 / maxPossibleLonTileLength;
    }

    @Override
    public int getLatLength() {
        ensureLayout();
        return latLength;
    }

    @Override
    public int getLonLength() {
        ensureLayout();
        return lonLength;
    }

    @Override
    public double getElevation(int latIndex, int lonIndex) {
        if (!areAllTilesCached()) {
            return LatLonEle.NO_VALID_ELEVATION;
        }

        if (uniform) {
            return getElevationFromUniformRaster(latIndex, lonIndex);
        }
        return getElevationFromNonUniformRaster(latIndex, lonIndex);
    }

    /**
     * Determines the elevation in case of a uniform tile raster via index-based
     * access.<br>
     * May only be called once layout is decided and {@code bockTiles} has been
     * instantiated.
     *
     * @param latIndex The index in latitude direction of the grid view.
     * @param lonIndex The index in longitude direction of the grid view.
     * @return The elevation sample value stored at the specified indices.
     */
    private double getElevationFromUniformRaster(int latIndex, int lonIndex) {
        // Raster index within the block
        int rasterLatIndex = rasterLatIndexSouth + latIndex;
        int rasterLonIndex = rasterLonIndexWest + lonIndex;

        int tileLatIndex = Math.floorDiv(rasterLatIndex, tileLatLength);
        int tileLonIndex = Math.floorDiv(rasterLonIndex, tileLonLength);
        // outside the block (e.g. perimeter overshoot)
        if (tileLatIndex < 0 || tileLatIndex >= blockLatLength || tileLonIndex < 0 || tileLonIndex >= blockLonLength) {
            return LatLonEle.NO_VALID_ELEVATION;
        }

        LatLonElevationGridTile tile = blockTiles[linearBlockIndex(tileLatIndex, tileLonIndex)];
        // Missing tile inside the block
        if (tile == null || !tile.isValid()) {
            return LatLonEle.NO_VALID_ELEVATION;
        }

        return tile.getElevation(Math.floorMod(rasterLatIndex, tileLatLength),
                Math.floorMod(rasterLonIndex, tileLonLength));
    }

    /**
     * Determines the elevation in case of a non-uniform tile raster via bilinear
     * interpolation.
     *
     * @param latIndex The index in latitude direction of the grid view.
     * @param lonIndex The index in longitude direction of the grid view.
     * @return The interpolated elevation value.
     */
    private double getElevationFromNonUniformRaster(int latIndex, int lonIndex) {
        LatLon latLon = toLatLon(latIndex, lonIndex);
        return tileGrid.getBilinearSampleElevation(latLon.lat(), latLon.lon());
    }

    private int linearBlockIndex(int latIndex, int lonIndex) {
        return latIndex * blockLonLength + lonIndex;
    }

    @Override
    public boolean areAllTilesCached() {
        boolean allTilesCached = super.areAllTilesCached();

        if (allTilesCached && !layoutDecided) {

            decideLayout();
        }
        return allTilesCached;
    }

    private void ensureLayout() {
        if (!layoutDecided) {
            // decides if tiles are available
            areAllTilesCached();
        }
    }

    private synchronized void decideLayout() {
        if (layoutDecided) {
            return;
        }

        LatLonElevationGridTile refTile = null;
        boolean sameLattice = true;
        int maxLatLen = 0, maxLonLen = 0;

        blockTiles = new LatLonElevationGridTile[blockTilesGridIndices.length];
        for (int i = 0; i < blockTilesGridIndices.length; i++) {

            int gridIndex = blockTilesGridIndices[i];
            LatLonElevationGridTile tile = tileGrid.getTileByGridIndex(gridIndex)
                    .orElseThrow(() -> new IllegalStateException("Grid must hold a tile object for every cell"));
            // no samples, so it has no lattice to compare
            if (!tile.isValid()) {
                // null entries for invalid tiles
                blockTiles[i] = null;
                continue;
            }

            // null entries for invalid tiles
            blockTiles[i] = tile;

            maxLatLen = Math.max(maxLatLen, tile.getLatLength());
            maxLonLen = Math.max(maxLonLen, tile.getLonLength());
            if (refTile == null) {
                refTile = tile;
            } else if (!tile.hasSameLattice(refTile)) {
                sameLattice = false;
            }
        }

        if (refTile == null) {
            // No valid tile at all: keep the lattice estimated in the constructor
            // (tileLatLength/tileLonLength/sampleOffset), and compute the size from it.
            layoutFromLattice();
        } else if (sameLattice) {
            tileLatLength = refTile.getLatLength();
            tileLonLength = refTile.getLonLength();
            sampleOffset = refTile.getSampleOffset();
            layoutFromLattice();
        } else {
            tileLatLength = maxLatLen;
            tileLonLength = maxLonLen;
            latLength = (int) Math.floor(bounds.getHeight() * tileLatLength) + 1;
            lonLength = (int) Math.floor(bounds.getWidth() * tileLonLength) + 1;
            uniform = false;
        }
        latInterval = 1.0 / tileLatLength;
        lonInterval = 1.0 / tileLonLength;
        // publish last
        layoutDecided = true;
        Logging.info("Elevation: Created " + (uniform ? "uniform" : "non-uniform") + " view " + latLength + " x "
                + lonLength + ", tile " + tileLatLength + " x " + tileLonLength + ", offset " + sampleOffset + " of "
                + tileGrid.getName());
    }

    /**
     * Index range of the view on the lattice currently held in
     * {@code tileLatLength}, {@code tileLonLength} and {@code sampleOffset}.
     */
    private void layoutFromLattice() {
        rasterLatIndexSouth = (int) Math.ceil((bounds.getMinLat() - blockIdLat) * tileLatLength - sampleOffset);
        int rasterLatIndexNorth = (int) Math.floor((bounds.getMaxLat() - blockIdLat) * tileLatLength - sampleOffset);
        rasterLonIndexWest = (int) Math.ceil((bounds.getMinLon() - blockIdLon) * tileLonLength - sampleOffset);
        int rasterLonIndexEast = (int) Math.floor((bounds.getMaxLon() - blockIdLon) * tileLonLength - sampleOffset);
        latLength = Math.max(0, rasterLatIndexNorth - rasterLatIndexSouth + 1);
        lonLength = Math.max(0, rasterLonIndexEast - rasterLonIndexWest + 1);
        uniform = true;
    }

    @Override
    public LatLon toLatLon(double latIndex, double lonIndex) {
        if (uniform) {
            return toLatLonFromUniformRaster(latIndex, lonIndex);
        }
        return toLatLonFromNonUniformRaster(latIndex, lonIndex);
    }

    private LatLon toLatLonFromUniformRaster(double latIndex, double lonIndex) {
        double rasterLatIndex = rasterLatIndexSouth + latIndex;
        double rasterLonIndex = rasterLonIndexWest + lonIndex;
        return new LatLon(blockIdLat + (rasterLatIndex + sampleOffset) / tileLatLength,
                blockIdLon + (rasterLonIndex + sampleOffset) / tileLonLength);
    }

    private LatLon toLatLonFromNonUniformRaster(double latIndex, double lonIndex) {
        return new LatLon(bounds.getMinLat() + latIndex * latInterval, bounds.getMinLon() + lonIndex * lonInterval);
    }

    @Override
    public int[] getNearestViewRasterIndices(ILatLon latLon) {
        if (uniform) {
            return getNearestViewRasterIndicesFromUniformRaster(latLon);
        }
        return getNearestViewRasterIndicesFromNonUniformRaster(latLon);
    }

    private int[] getNearestViewRasterIndicesFromUniformRaster(ILatLon latLon) {
        if (!bounds.contains(latLon)) {
            throw new IllegalArgumentException("Given coordinate " + latLon.toString() + " is not within the bounds "
                    + bounds.toString() + " of this tile grid view");
        }
        int latIndex = (int) Math.round((latLon.lat() - blockIdLat) * tileLatLength - sampleOffset)
                - rasterLatIndexSouth;
        int lonIndex = (int) Math.round((latLon.lon() - blockIdLon) * tileLonLength - sampleOffset)
                - rasterLonIndexWest;
        return new int[] { Math.max(0, Math.min(latLength - 1, latIndex)),
                Math.max(0, Math.min(lonLength - 1, lonIndex)) };
    }

    public int[] getNearestViewRasterIndicesFromNonUniformRaster(ILatLon latLon) {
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
