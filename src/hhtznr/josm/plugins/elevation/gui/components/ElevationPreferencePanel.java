package hhtznr.josm.plugins.elevation.gui.components;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.ItemEvent;
import java.awt.event.ItemListener;
import java.io.File;
import java.io.IOException;
import java.net.PasswordAuthentication;
import java.nio.file.Path;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JSeparator;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.event.HyperlinkEvent;

import org.openstreetmap.josm.data.oauth.OAuth20Token;
import org.openstreetmap.josm.gui.MainApplication;
import org.openstreetmap.josm.gui.widgets.JMultilineLabel;
import org.openstreetmap.josm.gui.widgets.JosmComboBox;
import org.openstreetmap.josm.gui.widgets.JosmPasswordField;
import org.openstreetmap.josm.gui.widgets.JosmTextField;
import org.openstreetmap.josm.gui.widgets.VerticallyScrollablePanel;
import org.openstreetmap.josm.tools.GBC;
import org.openstreetmap.josm.tools.I18n;
import org.openstreetmap.josm.tools.ImageProvider;
import org.openstreetmap.josm.tools.OpenBrowser;

import hhtznr.josm.plugins.elevation.ElevationPluginTexts;
import hhtznr.josm.plugins.elevation.ElevationPreferences;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationGridTile;
import hhtznr.josm.plugins.elevation.io.CopernicusDtedDownloader;
import hhtznr.josm.plugins.elevation.io.EarthdataSrtmFileDownloader;
import hhtznr.josm.plugins.elevation.io.HttpException;
import hhtznr.josm.plugins.elevation.util.Coloring;
import hhtznr.josm.plugins.elevation.util.DrawUtils;

/**
 * Component allowing to enable or disable the plugin functionality, define the
 * directory where elevation files are stored and settings for the server where
 * these can be downloaded.
 *
 * @author Harald Hetzner
 */
public class ElevationPreferencePanel extends VerticallyScrollablePanel {

    private static final long serialVersionUID = 1L;

    static final class AutoSizePanel extends JPanel {
        private static final long serialVersionUID = 1L;

        AutoSizePanel() {
            super(new GridBagLayout());
        }

        @Override
        public Dimension getMinimumSize() {
            return getPreferredSize();
        }
    }

    // Global Elevation Layer
    private final JosmComboBox<LatLonElevationGridTile.SpatialResolution> cbSpatialResolution = new JosmComboBox<>(
            new LatLonElevationGridTile.SpatialResolution[] { LatLonElevationGridTile.SpatialResolution.ARC_SECOND_1,
                    LatLonElevationGridTile.SpatialResolution.ARC_SECOND_3 });

    private final JosmComboBox<LatLonElevationGridTile.Interpolation> cbInterpolation = new JosmComboBox<>(
            LatLonElevationGridTile.Interpolation.values());

    private final JLabel lblTileCacheSize = new JLabel("Target Size of In-Memory Tile Cache:");
    private final JSpinner spTileCacheSize = UIFactory.createSpinner(
            ElevationPreferences.getElevationTileCacheSizeLimit(), ElevationPreferences.MIN_TILE_CACHE_SIZE_LIMIT,
            ElevationPreferences.MAX_TILE_CACHE_SIZE_LIMIT, ElevationPreferences.INCR_TILE_CACHE_SIZE_LIMIT);

    private final JCheckBox cbEnableGlobalElevationLayer = new JCheckBox("Enable Global Elevation Visualization Layer");

    private final JLabel lblGlobalLayerRenderingLimit = new JLabel("Layer Rendering Map Size Limit:");
    private final JSpinner spGlobalLayerRenderingLimit = UIFactory.createSpinner(
            ElevationPreferences.getGlobalElevationLayerRenderingLimit(),
            ElevationPreferences.MIN_GLOBAL_LAYER_RENDERING_LIMIT,
            ElevationPreferences.MAX_GLOBAL_LAYER_RENDERING_LIMIT,
            ElevationPreferences.INCR_GLOBAL_LAYER_RENDERING_LIMIT);
    private final JLabel lblGlobalLayerRenderingLimitUnit = new JLabel("°");
    private final JLabel lblGlobalLayerIsostep = new JLabel("Contour Line Isostep:");
    private final JSpinner spGlobalLayerIsostep = UIFactory.createSpinner(
            ElevationPreferences.getGlobalContourLineIsostep(), ElevationPreferences.MIN_CONTOUR_LINE_ISOSTEP,
            ElevationPreferences.MAX_CONTOUR_LINE_ISOSTEP, ElevationPreferences.INCR_GLOBAL_CONTOUR_LINE_ISOSTEP);
    private final JLabel lblGlobalLayerIsostepUnit = new JLabel("m");

    private final JLabel lblGlobalLayerStrokeWidth = new JLabel("Contour Line Stroke Width:");

    private final JSpinner spGlobalLayerStrokeWidth = UIFactory.createSpinner(
            ElevationPreferences.getGlobalContourLineStrokeWidth(), ElevationPreferences.MIN_CONTOUR_LINE_STROKE_WIDTH,
            ElevationPreferences.MAX_CONTOUR_LINE_STROKE_WIDTH, ElevationPreferences.INCR_CONTOUR_LINE_STROKE_WIDTH);

    private final JLabel lblGlobalLayerStrokeWidthUnit = new JLabel("px");

    private final JLabel lblGlobalLayerContourLineColoring = new JLabel("Contour Line Coloring Scheme:");

    private final JosmComboBox<Coloring.Scheme> cbGlobalLayerContourLineColoring = new JosmComboBox<>(
            new Coloring.Scheme[] { Coloring.Scheme.CONSTANT_COLOR, Coloring.Scheme.FALSE_COLOR });

    private final JLabel lblGlobalLayerStrokeColor = new JLabel("Contour Line Constant Color:");

    private final ColorChooserButton btnGlobalLayerStrokeColor = new ColorChooserButton(this,
            "Choose Color of Contour Lines", ElevationPreferences.getGlobalContourLineColor());;

    private final JLabel lblGlobaLayerHillshadeAltitude = new JLabel("Hillshade Illumination Source Altitude:");
    private final JSpinner spGlobalLayerHillshadeAltitude = UIFactory.createSpinner(
            ElevationPreferences.getGlobalHillshadeAltitude(), ElevationPreferences.MIN_HILLSHADE_ALTITUDE,
            ElevationPreferences.MAX_HILLSHADE_ALTITUDE, ElevationPreferences.INCR_HILLSHADE_ALTITUDE);
    private final JLabel lblGlobalLayerHillshadeAltitudeUnit = new JLabel("°");

    private final JLabel lblGlobalLayerHillshadeAzimuth = new JLabel("Hillshade Illumination Source Azimuth:");
    private final JSpinner spGlobalLayerHillshadeAzimuth = UIFactory.createSpinner(
            ElevationPreferences.getGlobalHillshadeAzimuth(), ElevationPreferences.MIN_HILLSHADE_AZIMUTH,
            ElevationPreferences.MAX_HILLSHADE_AZIMUTH, ElevationPreferences.INCR_HILLSHADE_AZIMUTH);
    private final JLabel lblGlobalLayerHillshadeAzimuthUnit = new JLabel("°");

    // Copernicus Data Space Ecosystem (CDSE)
    private final JCheckBox cbCopernicusEnableAutoDownload = new JCheckBox(
            "Enable Automatic Downloading of DTED Elevation Data from Copernicus Data Space Ecosystem");

    private final JMultilineLabel lblCopernicusNotes = new JMultilineLabel(I18n.tr(
            "You need to register as user at <a href=\"{0}\">{1}</a> with request of access to \"General Public Copernicus Contributing Mission\", confirm your e-mail and await confirmation of the access request",
            ElevationPreferences.COPERNICUS_URL, "Copernicus Data Space Ecosystem (CDSE)"));

    private final JPanel pnlCopernicusPasswordAuth = new AutoSizePanel();
    private final JLabel lblCopernicusUserName = new JLabel("CDSE User Name:");
    private final JosmTextField tfCopernicusUserName = new JosmTextField();
    private final JLabel lblCopernicusPassword = new JLabel("CDSE Password:");
    private final JosmPasswordField tfCopernicusPassword = new JosmPasswordField();
    private final JButton btnCopernicusTestAuth = new JButton(new TestCopernicusAuthorizationAction());
    private final JButton btnCopernicusRemoveCredentials = new JButton(new RemoveCopernicusCredentialsAction());

    // NASA Earthdata
    private final JCheckBox cbEarthdataEnableAutoDownload = new JCheckBox(
            "Enable Automatic Downloading of SRTM Elevation Data from NASA Earthdata");

    private final JRadioButton rbEarthdataPasswordAuth = new JRadioButton("Use Password Authentication");
    private final JRadioButton rbEarthdataAuthBearer = new JRadioButton("Use Authorization Bearer Token");

    private final JMultilineLabel lblEarthdataNotes = new JMultilineLabel(I18n.tr(
            "You need to register as Earthdata user at <a href=\"{0}\">{0}</a> and optionally create an authorization bearer token",
            ElevationPreferences.EARTHDATA_SERVER_REGISTRATION_URL));

    private final JPanel pnlEarthdataAuthData = new JPanel(new BorderLayout());

    private final JPanel pnlEarthdataPasswordAuth = new AutoSizePanel();
    private final JLabel lblEarthdataUserName = new JLabel("Earthdata User Name:");
    private final JosmTextField tfEarthdataUserName = new JosmTextField();
    private final JLabel lblEarthdataPassword = new JLabel("Earthdata Password:");
    private final JosmPasswordField tfEarthdataPassword = new JosmPasswordField();
    private final JButton btnEarthdataRemoveCredentials = new JButton(new RemoveEarthdataCredentialsAction());

    private final JPanel pnlEarthdataAuthBearer = new AutoSizePanel();
    private final JLabel lblEarthdataAuthBearer = new JLabel("Earthdata Authorization Bearer Token:");
    private final JosmTextField tfEarthdataAuthBearer = new JosmTextField(70);
    private final JButton btnEarthdataRemoveAuthBearer = new JButton(new RemoveEarthdataAuthBearerAction());

    // GeoTIFF Overview Layer
    private final JCheckBox cbEnableGeoTiffEnvelopeLayer = new JCheckBox("Enable GeoTIFF Overview Layer");
    private final JLabel lblGeoTiffDirectory = new JLabel("GeoTIFF Directory:");
    private final JTextField tfGeoTiffDirectory = new JosmTextField(70);;
    private final JButton btSelectGeoTiffDirectory = new JButton("Select");
    private final JCheckBox cbGeoTiffRecursive = new JCheckBox("Recursive");

    // GeoTIFF Elevation Layers
    private final JLabel lblGeoTiffIsostep = new JLabel("Contour Line Isostep:");
    private final JSpinner spGeoTiffIsostep = UIFactory.createSpinner(
            ElevationPreferences.getGeoTiffContourLineIsostep(), ElevationPreferences.MIN_CONTOUR_LINE_ISOSTEP,
            ElevationPreferences.MAX_CONTOUR_LINE_ISOSTEP, ElevationPreferences.INCR_GLOBAL_CONTOUR_LINE_ISOSTEP);
    private final JLabel lblGeoTiffIsostepUnit = new JLabel("m");

    private final JLabel lblGeoTiffStrokeWidth = new JLabel("Contour Line Stroke Width:");

    private final JSpinner spGeoTiffStrokeWidth = UIFactory.createSpinner(
            ElevationPreferences.getGlobalContourLineStrokeWidth(), ElevationPreferences.MIN_CONTOUR_LINE_STROKE_WIDTH,
            ElevationPreferences.MAX_CONTOUR_LINE_STROKE_WIDTH, ElevationPreferences.INCR_CONTOUR_LINE_STROKE_WIDTH);

    private final JLabel lblGeoTiffStrokeWidthUnit = new JLabel("px");

    private final JLabel lblGeoTiffContourLineColoring = new JLabel("Contour Line Coloring Scheme:");

    private final JosmComboBox<Coloring.Scheme> cbGeoTiffContourLineColoring = new JosmComboBox<>(
            new Coloring.Scheme[] { Coloring.Scheme.CONSTANT_COLOR, Coloring.Scheme.FALSE_COLOR });

    private final JLabel lblGeoTiffStrokeColor = new JLabel("Contour Line Constant Color:");

    private final ColorChooserButton btnGeoTiffStrokeColor = new ColorChooserButton(this,
            "Choose Color of Contour Lines", ElevationPreferences.getGeoTiffContourLineColor());

    private final JSpinner spGeoTiffGrayscaleImageOpacity = UIFactory.createSpinner(
            DrawUtils.toPercent(ElevationPreferences.getGeoTiffGrayscaleImageOpacity()),
            DrawUtils.toPercent(ElevationPreferences.MIN_IMAGE_OPACITY),
            DrawUtils.toPercent(ElevationPreferences.MAX_IMAGE_OPACITY),
            DrawUtils.toPercent(ElevationPreferences.INCR_IMAGE_OPACITY));

    /**
     * Constructs a new {@code ElevationPreferencePanel}.
     */
    public ElevationPreferencePanel() {
        setLayout(new GridBagLayout());
        setBorder(BorderFactory.createEmptyBorder(5, 5, 5, 5));
        add(buildPreferencePanel(), GBC.eop().anchor(GBC.NORTHWEST).fill(GBC.BOTH));

        initFromPreferences();
        updateGlobalLayerEnabledState();
        updateGeoTiffLayerEnabledState();
    }

    /**
     * Builds the panel for the elevation preferences.
     *
     * @return Panel with elevation preferences.
     */
    private final JPanel buildPreferencePanel() {
        cbEnableGlobalElevationLayer.addItemListener(event -> updateGlobalLayerEnabledState());

        spGlobalLayerRenderingLimit.setToolTipText(ElevationPluginTexts.TOOL_TIP_LAYER_RENDERING_LIMIT);

        spGlobalLayerHillshadeAltitude.setToolTipText(ElevationPluginTexts.TOOL_TIP_HILLSHADE_ALTITUDE);
        spGlobalLayerHillshadeAzimuth.setToolTipText(ElevationPluginTexts.TOOL_TIP_HILLSHADE_AZIMUTH);

        cbEarthdataEnableAutoDownload.setToolTipText(I18n.tr("SRTM files will be downloaded from {0} or {1}",
                ElevationPreferences.EARTHDATA_SRTM1_SERVER_BASE_URL,
                ElevationPreferences.EARTHDATA_SRTM3_SERVER_BASE_URL));
        cbEarthdataEnableAutoDownload.addItemListener(event -> updateGlobalLayerEnabledState());

        JPanel pnlEarthdataAuthButtons = new JPanel(new FlowLayout(FlowLayout.LEADING));
        pnlEarthdataAuthButtons.add(rbEarthdataPasswordAuth);
        pnlEarthdataAuthButtons.add(rbEarthdataAuthBearer);

        ItemListener earthdataAuthChangeListener = new ItemListener() {
            @Override
            public void itemStateChanged(ItemEvent e) {
                pnlEarthdataAuthData.removeAll();
                if (rbEarthdataPasswordAuth.isSelected()) {
                    pnlEarthdataAuthData.add(pnlEarthdataPasswordAuth, BorderLayout.CENTER);
                    pnlEarthdataAuthData.revalidate();
                } else if (rbEarthdataAuthBearer.isSelected()) {
                    pnlEarthdataAuthData.add(pnlEarthdataAuthBearer, BorderLayout.CENTER);
                    pnlEarthdataAuthBearer.revalidate();
                }
                repaint();
            }
        };

        rbEarthdataPasswordAuth
                .setToolTipText("Select to use your Earthdata user name and password for authentication");
        rbEarthdataPasswordAuth.addItemListener(earthdataAuthChangeListener);
        rbEarthdataAuthBearer
                .setToolTipText("Select to use an Earthdata authorization bearer token for authentication");
        rbEarthdataAuthBearer.addItemListener(earthdataAuthChangeListener);

        ButtonGroup bg = new ButtonGroup();
        bg.add(rbEarthdataPasswordAuth);
        bg.add(rbEarthdataAuthBearer);

        lblEarthdataNotes.setEditable(false);
        lblEarthdataNotes.addHyperlinkListener(event -> {
            if (event.getEventType() == HyperlinkEvent.EventType.ACTIVATED) {
                OpenBrowser.displayUrl(event.getURL().toString());
            }
        });

        cbCopernicusEnableAutoDownload.addItemListener(event -> updateGlobalLayerEnabledState());

        lblCopernicusNotes.setEditable(false);
        lblCopernicusNotes.addHyperlinkListener(event -> {
            if (event.getEventType() == HyperlinkEvent.EventType.ACTIVATED) {
                OpenBrowser.displayUrl(event.getURL().toString());
            }
        });

        cbEnableGeoTiffEnvelopeLayer.addItemListener(event -> updateGeoTiffLayerEnabledState());
        tfGeoTiffDirectory.setEditable(false);
        btSelectGeoTiffDirectory.addActionListener(event -> showGeoTiffDirectoryChooser());

        buildCopernicusCredentialsPanel();
        buildEarthdataCredentialsPanel();
        buildEarthdataAuthBearerPanel();

        JMultilineLabel labelDataSources = buildLabelDataSources();

        GBC gc = GBC.std();

        // Elevation preferences panel
        JPanel pnl = new AutoSizePanel();

        // Global Elevation Layer

        // Row "General"
        gc.gridy = 0;
        gc.gridx = 0;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(new JLabel("General"), gc);

        // Row "Spatial resolution"
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.NONE;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(new JLabel("Spatial Resolution:"), gc);

        gc.gridx++;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(cbSpatialResolution, gc);

        // Row "Interpolation"
        gc.gridy++;
        gc.gridx = 0;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(new JLabel("Elevation Value Interpolation:"), gc);

        gc.gridx++;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(cbInterpolation, gc);

        // Row "Cache size"
        gc.gridy++;
        gc.gridx = 0;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(lblTileCacheSize, gc);

        gc.gridx++;
        pnl.add(spTileCacheSize, gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(new JLabel("MiB"), gc);

        // Separator before next section
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(new JSeparator(SwingConstants.HORIZONTAL), gc);

        // Row "Enable elevation layer"
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.NONE;
        pnl.add(cbEnableGlobalElevationLayer, gc);

        // Row "Layer rendering limit"
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.NONE;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(lblGlobalLayerRenderingLimit, gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        pnl.add(spGlobalLayerRenderingLimit, gc);

        gc.gridx++;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(lblGlobalLayerRenderingLimitUnit, gc);

        // Row "Contour line isostep"
        gc.gridy++;
        gc.gridx = 0;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(lblGlobalLayerIsostep, gc);

        gc.gridx++;
        pnl.add(spGlobalLayerIsostep, gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(lblGlobalLayerIsostepUnit, gc);

        // Row "Contour line stroke width"
        gc.gridy++;
        gc.gridx = 0;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(lblGlobalLayerStrokeWidth, gc);

        gc.gridx++;
        pnl.add(spGlobalLayerStrokeWidth, gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(lblGlobalLayerStrokeWidthUnit, gc);

        // Row "Contour line coloring scheme"
        gc.gridy++;
        gc.gridx = 0;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(lblGlobalLayerContourLineColoring, gc);

        gc.gridx++;
        gc.fill = GBC.BOTH;
        pnl.add(cbGlobalLayerContourLineColoring, gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(new JPanel(), gc);

        // Row "Contour line constant color"
        gc.gridy++;
        gc.gridx = 0;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(lblGlobalLayerStrokeColor, gc);

        gc.gridx++;
        gc.fill = GBC.BOTH;
        pnl.add(btnGlobalLayerStrokeColor, gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(new JPanel(), gc);

        // Separator before next section
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(new JSeparator(SwingConstants.HORIZONTAL), gc);

        // Row "Hillshade altitude"
        gc.gridy++;
        gc.gridx = 0;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(lblGlobaLayerHillshadeAltitude, gc);

        gc.gridx++;
        pnl.add(spGlobalLayerHillshadeAltitude, gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(lblGlobalLayerHillshadeAltitudeUnit, gc);

        // Row "Hillshade azimuth"
        gc.gridy++;
        gc.gridx = 0;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(lblGlobalLayerHillshadeAzimuth, gc);

        gc.gridx++;
        pnl.add(spGlobalLayerHillshadeAzimuth, gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(lblGlobalLayerHillshadeAzimuthUnit, gc);

        // Separator before next section
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(new JSeparator(SwingConstants.HORIZONTAL), gc);

        // Row "Copernicus auto-download enabled"
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.NONE;
        gc.gridwidth = GBC.REMAINDER;
        pnl.add(cbCopernicusEnableAutoDownload, gc);

        // Row "Copernicus notes"
        gc.gridy++;
        gc.fill = GBC.HORIZONTAL;
        pnl.add(lblCopernicusNotes, gc);

        // Row "Copernicus auth data panel"
        gc.gridy++;
        gc.fill = GBC.BOTH;
        pnl.add(pnlCopernicusPasswordAuth, gc);

        // Separator before next section
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(new JSeparator(SwingConstants.HORIZONTAL), gc);

        // Row "Earthdata auto-download enabled"
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.NONE;
        gc.gridwidth = GBC.REMAINDER;
        pnl.add(cbEarthdataEnableAutoDownload, gc);

        // Row "Earthdata auth type radio buttons"
        gc.gridy++;
        pnl.add(pnlEarthdataAuthButtons, gc);

        // Row "Earthdata notes"
        gc.gridy++;
        gc.fill = GBC.HORIZONTAL;
        pnl.add(lblEarthdataNotes, gc);

        // Row "Earthdata auth data panel"
        gc.gridy++;
        gc.fill = GBC.BOTH;
        pnl.add(pnlEarthdataAuthData, gc);

        // Separator before next section
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(new JSeparator(SwingConstants.HORIZONTAL), gc);

        // GeoTIFF Overview Layer
        // Row "Enable GeoTIFF Overview Layer"
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.NONE;
        pnl.add(cbEnableGeoTiffEnvelopeLayer, gc);

        // Row "GeoTiff Overview Layer panel"
        gc.gridy++;
        gc.fill = GBC.BOTH;
        pnl.add(buildGeoTiffEnvelopeLayerPanel(), gc);

        // Separator before next section
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(new JSeparator(SwingConstants.HORIZONTAL), gc);

        // GeoTIFF Elevation Layers
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(new JLabel("GeoTIFF Elevation Layers"), gc);

        // Row "Contour line isostep"
        gc.gridy++;
        gc.gridx = 0;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(lblGeoTiffIsostep, gc);

        gc.gridx++;
        pnl.add(spGeoTiffIsostep, gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(lblGeoTiffIsostepUnit, gc);

        // Row "Contour line stroke width"
        gc.gridy++;
        gc.gridx = 0;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(lblGeoTiffStrokeWidth, gc);

        gc.gridx++;
        pnl.add(spGeoTiffStrokeWidth, gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(lblGeoTiffStrokeWidthUnit, gc);

        // Row "Contour line coloring scheme"
        gc.gridy++;
        gc.gridx = 0;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(lblGeoTiffContourLineColoring, gc);

        gc.gridx++;
        gc.fill = GBC.BOTH;
        pnl.add(cbGeoTiffContourLineColoring, gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(new JPanel(), gc);

        // Row "Contour line constant color"
        gc.gridy++;
        gc.gridx = 0;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(lblGeoTiffStrokeColor, gc);

        gc.gridx++;
        gc.fill = GBC.BOTH;
        pnl.add(btnGeoTiffStrokeColor, gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(new JPanel(), gc);

        // Row "Grayscale image opacity
        gc.gridy++;
        gc.gridx = 0;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(new JLabel("Grayscale Image Opacity:"), gc);

        gc.gridx++;
        pnl.add(spGeoTiffGrayscaleImageOpacity, gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(new JLabel("%"), gc);

        // Separator before next section
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(new JSeparator(SwingConstants.HORIZONTAL), gc);

        // Row "Data source info"
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(new JLabel("Information on Sources of Elevation Data"), gc);

        // Row "Data sources"
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(labelDataSources, gc);

        // add an extra spacer, otherwise the layout is broken
        pnl.add(Box.createVerticalGlue(), GBC.eol().fill());
        return pnl;
    }

    private void buildCopernicusCredentialsPanel() {
        GBC gc = GBC.std();

        // Credentials panel
        // Row "User name"
        gc.gridy = 0;
        gc.gridx = 0;
        gc.insets = new Insets(5, 5, 0, 0);
        gc.fill = GBC.NONE;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnlCopernicusPasswordAuth.add(lblCopernicusUserName, gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnlCopernicusPasswordAuth.add(tfCopernicusUserName, gc);

        // Row "Password"
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.NONE;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnlCopernicusPasswordAuth.add(lblCopernicusPassword, gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnlCopernicusPasswordAuth.add(tfCopernicusPassword, gc);

        // Button "Remove credentials"
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.NONE;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnlCopernicusPasswordAuth.add(new JPanel(), gc);

        gc.gridx++;
        gc.fill = GBC.NONE;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnlCopernicusPasswordAuth.add(btnCopernicusTestAuth, gc);

        gc.gridx++;
        gc.fill = GBC.NONE;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnlCopernicusPasswordAuth.add(btnCopernicusRemoveCredentials, gc);
    }

    private void buildEarthdataCredentialsPanel() {
        GBC gc = GBC.std();

        // Credentials panel
        // Row "User name"
        gc.gridy = 0;
        gc.gridx = 0;
        gc.insets = new Insets(5, 5, 0, 0);
        gc.fill = GBC.NONE;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnlEarthdataPasswordAuth.add(lblEarthdataUserName, gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnlEarthdataPasswordAuth.add(tfEarthdataUserName, gc);

        // Row "Password"
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.NONE;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnlEarthdataPasswordAuth.add(lblEarthdataPassword, gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnlEarthdataPasswordAuth.add(tfEarthdataPassword, gc);

        // Button "Remove credentials"
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.NONE;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnlEarthdataPasswordAuth.add(new JPanel(), gc);

        gc.gridx++;
        gc.fill = GBC.NONE;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnlEarthdataPasswordAuth.add(btnEarthdataRemoveCredentials, gc);
    }

    private void buildEarthdataAuthBearerPanel() {
        JScrollPane authBearerScrollPane = new JScrollPane(tfEarthdataAuthBearer, JScrollPane.VERTICAL_SCROLLBAR_NEVER,
                JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);

        GBC gc = GBC.std();

        // Authorization bearer token panel
        // Row "Bearer token"
        gc.gridy = 0;
        gc.gridx = 0;
        gc.insets = new Insets(5, 5, 0, 0);
        gc.fill = GBC.NONE;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnlEarthdataAuthBearer.add(lblEarthdataAuthBearer, gc);

        gc.gridx++;
        gc.fill = GBC.NONE;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnlEarthdataAuthBearer.add(authBearerScrollPane, gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnlEarthdataAuthBearer.add(new JPanel(), gc);

        // Button "Remove auth bearer"
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.NONE;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnlEarthdataAuthBearer.add(new JPanel(), gc);

        gc.gridx++;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnlEarthdataAuthBearer.add(btnEarthdataRemoveAuthBearer, gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnlEarthdataAuthBearer.add(new JPanel(), gc);
    }

    private JPanel buildGeoTiffEnvelopeLayerPanel() {
        JScrollPane geoTiffDirectoryScrollPane = new JScrollPane(tfGeoTiffDirectory,
                JScrollPane.VERTICAL_SCROLLBAR_NEVER, JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);

        JPanel pnl = new AutoSizePanel();
        GBC gc = GBC.std();

        // Row 1
        gc.gridy = 0;
        gc.gridx = 0;
        gc.anchor = GBC.LINE_START;
        gc.insets = new Insets(5, 5, 0, 0);
        gc.fill = GBC.NONE;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(lblGeoTiffDirectory, gc);

        gc.gridx++;
        gc.fill = GBC.NONE;
        gc.weightx = 0.0;
        pnl.add(geoTiffDirectoryScrollPane, gc);

        gc.gridx++;
        gc.fill = GBC.NONE;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(btSelectGeoTiffDirectory, gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(new JPanel(), gc);

        // Row 2
        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(new JPanel(), gc);

        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.NONE;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(cbGeoTiffRecursive, gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(new JPanel(), gc);

        // add an extra spacer, otherwise the layout is broken
        gc.gridy++;
        gc.gridwidth = 4;
        gc.fill = GBC.BOTH;
        gc.weighty = 1.0;
        pnl.add(new JPanel(), gc);
        return pnl;
    }

    private static JMultilineLabel buildLabelDataSources() {
        StringBuilder sb = new StringBuilder();
        sb.append("<html>");
        sb.append("<body style='width:700px;'>");
        sb.append(I18n.tr(
                "High quality SRTM1 files (elevation sampled at 1 arc seconds) of Europe can be downloaded from <a href=\"{0}\">{0}</a> and need to be placed in {1}<br><br>",
                ElevationPreferences.SONNY_LIDAR_DTM1_BASE_URL,
                ElevationPreferences.DEFAULT_SONNY_LIDAR_DTM1_DIRECTORY.toAbsolutePath().toString()));
        sb.append(I18n.tr(
                "High quality SRTM3 files (elevation sampled at 3 arc seconds) of Europe can be downloaded from <a href=\"{0}\">{0}</a> and need to be placed in {1}<br><br>",
                ElevationPreferences.SONNY_LIDAR_DTM3_BASE_URL,
                ElevationPreferences.DEFAULT_SONNY_LIDAR_DTM3_DIRECTORY.toAbsolutePath().toString()));
        sb.append(I18n.tr(
                "SRTM1 files (elevation sampled at 1 arc seconds) of the whole Earth can be downloaded from <a href=\"{0}\">{0}</a> and need to be placed in {1}<br><br>",
                ElevationPreferences.SRTM1_MANUAL_DOWNLOAD_URL,
                ElevationPreferences.DEFAULT_EARTHDATA_SRTM1_DIRECTORY.toAbsolutePath().toString()));
        sb.append(I18n.tr(
                "SRTM3 files (elevation sampled at 3 arc seconds) of the whole Earth can be downloaded from <a href=\"{0}\">{0}</a> and need to be placed in {1}<br><br>",
                ElevationPreferences.SRTM3_MANUAL_DOWNLOAD_URL,
                ElevationPreferences.DEFAULT_EARTHDATA_SRTM3_DIRECTORY.toAbsolutePath().toString()));
        sb.append(I18n.tr(
                "DTED files (elevaton sampled at 1 and 3 arc seconds) from <a href=\"{0}\">{1}</a> should only be obtained via auto-download which ensures that required metadata is also stored.<br><br>",
                ElevationPreferences.COPERNICUS_URL, "Copernicus Data Space Ecosystem (CDSE)"));
        sb.append(I18n.tr(
                "High-resolution GeoTIFF files are available from various sources, often per country or per state. See <a href=\"{0}\">{1}</a>.",
                "https://wiki.openstreetmap.org/wiki/JOSM/Plugins/Elevation",
                "JOSM/Plugins/Elevation on the OpenStreetMap Wiki"));

        sb.append("</body>");
        sb.append("</html>");

        JMultilineLabel label = new JMultilineLabel(sb.toString());
        label.addHyperlinkListener(event -> {
            if (event.getEventType() == HyperlinkEvent.EventType.ACTIVATED) {
                OpenBrowser.displayUrl(event.getURL().toString());
            }
        });
        return label;
    }

    /**
     * Initializes the panel with the values from the preferences.
     */
    private final void initFromPreferences() {
        // Global Elevation Layer
        cbSpatialResolution.setSelectedItem(ElevationPreferences.getSpatialResolution());
        cbInterpolation.setSelectedItem(ElevationPreferences.getElevationInterpolation());
        cbEnableGlobalElevationLayer.setSelected(ElevationPreferences.getGlobalElevationLayerEnabled());
        cbGlobalLayerContourLineColoring.setSelectedItem(ElevationPreferences.getGlobalContourLineColoringScheme());
        cbEarthdataEnableAutoDownload.setSelected(ElevationPreferences.getEarthdataAutoDownloadEnabled());

        if (ElevationPreferences.getEarthdataServerAuthType() == EarthdataSrtmFileDownloader.AuthType.BEARER_TOKEN) {
            rbEarthdataAuthBearer.setSelected(true);
        } else {
            rbEarthdataPasswordAuth.setSelected(true);
        }

        // Copernicus
        cbCopernicusEnableAutoDownload.setSelected(ElevationPreferences.getCopernicusAutoDownloadEnabled());
        PasswordAuthentication copernicusPasswordAuth = ElevationPreferences.lookupCopernicusCredentials();
        if (copernicusPasswordAuth != null) {
            String copernicusUserName = copernicusPasswordAuth.getUserName();
            char[] copernicusaPassword = copernicusPasswordAuth.getPassword();
            if (copernicusUserName != null) {
                tfCopernicusUserName.setText(copernicusUserName);
            }
            if (copernicusaPassword != null) {
                tfCopernicusPassword.setText(String.valueOf(copernicusaPassword));
            }
        }

        // Earthdata
        PasswordAuthentication earthdataPasswordAuth = ElevationPreferences.lookupEarthdataCredentials();
        if (earthdataPasswordAuth != null) {
            String earthdataUserName = earthdataPasswordAuth.getUserName();
            char[] earthdataPassword = earthdataPasswordAuth.getPassword();
            if (earthdataUserName != null) {
                tfEarthdataUserName.setText(earthdataUserName);
            }
            if (earthdataPassword != null) {
                tfEarthdataPassword.setText(String.valueOf(earthdataPassword));
            }
        }

        OAuth20Token oAuthToken = ElevationPreferences.lookupEarthdataOAuthToken();
        if (oAuthToken != null && oAuthToken.getBearerToken() != null) {
            tfEarthdataAuthBearer.setText(oAuthToken.getBearerToken());
        }

        // GeoTIFF Overview Layer
        cbEnableGeoTiffEnvelopeLayer.setSelected(ElevationPreferences.getGeoTiffEnvelopeLayerEnabled());
        Path path = ElevationPreferences.getGeoTiffIndexDirectory();
        if (path != null) {
            tfGeoTiffDirectory.setText(path.toAbsolutePath().toString());
        }
        cbGeoTiffRecursive.setSelected(ElevationPreferences.getGeoTiffIndexDirectoryRecursive());

        // GeoTIFF Elevation Layers
        cbGeoTiffContourLineColoring.setSelectedItem(ElevationPreferences.getGeoTiffContourLineColoringScheme());
    }

    private final void updateGlobalLayerEnabledState() {
        boolean elevationLayerEnabled = cbEnableGlobalElevationLayer.isSelected();
        lblGlobalLayerRenderingLimit.setEnabled(elevationLayerEnabled);
        spGlobalLayerRenderingLimit.setEnabled(elevationLayerEnabled);
        lblGlobalLayerRenderingLimitUnit.setEnabled(elevationLayerEnabled);
        lblGlobalLayerIsostep.setEnabled(elevationLayerEnabled);
        spGlobalLayerIsostep.setEnabled(elevationLayerEnabled);
        lblGlobalLayerIsostepUnit.setEnabled(elevationLayerEnabled);
        lblGlobalLayerStrokeWidth.setEnabled(elevationLayerEnabled);
        spGlobalLayerStrokeWidth.setEnabled(elevationLayerEnabled);
        lblGlobalLayerStrokeWidthUnit.setEnabled(elevationLayerEnabled);
        lblGlobalLayerContourLineColoring.setEnabled(elevationLayerEnabled);
        cbGlobalLayerContourLineColoring.setEnabled(elevationLayerEnabled);
        lblGlobalLayerStrokeColor.setEnabled(elevationLayerEnabled);
        btnGlobalLayerStrokeColor.setEnabled(elevationLayerEnabled);
        lblGlobaLayerHillshadeAltitude.setEnabled(elevationLayerEnabled);
        spGlobalLayerHillshadeAltitude.setEnabled(elevationLayerEnabled);
        lblGlobalLayerHillshadeAltitudeUnit.setEnabled(elevationLayerEnabled);
        lblGlobalLayerHillshadeAzimuth.setEnabled(elevationLayerEnabled);
        spGlobalLayerHillshadeAzimuth.setEnabled(elevationLayerEnabled);
        lblGlobalLayerHillshadeAzimuthUnit.setEnabled(elevationLayerEnabled);

        // Earthdata credentials
        cbEarthdataEnableAutoDownload.setEnabled(elevationLayerEnabled);
        boolean earthdataAutoDownloadEnabled = elevationLayerEnabled && cbEarthdataEnableAutoDownload.isSelected();
        rbEarthdataPasswordAuth.setEnabled(earthdataAutoDownloadEnabled);
        rbEarthdataAuthBearer.setEnabled(earthdataAutoDownloadEnabled);
        lblEarthdataNotes.setEnabled(earthdataAutoDownloadEnabled);
        for (Component component : pnlEarthdataPasswordAuth.getComponents()) {
            component.setEnabled(earthdataAutoDownloadEnabled);
        }
        for (Component component : pnlEarthdataAuthBearer.getComponents()) {
            component.setEnabled(earthdataAutoDownloadEnabled);
        }
        lblEarthdataNotes.setEnabled(earthdataAutoDownloadEnabled);

        // Copernicus credentials
        cbCopernicusEnableAutoDownload.setEnabled(elevationLayerEnabled);
        boolean copernicusAutoDownloadEnabled = elevationLayerEnabled && cbCopernicusEnableAutoDownload.isSelected();
        for (Component component : pnlCopernicusPasswordAuth.getComponents()) {
            component.setEnabled(copernicusAutoDownloadEnabled);
        }
        lblCopernicusNotes.setEnabled(copernicusAutoDownloadEnabled);
    }

    private final void updateGeoTiffLayerEnabledState() {
        boolean layerEnabled = cbEnableGeoTiffEnvelopeLayer.isSelected();
        lblGeoTiffDirectory.setEnabled(layerEnabled);
        tfGeoTiffDirectory.setEnabled(layerEnabled);
        btSelectGeoTiffDirectory.setEnabled(layerEnabled);
        cbGeoTiffRecursive.setEnabled(layerEnabled);
    }

    /**
     * Shows a file chooser for selection of the directory containing GeoTIFF files.
     */
    private void showGeoTiffDirectoryChooser() {
        SwingUtilities.invokeLater(() -> {
            JFileChooser fileChooser = new JFileChooser();
            fileChooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            fileChooser.setDialogTitle("Select a directory with GeoTIFF files");

            if (!tfGeoTiffDirectory.getText().equals("")) {
                File currentDirectory = new File(tfGeoTiffDirectory.getText());
                fileChooser.setCurrentDirectory(currentDirectory);
            }

            if (fileChooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                File selectedDirectory = fileChooser.getSelectedFile();
                // The FileChooser is weird. You can type in a directory, which does not exist
                if (selectedDirectory.isDirectory()) {
                    tfGeoTiffDirectory.setText(selectedDirectory.getAbsolutePath());
                }
            }
        });
    }

    /**
     * Saves the current values to the preferences.
     */
    public void saveToPreferences() {
        // Global Elevation Layer
        ElevationPreferences.setSpatialResolution(
                (LatLonElevationGridTile.SpatialResolution) cbSpatialResolution.getSelectedItem());
        ElevationPreferences
                .setElevationInterpolation((LatLonElevationGridTile.Interpolation) cbInterpolation.getSelectedItem());
        ElevationPreferences.setElevationTileCacheSizeLimit((Integer) spTileCacheSize.getValue());
        ElevationPreferences.setGlobalElevationLayerEnabled(cbEnableGlobalElevationLayer.isSelected());
        ElevationPreferences.setGlobalElevationLayerRenderingLimit((Double) spGlobalLayerRenderingLimit.getValue());
        ElevationPreferences.setGlobalContourLineIsostep((Integer) spGlobalLayerIsostep.getValue());
        ElevationPreferences.setGlobalContourLineStrokeWidth((Double) spGlobalLayerStrokeWidth.getValue());
        ElevationPreferences.setGlobalContourLineColoringScheme(
                (Coloring.Scheme) cbGlobalLayerContourLineColoring.getSelectedItem());
        ElevationPreferences.setGlobalContourLineColor(btnGlobalLayerStrokeColor.getSelectedColor());
        ElevationPreferences.setGlobalHillshadeAltitude((Integer) spGlobalLayerHillshadeAltitude.getValue());
        ElevationPreferences.setGlobalHillshadeAzimuth((Integer) spGlobalLayerHillshadeAzimuth.getValue());

        // Copernicus
        ElevationPreferences.setCopernicusAutoDownloadEnabled(cbCopernicusEnableAutoDownload.isSelected());
        String copernicusUserName = tfCopernicusUserName.getText();
        char[] copernicusPassword = tfCopernicusPassword.getPassword();
        ElevationPreferences.storeCopernicusCredentials(copernicusUserName, copernicusPassword);

        // Earthdata
        ElevationPreferences.setEarthdataAutoDownloadEnabled(cbEarthdataEnableAutoDownload.isSelected());
        if (rbEarthdataPasswordAuth.isSelected()) {
            String earthdataUserName = tfEarthdataUserName.getText();
            char[] earthdataPassword = tfEarthdataPassword.getPassword();
            ElevationPreferences.storeEarthdataCredentials(earthdataUserName, earthdataPassword);
            ElevationPreferences.setSrtmServerAuthType(EarthdataSrtmFileDownloader.AuthType.BASIC);
        } else if (rbEarthdataAuthBearer.isSelected()) {
            ElevationPreferences.storeEarthdataOAuthToken(tfEarthdataAuthBearer.getText());
            ElevationPreferences.setSrtmServerAuthType(EarthdataSrtmFileDownloader.AuthType.BEARER_TOKEN);
        }

        // GeoTIFF Overview Layer
        ElevationPreferences.setGeoTiffEnvelopeLayerEnabled(cbEnableGeoTiffEnvelopeLayer.isSelected());
        String pathString = tfGeoTiffDirectory.getText();
        Path path = null;
        if (!pathString.isBlank()) {
            path = Path.of(pathString);
        }
        ElevationPreferences.setGeoTiffIndexDirectory(path);
        ElevationPreferences.setGeoTiffIndexDirectoryRecursive(cbGeoTiffRecursive.isSelected());

        // GeoTIFF Elevation Layers
        ElevationPreferences.setGeoTiffContourLineIsostep((Integer) spGeoTiffIsostep.getValue());
        ElevationPreferences.setGeoTiffContourLineStrokeWidth((Double) spGeoTiffStrokeWidth.getValue());
        ElevationPreferences
                .setGeoTiffContourLineColoringScheme((Coloring.Scheme) cbGeoTiffContourLineColoring.getSelectedItem());
        ElevationPreferences.setGeoTiffContourLineColor(btnGeoTiffStrokeColor.getSelectedColor());

        int opacityPercent = (Integer) spGeoTiffGrayscaleImageOpacity.getValue();
        ElevationPreferences.setGeoTiffGrayscaleImageOpacity(DrawUtils.fromPercent(opacityPercent));
    }

    private class RemoveEarthdataCredentialsAction extends AbstractAction {

        private static final long serialVersionUID = 1L;

        public RemoveEarthdataCredentialsAction() {
            putValue(NAME, "Remove credentials");
            putValue(SHORT_DESCRIPTION,
                    "Remove user name and password from JOSM. This does not affect the associated Earthdata account.");
            new ImageProvider("cancel").getResource().attachImageIcon(this);
        }

        @Override
        public void actionPerformed(ActionEvent e) {
            if (ElevationPreferences.removeEarthdataCredentials()) {
                tfEarthdataUserName.setText("");
                tfEarthdataPassword.setText("");
            }
        }
    }

    private class RemoveEarthdataAuthBearerAction extends AbstractAction {

        private static final long serialVersionUID = 1L;

        public RemoveEarthdataAuthBearerAction() {
            putValue(NAME, "Remove bearer token");
            putValue(SHORT_DESCRIPTION, "Remove bearer token from JOSM. This does not revoke the bearer token.");
            new ImageProvider("cancel").getResource().attachImageIcon(this);
        }

        @Override
        public void actionPerformed(ActionEvent e) {
            if (ElevationPreferences.removeEarthdataOAuthToken()) {
                tfEarthdataAuthBearer.setText("");
            }
        }
    }

    private class RemoveCopernicusCredentialsAction extends AbstractAction {

        private static final long serialVersionUID = 1L;

        public RemoveCopernicusCredentialsAction() {
            putValue(NAME, "Remove credentials");
            putValue(SHORT_DESCRIPTION,
                    "Remove user name and password from JOSM. This does not affect the associated Copernicus Data Space Ecosystem account.");
            new ImageProvider("cancel").getResource().attachImageIcon(this);
        }

        @Override
        public void actionPerformed(ActionEvent e) {
            if (ElevationPreferences.removeCopernicusCredentials()) {
                tfCopernicusUserName.setText("");
                tfCopernicusPassword.setText("");
            }
        }
    }

    private class TestCopernicusAuthorizationAction extends AbstractAction {

        private static final long serialVersionUID = 1L;

        public TestCopernicusAuthorizationAction() {
            putValue(NAME, "Test Auth");
            putValue(SHORT_DESCRIPTION,
                    "Test authorization at the Copernicus Data Space Ecosystem identity server using the provided credentials.");
            new ImageProvider("oauth", "oauth-small").getResource().attachImageIcon(this);
        }

        @Override
        public void actionPerformed(ActionEvent e) {
            String userName = tfCopernicusUserName.getText();
            char[] password = tfCopernicusPassword.getPassword();

            if (userName.isBlank()) {
                MainApplication.worker.execute(() -> {
                    String title = "Invalid credentials";
                    String message = "User name must not be blank";
                    JOptionPane.showMessageDialog(MainApplication.getMainFrame(), message, title,
                            JOptionPane.ERROR_MESSAGE);
                });
                return;
            }

            if (password.length < 1) {
                MainApplication.worker.execute(() -> {
                    String title = "Invalid credentials";
                    String message = "Password must be entered";
                    JOptionPane.showMessageDialog(MainApplication.getMainFrame(), message, title,
                            JOptionPane.ERROR_MESSAGE);
                });
                return;
            }

            PasswordAuthentication passwordAuth = new PasswordAuthentication(userName, password);

            try {
                CopernicusDtedDownloader.getInstance().testAuth(passwordAuth);
                MainApplication.worker.execute(() -> {
                    String title = "Authorization succeeded";
                    String message = "Authorization was succesful";
                    JOptionPane.showMessageDialog(MainApplication.getMainFrame(), message, title,
                            JOptionPane.INFORMATION_MESSAGE);
                });
            } catch (HttpException ex) {
                MainApplication.worker.execute(() -> {
                    String title = "Authorization failed";
                    int code = ex.getResponse().getResponseCode();
                    String response = ex.getResponse().getResponseMessage();
                    String message = "Server returned HTTP error " + code + " with message: " + response + "; advice: "
                            + ex.getAdvice();
                    JOptionPane.showMessageDialog(MainApplication.getMainFrame(), message, title,
                            JOptionPane.ERROR_MESSAGE);
                });
            } catch (IOException ex) {
                MainApplication.worker.execute(() -> {
                    String title = "Authorization failed";
                    String message = "I/O exception upon authorization request: " + ex.toString();
                    JOptionPane.showMessageDialog(MainApplication.getMainFrame(), message, title,
                            JOptionPane.ERROR_MESSAGE);
                });
            }
        }
    }
}
