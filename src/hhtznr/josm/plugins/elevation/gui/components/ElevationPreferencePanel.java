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
import hhtznr.josm.plugins.elevation.data.srtm.SrtmTile;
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

    // SRTM Elevation Layer
    private final JosmComboBox<SrtmTile.Type> cbSrtmType = new JosmComboBox<>(
            new SrtmTile.Type[] { SrtmTile.Type.SRTM1, SrtmTile.Type.SRTM3 });

    private final JosmComboBox<LatLonElevationGridTile.Interpolation> cbSrtmInterpolation = new JosmComboBox<>(
            LatLonElevationGridTile.Interpolation.values());

    private final JLabel lblSrtmCacheSize = new JLabel("Target Size of In-Memory SRTM Tile Cache:");
    private final JSpinner spSrtmCacheSize = UIFactory.createSpinner(
            ElevationPreferences.getElevationTileCacheSizeLimit(), ElevationPreferences.MIN_TILE_CACHE_SIZE_LIMIT,
            ElevationPreferences.MAX_TILE_CACHE_SIZE_LIMIT, ElevationPreferences.INCR_TILE_CACHE_SIZE_LIMIT);

    private final JCheckBox cbEnableSrtmElevationLayer = new JCheckBox("Enable SRTM Elevation Visualization Layer");

    private final JLabel lblSrtmRenderingLimit = new JLabel("SRTM Layer Rendering Map Size Limit:");
    private final JSpinner spSrtmRenderingLimit = UIFactory.createSpinner(
            ElevationPreferences.getSrtmElevationLayerRenderingLimit(),
            ElevationPreferences.MIN_SRTM_LAYER_RENDERING_LIMIT, ElevationPreferences.MAX_SRTM_LAYER_RENDERING_LIMIT,
            ElevationPreferences.INCR_SRTM_LAYER_RENDERING_LIMIT);
    private final JLabel lblSrtmRenderingLimitUnit = new JLabel("°");
    private final JLabel lblSrtmIsostep = new JLabel("Contour Line Isostep:");
    private final JSpinner spSrtmIsostep = UIFactory.createSpinner(ElevationPreferences.getSrtmContourLineIsostep(),
            ElevationPreferences.MIN_CONTOUR_LINE_ISOSTEP, ElevationPreferences.MAX_CONTOUR_LINE_ISOSTEP,
            ElevationPreferences.INCR_CONTOUR_LINE_ISOSTEP);
    private final JLabel lblSrtmIsostepUnit = new JLabel("m");

    private final JLabel lblSrtmStrokeWidth = new JLabel("Contour Line Stroke Width:");

    private final JSpinner spSrtmStrokeWidth = UIFactory.createSpinner(
            ElevationPreferences.getSrtmContourLineStrokeWidth(), ElevationPreferences.MIN_CONTOUR_LINE_STROKE_WIDTH,
            ElevationPreferences.MAX_CONTOUR_LINE_STROKE_WIDTH, ElevationPreferences.INCR_CONTOUR_LINE_STROKE_WIDTH);

    private final JLabel lblSrtmStrokeWidthUnit = new JLabel("px");

    private final JLabel lblSrtmContourLineColoring = new JLabel("Contour Line Coloring Scheme:");

    private final JosmComboBox<Coloring.Scheme> cbSrtmContourLineColoring = new JosmComboBox<>(
            new Coloring.Scheme[] { Coloring.Scheme.CONSTANT_COLOR, Coloring.Scheme.FALSE_COLOR });

    private final JLabel lblSrtmStrokeColor = new JLabel("Contour Line Constant Color:");

    private final ColorChooserButton btnSrtmStrokeColor = new ColorChooserButton(this, "Choose Color of Contour Lines",
            ElevationPreferences.getSrtmContourLineColor());;

    private final JLabel lblSrtmHillshadeAltitude = new JLabel("Hillshade Illumination Source Altitude:");
    private final JSpinner spSrtmHillshadeAltitude = UIFactory.createSpinner(
            ElevationPreferences.getSrtmHillshadeAltitude(), ElevationPreferences.MIN_HILLSHADE_ALTITUDE,
            ElevationPreferences.MAX_HILLSHADE_ALTITUDE, ElevationPreferences.INCR_HILLSHADE_ALTITUDE);
    private final JLabel lblSrtmHillshadeAltitudeUnit = new JLabel("°");

    private final JLabel lblSrtmHillshadeAzimuth = new JLabel("Hillshade Illumination Source Azimuth:");
    private final JSpinner spSrtmHillshadeAzimuth = UIFactory.createSpinner(
            ElevationPreferences.getSrtmHillshadeAzimuth(), ElevationPreferences.MIN_HILLSHADE_AZIMUTH,
            ElevationPreferences.MAX_HILLSHADE_AZIMUTH, ElevationPreferences.INCR_HILLSHADE_AZIMUTH);
    private final JLabel lblSrtmHillshadeAzimuthUnit = new JLabel("°");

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
            ElevationPreferences.MAX_CONTOUR_LINE_ISOSTEP, ElevationPreferences.INCR_CONTOUR_LINE_ISOSTEP);
    private final JLabel lblGeoTiffIsostepUnit = new JLabel("m");

    private final JLabel lblGeoTiffStrokeWidth = new JLabel("Contour Line Stroke Width:");

    private final JSpinner spGeoTiffStrokeWidth = UIFactory.createSpinner(
            ElevationPreferences.getSrtmContourLineStrokeWidth(), ElevationPreferences.MIN_CONTOUR_LINE_STROKE_WIDTH,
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
        updateSrtmLayerEnabledState();
        updateGeoTiffLayerEnabledState();
    }

    /**
     * Builds the panel for the elevation preferences.
     *
     * @return Panel with elevation preferences.
     */
    private final JPanel buildPreferencePanel() {
        cbEnableSrtmElevationLayer.addItemListener(event -> updateSrtmLayerEnabledState());

        spSrtmRenderingLimit.setToolTipText(ElevationPluginTexts.TOOL_TIP_LAYER_RENDERING_LIMIT);

        spSrtmHillshadeAltitude.setToolTipText(ElevationPluginTexts.TOOL_TIP_HILLSHADE_ALTITUDE);
        spSrtmHillshadeAzimuth.setToolTipText(ElevationPluginTexts.TOOL_TIP_HILLSHADE_AZIMUTH);

        cbEarthdataEnableAutoDownload.setToolTipText(I18n.tr("SRTM files will be downloaded from {0} or {1}",
                ElevationPreferences.EARTHDATA_SRTM1_SERVER_BASE_URL,
                ElevationPreferences.EARTHDATA_SRTM3_SERVER_BASE_URL));
        cbEarthdataEnableAutoDownload.addItemListener(event -> updateSrtmLayerEnabledState());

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

        cbCopernicusEnableAutoDownload.addItemListener(event -> updateSrtmLayerEnabledState());

        lblCopernicusNotes.setEditable(false);
        lblCopernicusNotes.addHyperlinkListener(event -> {
            if (event.getEventType() == HyperlinkEvent.EventType.ACTIVATED) {
                OpenBrowser.displayUrl(event.getURL().toString());
            }
        });

        cbEnableGeoTiffEnvelopeLayer.addItemListener(event -> updateGeoTiffLayerEnabledState());
        tfGeoTiffDirectory.setEditable(false);
        btSelectGeoTiffDirectory.addActionListener(event -> showGeoTiffDirectoryChooser());

        buildEarthdataCredentialsPanel();
        buildEarthdataAuthBearerPanel();

        buildCopernicusCredentialsPanel();

        JMultilineLabel labelDataSources = buildLabelDataSources();

        GBC gc = GBC.std();

        // Elevation preferences panel
        JPanel pnl = new AutoSizePanel();

        // SRTM Elevation Layer

        // Row "General"
        gc.gridy = 0;
        gc.gridx = 0;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(new JLabel("General"), gc);

        // Row "SRTM type"
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.NONE;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(new JLabel("SRTM Type:"), gc);

        gc.gridx++;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(cbSrtmType, gc);

        // Row "Interpolation"
        gc.gridy++;
        gc.gridx = 0;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(new JLabel("Elevation Value Interpolation:"), gc);

        gc.gridx++;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(cbSrtmInterpolation, gc);

        // Row "Cache size"
        gc.gridy++;
        gc.gridx = 0;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(lblSrtmCacheSize, gc);

        gc.gridx++;
        pnl.add(spSrtmCacheSize, gc);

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
        pnl.add(cbEnableSrtmElevationLayer, gc);

        // Row "Layer rendering limit"
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.NONE;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(lblSrtmRenderingLimit, gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        pnl.add(spSrtmRenderingLimit, gc);

        gc.gridx++;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(lblSrtmRenderingLimitUnit, gc);

        // Row "Contour line isostep"
        gc.gridy++;
        gc.gridx = 0;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(lblSrtmIsostep, gc);

        gc.gridx++;
        pnl.add(spSrtmIsostep, gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(lblSrtmIsostepUnit, gc);

        // Row "Contour line stroke width"
        gc.gridy++;
        gc.gridx = 0;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(lblSrtmStrokeWidth, gc);

        gc.gridx++;
        pnl.add(spSrtmStrokeWidth, gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(lblSrtmStrokeWidthUnit, gc);

        // Row "Contour line coloring scheme"
        gc.gridy++;
        gc.gridx = 0;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(lblSrtmContourLineColoring, gc);

        gc.gridx++;
        gc.fill = GBC.BOTH;
        pnl.add(cbSrtmContourLineColoring, gc);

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
        pnl.add(lblSrtmStrokeColor, gc);

        gc.gridx++;
        gc.fill = GBC.BOTH;
        pnl.add(btnSrtmStrokeColor, gc);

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
        pnl.add(lblSrtmHillshadeAltitude, gc);

        gc.gridx++;
        pnl.add(spSrtmHillshadeAltitude, gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(lblSrtmHillshadeAltitudeUnit, gc);

        // Row "Hillshade azimuth"
        gc.gridy++;
        gc.gridx = 0;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(lblSrtmHillshadeAzimuth, gc);

        gc.gridx++;
        pnl.add(spSrtmHillshadeAzimuth, gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(lblSrtmHillshadeAzimuthUnit, gc);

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
        // SRTM Elevation Layer
        cbSrtmType.setSelectedItem(ElevationPreferences.getSrtmType());
        cbSrtmInterpolation.setSelectedItem(ElevationPreferences.getElevationInterpolation());
        cbEnableSrtmElevationLayer.setSelected(ElevationPreferences.getSrtmElevationLayerEnabled());
        cbSrtmContourLineColoring.setSelectedItem(ElevationPreferences.getSrtmContourLineColoringScheme());
        cbEarthdataEnableAutoDownload.setSelected(ElevationPreferences.getEarthdataAutoDownloadEnabled());

        if (ElevationPreferences.getEarthdataServerAuthType() == EarthdataSrtmFileDownloader.AuthType.BEARER_TOKEN) {
            rbEarthdataAuthBearer.setSelected(true);
        } else {
            rbEarthdataPasswordAuth.setSelected(true);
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

    private final void updateSrtmLayerEnabledState() {
        boolean elevationLayerEnabled = cbEnableSrtmElevationLayer.isSelected();
        lblSrtmRenderingLimit.setEnabled(elevationLayerEnabled);
        spSrtmRenderingLimit.setEnabled(elevationLayerEnabled);
        lblSrtmRenderingLimitUnit.setEnabled(elevationLayerEnabled);
        lblSrtmIsostep.setEnabled(elevationLayerEnabled);
        spSrtmIsostep.setEnabled(elevationLayerEnabled);
        lblSrtmIsostepUnit.setEnabled(elevationLayerEnabled);
        lblSrtmStrokeWidth.setEnabled(elevationLayerEnabled);
        spSrtmStrokeWidth.setEnabled(elevationLayerEnabled);
        lblSrtmStrokeWidthUnit.setEnabled(elevationLayerEnabled);
        lblSrtmContourLineColoring.setEnabled(elevationLayerEnabled);
        cbSrtmContourLineColoring.setEnabled(elevationLayerEnabled);
        lblSrtmStrokeColor.setEnabled(elevationLayerEnabled);
        btnSrtmStrokeColor.setEnabled(elevationLayerEnabled);
        lblSrtmHillshadeAltitude.setEnabled(elevationLayerEnabled);
        spSrtmHillshadeAltitude.setEnabled(elevationLayerEnabled);
        lblSrtmHillshadeAltitudeUnit.setEnabled(elevationLayerEnabled);
        lblSrtmHillshadeAzimuth.setEnabled(elevationLayerEnabled);
        spSrtmHillshadeAzimuth.setEnabled(elevationLayerEnabled);
        lblSrtmHillshadeAzimuthUnit.setEnabled(elevationLayerEnabled);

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
        // SRTM Elevation Layer
        ElevationPreferences.setSrtmType((SrtmTile.Type) cbSrtmType.getSelectedItem());
        ElevationPreferences.setElevationInterpolation(
                (LatLonElevationGridTile.Interpolation) cbSrtmInterpolation.getSelectedItem());
        ElevationPreferences.setElevationTileCacheSizeLimit((Integer) spSrtmCacheSize.getValue());
        ElevationPreferences.setSrtmElevationLayerEnabled(cbEnableSrtmElevationLayer.isSelected());
        ElevationPreferences.setSrtmElevationLayerRenderingLimit((Double) spSrtmRenderingLimit.getValue());
        ElevationPreferences.setSrtmContourLineIsostep((Integer) spSrtmIsostep.getValue());
        ElevationPreferences.setSrtmContourLineStrokeWidth((Double) spSrtmStrokeWidth.getValue());
        ElevationPreferences
                .setSrtmContourLineColoringScheme((Coloring.Scheme) cbSrtmContourLineColoring.getSelectedItem());
        ElevationPreferences.setSrtmContourLineColor(btnSrtmStrokeColor.getSelectedColor());
        ElevationPreferences.setSrtmHillshadeAltitude((Integer) spSrtmHillshadeAltitude.getValue());
        ElevationPreferences.setSrtmHillshadeAzimuth((Integer) spSrtmHillshadeAzimuth.getValue());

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

        // Copernicus
        ElevationPreferences.setCopernicusAutoDownloadEnabled(cbCopernicusEnableAutoDownload.isSelected());
        String copernicusUserName = tfCopernicusUserName.getText();
        char[] copernicusPassword = tfCopernicusPassword.getPassword();
        ElevationPreferences.storeCopernicusCredentials(copernicusUserName, copernicusPassword);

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
