package hhtznr.josm.plugins.elevation.gui.dialogs;

import java.net.HttpURLConnection;
import java.nio.file.Path;

import javax.swing.JOptionPane;

import org.openstreetmap.josm.gui.MainApplication;
import org.openstreetmap.josm.tools.Utils;

import hhtznr.josm.plugins.elevation.data.ElevationDataSource;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationGridTileId;
import hhtznr.josm.plugins.elevation.io.CopernicusDtedDownloader;
import hhtznr.josm.plugins.elevation.io.CopernicusDtedFiles;
import hhtznr.josm.plugins.elevation.io.CopernicusNoSuchTileException;
import hhtznr.josm.plugins.elevation.io.ElevationFileDownloadListener;
import hhtznr.josm.plugins.elevation.io.HttpException;

/**
 * This class implements an option dialog that pops up if an errors occurs when
 * automatically downloading an DTED file (e.g. authorization error). Displaying
 * of further dialogs can be suppressed by selecting the "Ignore errors" option.
 *
 * @author Harald Hetzner
 */
public class CopernicusDtedFileDownloadErrorDialog implements ElevationFileDownloadListener {

    private final CopernicusDtedDownloader fileDownloader;

    private boolean ignoreErrors = false;

    /**
     * Creates a new Copernicus DTED file download error dialog.
     *
     * @param fileDownloader The Copernicus DTED auto-downloader to listen for
     *                       errors.
     */
    public CopernicusDtedFileDownloadErrorDialog(CopernicusDtedDownloader fileDownloader) {
        this.fileDownloader = fileDownloader;
        fileDownloader.addDownloadListener(this);
    }

    @Override
    public void elevationFileDownloadStarted(LatLonElevationGridTileId tileId, ElevationDataSource dataSource) {
    }

    @Override
    public void elevationFileDownloadSucceeded(LatLonElevationGridTileId tileId, Path dtedFile,
            ElevationDataSource dataSource) {
    }

    @Override
    public void elevationFileDownloadFailed(LatLonElevationGridTileId tileId, ElevationDataSource dataSource,
            Exception exception) {
        if (ignoreErrors) {
            return;
        }

        String copernicusTileId = tileId.toCopernicusId();

        final String optionOK = "OK";
        final String optionIgnore = "Ignore errors";
        final String optionRememberMissing = "Remember tile as permanently missing";
        String[] options = null;

        String title = "Error downloading Copernicus DTED tile " + copernicusTileId;
        String message = exception.getMessage();
        if (exception instanceof CopernicusNoSuchTileException) {
            CopernicusNoSuchTileException noSuchTileException = (CopernicusNoSuchTileException) exception;
            // This should be the same ID as provided as argument
            tileId = noSuchTileException.getTileId();
            CopernicusDtedFiles.DtedProductType productType = noSuchTileException.getProductType();
            message = "Elevation tile " + tileId.toCopernicusId() + " is not available for CDSE product type "
                    + productType.toString();
            String advice = "This can be the case if the tile is completely over sea. Remember this tile as missing in the future?";
            message = "<html>" + Utils.escapeReservedCharactersHTML(message) + "<br><br>"
                    + Utils.escapeReservedCharactersHTML(advice) + "</html>";
            options = new String[3];
            options[2] = optionRememberMissing;
        } else if (exception instanceof HttpException) {
            HttpException httpException = (HttpException) exception;
            String advice = httpException.getAdvice();
            if (advice != null) {
                message = "<html>" + Utils.escapeReservedCharactersHTML(message) + "<br><br>"
                        + Utils.escapeReservedCharactersHTML(advice) + "</html>";
            }
            if (httpException.getResponse().getResponseCode() == HttpURLConnection.HTTP_NOT_FOUND) {
                options = new String[3];
                options[2] = optionRememberMissing;
            }
        }

        if (options == null) {
            options = new String[2];
        }
        options[0] = optionOK;
        options[1] = optionIgnore;

        int choice = JOptionPane.showOptionDialog(MainApplication.getMainFrame(), message, title,
                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[1]);

        if (choice == JOptionPane.CLOSED_OPTION) {
            return;
        }

        String selectedOption = options[choice];

        switch (selectedOption) {
        case optionIgnore:
            // Ignore errors, i.e. do not show a dialog again
            ignoreErrors = true;
            break;

        case optionRememberMissing:
            // Add to the list of permanently missing tiles (saved to file)
            dataSource.addPermanentlyMissingTile(copernicusTileId);
            break;

        case optionOK:
        default:
            // Just close the dialog
            break;
        }
    }

    /**
     * Disables this Copernicus DTED file download dialog by removing the download
     * listener.
     */
    public void disable() {
        fileDownloader.removeDownloadListener(this);
    }
}
