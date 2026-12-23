package hhtznr.josm.plugins.elevation.gui.dialogs;

import static org.openstreetmap.josm.tools.I18n.tr;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.event.ActionEvent;

import org.openstreetmap.josm.data.Bounds;
import org.openstreetmap.josm.gui.ExtendedDialog;
import org.openstreetmap.josm.gui.bbox.SlippyMapBBoxChooser;

/**
 * Dialog for selecting an area (latitude-longitude bounds) from a map.
 *
 * @author Harald Hetzner
 */
public class SlippyMapBBoxChooserDialog extends ExtendedDialog {

    private static final long serialVersionUID = 1L;

    private final SlippyMapBBoxChooser mapAreaChooser;

    private Bounds selectedMapArea = null;

    /**
     * Creates a new map area chooser dialog
     *
     * @param parent The parent component of the dialog.
     * @param title  The title of the dialog window.
     */
    public SlippyMapBBoxChooserDialog(Component parent, String title) {
        super(parent, title, new String[] { tr("Select Area"), tr("Cancel") });

        setButtonIcons("cursor/modifier/selection.svg", "cancel.svg");

        mapAreaChooser = new SlippyMapBBoxChooser();
        mapAreaChooser.setPreferredSize(new Dimension(800, 600));
        setContent(mapAreaChooser, false);
    }

    /**
     * Sets the current bounding box in this bbox chooser without
     * emitting a property change event.
     *
     * @param bbox the bounding box. null to reset the bounding box
     */
    public void setBoundingBox(Bounds bbox) {
        mapAreaChooser.setBoundingBox(bbox);
    }

    @Override
    protected void buttonAction(int buttonIndex, ActionEvent evt) {
        // Select button
        if (buttonIndex == 0) {
            selectedMapArea = mapAreaChooser.getBoundingBox();
            dispose();
        }
        // Close button
        else if (buttonIndex == 1) {
            selectedMapArea = null;
            dispose();
        }
    }

    /**
     * Shows the dialog and returns the selected area.
     *
     * @return The selected area or {@code null} if the user closed or canceled the
     *         dialog.
     */
    public Bounds showDialogForSelection() {
        selectedMapArea = null;
        showDialog();
        return selectedMapArea;
    }
}
