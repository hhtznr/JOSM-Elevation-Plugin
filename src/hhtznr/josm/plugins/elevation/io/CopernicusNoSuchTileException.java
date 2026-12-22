package hhtznr.josm.plugins.elevation.io;

import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationGridTileId;

/**
 * Exception to be thrown by {@link CopernicusDtedDownloader} if, for a
 * specified CDSE DTED product type, no elevation tile could be found in the
 * product catalog.
 *
 * @author Harald Hetzner
 */
public class CopernicusNoSuchTileException extends Exception {

    private static final long serialVersionUID = 1L;

    private final LatLonElevationGridTileId tileId;
    private final CopernicusDtedFiles.DtedProductType productType;

    /**
     * Creates a new exception for a DTED tile that is not available on the product
     * catalog (e.g. tiles completely over sea).
     *
     * @param tileId      The generic ID of the elevation tile.
     * @param productType The CDSE DTED product for which the catalog info on the
     *                    tile was requested.
     */
    public CopernicusNoSuchTileException(LatLonElevationGridTileId tileId,
            CopernicusDtedFiles.DtedProductType productType) {
        this.tileId = tileId;
        this.productType = productType;
    }

    /**
     * Returns the generic ID of the tile subject to the exception.
     *
     * @return The tile ID.
     */
    public LatLonElevationGridTileId getTileId() {
        return tileId;
    }

    /**
     * Returns the generic ID of the CDSE DTED product subject to the exception.
     *
     * @return The CDSE DTED product.
     */
    public CopernicusDtedFiles.DtedProductType getProductType() {
        return productType;
    }
}
