package hhtznr.josm.plugins.elevation.data.tilegrid;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * This class implements a lease holding one temporary use of an elevation tile
 * grid. This temporary lease is auto-closeable.
 *
 * @author Harald Hetzner
 */
public final class LatLonElevationTileGridLease implements AutoCloseable {

    private final LatLonElevationTileGrid tileGrid;
    private final AtomicBoolean closed = new AtomicBoolean();

    /**
     * Creates a new lease holding an elevation tile grid.
     *
     * @param tileGrid The (new) elevation tile grid for which to create the lease.
     */
    public LatLonElevationTileGridLease(LatLonElevationTileGrid tileGrid) {
        this.tileGrid = Objects.requireNonNull(tileGrid);
        if (!tileGrid.acquireLease()) {
            throw new IllegalStateException("Cannot lease an inactive tile grid.");
        }
    }

    /**
     * Returns the elevation tile grid held by this lease.
     *
     * @return The elevation tile grid.
     */
    public LatLonElevationTileGrid getTileGrid() {
        if (closed.get()) {
            throw new IllegalStateException("Elevation tile grid lease is closed.");
        }
        return tileGrid;
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            tileGrid.releaseLease();
        }
    }
}
