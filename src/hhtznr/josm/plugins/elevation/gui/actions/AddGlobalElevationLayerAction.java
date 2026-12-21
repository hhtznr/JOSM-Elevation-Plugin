package hhtznr.josm.plugins.elevation.gui.actions;

import java.awt.event.ActionEvent;

import org.openstreetmap.josm.actions.JosmAction;

import hhtznr.josm.plugins.elevation.ElevationPlugin;

/**
 * A menu action for re-adding the global elevation layer if it is enabled, but
 * was deleted.
 *
 * @author Harald Hetzner
 */
public class AddGlobalElevationLayerAction extends JosmAction {

    private static final long serialVersionUID = 1L;

    private final ElevationPlugin plugin;

    /**
     * Creates a new menu action.
     *
     * @param plugin The elevation plugin.
     */
    public AddGlobalElevationLayerAction(ElevationPlugin plugin) {
        super("Add global elevation layer", "layers/elevation_global.svg",
                "(Re-)add the global elevation layer which displays contour lines and hillshade", null, true,
                "elevation-add-layer", false);
        this.plugin = plugin;
    }

    @Override
    public void actionPerformed(ActionEvent e) {
        plugin.setGlobalElevationLayerEnabled(true);
    }
}
