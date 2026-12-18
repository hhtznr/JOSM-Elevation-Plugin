package hhtznr.josm.plugins.elevation.io;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import hhtznr.josm.plugins.elevation.data.srtm.SrtmTile;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationGridTileId;

/**
 * Static methods for working with SRTM files.
 *
 * @author Harald Hetzner
 */
public class SrtmFiles {

    /**
     * Token in the file name of a ZIP-compressed SRTM file indicating that it
     * contains SRTM1 data.
     */
    public static final String SRTM1_ZIP_FILE_ID = "SRTMGL1";

    /**
     * Token in the file name of a ZIP-compressed SRTM file indicating that it
     * contains SRTM3 data.
     */
    public static final String SRTM3_ZIP_FILE_ID = "SRTMGL3";

    /**
     * Extension of an uncompressed SRTM file.
     */
    public static final String SRTM_FILE_EXTENSION = "hgt";

    /**
     * Regular expression pattern for matching the tile ID of in an SRTM file name.
     * The ID, e.g. N37W105, refers to the coordinate of its south west (lower left)
     * corner.
     */
    public static final Pattern SRTM_FILE_TILE_ID_PATTERN = Pattern.compile("^(([NS])(\\d{2})([EW])(\\d{3})).+");

    /**
     * Extracts the SRTM tile ID from the given SRTM file name.
     *
     * @param fileName The name of the compressed SRTM file.
     * @return The tile ID of the SRTM file or {@code null} if it could not be
     *         extracted.
     */
    public static String getSRTMTileIDFromFileName(String fileName) {
        Matcher matcher = SRTM_FILE_TILE_ID_PATTERN.matcher(fileName);
        if (matcher.matches()) {
            return matcher.group(1);
        }
        return null;
    }

    /**
     * Extracts the SRTM tile type (SRTM1, SRTM3)
     *
     * @param fileName The name of the compressed SRTM file.
     * @return The tile type of the SRTM file or {@code null} if it could not be
     *         extracted.
     */
    public static SrtmTile.Type getSRTMTileTypeFromEarthdataFileName(String fileName) {
        if (fileName.contains(SRTM1_ZIP_FILE_ID)) {
            return SrtmTile.Type.SRTM1;
        } else if (fileName.contains(SRTM3_ZIP_FILE_ID)) {
            return SrtmTile.Type.SRTM3;
        } else {
            return null;
        }
    }

    /**
     * Get the name of an SRTM file based on the generic tile ID and the data type
     * (SRTM1, SRTM3).
     *
     * @param tileId   The generic ID of the SRTM tile.
     * @param srtmType The SRTM data type.
     * @return The corresponding name of the uncompressed file.
     */
    public static String getEarthdataSrtmFileName(LatLonElevationGridTileId tileId, SrtmTile.Type srtmType) {
        String srtmTileId = tileId.toSrtmId();
        if (srtmType == SrtmTile.Type.SRTM1) {
            return srtmTileId + ".SRTMGL1.hgt";
        }
        return srtmTileId + ".SRTMGL3.hgt";
    }

    private SrtmFiles() {
    }
}
