package hhtznr.josm.plugins.elevation.gui.dialogs;

import static org.openstreetmap.josm.tools.I18n.tr;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;

import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JSeparator;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.DefaultCaret;

import org.openstreetmap.josm.actions.JosmAction;
import org.openstreetmap.josm.data.Bounds;
import org.openstreetmap.josm.data.coor.ILatLon;
import org.openstreetmap.josm.data.coor.LatLon;
import org.openstreetmap.josm.data.osm.DataSet;
import org.openstreetmap.josm.data.osm.Node;
import org.openstreetmap.josm.data.osm.OsmPrimitive;
import org.openstreetmap.josm.gui.ExtendedDialog;
import org.openstreetmap.josm.gui.MainApplication;
import org.openstreetmap.josm.gui.MapFrame;
import org.openstreetmap.josm.gui.MapView;
import org.openstreetmap.josm.gui.layer.OsmDataLayer;
import org.openstreetmap.josm.tools.GBC;
import org.openstreetmap.josm.tools.Logging;

import hhtznr.josm.plugins.elevation.concurrent.AsyncOperationException;
import hhtznr.josm.plugins.elevation.data.ElevationDataProvider;
import hhtznr.josm.plugins.elevation.data.coordinate.CoordinateUtil;
import hhtznr.josm.plugins.elevation.data.coordinate.LatLonEle;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationTileGrid;
import hhtznr.josm.plugins.elevation.gui.components.UIFactory;
import hhtznr.josm.plugins.elevation.tools.ElevationToolListener;
import hhtznr.josm.plugins.elevation.tools.TopographicIsolationFinder;
import hhtznr.josm.plugins.elevation.util.OsmPrimitiveUtil;

/**
 * This class implements a dialog that enables determining the topographic
 * isolation of a peak and its isolation reference points. The reference points
 * can be added to a new data layer along with the peak to allow further
 * evaluation by the user.
 *
 * @author Harald Hetzner
 */
public class TopographicIsolationFinderDialog extends ExtendedDialog implements ElevationToolListener {

    private static final long serialVersionUID = 1L;

    private static final DecimalFormat coordFormat = new DecimalFormat("0.0000");

    private JButton buttonSetPeak;
    private JTextField textFieldPeakNodeID;
    private JTextField textFieldPeakName;
    private JTextField textFieldPeakCoord;
    private JTextField textFieldPeakEle;
    private JSpinner spinnerSearchDistance;
    private JRadioButton radioSearchWithinDistance;
    private JRadioButton radioSearchInSpecifiedArea;
    private JButton buttonOpenMapAreaChooser;
    private SlippyMapBBoxChooserDialog mapAreaChooserDialog;
    private JTextField textFieldSearchArea;
    private JSpinner spinnerDistanceTolerance;
    private JSpinner spinnerDeadZoneRadius;
    private JButton buttonFind;
    private JButton buttonStop;
    private JButton buttonAddToDataLayer;
    private JTextArea textAreaFeedback;

    private final ElevationDataProvider elevationDataProvider;
    private TopographicIsolationFinder isolationFinder;
    private Node peakNode = null;
    private Future<List<Node>> closestNodesFuture = null;
    private List<Node> nodes = null;
    private Bounds searchBounds = null;
    private long searchGeneration;
    private boolean disposed;
    private volatile boolean searchCancellationRequested;
    private volatile Thread searchThread;
    // Maximum search distance in meters
    private double searchDistance;

    private static final String toolTipSearchDistanceInDistanceMode = "Search distance along Earth's surface in kilometers into each geographic direction. Search is performed in a radius with the peak in its center.";
    private static final String toolTipSearchAreaInDistanceMode = "The search area, corresponding to the search radius, and its size in geographic latitude and longitude.";

    private static final String toolTipSearchDistanceInAreaMode = "Distance between the peak and the most distant point of the search area";
    private static final String toolTipSearchAreaInAreaMode = "The search area, as specified on the map, and its size in geographic latitude and longitude";

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private static enum DialogState {
        INITIAL, PEAK_NODE_SELECTED, PEAK_DEFINED, SEARCH_RUNNING, REFERENCE_POINTS_DETERMINED,
        ADDING_POINTS_TO_DATA_LAYER
    }

    /**
     * Creates a new topographic isolation finder dialog.
     *
     * @param parent                The parent component of the dialog.
     * @param elevationDataProvider The elevation data provider from which elevation
     *                              data can be obtained.
     */
    public TopographicIsolationFinderDialog(Component parent, ElevationDataProvider elevationDataProvider) {
        super(parent, "Topograhic Isolation Finder", new String[] { tr("Close") }, false, false);
        this.elevationDataProvider = elevationDataProvider;
        // Set the icon of the close button via the superclass method
        setButtonIcons("misc/close.svg");
        build();
    }

    private void build() {
        buttonSetPeak = new JButton(new SelectPeakAction());
        textFieldPeakNodeID = new JTextField(30);
        textFieldPeakNodeID.setEditable(false);
        textFieldPeakNodeID.setEnabled(false);
        textFieldPeakName = new JTextField(30);
        textFieldPeakCoord = new JTextField(30);
        textFieldPeakCoord.setEditable(false);
        textFieldPeakCoord.setEnabled(false);
        textFieldPeakEle = new JTextField(30);
        textFieldPeakEle.getDocument().addDocumentListener(new TextFieldElevationDocumentListener());
        textAreaFeedback = new JTextArea();
        textAreaFeedback.setColumns(40);
        textAreaFeedback.setRows(20);
        textAreaFeedback.setLineWrap(true);
        textAreaFeedback.setWrapStyleWord(true);
        textAreaFeedback.setEditable(false);
        DefaultCaret caret = (DefaultCaret) textAreaFeedback.getCaret();
        caret.setUpdatePolicy(DefaultCaret.ALWAYS_UPDATE);

        spinnerSearchDistance = UIFactory.createSpinner(10, 1, 10000, 1);
        spinnerSearchDistance.addChangeListener(e -> {
            if (radioSearchWithinDistance.isSelected()) {
                setSearchAreaFromSearchDistance();
            }
        });

        mapAreaChooserDialog = new SlippyMapBBoxChooserDialog(this, "Select search area on map");
        buttonOpenMapAreaChooser = new JButton(new SelectMapAreaAction());

        radioSearchWithinDistance = new JRadioButton("Search within distance", true);
        radioSearchInSpecifiedArea = new JRadioButton("Search in specified area");

        ButtonGroup searchAreaModeGroup = new ButtonGroup();
        searchAreaModeGroup.add(radioSearchWithinDistance);
        searchAreaModeGroup.add(radioSearchInSpecifiedArea);

        radioSearchWithinDistance.addActionListener(e -> {
            updateSearchModeControls(true);
            setSearchAreaFromSearchDistance();
            spinnerSearchDistance.setToolTipText(toolTipSearchDistanceInDistanceMode);
            textFieldSearchArea.setToolTipText(toolTipSearchAreaInDistanceMode);
        });
        radioSearchInSpecifiedArea.addActionListener(e -> {
            updateSearchModeControls(true);
            setSearchDistanceFromSearchArea();
            spinnerSearchDistance.setToolTipText(toolTipSearchDistanceInAreaMode);
            textFieldSearchArea.setToolTipText(toolTipSearchAreaInAreaMode);
        });

        textFieldSearchArea = new JTextField(30);
        textFieldSearchArea.setEditable(false);
        textFieldSearchArea.setEnabled(false);
        spinnerDistanceTolerance = UIFactory.createSpinner(0, 0, 999, 1);
        spinnerDeadZoneRadius = UIFactory.createSpinner(0, 0, 999, 1);

        buttonFind = new JButton(new FindAction());

        buttonStop = new JButton(new StopFindAction());

        buttonAddToDataLayer = new JButton(new AddToNewDataLayerAction());

        textFieldPeakName.setToolTipText(
                "Peak name taken from the node's name tag, if it exists. It is optional and only used for naming the data layer.");
        textFieldPeakEle.setToolTipText(
                "Peak elevation taken from the node's ele tag, if it exists. You can manually set it. Gratually increase it if a higher raster elevation at the peak location prevents finding the actual isolation.");
        radioSearchWithinDistance.setToolTipText(
                "Search the isolation reference point within a specified search radius around the peak");
        radioSearchInSpecifiedArea.setToolTipText("Search the isolation reference point within a specified map area");

        spinnerSearchDistance.setToolTipText(toolTipSearchDistanceInDistanceMode);
        textFieldSearchArea.setToolTipText(toolTipSearchDistanceInDistanceMode);
        buttonOpenMapAreaChooser.setToolTipText(
                "Specify the search area if you know roughly where the isolation reference point is located and you want to determine it exactly");

        spinnerDistanceTolerance.setToolTipText(
                "Search distance tolerance in meters. If 0, the result will be the very closest, by 1 m higher raster point. If > 0, the result may contain further points within [closest distance, closest distance + tolerance].");
        spinnerDeadZoneRadius.setToolTipText(
                "Search radius in meters around the peak within which to ignore any higher raster points. Useful if raster elevation close to the peak is greater than its actual elevation or if raster elevation of potential nearest neighbors is lower than the peak.");

        setDialogState(DialogState.INITIAL);

        JScrollPane scrollPaneFeedback = new JScrollPane(textAreaFeedback);
        // Ensure the vertical scrollbar only appears when needed
        scrollPaneFeedback.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);

        JLabel labelSection1 = new JLabel("1. Select a peak node from the data layer");
        labelSection1.setFont(labelSection1.getFont().deriveFont(Font.BOLD));
        JLabel labelSection2 = new JLabel("2. Define the search area and the search distance tolerance");
        labelSection2.setFont(labelSection2.getFont().deriveFont(Font.BOLD));
        JLabel labelSection3 = new JLabel("3. Execute the search for isolation reference points");
        labelSection3.setFont(labelSection3.getFont().deriveFont(Font.BOLD));
        JLabel labelSection4 = new JLabel("4. Search status and other messages");
        labelSection4.setFont(labelSection4.getFont().deriveFont(Font.BOLD));
        JLabel labelSection5 = new JLabel("5. Add determined isolation reference points to a new data layer");
        labelSection5.setFont(labelSection5.getFont().deriveFont(Font.BOLD));

        JPanel pnl = new JPanel(new GridBagLayout());
        GBC gc = GBC.std();

        gc.gridy = 0;
        gc.gridx = 0;
        gc.insets = new Insets(5, 5, 0, 0);

        // Row "Section 1: Select peak"
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(labelSection1, gc);

        // Row "Peak node ID"
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.NONE;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(new JLabel("Node ID:"), gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.weightx = 1.0;
        pnl.add(textFieldPeakNodeID, gc);

        gc.gridx++;
        gc.fill = GBC.NONE;
        gc.weightx = 0.0;
        pnl.add(buttonSetPeak, gc);

        // Row "Peak name"
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.NONE;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(new JLabel("Name:"), gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.weightx = 1.0;
        pnl.add(textFieldPeakName, gc);

        gc.gridx++;
        gc.fill = GBC.NONE;
        gc.weightx = 0.0;
        pnl.add(new JPanel(), gc);

        // Row "Peak coordinates"
        gc.gridy++;
        gc.gridx = 0;
        gc.weightx = 0.0;
        pnl.add(new JLabel("Coordinates:"), gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.weightx = 1.0;
        pnl.add(textFieldPeakCoord, gc);

        gc.gridx++;
        gc.fill = GBC.NONE;
        gc.weightx = 0.0;
        pnl.add(new JPanel(), gc);

        // Row "Peak elevation"
        gc.gridy++;
        gc.gridx = 0;
        gc.weightx = 0.0;
        pnl.add(new JLabel("Elevation:"), gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.weightx = 1.0;
        pnl.add(textFieldPeakEle, gc);

        gc.gridx++;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 0.0;
        pnl.add(new JLabel("m"), gc);

        // Separator before section 2
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(new JSeparator(SwingConstants.HORIZONTAL), gc);

        // Row "Section 2: Search parameters"
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(labelSection2, gc);

        // Row "Search area mode"
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        JPanel searchAreaModePanel = new JPanel();
        searchAreaModePanel.add(radioSearchWithinDistance);
        searchAreaModePanel.add(radioSearchInSpecifiedArea);
        pnl.add(searchAreaModePanel, gc);

        // Row "Search distance (km)"
        gc.gridy++;
        gc.gridx = 0;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(new JLabel("Search distance:"), gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.weightx = 1.0;
        pnl.add(spinnerSearchDistance, gc);

        gc.gridx++;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 0.0;
        pnl.add(new JLabel("km"), gc);

        // Row "Search distance (lat-lon)"
        gc.gridy++;
        gc.gridx = 0;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(new JLabel("Search area:"), gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.weightx = 1.0;
        pnl.add(textFieldSearchArea, gc);

        gc.gridx++;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 0.0;
        pnl.add(buttonOpenMapAreaChooser, gc);

        // Row "Distance tolerance"
        gc.gridy++;
        gc.gridx = 0;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(new JLabel("Distance tolerance:"), gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.weightx = 1.0;
        pnl.add(spinnerDistanceTolerance, gc);

        gc.gridx++;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 0.0;
        pnl.add(new JLabel("m"), gc);

        // Row "Dead zone"
        gc.gridy++;
        gc.gridx = 0;
        gc.gridwidth = 1;
        gc.weightx = 0.0;
        pnl.add(new JLabel("Dead zone radius:"), gc);

        gc.gridx++;
        gc.fill = GBC.HORIZONTAL;
        gc.weightx = 1.0;
        pnl.add(spinnerDeadZoneRadius, gc);

        gc.gridx++;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 0.0;
        pnl.add(new JLabel("m"), gc);

        // Separator before section 3
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(new JSeparator(SwingConstants.HORIZONTAL), gc);

        // Row "Section 3: Execute"
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(labelSection3, gc);

        // Row "Find"
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(buttonFind, gc);

        // Row "Stop"
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(buttonStop, gc);

        // Separator before section 4
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(new JSeparator(SwingConstants.HORIZONTAL), gc);

        // Row "Section 4: Status"
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(labelSection4, gc);

        // Row "Feedback"
        gc.gridy++;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        gc.weighty = 1.0;
        pnl.add(scrollPaneFeedback, gc);

        // Separator before section 5
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        gc.weighty = 0.0;
        pnl.add(new JSeparator(SwingConstants.HORIZONTAL), gc);

        // Row "Section 5: Add to layer"
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(labelSection5, gc);

        // Row "Add to layer"
        gc.gridy++;
        gc.gridx = 0;
        gc.fill = GBC.HORIZONTAL;
        gc.gridwidth = GBC.REMAINDER;
        gc.weightx = 1.0;
        pnl.add(buttonAddToDataLayer, gc);

        JScrollPane scrollPane = new JScrollPane(pnl);
        scrollPane.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        scrollPane.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);

        setContent(scrollPane, false);
    }

    private void setDialogState(DialogState state) {
        switch (state) {
        case INITIAL:
            updateSearchModeControls(true);
            buttonSetPeak.setEnabled(true);
            textFieldPeakNodeID.setText(null);
            textFieldPeakName.setText(null);
            textFieldPeakName.setEditable(false);
            textFieldPeakCoord.setText(null);
            textFieldPeakEle.setText(null);
            textFieldPeakEle.setEditable(false);
            buttonFind.setEnabled(false);
            buttonStop.setEnabled(false);
            textAreaFeedback.setText(null);
            buttonAddToDataLayer.setEnabled(false);
            peakNode = null;
            nodes = null;
            closestNodesFuture = null;
            searchBounds = null;
            break;
        case PEAK_NODE_SELECTED:
            updateSearchModeControls(true);
            buttonSetPeak.setEnabled(true);
            textFieldPeakName.setEditable(true);
            textFieldPeakEle.setEditable(true);
            buttonFind.setEnabled(false);
            buttonStop.setEnabled(false);
            textAreaFeedback.setText(null);
            buttonAddToDataLayer.setEnabled(false);
            nodes = null;
            closestNodesFuture = null;
            break;
        case PEAK_DEFINED:
            updateSearchModeControls(true);
            buttonSetPeak.setEnabled(true);
            textFieldPeakName.setEditable(true);
            textFieldPeakEle.setEditable(true);
            buttonFind.setEnabled(true);
            buttonStop.setEnabled(false);
            buttonAddToDataLayer.setEnabled(false);
            nodes = null;
            closestNodesFuture = null;
            break;
        case SEARCH_RUNNING:
            updateSearchModeControls(false);
            buttonSetPeak.setEnabled(false);
            textFieldPeakName.setEditable(false);
            textFieldPeakEle.setEditable(false);
            buttonFind.setEnabled(false);
            buttonStop.setEnabled(true);
            textAreaFeedback.setText(null);
            buttonAddToDataLayer.setEnabled(false);
            nodes = null;
            closestNodesFuture = null;
            break;
        case REFERENCE_POINTS_DETERMINED:
            updateSearchModeControls(true);
            buttonSetPeak.setEnabled(true);
            textFieldPeakName.setEditable(true);
            textFieldPeakEle.setEditable(true);
            buttonFind.setEnabled(true);
            buttonStop.setEnabled(false);
            buttonAddToDataLayer.setEnabled(true);
            break;
        case ADDING_POINTS_TO_DATA_LAYER:
            updateSearchModeControls(false);
            buttonSetPeak.setEnabled(false);
            textFieldPeakName.setEditable(false);
            textFieldPeakEle.setEditable(false);
            buttonFind.setEnabled(false);
            buttonStop.setEnabled(false);
            buttonAddToDataLayer.setEnabled(false);
            break;
        }
    }

    private void updateSearchModeControls(boolean enabled) {
        radioSearchWithinDistance.setEnabled(enabled);
        radioSearchInSpecifiedArea.setEnabled(enabled);
        spinnerSearchDistance.setEnabled(enabled && radioSearchWithinDistance.isSelected());
        buttonOpenMapAreaChooser.setEnabled(enabled && radioSearchInSpecifiedArea.isSelected() && peakNode != null);
    }

    private void setSearchAreaFromSearchDistance() {
        Node peakNode = this.peakNode;
        if (peakNode == null) {
            return;
        }
        int distanceKm = (Integer) spinnerSearchDistance.getValue();
        int distance = distanceKm * 1000; // convert from km to m
        searchDistance = distance;
        LatLon peak = peakNode.getCoor();

        LatLon north = CoordinateUtil.destination(peak, distance, 0);
        LatLon south = CoordinateUtil.destination(peak, distance, 180);
        LatLon east = CoordinateUtil.destination(peak, distance, 90);
        LatLon west = CoordinateUtil.destination(peak, distance, 270);
        double minLat = Math.max(south.lat(), -90.0);
        double minLon = Math.max(-180.0, west.lon());
        double maxLat = Math.min(north.lat(), 90.0);
        double maxLon = Math.min(180.0, east.lon());

        searchBounds = new Bounds(minLat, minLon, maxLat, maxLon);

        double latSearchSpan = Math.abs(maxLat - minLat);
        double lonSearchSpan = Math.abs(maxLon - minLon);

        textFieldSearchArea.setText(String.format(searchBounds.toShortString(coordFormat) + " (%.4f x %.4f)",
                latSearchSpan, lonSearchSpan));

        Logging.info("Elevation: Topopgrahic isolation finder: Set search area to " + searchBounds.toString()
                + " from defined search radius of " + distanceKm + " km");
    }

    private void setSearchDistanceFromSearchArea() {
        if (peakNode == null) {
            appendFeedbackLine("Cannot update search distance because peak is not defined");
            return;
        }

        if (searchBounds == null) {
            appendFeedbackLine("Cannot update search distance because search area is not defined");
            return;
        }

        LatLon peakCoord = peakNode.getCoor();

        double minLat = searchBounds.getMinLat();
        double maxLat = searchBounds.getMaxLat();
        double minLon = searchBounds.getMinLon();
        double maxLon = searchBounds.getMaxLon();

        double latSearchSpan = Math.abs(maxLat - minLat);
        double lonSearchSpan = Math.abs(maxLon - minLon);

        textFieldSearchArea.setText(String.format(searchBounds.toShortString(coordFormat) + " (%.4f x %.4f)",
                latSearchSpan, lonSearchSpan));

        double distancePeakToSouthWest = peakCoord.greatCircleDistance((ILatLon) new LatLon(minLat, minLon));
        double distancePeakToSouthEast = peakCoord.greatCircleDistance((ILatLon) new LatLon(minLat, maxLon));
        double distancePeakToNorthEast = peakCoord.greatCircleDistance((ILatLon) new LatLon(maxLat, maxLon));
        double distancePeakToNorthWest = peakCoord.greatCircleDistance((ILatLon) new LatLon(maxLat, minLon));

        double maxDistance = Math.max(distancePeakToSouthWest, distancePeakToSouthEast);
        maxDistance = Math.max(maxDistance, distancePeakToNorthEast);
        maxDistance = Math.max(maxDistance, distancePeakToNorthWest);

        searchDistance = maxDistance;
        int searchDistanceKm = (int) Math.round(searchDistance / 1000);
        spinnerSearchDistance.setValue(Integer.valueOf(searchDistanceKm));
        Logging.info("Elevation: Topopgrahic isolation finder: Set search distance to " + searchDistanceKm
                + " km from defined search area " + searchBounds.toString());
    }

    private void stopSearch() {
        Future<List<Node>> future = closestNodesFuture;
        if (future != null && !future.isDone() && !searchCancellationRequested) {
            searchCancellationRequested = true;
            Thread worker = searchThread;
            if (worker != null) {
                worker.interrupt();
            }
            buttonStop.setEnabled(false);
            appendFeedbackLine("Stopping the isolation search...");
        }
    }

    private Future<List<Node>> determineReferencePoints(LatLonEle peak, Bounds searchBounds, double searchDistance,
            double distanceTolerance, double deadZoneRadius) throws RejectedExecutionException {
        long generation = ++searchGeneration;
        Node selectedPeak = peakNode;
        searchCancellationRequested = false;
        Callable<List<Node>> task = () -> {
            searchThread = Thread.currentThread();
            TopographicIsolationFinder finder = null;
            TopographicIsolationFinder oldFinder = null;
            ElevationToolListener listener = message -> appendSearchFeedbackLine(generation, message);
            List<Node> closestNodes = null;
            DialogState completionState = DialogState.PEAK_DEFINED;
            String completionMessage = null;
            try {
                if (searchCancellationRequested) {
                    throw new InterruptedException("Isolation search canceled");
                }
                oldFinder = isolationFinder;
                finder = new TopographicIsolationFinder(elevationDataProvider, searchBounds);
                isolationFinder = finder;
                finder.addElevationToolListener(listener);
                if (oldFinder != null) {
                    // The new finder holds the tile grid before the previous finder is released.
                    TopographicIsolationFinder finderToDispose = oldFinder;
                    CompletableFuture.runAsync(() -> disposeFinder(finderToDispose));
                }
                List<LatLonEle> closestPoints = finder.determineReferencePoints(peak, searchDistance, distanceTolerance,
                        deadZoneRadius);
                if (searchCancellationRequested || Thread.currentThread().isInterrupted()) {
                    throw new InterruptedException("Isolation search canceled");
                }
                if (closestPoints == null || closestPoints.isEmpty()) {
                    return new ArrayList<>(0);
                }

                closestNodes = new ArrayList<>(closestPoints.size());
                int candidateRank = 1;
                int nCandidates = closestPoints.size();
                for (LatLonEle point : closestPoints) {
                    if (searchCancellationRequested || Thread.currentThread().isInterrupted()) {
                        throw new InterruptedException("Isolation search canceled");
                    }
                    double lat = point.lat();
                    double lon = point.lon();
                    int ele = (int) point.ele();
                    double distance = selectedPeak.getCoor().greatCircleDistance((ILatLon) point);
                    appendSearchFeedbackLine(generation, "" + lat + ", " + lon + " (" + ele + " m) -> distance = "
                            + String.format("%.2f km", distance / 1000.0));
                    Node node = new Node(point);
                    node.put("name", Integer.toString(candidateRank));
                    node.put("historic", "boundary_stone");
                    node.put("description",
                            "Isolation reference point candidate " + candidateRank + " of " + nCandidates);
                    if (candidateRank == 1) {
                        String note = "Isolation reference point, which is closest to the peak";
                        String peakName = selectedPeak.get("name");
                        if (peakName != null) {
                            note += " " + peakName;
                        }
                        node.put("note", note);
                    }
                    node.put("ele", Integer.toString(ele));
                    node.put("distance", Double.toString(distance));
                    closestNodes.add(node);
                    candidateRank++;
                }
                completionState = DialogState.REFERENCE_POINTS_DETERMINED;
            } catch (AsyncOperationException e) {
                if (searchCancellationRequested || Thread.currentThread().isInterrupted()) {
                    Thread.currentThread().interrupt();
                    completionMessage = "Isolation search canceled";
                } else {
                    completionMessage = "Search failed while determining isolation reference points: " + e.getMessage();
                    Logging.warn("Elevation: Topographic isolation search failed", e);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                completionMessage = "Isolation search canceled";
            } catch (RuntimeException e) {
                completionMessage = "Search failed while determining isolation reference points: " + e.getMessage();
                Logging.error("Elevation: Topographic isolation search failed", e);
            } finally {
                if (finder != null) {
                    if (searchCancellationRequested || Thread.currentThread().isInterrupted()) {
                        try {
                            finder.cancelPendingTileLoads();
                        } catch (RuntimeException e) {
                            completionMessage = "Failed to cancel pending elevation tile downloads: " + e.getMessage();
                            Logging.error("Elevation: Failed to cancel pending tile downloads", e);
                        }
                    }
                    try {
                        finder.removeElevationToolListener(listener);
                    } catch (RuntimeException e) {
                        completionMessage = "Failed to unregister the isolation search listener: " + e.getMessage();
                        Logging.error("Elevation: Failed to unregister the topographic isolation search listener", e);
                    }
                }
                if (searchCancellationRequested || Thread.currentThread().isInterrupted()) {
                    closestNodes = null;
                    completionState = DialogState.PEAK_DEFINED;
                    if (completionMessage == null) {
                        completionMessage = "Isolation search canceled";
                    }
                }
                searchThread = null;
                List<Node> result = closestNodes;
                DialogState resultState = completionState;
                String resultMessage = completionMessage;
                SwingUtilities.invokeLater(() -> {
                    if (disposed || generation != searchGeneration) {
                        return;
                    }
                    if (searchCancellationRequested) {
                        nodes = null;
                        if (resultMessage == null) {
                            appendFeedbackLine("Isolation search canceled");
                        } else {
                            appendFeedbackLine(resultMessage);
                        }
                        setDialogState(DialogState.PEAK_DEFINED);
                        return;
                    }
                    nodes = result;
                    if (resultMessage != null) {
                        appendFeedbackLine(resultMessage);
                    }
                    setDialogState(resultState);
                });
            }
            return closestNodes;
        };
        return executor.submit(task);
    }

    private static void disposeFinder(TopographicIsolationFinder finder) {
        try {
            finder.dispose();
        } catch (RuntimeException e) {
            Logging.error("Elevation: Failed to clean up the topographic isolation finder", e);
        }
    }

    private void appendFeedbackLine(String message) {
        if (SwingUtilities.isEventDispatchThread()) {
            if (!disposed) {
                textAreaFeedback.append(message + System.lineSeparator());
            }
        } else {
            SwingUtilities.invokeLater(() -> {
                if (!disposed) {
                    textAreaFeedback.append(message + System.lineSeparator());
                }
            });
        }
    }

    private void appendSearchFeedbackLine(long generation, String message) {
        SwingUtilities.invokeLater(() -> {
            if (!disposed && generation == searchGeneration) {
                textAreaFeedback.append(message + System.lineSeparator());
            }
        });
    }

    private static boolean isDouble(String str) {
        if (str == null || str.isEmpty()) {
            return false;
        }
        try {
            Double.parseDouble(str);
            return true;
        } catch (NumberFormatException e) {
            // The string does not contain a parsable integer
            return false;
        }
    }

    @Override
    public void dispose() {
        if (disposed) {
            return;
        }
        disposed = true;
        searchCancellationRequested = true;
        Thread worker = searchThread;
        if (worker != null) {
            worker.interrupt();
        }
        if (!executor.isShutdown()) {
            executor.execute(() -> {
                TopographicIsolationFinder finder = isolationFinder;
                isolationFinder = null;
                if (finder != null) {
                    disposeFinder(finder);
                }
                elevationDataProvider.cleanCache();
            });
            executor.shutdown();
        }
        super.dispose();
    }

    @Override
    public void status(String message) {
        appendFeedbackLine(message);
    }

    @Override
    protected void buttonAction(int buttonIndex, ActionEvent evt) {
        // Close button
        if (buttonIndex == 0) {
            dispose();
        }
    }

    private class SelectPeakAction extends JosmAction {

        private static final long serialVersionUID = 1L;

        public SelectPeakAction() {
            super("Set selected peak", "cursor/modifier/select_node.svg",
                    "Add a selected node that marks the location of the peak or hill", null, false);
        }

        @Override
        public void actionPerformed(ActionEvent event) {
            // 1. Get the active data layer
            OsmDataLayer editLayer = MainApplication.getLayerManager().getActiveDataLayer();

            if (editLayer == null) {
                // No active data layer is available
                setDialogState(DialogState.INITIAL);
                textAreaFeedback.setText("No data layer active (should not happen)");
                return;
            }

            // 2. Get the DataSet
            DataSet dataSet = editLayer.getDataSet();

            if (dataSet == null) {
                setDialogState(DialogState.INITIAL);
                textAreaFeedback.setText("Layer contains no data");
                return;
            }

            // 3. Get the overall selection
            Collection<OsmPrimitive> selection = dataSet.getSelected();

            // 4. Filter for Nodes
            List<Node> selectedNodes = new ArrayList<>();
            for (OsmPrimitive primitive : selection) {
                if (primitive instanceof Node) {
                    selectedNodes.add((Node) primitive);
                }
            }
            if (selectedNodes.size() == 0) {
                setDialogState(DialogState.INITIAL);
                textAreaFeedback.setText("No nodes selected");
                return;
            }

            if (selectedNodes.size() > 1) {
                setDialogState(DialogState.INITIAL);
                textAreaFeedback.setText("More than one node selected");
                return;
            }

            peakNode = selectedNodes.get(0);
            long nodeID = peakNode.getId();
            textFieldPeakNodeID.setText(Long.toString(nodeID));
            LatLon latLon = peakNode.getCoor();
            textFieldPeakCoord.setText(Double.toString(latLon.lat()) + ", " + Double.toString(latLon.lon()));
            String name = peakNode.get("name");
            textFieldPeakName.setText(name);
            String ele = peakNode.get("ele");
            textFieldPeakEle.setText(ele);

            // TODO: Needs to act depending on radio button selection
            setSearchAreaFromSearchDistance();
        }
    }

    private class SelectMapAreaAction extends JosmAction {

        private static final long serialVersionUID = 1L;

        public SelectMapAreaAction() {
            super("Select search area on map", "cursor/modifier/select_node.svg",
                    "Select the search area by specifying a rectangle on a map", null, false);
        }

        @Override
        public void actionPerformed(ActionEvent event) {

            if (MainApplication.isDisplayingMapView()) {
                MapView mapView = MainApplication.getMap().mapView;

                Bounds bounds;
                if (searchBounds != null) {
                    bounds = searchBounds;
                } else {
                    bounds = new Bounds(mapView.getLatLon(0, mapView.getHeight()),
                            mapView.getLatLon(mapView.getWidth(), 0));
                }
                mapAreaChooserDialog.setBoundingBox(bounds);
            }

            Bounds selectedArea = mapAreaChooserDialog.showDialogForSelection();

            // No area selected means that the user canceled the dialog
            if (selectedArea == null) {
                Logging.info(
                        "Elevation: Topopgrahic isolation finder: User closed map selection without selecting a search area from map.");
                return;
            }
            searchBounds = selectedArea;
            Logging.info("Elevation: Topopgrahic isolation finder: User selected search area " + searchBounds.toString()
                    + " from map");
            setSearchDistanceFromSearchArea();
        }
    }

    private class TextFieldElevationDocumentListener implements DocumentListener {

        // Called when text is inserted
        @Override
        public void insertUpdate(DocumentEvent e) {
            validateInput();
        }

        // Called when text is removed
        @Override
        public void removeUpdate(DocumentEvent e) {
            validateInput();
        }

        // Called when attributes change (ignored for this purpose)
        @Override
        public void changedUpdate(DocumentEvent e) {
            // Not used for plain text fields
        }

        private void validateInput() {
            String text = textFieldPeakEle.getText();
            // Enable the isolation finder if the elevation value is a double and a
            // node providing the coordinates of the peak is selected
            if (isDouble(text) && peakNode != null) {
                setDialogState(DialogState.PEAK_DEFINED);
            } else {
                setDialogState(DialogState.PEAK_NODE_SELECTED);
            }
        }
    }

    private class FindAction extends JosmAction {

        private static final long serialVersionUID = 1L;

        public FindAction() {
            super("Determine topographic isolation", "dialogs/topographic_isolation.svg", null, null, false);
        }

        @Override
        public void actionPerformed(ActionEvent event) {
            setDialogState(DialogState.SEARCH_RUNNING);

            if (peakNode == null) {
                setDialogState(DialogState.PEAK_DEFINED);
                appendFeedbackLine("Cannot execute search. Peak is not defined.");
                return;
            }

            String eleText = textFieldPeakEle.getText();
            short ele;
            try {
                ele = (short) Double.parseDouble(eleText);
            } catch (NumberFormatException e) {
                setDialogState(DialogState.PEAK_DEFINED);
                appendFeedbackLine("Cannot convert elevation to number, provided value: " + eleText);
                return;
            }

            // Search within user-defined distance around peak
            if (radioSearchWithinDistance.isSelected()) {
                appendFeedbackLine("Searching within defined distance radius around peak");
                // TODO: Should already have been done
                setSearchAreaFromSearchDistance();
            }
            // Search within user-defined search area
            else if (radioSearchInSpecifiedArea.isSelected()) {
                appendFeedbackLine("Searching in defined search area");
                setSearchDistanceFromSearchArea();
            } else {
                // Illegal state
                setDialogState(DialogState.PEAK_DEFINED);
                appendFeedbackLine("Illegal search mode state: \"" + radioSearchWithinDistance.getText() + "\" nor \" "
                        + radioSearchInSpecifiedArea.getText() + "\" selected");
                return;
            }

            appendFeedbackLine("Determination of elevation reference points for peak:");
            String peakNodeID = textFieldPeakNodeID.getText();
            appendFeedbackLine("Node ID: " + peakNodeID);
            String peakName = textFieldPeakName.getText();
            if (!peakName.isBlank()) {
                appendFeedbackLine("Name: " + peakName);
            }
            String peakCoord = textFieldPeakCoord.getText();
            appendFeedbackLine("Coordinates: " + peakCoord);
            appendFeedbackLine("Elevation: " + ele + " m");

            appendFeedbackLine("Search bounds: " + searchBounds.toShortString(coordFormat));
            Dimension gridDimension = LatLonElevationTileGrid.getGridDimension(searchBounds);
            appendFeedbackLine("Elevation tile grid (lat x lon): " + gridDimension.height + " x " + gridDimension.width
                    + " = " + (gridDimension.height * gridDimension.width) + " tiles");
            appendFeedbackLine(String.format("Maximum search distance: %.1f km", searchDistance / 1000));

            LatLonEle peak = new LatLonEle(peakNode.getCoor(), ele);
            int distanceTolerance = (Integer) spinnerDistanceTolerance.getValue();
            int deadZoneRadius = (Integer) spinnerDeadZoneRadius.getValue();
            try {
                closestNodesFuture = determineReferencePoints(peak, searchBounds, searchDistance, distanceTolerance,
                        deadZoneRadius);
            } catch (RejectedExecutionException e) {
                appendFeedbackLine("Determination of closest points aborted");
            }
        }
    }

    private class StopFindAction extends JosmAction {

        private static final long serialVersionUID = 1L;

        public StopFindAction() {
            super("Stop find task", "cancel", null, null, false);
        }

        @Override
        public void actionPerformed(ActionEvent event) {
            stopSearch();
        }
    }

    private class AddToNewDataLayerAction extends JosmAction {

        private static final long serialVersionUID = 1L;

        public AddToNewDataLayerAction() {
            super("Add to new data layer", "addnode.svg",
                    "Add the determined isolation reference points and a copy of the peak node to a new OSM data layer",
                    null, false);
        }

        @Override
        public void actionPerformed(ActionEvent event) {
            setDialogState(DialogState.ADDING_POINTS_TO_DATA_LAYER);

            if (nodes == null) {
                setDialogState(DialogState.PEAK_DEFINED);
                textAreaFeedback.setText("No nodes available to add them to the data layer (should not happen)");
                return;
            }

            DataSet ds = new DataSet();
            ds.addPrimitive(new Node(peakNode));
            for (Node node : nodes) {
                ds.addPrimitive(new Node(node));
            }
            // Add a rectangular way to indicate the search bounds
            OsmPrimitiveUtil.addBoundsToDataSet(ds, searchBounds, "Search bounds");
            String layerName = "Isolation reference points";
            String peakName = textFieldPeakName.getText();
            if (peakName != null && !peakName.isBlank()) {
                layerName += " of " + peakName;
            }
            OsmDataLayer dataLayer = new OsmDataLayer(ds, layerName, null);
            MainApplication.getLayerManager().addLayer(dataLayer);
            MainApplication.getLayerManager().setActiveLayer(dataLayer);

            ds.setSelected(ds.getNodes());

            MapFrame mapFrame = MainApplication.getMap();
            if (mapFrame != null) {
                MapView mapView = mapFrame.mapView;
                double minLat = Double.MAX_VALUE;
                double minLon = Double.MAX_VALUE;
                double maxLat = Double.MIN_VALUE;
                double maxLon = Double.MIN_VALUE;
                for (Node node : ds.getNodes()) {
                    double lat = node.getCoor().lat();
                    double lon = node.getCoor().lon();
                    minLat = Math.min(minLat, lat);
                    minLon = Math.min(minLon, lon);
                    maxLat = Math.max(maxLat, lat);
                    maxLon = Math.max(maxLon, lon);
                }
                if (minLat == Double.MAX_VALUE) {
                    setDialogState(DialogState.PEAK_DEFINED);
                    textAreaFeedback
                            .setText("Could not determine the bounds containing the nodes. This should not happen.");
                    return;
                }
                // Increase the size of the bounds by 2 %
                // Prevents points being located at the edges of the map
                double extraSpaceLat = (maxLat - minLat) * 0.01;
                double extraSpaceLon = (maxLon - minLon) * 0.01;
                minLat = Math.max(minLat - extraSpaceLat, -90);
                minLon = Math.max(minLon - extraSpaceLon, 0);
                maxLat = Math.min(maxLat + extraSpaceLat, 90);
                maxLon = Math.min(maxLon + extraSpaceLon, 180);
                Bounds bounds = new Bounds(minLat, minLon, maxLat, maxLon);
                mapView.zoomTo(bounds);
            }

            setDialogState(DialogState.REFERENCE_POINTS_DETERMINED);
        }
    }
}
