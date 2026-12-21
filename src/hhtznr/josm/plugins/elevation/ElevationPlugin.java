package hhtznr.josm.plugins.elevation;

import java.awt.Color;
import java.io.IOException;
import java.net.PasswordAuthentication;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.openstreetmap.josm.gui.MainApplication;
import org.openstreetmap.josm.gui.MainMenu;
import org.openstreetmap.josm.gui.MapFrame;
import org.openstreetmap.josm.gui.layer.Layer;
import org.openstreetmap.josm.gui.layer.LayerManager.LayerAddEvent;
import org.openstreetmap.josm.gui.layer.LayerManager.LayerChangeListener;
import org.openstreetmap.josm.gui.layer.LayerManager.LayerOrderChangeEvent;
import org.openstreetmap.josm.gui.layer.LayerManager.LayerRemoveEvent;
import org.openstreetmap.josm.gui.layer.MainLayerManager.ActiveLayerChangeEvent;
import org.openstreetmap.josm.gui.layer.MainLayerManager.ActiveLayerChangeListener;
import org.openstreetmap.josm.gui.layer.OsmDataLayer;
import org.openstreetmap.josm.gui.preferences.PreferenceSetting;
import org.openstreetmap.josm.plugins.Plugin;
import org.openstreetmap.josm.plugins.PluginInformation;
import org.openstreetmap.josm.tools.Logging;

import hhtznr.josm.plugins.elevation.concurrent.AsyncOperationException;
import hhtznr.josm.plugins.elevation.concurrent.ParallelExecutorService;
import hhtznr.josm.plugins.elevation.data.ElevationDataProvider;
import hhtznr.josm.plugins.elevation.data.ElevationDataSource;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationGridTile;
import hhtznr.josm.plugins.elevation.gui.actions.AddGeoTiffEnvelopeLayerAction;
import hhtznr.josm.plugins.elevation.gui.actions.AddGlobalElevationLayerAction;
import hhtznr.josm.plugins.elevation.gui.actions.GeoTiffSyncIndexFromDiskAction;
import hhtznr.josm.plugins.elevation.gui.actions.KeyColFinderAction;
import hhtznr.josm.plugins.elevation.gui.actions.OpenGeoTiffAction;
import hhtznr.josm.plugins.elevation.gui.actions.SetNodeElevationAction;
import hhtznr.josm.plugins.elevation.gui.actions.SetPeakProminenceAction;
import hhtznr.josm.plugins.elevation.gui.components.ElevationTabPreferenceSetting;
import hhtznr.josm.plugins.elevation.gui.components.LocalElevationLabel;
import hhtznr.josm.plugins.elevation.gui.dialogs.CopernicusDtedFileDownloadErrorDialog;
import hhtznr.josm.plugins.elevation.gui.dialogs.SrtmFileDownloadErrorDialog;
import hhtznr.josm.plugins.elevation.gui.dialogs.TopographicIsolationFinderAction;
import hhtznr.josm.plugins.elevation.gui.layers.GeoTiffElevationLayer;
import hhtznr.josm.plugins.elevation.gui.layers.GeoTiffEnvelopeLayer;
import hhtznr.josm.plugins.elevation.gui.layers.GlobalElevationLayer;
import hhtznr.josm.plugins.elevation.gui.layers.MapViewElevationDataConsumer;
import hhtznr.josm.plugins.elevation.io.CopernicusDtedDownloader;
import hhtznr.josm.plugins.elevation.io.EarthdataSrtmFileDownloader;
import hhtznr.josm.plugins.elevation.util.Coloring;

/**
 * Plugin class for displaying and visualizing elevation data.
 *
 * @author Harald Hetzner
 */
public class ElevationPlugin extends Plugin implements LayerChangeListener, ActiveLayerChangeListener {

    private ElevationTabPreferenceSetting tabPreferenceSetting = null;

    private final ElevationDataProvider elevationDataProvider;
    private CopernicusDtedFileDownloadErrorDialog copernicusDtedFileDownloadErrorDialog = null;
    private SrtmFileDownloadErrorDialog srtmFileDownloadErrorDialog = null;

    private LocalElevationLabel localElevationLabel = null;
    private static MapViewElevationDataConsumer mapViewElevationDataConsumer = null;

    private final OpenGeoTiffAction openGeoTiffAction;
    private final GeoTiffSyncIndexFromDiskAction geoTiffSyncIndexAction;
    private final AddGlobalElevationLayerAction addElevationLayerAction;
    private final AddGeoTiffEnvelopeLayerAction addGeoTiffEnvelopeLayerAction;
    private final TopographicIsolationFinderAction isolationFinderAction;
    private final KeyColFinderAction keyColFinderAction;

    private final Object elevationLayerLock = new Object();
    private GlobalElevationLayer elevationLayer = null;
    private final Object geoTiffEnvelopeLayerLock = new Object();

    private GeoTiffEnvelopeLayer geoTiffEnvelopeLayer = null;
    private final SetNodeElevationAction setNodeElevationAction;
    private final SetPeakProminenceAction setPeakProminenceAction;

    private static final ParallelExecutorService PARALLEL_EXECUTOR_SERVICE = new ParallelExecutorService();

    private static final ExecutorService SERIAL_FILE_READ_EXECUTOR_SERVICE = Executors.newFixedThreadPool(1);

    /**
     * Initializes the plugin.
     *
     * @param info Context information about the plugin.
     */
    public ElevationPlugin(PluginInformation info) {
        super(info);
        Migration.migrateSRTMDirectory();
        Migration.removeElevationEnabledPreference();
        Migration.migrateSrtmTypePreference();

        createElevationDataDirectories();

        elevationDataProvider = new ElevationDataProvider();
        reconfigureElevationDataProvider();

        geoTiffSyncIndexAction = new GeoTiffSyncIndexFromDiskAction(elevationDataProvider.getGeoTiffIndex());
        MainMenu.add(MainApplication.getMenu().fileMenu, geoTiffSyncIndexAction, MainMenu.WINDOW_MENU_GROUP.ALWAYS);
        geoTiffSyncIndexAction.setEnabled(false);

        openGeoTiffAction = new OpenGeoTiffAction();
        openGeoTiffAction.setEnabled(false);
        MainMenu.add(MainApplication.getMenu().fileMenu, openGeoTiffAction, MainMenu.WINDOW_MENU_GROUP.ALWAYS);

        addElevationLayerAction = new AddGlobalElevationLayerAction(this);
        addElevationLayerAction.setEnabled(false);
        MainMenu.add(MainApplication.getMenu().imagerySubMenu, addElevationLayerAction,
                MainMenu.WINDOW_MENU_GROUP.ALWAYS);

        addGeoTiffEnvelopeLayerAction = new AddGeoTiffEnvelopeLayerAction(this);
        addGeoTiffEnvelopeLayerAction.setEnabled(false);
        MainMenu.add(MainApplication.getMenu().imagerySubMenu, addGeoTiffEnvelopeLayerAction,
                MainMenu.WINDOW_MENU_GROUP.ALWAYS);

        // Register shutdown thread to save cached GeoTIFF envelopes upon JOSM shutdown
        Runtime.getRuntime().addShutdownHook(new Thread("elevation-shutdown") {
            @Override
            public void run() {
                try {
                    elevationDataProvider.getGeoTiffIndex().saveGeoTiffRecordsToCacheFile();
                } catch (IOException e) {
                    System.err.println("Elevation: Could not save the cached GeoTIFF envelopes to '"
                            + elevationDataProvider.getGeoTiffIndex().getCacheFilePath().toString() + "': "
                            + e.toString());
                }
            }
        });

        isolationFinderAction = new TopographicIsolationFinderAction(this);
        isolationFinderAction.setEnabled(false);
        MainMenu.add(MainApplication.getMenu().moreToolsMenu, isolationFinderAction, MainMenu.WINDOW_MENU_GROUP.ALWAYS);

        keyColFinderAction = new KeyColFinderAction(this);
        keyColFinderAction.setEnabled(false);
        MainMenu.add(MainApplication.getMenu().moreToolsMenu, keyColFinderAction, MainMenu.WINDOW_MENU_GROUP.ALWAYS);

        setNodeElevationAction = new SetNodeElevationAction(elevationDataProvider);
        setNodeElevationAction.setEnabled(false);

        setPeakProminenceAction = new SetPeakProminenceAction(elevationDataProvider);
        setPeakProminenceAction.setEnabled(false);
        if (MainApplication.getToolbar() != null) {
            MainApplication.getToolbar().register(setNodeElevationAction);
            MainApplication.getToolbar().register(setPeakProminenceAction);
        }

        MainApplication.getLayerManager().addLayerChangeListener(this);
        MainApplication.getLayerManager().addActiveLayerChangeListener(this);
        Logging.info("Elevation: Plugin initialized");
    }

    private static void createElevationDataDirectories() {
        List<ElevationDataSource> elevationDataSources = new ArrayList<>();
        elevationDataSources.addAll(ElevationPreferences.ELEVATION_DATA_SOURCES_ARC_SECOND_1);
        elevationDataSources.addAll(ElevationPreferences.ELEVATION_DATA_SOURCES_ARC_SECOND_3);
        for (ElevationDataSource elevationDataSource : elevationDataSources) {
            if (!Files.exists(elevationDataSource.getDataDirectory())) {
                Path path = elevationDataSource.getDataDirectory();
                // May throw IOException
                try {
                    Files.createDirectories(path);
                    Logging.info("Elevation: Created elevation data directory '"
                            + elevationDataSource.getDataDirectory().toString() + "'");
                } catch (IOException e) {
                    Logging.error("Elevation: I/O exception attempting to create elevation data directory '"
                            + path.toString() + "'");
                    continue;
                }
            }
        }
    }

    /**
     * Returns the common parallel executor service of this plugin.
     *
     * @return The parallel executor service for execution of tasks in parallel
     *         threads.
     */
    public static ParallelExecutorService getParallelExecutor() {
        return PARALLEL_EXECUTOR_SERVICE;
    }

    /**
     * Returns the common serial file read executor service of this plugin. The
     * executor processes one file read at a time.
     *
     * @return The serial file read executor service for execution of file read
     *         threads.
     */
    public static ExecutorService getSerialFileReadExecutor() {
        return SERIAL_FILE_READ_EXECUTOR_SERVICE;
    }

    /**
     * Returns the elevation layer.
     *
     * @return The elevation layer which displays contour lines and hillshade.
     */
    public GlobalElevationLayer getElevationLayer() {
        return elevationLayer;
    }

    private void removeElevationLayer() {
        synchronized (elevationLayerLock) {
            if (elevationLayer != null) {
                if (MainApplication.getLayerManager().containsLayer(elevationLayer)) {
                    MainApplication.getLayerManager().removeLayer(elevationLayer);
                }
                elevationLayer = null;
            }
        }
    }

    private void removeGeoTiffEnvelopeLayer() {
        synchronized (geoTiffEnvelopeLayerLock) {
            if (geoTiffEnvelopeLayer != null) {
                if (MainApplication.getLayerManager().containsLayer(geoTiffEnvelopeLayer)) {
                    MainApplication.getLayerManager().removeLayer(geoTiffEnvelopeLayer);
                }
                geoTiffEnvelopeLayer = null;
            }
        }
    }

    /**
     * Returns whether the elevation layer is enabled. We can deduce that the
     * elevation layer is enabled, if it is not {@code null}.
     *
     * @return {@code true} if the elevation layer is enabled, {@code false}
     *         otherwise.
     */
    public boolean isElevationLayerEnabled() {
        synchronized (elevationLayerLock) {
            return elevationLayer != null;
        }
    }

    /**
     * Returns whether the GeoTIFF envelope layer is enabled. We can deduce that the
     * GeoTIFF envelope layer is enabled, if it is not {@code null}.
     *
     * @return {@code true} if the GeoTIFF envelope layer is enabled, {@code false}
     *         otherwise.
     */
    public boolean isGeoTiffEnvelopeLayerEnabled() {
        synchronized (geoTiffEnvelopeLayerLock) {
            return geoTiffEnvelopeLayer != null;
        }
    }

    /**
     * Returns the elevation data provider used by this plugin to download, read,
     * store and serve elevation data.
     *
     * @return The elevation data provider of this plugin.
     */
    public ElevationDataProvider getElevationDataProvider() {
        return elevationDataProvider;
    }

    /**
     * Called after Main.mapFrame is initialized. (After the first data is loaded).
     * You can use this callback to tweak the newFrame to your needs, as example
     * install an alternative Painter.
     */
    @Override
    public void mapFrameInitialized(MapFrame oldFrame, MapFrame newFrame) {
        if (newFrame == null) {
            if (mapViewElevationDataConsumer != null) {
                mapViewElevationDataConsumer.dispose();
                mapViewElevationDataConsumer = null;
            }
            openGeoTiffAction.setEnabled(false);
        } else {
            if (mapViewElevationDataConsumer == null) {
                double renderingLimit = ElevationPreferences.getGlobalElevationLayerRenderingLimit();
                try {
                    mapViewElevationDataConsumer = elevationDataProvider.getMapViewElevationDataConsumer(newFrame,
                            renderingLimit);
                } catch (AsyncOperationException e) {
                    mapViewElevationDataConsumer = null;
                }
            }
            mapViewElevationDataConsumer.addToMapFrame(newFrame);
            openGeoTiffAction.setEnabled(true);
        }

        addLocalElevationLabel(newFrame);
        // newFrame is null if the map was active and the last layer is closed
        if (newFrame != null) {
            setGlobalElevationLayerEnabled(ElevationPreferences.getGlobalElevationLayerEnabled());
            setGeoTiffEnvelopeLayerEnabled(ElevationPreferences.getGeoTiffEnvelopeLayerEnabled(), false);
        }
    }

    /**
     * Called in the preferences dialog to create a preferences page for the plugin,
     * if any available.
     *
     * @return The preferences page.
     */
    @Override
    public PreferenceSetting getPreferenceSetting() {
        if (tabPreferenceSetting == null) {
            tabPreferenceSetting = new ElevationTabPreferenceSetting(this);
        }
        return tabPreferenceSetting;
    }

    /**
     * Reconfigures this plugin's elevation data provider based on the preferences.
     */
    public void reconfigureElevationDataProvider() {
        // Spatial resolution of elevation data files to read and download
        LatLonElevationGridTile.SpatialResolution resolution = ElevationPreferences.getSpatialResolution();
        // Elevation interpolation method
        LatLonElevationGridTile.Interpolation elevationInterpolation = ElevationPreferences.getElevationInterpolation();
        // Maximum size of the SRTM tile cache
        int cacheSizeLimit = ElevationPreferences.getElevationTileCacheSizeLimit();

        // Configure the elevation data provider
        // Setting the spatial resolution also sets the appropriate data sources and
        // flushes the cache
        if (elevationDataProvider.setSpatialResolution(resolution)) {
            // Renew or delete the map view elevation data consumer
            MapFrame mapFrame = MainApplication.getMap();
            if (mapFrame != null) {
                double renderingLimit = ElevationPreferences.getGlobalElevationLayerRenderingLimit();
                try {
                    mapViewElevationDataConsumer = elevationDataProvider.getMapViewElevationDataConsumer(mapFrame,
                            renderingLimit);
                } catch (AsyncOperationException e) {
                    mapViewElevationDataConsumer = null;
                }
            } else {
                mapViewElevationDataConsumer = null;
            }
        }
        elevationDataProvider.setElevationInterpolation(elevationInterpolation);
        elevationDataProvider.setCacheSizeLimit(cacheSizeLimit);

        // Auto-download of DTED files from Copernicus Data Space Ecosystem
        boolean copernicusAutoDownloadEnabled = ElevationPreferences.getCopernicusAutoDownloadEnabled();
        if (copernicusAutoDownloadEnabled) {
            PasswordAuthentication passwordAuth = ElevationPreferences.lookupCopernicusCredentials();
            if (passwordAuth == null || passwordAuth.getUserName().isBlank() || passwordAuth.getPassword().length < 1) {
                Logging.warn(
                        "Elevation: Auto-downloading of DTED files from Copernicus Data Space Ecosystem (CDSE) is enabled in preferences, but CDSE credentials are not properly set up.");
                // Not enabling Copernicus auto-download because it will technically not work
                copernicusAutoDownloadEnabled = false;
            } else {
                CopernicusDtedDownloader.getInstance().setCredentials(passwordAuth);
            }
        }
        if (copernicusAutoDownloadEnabled) {
            if (copernicusDtedFileDownloadErrorDialog == null) {
                copernicusDtedFileDownloadErrorDialog = new CopernicusDtedFileDownloadErrorDialog(
                        CopernicusDtedDownloader.getInstance());
            }
        } else if (copernicusDtedFileDownloadErrorDialog != null) {
            EarthdataSrtmFileDownloader.getInstance().removeDownloadListener(copernicusDtedFileDownloadErrorDialog);
            copernicusDtedFileDownloadErrorDialog = null;
        }
        ElevationPreferences.ELEVATION_DATA_SOURCE_COPERNICUS_DTED_GLO_30
                .setAutoDownloadEnabled(copernicusAutoDownloadEnabled);
        ElevationPreferences.ELEVATION_DATA_SOURCE_COPERNICUS_DTED_GLO_90
                .setAutoDownloadEnabled(copernicusAutoDownloadEnabled);
        if (copernicusAutoDownloadEnabled) {
            Logging.info(
                    "Elevation: Enabled auto-downloading of DTED files from Copernicus Data Space Ecosystem (CDSE)");
        } else {
            Logging.info(
                    "Elevation: Disabled auto-downloading of DTED files from Copernicus Data Space Ecosystem (CDSE)");
        }

        // Auto-download of SRTM files from NASA Earthdata
        boolean earthdataAutoDownloadEnabled = ElevationPreferences.getEarthdataAutoDownloadEnabled();
        if (earthdataAutoDownloadEnabled) {
            EarthdataSrtmFileDownloader.AuthType earthdataAuthType = ElevationPreferences.getEarthdataServerAuthType();
            if (earthdataAuthType == EarthdataSrtmFileDownloader.AuthType.BASIC) {
                EarthdataSrtmFileDownloader.getInstance().setPasswordAuthentication(
                        ElevationPreferences.lookupEarthdataCredentials(), ElevationPreferences.EARTHDATA_SSO_HOST);
            } else if (earthdataAuthType == EarthdataSrtmFileDownloader.AuthType.BEARER_TOKEN) {
                EarthdataSrtmFileDownloader.getInstance()
                        .setOAuthToken(ElevationPreferences.lookupEarthdataOAuthToken());
            }
            if (srtmFileDownloadErrorDialog == null) {
                srtmFileDownloadErrorDialog = new SrtmFileDownloadErrorDialog(
                        EarthdataSrtmFileDownloader.getInstance());
            }
        } else {
            EarthdataSrtmFileDownloader.getInstance().removeDownloadListener(srtmFileDownloadErrorDialog);
            srtmFileDownloadErrorDialog = null;
        }
        ElevationPreferences.ELEVATION_DATA_SOURCE_EARTHDATA_SRTM1.setAutoDownloadEnabled(earthdataAutoDownloadEnabled);
        ElevationPreferences.ELEVATION_DATA_SOURCE_EARTHDATA_SRTM3.setAutoDownloadEnabled(earthdataAutoDownloadEnabled);
        if (earthdataAutoDownloadEnabled) {
            Logging.info("Elevation: Enabled auto-downloading of SRTM files from NASA Earthdata");
        } else {
            Logging.info("Elevation: Disabled auto-downloading of SRTM files from NASA Earthdata");
        }
    }

    /**
     * Enables or disables the elevation layer.
     *
     * @param enabled If {@code true}, the layer is enabled. If {@code false}, the
     *                layer is disabled.
     */
    public void setGlobalElevationLayerEnabled(boolean enabled) {
        MapFrame mapFrame = MainApplication.getMap();

        if (enabled) {
            addElevationLayerAction.setEnabled(false);
            synchronized (elevationLayerLock) {
                // Initialize and registers the layer, if it is null
                if (elevationLayer == null) {
                    double renderingLimit = ElevationPreferences.getGlobalElevationLayerRenderingLimit();
                    int isostep = ElevationPreferences.getGlobalContourLineIsostep();
                    float strokeWidth = ElevationPreferences.getGlobalContourLineStrokeWidth();
                    Coloring.Scheme coloringScheme = ElevationPreferences.getGlobalContourLineColoringScheme();
                    Color color = ElevationPreferences.getGlobalContourLineColor();
                    int altitude = ElevationPreferences.getGlobalHillshadeAltitude();
                    int azimuth = ElevationPreferences.getGlobalHillshadeAzimuth();
                    short lowerCutoff = ElevationPreferences.DEFAULT_LOWER_CUTOFF_ELEVATION;
                    short upperCutoff = ElevationPreferences.DEFAULT_UPPER_CUTOFF_ELEVATION;
                    elevationLayer = new GlobalElevationLayer(elevationDataProvider, renderingLimit, isostep, strokeWidth,
                            coloringScheme, color, altitude, azimuth, lowerCutoff, upperCutoff);
                } else {
                    elevationLayer.setRenderingLimit(ElevationPreferences.getGlobalElevationLayerRenderingLimit());
                    elevationLayer.setContourLineIsostep(ElevationPreferences.getGlobalContourLineIsostep());
                    elevationLayer.setContourLineStrokeWidth(ElevationPreferences.getGlobalContourLineStrokeWidth());
                    elevationLayer
                            .setContourLineColoringScheme(ElevationPreferences.getGlobalContourLineColoringScheme());
                    elevationLayer.setContourLineConstantColor(ElevationPreferences.getGlobalContourLineColor());
                    elevationLayer.setHillshadeIllumination(ElevationPreferences.getGlobalHillshadeAltitude(),
                            ElevationPreferences.getGlobalHillshadeAzimuth());
                }

            }

            if (mapFrame != null) {
                if (!MainApplication.getLayerManager().containsLayer(elevationLayer)) {
                    MainApplication.getLayerManager().addLayer(elevationLayer, false);
                }
                mapFrame.mapView.repaint();
            }

        } else {
            removeElevationLayer();
            // Allow re-adding the elevation layer if enabled in the preferences
            // i.e. the layer was (temporarily) removed by the user
            if (ElevationPreferences.getGlobalElevationLayerEnabled()) {
                addElevationLayerAction.setEnabled(true);
            }
        }
    }

    /**
     * Enables or disables the {@link GeoTiffEnvelopeLayer}.
     *
     * @param enabled   If {@code true}, the layer is enabled. If {@code false}, the
     *                  layer is disabled.
     * @param setActive If {@code true}, the layer is set as active layer if is
     *                  enabled. If {@code false}, the layer will not be set as the
     *                  active layer if it is enabled.
     */
    public void setGeoTiffEnvelopeLayerEnabled(boolean enabled, boolean setActive) {
        MapFrame mapFrame = MainApplication.getMap();

        if (enabled) {
            addGeoTiffEnvelopeLayerAction.setEnabled(false);
            synchronized (geoTiffEnvelopeLayerLock) {
                if (geoTiffEnvelopeLayer == null) {
                    geoTiffEnvelopeLayer = new GeoTiffEnvelopeLayer(elevationDataProvider);
                }
            }
            if (elevationDataProvider.getGeoTiffIndex().getGeoTiffDirectory() != null) {
                geoTiffSyncIndexAction.setEnabled(true);
            }

            if (mapFrame != null) {
                if (!MainApplication.getLayerManager().containsLayer(geoTiffEnvelopeLayer)) {
                    MainApplication.getLayerManager().addLayer(geoTiffEnvelopeLayer, false);
                    if (setActive) {
                        MainApplication.getLayerManager().setActiveLayer(geoTiffEnvelopeLayer);
                    }
                }
                mapFrame.mapView.repaint();
            }
        } else {
            geoTiffSyncIndexAction.setEnabled(false);
            removeGeoTiffEnvelopeLayer();
            addGeoTiffEnvelopeLayerAction.setEnabled(true);
        }
    }

    private void addLocalElevationLabel(MapFrame mapFrame) {
        if (localElevationLabel == null) {
            localElevationLabel = new LocalElevationLabel(mapFrame, elevationDataProvider);
        } else {
            localElevationLabel.addToMapFrame(mapFrame);
        }
    }

    public static MapViewElevationDataConsumer getMapViewElevationDataConsumer() {
        return mapViewElevationDataConsumer;
    }

    @Override
    public void layerAdded(LayerAddEvent e) {
        synchronized (elevationLayerLock) {
            if (e.getAddedLayer().equals(elevationLayer)) {
                addElevationLayerAction.setEnabled(false);
            }
        }
        synchronized (geoTiffEnvelopeLayerLock) {
            if (e.getAddedLayer().equals(geoTiffEnvelopeLayer)) {
                addGeoTiffEnvelopeLayerAction.setEnabled(false);
                if (elevationDataProvider.getGeoTiffIndex().getGeoTiffDirectory() != null) {
                    geoTiffSyncIndexAction.setEnabled(true);
                }
            }
        }

        boolean hasDataLayer = MainApplication.getLayerManager().getLayersOfType(OsmDataLayer.class).size() > 0;
        if (hasDataLayer) {
            isolationFinderAction.setEnabled(true);
            keyColFinderAction.setEnabled(true);
            setNodeElevationAction.setEnabled(true);
            setPeakProminenceAction.setEnabled(true);
        }
    }

    @Override
    public void layerRemoving(LayerRemoveEvent e) {
        synchronized (elevationLayerLock) {
            if (e.getRemovedLayer().equals(elevationLayer)) {
                elevationLayer = null;
                addElevationLayerAction.setEnabled(true);
            }
        }
        synchronized (geoTiffEnvelopeLayerLock) {
            if (e.getRemovedLayer().equals(geoTiffEnvelopeLayer)) {
                geoTiffSyncIndexAction.setEnabled(false);
                geoTiffEnvelopeLayer = null;
                addGeoTiffEnvelopeLayerAction.setEnabled(true);
            }
        }
        boolean hasDataLayer = MainApplication.getLayerManager().getLayersOfType(OsmDataLayer.class).size() > 0;
        if (!hasDataLayer) {
            isolationFinderAction.setEnabled(false);
            keyColFinderAction.setEnabled(false);
            setNodeElevationAction.setEnabled(false);
            setPeakProminenceAction.setEnabled(false);
        }
    }

    @Override
    public void layerOrderChanged(LayerOrderChangeEvent e) {
    }

    @Override
    public void activeOrEditLayerChanged(ActiveLayerChangeEvent e) {
        Layer activeLayer = MainApplication.getLayerManager().getActiveLayer();
        if (activeLayer instanceof GeoTiffElevationLayer) {
            GeoTiffElevationLayer geoTiffLayer = (GeoTiffElevationLayer) activeLayer;
            geoTiffLayer.acquireLayerAdjustmentDialog();
        }
    }
}
