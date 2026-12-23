package hhtznr.josm.plugins.elevation.gui.layers;

import static org.openstreetmap.josm.tools.I18n.tr;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.swing.Action;
import javax.swing.ButtonGroup;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;

import org.geotools.geometry.jts.ReferencedEnvelope;
import org.openstreetmap.josm.data.Bounds;
import org.openstreetmap.josm.data.coor.LatLon;
import org.openstreetmap.josm.data.osm.visitor.BoundingXYVisitor;
import org.openstreetmap.josm.gui.ExtendedDialog;
import org.openstreetmap.josm.gui.MainApplication;
import org.openstreetmap.josm.gui.MapView;
import org.openstreetmap.josm.gui.dialogs.LayerListDialog;
import org.openstreetmap.josm.gui.layer.Layer;
import org.openstreetmap.josm.gui.layer.LayerPositionStrategy;
import org.openstreetmap.josm.gui.layer.MapViewGraphics;
import org.openstreetmap.josm.tools.ImageProvider;
import org.openstreetmap.josm.tools.Logging;

import hhtznr.josm.plugins.elevation.data.ElevationDataProvider;
import hhtznr.josm.plugins.elevation.data.GeoTiffElevationDataProviderListener;
import hhtznr.josm.plugins.elevation.data.geotiff.GeoTiffIndex;
import hhtznr.josm.plugins.elevation.data.geotiff.GeoTiffRecord;
import hhtznr.josm.plugins.elevation.gui.actions.GeoTiffSyncIndexFromDiskAction;
import hhtznr.josm.plugins.elevation.util.DrawUtils.NonOverlappingTextRenderer;
import hhtznr.josm.plugins.elevation.util.FileUtils;

/**
 * This class implements a JOSM map layer which indicates the position of all
 * GeoTIFF images within a specified directory by drawing the envelopes (bounds)
 * and names of the GeoTIFF files at the appropriate locations onto the map. If
 * activated, the layer recognizes and highlights a GeoTIFF envelope if the
 * mouse moves over it. By performing a double-click within an envelope, the
 * corresponding GeoTIFF data is loaded to a new {@link GeoTiffElevationLayer}.
 * If multiple envelopes overlap at the pointer position, the user can select
 * which GeoTIFF to open. If the layer already exists, but is currently hidden,
 * it is set visible.
 *
 * @author Harald Hetzner
 */
public class GeoTiffEnvelopeLayer extends Layer implements GeoTiffElevationDataProviderListener {

    private static final Color ENVELOPE_COLOR = Color.BLUE;
    private static final Color HOVERED_ENVELOPE_COLOR = Color.RED;

    private final ElevationDataProvider elevationDataProvider;
    private final GeoTiffIndex index;
    private AtomicBoolean geoTiffIndexUpdated = new AtomicBoolean(false);

    private Bounds previousMapBounds = null;
    private List<GeoTiffRecord> geoTiffRecords = null;
    // The GeoTIFF records whose envelopes contain the current mouse position
    private List<GeoTiffRecord> hoveredGeoTiffRecords = new ArrayList<>();
    private final Object geoTiffRecordsLock = new Object();

    /**
     * Creates a new GeoTIFF envelope layer which indicates the position of
     * available GeoTIFF images on the map.
     *
     * @param elevationDataProvider The elevation data provider, which provides
     *                              access to the {@link GeoTiffIndex} for finding
     *                              GeoTIFF images on the map view.
     */
    public GeoTiffEnvelopeLayer(ElevationDataProvider elevationDataProvider) {
        super("GeoTIFF Overview Layer");
        this.elevationDataProvider = elevationDataProvider;
        this.elevationDataProvider.addGeoTiffElevationDataProviderListener(this);
        this.index = this.elevationDataProvider.getGeoTiffIndex();
    }

    @Override
    public void paint(Graphics2D g, MapView mapView, Bounds mapBounds) {
        if (previousMapBounds == null || !previousMapBounds.equals(mapBounds)
                || geoTiffIndexUpdated.compareAndSet(true, false)) {

            List<GeoTiffRecord> records = index.query(mapBounds);
            synchronized (geoTiffRecordsLock) {
                geoTiffRecords = records;
                hoveredGeoTiffRecords = new ArrayList<>();
            }
            previousMapBounds = mapBounds;
        }
        synchronized (geoTiffRecordsLock) {
            if (geoTiffRecords != null) {
                NonOverlappingTextRenderer textRenderer = new NonOverlappingTextRenderer();
                Color envelopeColor;
                for (GeoTiffRecord record : geoTiffRecords) {
                    Layer activeLayer = MainApplication.getLayerManager().getActiveLayer();
                    if (this.equals(activeLayer) && hoveredGeoTiffRecords.contains(record)) {
                        envelopeColor = HOVERED_ENVELOPE_COLOR;
                    } else {
                        envelopeColor = ENVELOPE_COLOR;
                    }

                    drawEnvelope(g, mapView, record, envelopeColor, textRenderer);
                }
            }
        }
    }

    private static void drawEnvelope(Graphics2D g, MapView mapView, GeoTiffRecord geoTiffRecord, Color envelopeColor,
            NonOverlappingTextRenderer textRenderer) {
        ReferencedEnvelope envelope = geoTiffRecord.getReferencedEnvelope();

        Point northWest = mapView.getPoint(new LatLon(envelope.getMaxY(), envelope.getMinX()));
        Point northEast = mapView.getPoint(new LatLon(envelope.getMaxY(), envelope.getMaxX()));
        Point southEast = mapView.getPoint(new LatLon(envelope.getMinY(), envelope.getMaxX()));
        Point southWest = mapView.getPoint(new LatLon(envelope.getMinY(), envelope.getMinX()));

        Path2D outline = new Path2D.Double();
        outline.moveTo(northWest.x, northWest.y);
        outline.lineTo(northEast.x, northEast.y);
        outline.lineTo(southEast.x, southEast.y);
        outline.lineTo(southWest.x, southWest.y);
        outline.closePath();

        Rectangle outlineBounds = outline.getBounds();
        int x = outlineBounds.x;
        int y = outlineBounds.y;

        String name = FileUtils.getFileNameWithoutExtension(geoTiffRecord.getAbsolutePath(), ".tif", ",tiff");
        int fontSize = 12;
        Font font = g.getFont().deriveFont(Font.BOLD, fontSize);

        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        // Draw stroke
        g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(Color.WHITE);
        g.draw(outline);
        g.setStroke(new BasicStroke(1.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(envelopeColor);
        g.draw(outline);

        // Draw text
        g.setFont(font);
        textRenderer.drawTextSafely(g, x + 4, y + fontSize / 2 + 2, envelopeColor, Color.WHITE, name);
    }

    @Override
    public Icon getIcon() {
        return ImageProvider.get("layers", "elevation_geotiff_overview.svg");
    }

    @Override
    public Object getInfoComponent() {
        return null;
    }

    @Override
    public Action[] getMenuEntries() {
        Action[] actions = new Action[5];
        actions[0] = LayerListDialog.getInstance().createActivateLayerAction(this);
        actions[1] = LayerListDialog.getInstance().createShowHideLayerAction();
        actions[2] = LayerListDialog.getInstance().createDeleteLayerAction();
        actions[3] = SeparatorLayerAction.INSTANCE;
        actions[4] = new GeoTiffSyncIndexFromDiskAction(elevationDataProvider.getGeoTiffIndex());
        return actions;
    }

    @Override
    public String getToolTipText() {
        return null;
    }

    @Override
    public boolean isMergable(Layer layer) {
        return false;
    }

    @Override
    public void mergeFrom(Layer layer) {
    }

    @Override
    public void visitBoundingBox(BoundingXYVisitor v) {
    }

    @Override
    public synchronized void destroy() {
        elevationDataProvider.removeGeoTiffElevationDataProviderListener(this);
        super.destroy();
    }

    @Override
    public LayerPositionStrategy getDefaultLayerPosition() {
        return LayerPositionStrategy.AFTER_LAST_DATA_LAYER;
    }

    /**
     * Initiates a repaint of the layer by invalidating it and requesting a repaint
     * of the map view if the layer is currently visible. If it is not visible, it
     * will be painted in its current configuration as soon as it becomes visible.
     */
    public void triggerRepaint() {
        invalidate();
        if (isVisible()) {
            MainApplication.getMap().mapView.repaint();
        }
    }

    private void addGeoTiffElevationLayerIfNotExists(GeoTiffRecord record) {
        Path path = record.getAbsolutePath();
        String layerName = GeoTiffElevationLayer.deriveLayerName(path);
        GeoTiffElevationLayer layer = GeoTiffElevationLayer.getGeoTiffLayer(layerName);
        // If a layer by the name exists, set this layer visible instead
        if (layer != null) {
            layer.setVisible(true);
            layer.acquireLayerAdjustmentDialog();

            Logging.info("Elevation: Not adding GeoTIFF layer for '" + path.toAbsolutePath().toString()
                    + "' because a GeoTiFFLayer with the same name already exists");
            return;
        }
        GeoTiffElevationLayer.addGeoTiffElevationLayer(path, false);
    }

    @Override
    public LayerPainter attachToMapView(MapViewEvent event) {
        MapView mapView = event.getMapView();
        LayerPainter delegate = super.attachToMapView(event);

        MouseAdapter mouseListener = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                int x = e.getX();
                int y = e.getY();
                LatLon latLon = mapView.getLatLon(x, y);
                synchronized (geoTiffRecordsLock) {
                    if (geoTiffRecords == null) {
                        return;
                    }
                    List<GeoTiffRecord> currentHoveredRecords = new ArrayList<>();
                    for (GeoTiffRecord record : geoTiffRecords) {
                        ReferencedEnvelope envelope = record.getReferencedEnvelope();

                        // Add records whose envelopes contain the mouse position
                        if (envelope.contains(latLon.lon(), latLon.lat())) {
                            currentHoveredRecords.add(record);
                        }
                    }
                    if (!currentHoveredRecords.equals(hoveredGeoTiffRecords)) {
                        hoveredGeoTiffRecords = currentHoveredRecords;
                        triggerRepaint();
                    }
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                mouseMoved(e);
            }

            @Override
            public void mouseExited(MouseEvent e) {
                synchronized (geoTiffRecordsLock) {
                    if (!hoveredGeoTiffRecords.isEmpty()) {
                        hoveredGeoTiffRecords = new ArrayList<>();
                        triggerRepaint();
                    }
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                // Double-click of (commonly left) mouse button 1
                if (e.getButton() == MouseEvent.BUTTON1 && e.getClickCount() == 2) {
                    List<GeoTiffRecord> records;
                    synchronized (geoTiffRecordsLock) {
                        records = new ArrayList<>(hoveredGeoTiffRecords);
                    }
                    if (records.isEmpty()) {
                        return;
                    }
                    if (records.size() == 1) {
                        addGeoTiffElevationLayerIfNotExists(records.get(0));
                        return;
                    }

                    GeoTiffRecordSelectionDialog selectionDialog = new GeoTiffRecordSelectionDialog(records);
                    selectionDialog.showDialog();
                    GeoTiffRecord selectedRecord = selectionDialog.getSelectedRecord();
                    if (selectedRecord != null) {
                        addGeoTiffElevationLayerIfNotExists(selectedRecord);
                    }
                }
            }
        };

        mapView.addMouseMotionListener(mouseListener);
        mapView.addMouseListener(mouseListener);

        return new LayerPainter() {
            @Override
            public void paint(MapViewGraphics graphics) {
                delegate.paint(graphics);
            }

            @Override
            public void detachFromMapView(MapViewEvent detachEvent) {
                mapView.removeMouseMotionListener(mouseListener);
                mapView.removeMouseListener(mouseListener);
                delegate.detachFromMapView(detachEvent);
            }
        };
    }

    @Override
    public void geoTiffIndexUpdated() {
        geoTiffIndexUpdated.getAndSet(true);
        triggerRepaint();
    }

    private static class GeoTiffRecordSelectionDialog extends ExtendedDialog {
        private static final long serialVersionUID = 1L;

        private final List<GeoTiffRecord> records;
        private final List<JRadioButton> recordButtons = new ArrayList<>();
        private GeoTiffRecord selectedRecord = null;

        public GeoTiffRecordSelectionDialog(List<GeoTiffRecord> records) {
            super(MainApplication.getMainFrame(), tr("Select GeoTIFF to open"),
                    new String[] { tr("Open"), tr("Cancel") });

            this.records = new ArrayList<>(records);

            JPanel recordPanel = new JPanel();
            recordPanel.setLayout(new BoxLayout(recordPanel, BoxLayout.Y_AXIS));

            ButtonGroup recordGroup = new ButtonGroup();
            for (int i = 0; i < this.records.size(); i++) {
                GeoTiffRecord record = this.records.get(i);
                JRadioButton recordButton = new JRadioButton(record.getAbsolutePath().toString(), i == 0);
                recordButtons.add(recordButton);
                recordGroup.add(recordButton);
                recordPanel.add(recordButton);
            }

            JScrollPane scrollPane = new JScrollPane(recordPanel);
            scrollPane.setPreferredSize(new Dimension(1024, 240));
            setContent(scrollPane, false);
        }

        @Override
        protected void buttonAction(int buttonIndex, ActionEvent evt) {
            if (buttonIndex == 0) {
                for (int i = 0; i < recordButtons.size(); i++) {
                    if (recordButtons.get(i).isSelected()) {
                        selectedRecord = records.get(i);
                        break;
                    }
                }
            }
            dispose();
        }

        public GeoTiffRecord getSelectedRecord() {
            return selectedRecord;
        }
    }
}
