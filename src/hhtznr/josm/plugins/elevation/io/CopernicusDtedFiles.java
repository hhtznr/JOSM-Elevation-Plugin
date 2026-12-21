package hhtznr.josm.plugins.elevation.io;

import java.util.regex.Pattern;

import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationGridTileId;

/**
 * This class provides common fields and methods for handling of Copernicus DTED
 * files.
 *
 * @author Harald Hetzner
 */
public class CopernicusDtedFiles {

    /**
     * The identifier of the Copernicus DEM GLO-30 dataset<br>
     * See also https://documentation.dataspace.copernicus.eu/Data/Others/CCM.html
     */
    public static final String COPERNICUS_DTED_GLO_30_DATASET_ID = "COP-DEM_GLO-30-DTED";

    /**
     * The identifier of the Copernicus DEM GLO-90 dataset<br>
     * See also https://documentation.dataspace.copernicus.eu/Data/Others/CCM.html
     */
    public static final String COPERNICUS_DTED_GLO_90_DATASET_ID = "COP-DEM_GLO-90-DTED";

    /**
     * Regular expression pattern matching the file name of a Copernicus DTED file.
     * The ID, e.g. N37_00_W105_00, refers to the coordinate of its south west
     * (lower left) corner.<br>
     * The extension {@code .dt1} is used for {@code GLO-90}. The extension
     * {@code .dt2} is used for {@code GLO-30}.<br>
     * See also
     * {@link #toCopernicusFileName(LatLonElevationGridTileId, DtedProductType)}
     */
    public static final Pattern COPERNICUS_DTED_FILE_NAME_PATTERN = Pattern
            .compile("^Copernicus_DSM_(10|30)_([NS])(\\d{2})_00_([EW])(\\d{3})_00_DEM\\.(dt1|dt2)$");

    /**
     * Regular expression pattern matching the file name of a ZIP file containing a
     * Copernicus DTED tile along with its metadata.<br>
     * This file name is not provided by Copernicus. It is a project-internal
     * decision that has to be followed whenever automatically downloading DTED data
     * files from Copernicus.
     * {@link #toCopernicusZipFileName(LatLonElevationGridTileId, DtedProductType)}
     */
    public static final Pattern COPERNICUS_DTED_ZIP_FILE_NAME_PATTERN = Pattern
            .compile("^COP-DEM_GLO-(30|90)-DTED_([NS])(\\d{2})_00_([EW])(\\d{3})_00_DEM\\.zip$");

    /**
     * Copernicus DTED product types.<br>
     * See https://documentation.dataspace.copernicus.eu/Data/Others/CCM.html
     */
    public static enum DtedProductType {
        /**
         * The Copernicus DEM GLO-30 offers global coverage at a resolution of 30
         * meters.
         */
        COPERNICUS_GLO_30_DTED_PRODUCT("SAR_DTE_30_615C"),

        /**
         * The Copernicus DEM GLO-90 offers global coverage at a resolution of 90
         * meters.
         */
        COPERNICUS_GLO_90_DTED_PRODUCT("SAR_DTE_90_61F6");

        private final String name;

        DtedProductType(String name) {
            this.name = name;
        }

        /**
         * Returns the name associated with this DTED product.
         *
         * @return The name of the DTED product.
         */
        @Override
        public String toString() {
            return name;
        }

        /**
         * Returns the DTED product associated with a given name.
         *
         * @param name The name associated with the DTED product.
         * @return The DTED product associated with the name..
         */
        public static DtedProductType fromString(String name) {
            for (DtedProductType productType : DtedProductType.values()) {
                if (productType.toString().equals(name)) {
                    return productType;
                }
            }
            return COPERNICUS_GLO_30_DTED_PRODUCT;
        }
    }

    /**
     * Creates the file name of a Copernicus DTED file providing an elevation data
     * tile. The file name follows the naming conventions of Copernicus.<br>
     * See also {@link #COPERNICUS_DTED_FILE_NAME_PATTERN}.
     *
     * @param tileId      The generic ID of the elevation tile.
     * @param productType The Copernicus DTED product type.
     * @return The file name as used inside ZIP files downloaded from Copernicus.
     */
    public static String toCopernicusFileName(LatLonElevationGridTileId tileId, DtedProductType productType) {
        int lat = tileId.getLatitude();
        int lon = tileId.getLongitude();
        String dsm = productType == DtedProductType.COPERNICUS_GLO_30_DTED_PRODUCT ? "DSM_10" : "DSM_30";
        String extension = productType == DtedProductType.COPERNICUS_GLO_30_DTED_PRODUCT ? "dt2" : "dt1";
        return String.format("Copernicus_%s_%c%02d_00_%c%03d_00_DEM.%s", dsm, lat >= 0 ? 'N' : 'S', Math.abs(lat),
                lon >= 0 ? 'E' : 'W', Math.abs(lon), extension);
    }

    /**
     * Creates the file name of a ZIP file containing a Copernicus DTED tile along
     * with its metadata. The file name follows project-internal naming conventions
     * since Copernicus does not provide a file name for zipped downloads.<br>
     * See also {@link #COPERNICUS_DTED_ZIP_FILE_NAME_PATTERN}.
     *
     * @param tileId      The generic ID of the elevation tile.
     * @param productType The Copernicus DTED product type.
     * @return The file name of the ZIP file containing the data file with the
     *         specified Copernicus DTED tile.
     */
    public static String toCopernicusZipFileName(LatLonElevationGridTileId tileId, DtedProductType productType) {
        int lat = tileId.getLatitude();
        int lon = tileId.getLongitude();
        String datasetId = getPrettyDatasetId(productType);
        return String.format("%s_%c%02d%c%03d.zip", datasetId, lat >= 0 ? 'N' : 'S', Math.abs(lat),
                lon >= 0 ? 'E' : 'W', Math.abs(lon));
    }

    /**
     * Returns the pretty dataset identifier for the specified Copernicus DTED
     * product type.<br>
     * See also {@link #COPERNICUS_DTED_GLO_30_DATASET_ID} and
     * {@link #COPERNICUS_DTED_GLO_90_DATASET_ID}.
     *
     * @param productType The Copernicus DTED product type.
     * @return The pretty dataset identifier.
     */
    public static String getPrettyDatasetId(DtedProductType productType) {
        if (productType == DtedProductType.COPERNICUS_GLO_30_DTED_PRODUCT) {
            return COPERNICUS_DTED_GLO_30_DATASET_ID;
        }
        return COPERNICUS_DTED_GLO_90_DATASET_ID;
    }

    private CopernicusDtedFiles() {
    }
}
