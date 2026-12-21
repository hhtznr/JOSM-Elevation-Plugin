package hhtznr.josm.plugins.elevation.io;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import hhtznr.josm.plugins.elevation.data.ElevationDataSource;
import hhtznr.josm.plugins.elevation.data.dted.CopernicusDtedDataSource;
import hhtznr.josm.plugins.elevation.data.dted.CopernicusDtedTile;
import hhtznr.josm.plugins.elevation.data.dted.CopernicusTileSourceInfo;
import hhtznr.josm.plugins.elevation.data.dted.CopernicusTileSourceInfoStore;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationGridTileId;

/**
 * This class reads elevation data from a DTED file contained in a ZIP archive
 * as downloaded from Copernicus. Internally, it uses
 * {@link DtedFileReader#readElevationFile(InputStream, LatLonElevationGridTileId, CopernicusDtedDataSource)}
 * to read the actual DTED file after having located it in the ZIP archive.
 *
 * @author Harald Hetzner
 */
public class CopernicusDtedFileReader extends DtedFileReader {

    private static CopernicusDtedFileReader instance = null;

    /**
     * Creates a new Copernicus DTED file reader that reads Copernicus DTED files
     * from ZIP archives downloaded from Copernicus.
     */
    private CopernicusDtedFileReader() {
    }

    /**
     * Returns the singleton Copernicus DTED file reader instance that reads
     * Copernicus DTED files from ZIP archives downloaded from Copernicus.
     *
     * @return The Copernicus DTED file reader.
     */
    public static CopernicusDtedFileReader getInstance() {
        if (instance == null) {
            instance = new CopernicusDtedFileReader();
        }
        return instance;
    }

    @Override
    public CopernicusDtedTile readElevationFile(LatLonElevationGridTileId tileId, ElevationDataSource dataSource)
            throws IOException, InterruptedException, InvalidElevationDataException {

        // TODO: Resolve legacy compatibility workaround
        if (!(dataSource instanceof CopernicusDtedDataSource)) {
            throw new IllegalArgumentException("Data source must be an instance of "
                    + CopernicusDtedDataSource.class.toString() + ", not " + dataSource.getClass().toString());
        }
        CopernicusDtedDataSource corpernicusDtedDataSource = (CopernicusDtedDataSource) dataSource;

        CopernicusDtedFiles.DtedProductType productType = corpernicusDtedDataSource.getDtedProductType();

        String zipFileName = CopernicusDtedFiles.toCopernicusZipFileName(tileId, productType);

        Path zipFilePath = corpernicusDtedDataSource.getDataDirectory().resolve(zipFileName);

        // Try to read the sidecar file with the metadata
        Optional<CopernicusTileSourceInfo> tileInfo = CopernicusTileSourceInfoStore.read(zipFilePath);
        if (tileInfo.isEmpty()) {
            // Metadata is mandatory. Therefore, throw an exception.
            throw new InvalidCopernicusDtedMetadataException(
                    "Tile info sidecar file '" + CopernicusTileSourceInfoStore.getInfoPathFor(zipFilePath)
                            + "' is missing, unreadable or incomplete.");
        }

        if (!CopernicusTileSourceInfoStore.isConsistent(zipFilePath, tileInfo.get())) {
            throw new InvalidCopernicusDtedMetadataException(
                    "File size of '" + zipFilePath.toAbsolutePath().toString()
                            + "' is not consistent with file size from metadata.");
        }

        String dtedFileName = CopernicusDtedFiles.toCopernicusFileName(tileId, productType);
        try (ZipFile zip = new ZipFile(zipFilePath.toFile())) {
            ZipEntry demEntry = null;
            Enumeration<? extends ZipEntry> entries = zip.entries();

            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();

                if (!entry.isDirectory() && entry.getName().endsWith(dtedFileName)) {
                    demEntry = entry;
                    break;
                }
            }

            if (demEntry == null) {
                throw new IOException("DTED file '" + dtedFileName + "' not found in '" + zipFilePath + "'");
            }

            InputStream inputStream = zip.getInputStream(demEntry);
            return super.readElevationFile(inputStream, tileId, corpernicusDtedDataSource);
        }
    }
}
