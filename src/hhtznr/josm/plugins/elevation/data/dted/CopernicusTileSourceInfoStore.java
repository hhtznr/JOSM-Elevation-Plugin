package hhtznr.josm.plugins.elevation.data.dted;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.Optional;

import hhtznr.josm.plugins.elevation.util.FileUtils;
import jakarta.json.Json;
import jakarta.json.JsonObject;
import jakarta.json.JsonReader;
import jakarta.json.JsonWriter;
import jakarta.json.JsonWriterFactory;
import jakarta.json.stream.JsonGenerator;

/**
 * Class that writes, reads and checks sidecar files storing info records with
 * Copernicus Data Space Ecosystem (CDSE) catalog metadata next to a downloaded
 * file containing an elevation tile.
 *
 * @author Harald Hetzner
 */
public final class CopernicusTileSourceInfoStore {

    /**
     * The default age of a sidecar file before a check of the recentness of the
     * corresponding CDSE ZIP file should be considered: 90 days.
     */
    public static Duration DEFAULT_MAX_UNCHECKED_AGE = Duration.ofDays(90);

    private static final String SUFFIX = ".info.json";
    private static final int FORMAT_VERSION = 1;

    private CopernicusTileSourceInfoStore() {
    }

    /**
     * Returns the sidecar file path for a provided file path. The provided path
     * should be a CDSE ZIP file.<br>
     * This method does not check if the provided path is a file, a ZIP file or from
     * CDSE. It creates the sidecar file path without any further checks.
     *
     * @param zipFile The path of a ZIP file as downloaded from CDSE.
     * @return The corresponding sidecar file path.
     */
    public static Path getInfoPathFor(Path zipFile) {
        return zipFile.resolveSibling(zipFile.getFileName() + SUFFIX);
    }

    /**
     * Reads the sidecar file of the specified CDSE ZIP file if it is available and
     * returns the tile source info metadata stored in the sidecar file.
     *
     * @param zipFile The path of a ZIP file as obtained from CDSE.
     * @return The metadata record. Empty if the sidecar file is missing, unreadable
     *         or incomplete.
     */
    public static Optional<CopernicusTileSourceInfo> read(Path zipFile) {
        Path p = getInfoPathFor(zipFile);
        if (!Files.isRegularFile(p)) {
            return Optional.empty();
        }
        try (Reader r = Files.newBufferedReader(p, StandardCharsets.UTF_8);
                JsonReader jsonReader = Json.createReader(r)) {
            JsonObject o = jsonReader.readObject();
            if (o.getInt("sourceInfoFormatVersion", 0) != FORMAT_VERSION) {
                return Optional.empty(); // unknown format: treat as unverified
            }
            JsonObject checksum = o.getJsonObject("checksum");
            return Optional.of(new CopernicusTileSourceInfo(o.getString("id"), o.getString("name"),
                    Instant.parse(o.getString("modificationDate")), Instant.parse(o.getString("publicationDate")),
                    o.getJsonNumber("contentLength").longValueExact(), checksum.getString("algorithm"),
                    checksum.getString("value")));
        } catch (Exception e) {
            // IOException, JsonException, ClassCastException, NullPointerException,
            // DateTimeParseException
            return Optional.empty();
        }
    }

    /**
     * Writes the sidecar file of the specified CDSE ZIP file using the provided
     * metadata.
     *
     * @param zipFile        The path of a ZIP file as obtained from CDSE.
     * @param tileSourceInfo The metadata record.
     * @throws IOException if writing the temporary sidecar file or moving it to its
     *                     target path fails.
     */
    public static void write(Path zipFile, CopernicusTileSourceInfo tileSourceInfo) throws IOException {
        JsonObject o = Json.createObjectBuilder().add("sourceInfoFormatVersion", FORMAT_VERSION).add("id", tileSourceInfo.getId())
                .add("name", tileSourceInfo.getName())
                .add("modificationDate", tileSourceInfo.getModificationDate().toString())
                .add("publicationDate", tileSourceInfo.getPublicationDate().toString())
                .add("contentLength", tileSourceInfo.getContentLength())
                .add("checksum", Json.createObjectBuilder().add("algorithm", tileSourceInfo.getChecksumAlgorithm())
                        .add("value", tileSourceInfo.getChecksumValue()))
                .build();

        JsonWriterFactory wf = Json.createWriterFactory(Collections.singletonMap(JsonGenerator.PRETTY_PRINTING, true));
        Path targetInfoFile = getInfoPathFor(zipFile);
        Path tempInfoFile = targetInfoFile.resolveSibling(targetInfoFile.getFileName() + ".tmp");
        try (Writer w = Files.newBufferedWriter(tempInfoFile, StandardCharsets.UTF_8);
                JsonWriter jw = wf.createWriter(w)) {
            jw.writeObject(o);
        }

        FileUtils.moveFile(tempInfoFile, targetInfoFile);
    }

    /**
     * Cheap check to be used at load time to establish whether ZIP and sidecar
     * describe the same file.<br>
     * For this, the recorded and actual file size are compared. No file hashing is
     * performed.
     *
     * @param zipFile        The path of a ZIP file as obtained from CDSE.
     * @param tileSourceInfo The metadata record from the sidecar file.
     * @return {@code true} if the on-disk file size and the file size recorded in
     *         the metadata are equal.
     */
    public static boolean isConsistent(Path zipFile, CopernicusTileSourceInfo tileSourceInfo) {
        try {
            return Files.size(zipFile) == tileSourceInfo.getContentLength();
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Determines whether the recentness of a CDSE ZIP file should be checked by
     * querying the CDSE catalog for the most recent version.<br>
     * "Last checked" is the sidecar's modification time, so no extra field is
     * needed. Call {@link #touchChecked(Path)} after the catalog confirmed that the
     * tile is still current.
     *
     * @param zipFile The path of a ZIP file as downloaded from CDSE.
     * @param maxAge  The maximum age of the sidecar file before a check of the
     *                recentness of the corresponding CDSE ZIP file should be
     *                considered..
     * @return if the last check was before {@code maxAge} or an I/O exception
     *         occurred when attempting to establish the modification date of the
     *         sidecar file.
     */
    public static boolean needsCatalogCheck(Path zipFile, Duration maxAge) {
        try {
            Instant lastModified = Files.getLastModifiedTime(getInfoPathFor(zipFile)).toInstant();
            return lastModified.plus(maxAge).isBefore(Instant.now());
        } catch (IOException e) {
            return true;
        }
    }

    /**
     * Marks a CDSE file as checked for its recentness by setting the modification
     * time of the sidecar file to the current time.
     *
     * @param zipFile The path of a ZIP file as obtained from CDSE.
     * @throws IOException If setting the modification time of the sidecar file
     *                     fails.
     */
    public static void touchChecked(Path zipFile) throws IOException {
        Files.setLastModifiedTime(getInfoPathFor(zipFile), FileTime.from(Instant.now()));
    }

    /**
     * Installs a CDSE ZIP file downloaded to a temporary location.<br>
     * The checksum is verified first, using the algorithm reported by the catalog.
     * An existing sidecar file is deleted, the CDSE ZIP file is moved to its final
     * location and a (new) sidecar file is created.
     *
     * @param finalZipFile   The final path of the ZIP file.
     * @param tempZipFile    The temporary path of a ZIP file as downloaded from
     *                       CDSE.
     * @param tileSourceInfo The metadata record to the ZIP file.
     * @throws IOException              if an I/O exception occurs when dealing with
     *                                  the ZIP file or an existing sidecar file to
     *                                  be replaced.
     * @throws NoSuchAlgorithmException if the algorithm of the provided checksum is
     *                                  not available on the JDK.
     */
    public static void install(Path finalZipFile, Path tempZipFile, CopernicusTileSourceInfo tileSourceInfo)
            throws IOException, NoSuchAlgorithmException {
        if (Files.size(tempZipFile) != tileSourceInfo.getContentLength()) {
            throw new IOException("Size mismatch for " + tileSourceInfo.getName());
        }
        if (!digestHex(tempZipFile, tileSourceInfo.getChecksumAlgorithm())
                .equalsIgnoreCase(tileSourceInfo.getChecksumValue())) {
            throw new IOException("Checksum mismatch for " + tileSourceInfo.getName());
        }

        // ZIP without sidecar = unverified, safe on a crash
        Files.deleteIfExists(getInfoPathFor(finalZipFile));

        FileUtils.moveFile(tempZipFile, finalZipFile);

        write(finalZipFile, tileSourceInfo);
    }

    private static String digestHex(Path file, String algorithm) throws IOException, NoSuchAlgorithmException {
        MessageDigest md = MessageDigest.getInstance(algorithm);
        try (java.io.InputStream in = Files.newInputStream(file)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                md.update(buf, 0, n);
            }
        }
        return String.format("%032x", new BigInteger(1, md.digest()));
    }
}
