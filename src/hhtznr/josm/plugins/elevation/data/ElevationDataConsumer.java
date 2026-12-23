package hhtznr.josm.plugins.elevation.data;

import org.openstreetmap.josm.tools.Logging;

import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationTileConsumer;
import hhtznr.josm.plugins.elevation.data.tilegrid.LatLonElevationTileGrid;

/**
 * This class implements an abstract elevation data consumer which consumes
 * elevation data from an {@link ElevationGrid}}.<br>
 * This class provides the instance method {@link #dispose()} which shall be
 * called as soon as an instance of the elevation data consumer is no longer
 * needed. It will unregister the consumer from the used tile grid. The tile
 * grid will also be disposed if it is not used by another consumer. This
 * ensures structured cleanup of the elevation tile cache.
 *
 * @author Harald Hetzner
 */
public abstract class ElevationDataConsumer {

    private final String name;
    private ElevationGrid elevationGrid;

    private boolean isDisposed = false;

    /**
     * Creates a new elevation data consumer.
     *
     * @param name          The name of this elevation data consumer, which can be
     *                      used for logging.
     * @param elevationGrid The elevation grid used by this consumer.
     */
    public ElevationDataConsumer(String name, ElevationGrid elevationGrid) {
        this.name = name;
        // TODO: Resolve this temporary compatibility workaround
        if (elevationGrid instanceof LatLonElevationTileConsumer) {
            LatLonElevationTileConsumer elevationTileConsumer = (LatLonElevationTileConsumer) elevationGrid;
            if (!elevationTileConsumer.addElevationDataConsumer(this)) {
                throw new IllegalStateException("Cannot register " + name + " with an inactive tile grid.");
            }
        }
        this.elevationGrid = elevationGrid;
    }

    /**
     * Returns the name of this elevation data consumer.
     *
     * @return The name.
     */
    public String getName() {
        return name;
    }

    /**
     * Returns the elevation grid used by this elevation data consumer.
     *
     * @return The elevation grid.
     */
    protected synchronized ElevationGrid getElevationGrid() {
        if (isDisposed || elevationGrid == null) {
            throw new IllegalStateException("Elevation data consumer " + name + " is disposed.");
        }
        return elevationGrid;
    }

    /**
     * Sets the provided elevation grid as the new elevation grid of this elevation
     * data consumer.<br>
     * Registers this consumer with the provided tile elevation grid if is is an
     * {@link ElevationGrid} and unregisters it with the elevation grid that was
     * previously used if the latter is an {@link ElevationGrid}.<br>
     * Note: Using this method can be dangerous because it will not update a grid
     * view, which was previously obtained by an implementing subclass.
     *
     * @param newElevationGrid The new elevation grid to be used by this elevation
     *                         data consumer.
     */
    protected synchronized void setElevationGrid(ElevationGrid newElevationGrid) {
        // TODO: Omit use of this method

        if (isDisposed || elevationGrid == null) {
            throw new IllegalStateException("Cannot change the tile grid of disposed consumer " + name + ".");
        }
        if (newElevationGrid == null) {
            throw new IllegalArgumentException("newTileGrid must not be null.");
        }
        if (newElevationGrid == elevationGrid) {
            return;
        }

        // TODO: Resolve this temporary compatibility workaround
        if (newElevationGrid instanceof LatLonElevationTileConsumer) {
            LatLonElevationTileConsumer newElevationTileConsumer = (LatLonElevationTileConsumer) newElevationGrid;
            if (!newElevationTileConsumer.addElevationDataConsumer(this)) {
                throw new IllegalStateException("Cannot register " + name + " with an inactive tile grid.");
            }
        }

        ElevationGrid oldElevationGrid = elevationGrid;
        elevationGrid = newElevationGrid;

        // TODO: Resolve this temporary compatibility workaround
        if (oldElevationGrid instanceof LatLonElevationTileConsumer) {
            LatLonElevationTileConsumer oldElevationTileConsumer = (LatLonElevationTileConsumer) oldElevationGrid;
            if (!oldElevationTileConsumer.removeElevationDataConsumer(this)) {
                Logging.warn("Elevation: " + name + " was not registered with its previous elevation grid "
                        + oldElevationTileConsumer.getName() + ".");
            }
        }

        Logging.info("Elevation: Set new elevation grid for " + name + ": Replace " + oldElevationGrid + " by "
                + newElevationGrid);
    }

    /**
     * Cancels pending tile downloads that are not required by another grid.<br>
     * This method only has an effect if {@link ElevationGrid} is an instance of
     * {@link LatLonElevationTileGrid}.
     */
    public void cancelPendingTileLoads() {
        if (elevationGrid instanceof LatLonElevationTileGrid) {
            ((LatLonElevationTileGrid) elevationGrid).cancelPendingTileLoads();
        }
    }

    /**
     * Disposes this elevation data consumer by removing it from the
     * {@link ElevationGrid}. This, in turn, may result in disposal of the
     * {@link ElevationGrid} if it does not have any other consumers left.
     */
    public void dispose() {
        ElevationGrid gridToRelease;
        synchronized (this) {
            if (isDisposed) {
                return;
            }

            isDisposed = true;
            gridToRelease = elevationGrid;
            elevationGrid = null;
        }

        // TODO: Resolve this temporary compatibility workaround
        if (gridToRelease != null && gridToRelease instanceof LatLonElevationTileConsumer) {
            LatLonElevationTileConsumer elevationTileConsumerToRelease = (LatLonElevationTileConsumer) gridToRelease;
            if (!elevationTileConsumerToRelease.removeElevationDataConsumer(this)) {
                Logging.warn("Elevation: " + name + " was not registered with its tile grid during disposal.");
            }
        }

        Logging.info("Elevation: " + name + " disposed.");
    }

    /**
     * Returns whether this elevation data consumer is disposed.
     *
     * @return {@code true} if disposed.
     */
    public synchronized boolean isDisposed() {
        return isDisposed;
    }
}
