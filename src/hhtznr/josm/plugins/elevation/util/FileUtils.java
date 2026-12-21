package hhtznr.josm.plugins.elevation.util;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * This class provides methods used with files, which are
 *
 * @author Harald Hetzner
 */
public class FileUtils {

    private FileUtils() {
    }

    /**
     * Returns the extension of a file.
     *
     * @param path The path of the file from which to obtain the extension.
     * @return The extension of the file without leading dot.
     */
    public static String getFileExtension(Path path) {
        String name = path.getFileName().toString();
        int lastIndexOf = name.lastIndexOf(".");
        if (lastIndexOf == -1) {
            return ""; // empty extension
        }
        return name.substring(lastIndexOf + 1);
    }

    /**
     * Returns the file name of the provided path removing the specified extensions
     * including the dot. Works case-insensitive.
     *
     * @param path       The path with the file name.
     * @param extensions The extensions to remove.
     * @return The file name from the path without extension, if it had one of the
     *         specified extensions.
     */
    public static String getFileNameWithoutExtension(Path path, String... extensions) {
        String fileName = path.getFileName().toString();
        String lowerCaseFileName = fileName.toLowerCase();

        for (String extension : extensions) {
            String lowerCaseExtension = extension.toLowerCase();
            if (!lowerCaseExtension.startsWith(".")) {
                lowerCaseExtension = "." + lowerCaseExtension;
            }
            if (lowerCaseFileName.endsWith(lowerCaseExtension)) {
                return fileName.substring(0, fileName.length() - lowerCaseExtension.length());
            }
        }
        return fileName;
    }

    /**
     * Moves a file from a source location to a target location.<br>
     * Attempts an atomic move and falls back to a normal move if an atomic move is
     * not possible (e.g. when moving the file to another file system).
     *
     * @param source      The source path.
     * @param destination The destination path.
     * @throws IOException if an I/O exception occurs when attempting to move the
     *                     file.
     */
    public static void moveFile(Path source, Path destination) throws IOException {
        try {
            // Move the temporary file to the actual cache file location
            Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            // If atomic move not supported by file system, move file without this option
            Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
