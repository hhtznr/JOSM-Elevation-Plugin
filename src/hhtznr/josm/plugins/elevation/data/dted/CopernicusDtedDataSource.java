package hhtznr.josm.plugins.elevation.data.dted;

import java.io.IOException;
import java.nio.file.Path;

import hhtznr.josm.plugins.elevation.data.ElevationDataSource;
import hhtznr.josm.plugins.elevation.data.LatLonElevationGridTile;
import hhtznr.josm.plugins.elevation.data.LatLonElevationGridTileId;
import hhtznr.josm.plugins.elevation.io.CopernicusDtedFileReader;
import hhtznr.josm.plugins.elevation.io.CopernicusDtedFiles;
import hhtznr.josm.plugins.elevation.io.ElevationFileDownloader;

/**
 * Class for elevation data sources providing DTED elevation data from
 * Copernicus.<br>
 * See also https://documentation.dataspace.copernicus.eu/Data/Others/CCM.html
 *
 * @author Harald Hetzner
 */
public class CopernicusDtedDataSource extends ElevationDataSource {

    private final CopernicusDtedFiles.DtedProductType productType;

    /**
     * Creates a new Copernicus DTED elevation data source.
     *
     * @param productType    The Copernicus DTED product type.
     * @param name           The name of the elevation data source.
     * @param dataDirectory  The local directory where elevation data files are
     *                       stored.
     *
     * @param fileDownloader A file downloader used to download locally missing
     *                       Copernicus DTED data files.
     */
    public CopernicusDtedDataSource(String name, CopernicusDtedFiles.DtedProductType productType, Path dataDirectory,
            ElevationFileDownloader fileDownloader) {
        // TODO: Replace abstract reference by Copernicus DTED downloader
        super(name, CopernicusDtedTile.getSpatialResolution(productType), dataDirectory, new CopernicusDtedFileReader(),
                fileDownloader);
        this.productType = productType;
    }

    /**
     * Returns the Copernicus DTED product type provided by this data source.
     *
     * @return The Copernicus DTED product type.
     */
    public CopernicusDtedFiles.DtedProductType getDtedProductType() {
        return productType;
    }

    @Override
    public Path getLocalElevationDataFile(LatLonElevationGridTileId tileId) throws IOException {
        String zipFileName = CopernicusDtedFiles.toCopernicusZipFileName(tileId, productType);
        return getDataDirectory().resolve(zipFileName);
    }

    @Override
    public boolean isValidElevationTileId(String tileId) {
        return CopernicusDtedTile.isValidCopernicusDtedTileId(tileId);
    }

    @Override
    public String toSourceFormatString(LatLonElevationGridTileId tileId) {
        return tileId.toCopernicusId();
    }

    @Override
    public LatLonElevationGridTile createInvalidTile(LatLonElevationGridTileId tileId) {
        return CopernicusDtedTile.createInvalidTile(tileId, productType);
    }
}
