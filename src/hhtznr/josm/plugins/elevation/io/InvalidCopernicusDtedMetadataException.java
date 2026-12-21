package hhtznr.josm.plugins.elevation.io;

/**
 * Indicates that a Copernicus DTED file cannot be verified using its metadata
 * sidecar.
 *
 * @author Harald Hetzner
 */
public class InvalidCopernicusDtedMetadataException extends InvalidElevationDataException {

    private static final long serialVersionUID = 1L;

    /**
     * Creates an exception for invalid or missing Copernicus DTED file metadata.
     *
     * @param message The exception message.
     */
    public InvalidCopernicusDtedMetadataException(String message) {
        super(message);
    }
}
