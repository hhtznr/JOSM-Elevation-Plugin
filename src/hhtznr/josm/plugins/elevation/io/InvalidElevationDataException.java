package hhtznr.josm.plugins.elevation.io;

/**
 * This class implements an exception to be thrown if an elevation data file is
 * read and it contains more bytes or less bytes than expected.
 *
 * @author Harald Hetzner
 */
public class InvalidElevationDataException extends Exception {

    private static final long serialVersionUID = 1L;

    /**
     * Creates a new exception regarding invalid elevation data in an elevation
     * file.
     *
     * @param message The exception message.
     */
    public InvalidElevationDataException(String message) {
        super(message);
    }

    /**
     * Creates a new exception regarding invalid elevation data in an elevation
     * file.
     *
     * @param message The exception message.
     * @param cause   Another exception that causes this exception.
     */
    public InvalidElevationDataException(String message, Throwable cause) {
        super(message, cause);
    }
}
