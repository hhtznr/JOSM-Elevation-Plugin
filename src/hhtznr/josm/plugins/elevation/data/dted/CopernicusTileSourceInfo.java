package hhtznr.josm.plugins.elevation.data.dted;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import jakarta.json.JsonArray;
import jakarta.json.JsonObject;
import jakarta.json.JsonString;
import jakarta.json.JsonValue;

/**
 * Info record for storing Copernicus Data Space Ecosystem (CDSE) catalog
 * metadata to be stored next to a downloaded file containing an elevation tile.
 *
 * @author Harald Hetzner
 */
public final class CopernicusTileSourceInfo {

    private static final String[] PREFERRED_CHECKSUM_ALGORITHMS = new String[] { "SHA3-256", "SHA-256", "MD5" };

    private final String id; // catalog handle, only needed to download
    private final String name; // product name, encodes the geocell
    private final Instant modificationDate; // version stamp for change detection
    private final Instant publicationDate;
    private final long contentLength; // expected size in bytes
    private final String checksumAlgorithm; // e.g. "MD5"
    private final String checksumValue;

    /**
     * Creates a new info record storing catalog metadata on a file downloaded from
     * Copernicus Data Space Ecosystem (CDSE).
     *
     * @param id                The unique identifier of the CDSE file respectively
     *                          its data.
     * @param name              The name of the CDSE file respectively its data.
     * @param modificationDate  The modification date of the data file.
     * @param publicationDate   The publication date of the data file.
     * @param contentLength     The file size as claimed by CDSE and verified
     *                          locally.
     * @param checksumAlgorithm The algorithm used to compute the file checksum.
     * @param checksumValue     The file checksum value.
     */
    public CopernicusTileSourceInfo(String id, String name, Instant modificationDate, Instant publicationDate,
            long contentLength, String checksumAlgorithm, String checksumValue) {
        this.id = Objects.requireNonNull(id);
        this.name = Objects.requireNonNull(name);
        this.modificationDate = Objects.requireNonNull(modificationDate);
        this.publicationDate = Objects.requireNonNull(publicationDate);
        this.contentLength = contentLength;
        this.checksumAlgorithm = Objects.requireNonNull(checksumAlgorithm);
        this.checksumValue = Objects.requireNonNull(checksumValue);
    }

    /**
     * Returns the unique identifier of the CDSE file respectively its data.
     *
     * @return The unique identifier.
     */
    public String getId() {
        return id;
    }

    /**
     * Returns the name of the CDSE file respectively its data.
     *
     * @return The name
     */
    public String getName() {
        return name;
    }

    /**
     * Returns the modification date of the data file.
     *
     * @return The modification date.
     */
    public Instant getModificationDate() {
        return modificationDate;
    }

    /**
     * Returns the publication date of the data file.
     *
     * @return The publication date.
     */
    public Instant getPublicationDate() {
        return publicationDate;
    }

    /**
     * The file size as claimed by CDSE and verified locally.
     *
     * @return The file size.
     */
    public long getContentLength() {
        return contentLength;
    }

    /**
     * Returns the algorithm used to compute the file checksum.
     *
     * @return The checksum algorithm.
     */
    public String getChecksumAlgorithm() {
        return checksumAlgorithm;
    }

    /**
     * Returns the file checksum value.
     *
     * @return The checksum value.
     */
    public String getChecksumValue() {
        return checksumValue;
    }

    /**
     * Checks whether this info record is up to date by comparing it against a
     * current record retrieved from the CDSE catalog.
     *
     * @param catalogInfo Current tile source info from the CDSE catalog.
     * @return {@code true} if the cached copy still matches the catalog entry.
     */
    public boolean isUpToDate(CopernicusTileSourceInfo catalogInfo) {
        return id.equals(catalogInfo.id) // same product, not a newer one
                && modificationDate.equals(catalogInfo.modificationDate) && contentLength == catalogInfo.contentLength
                && checksumValue.equalsIgnoreCase(catalogInfo.checksumValue);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof CopernicusTileSourceInfo)) {
            return false;
        }
        CopernicusTileSourceInfo t = (CopernicusTileSourceInfo) o;
        return contentLength == t.contentLength && id.equals(t.id) && name.equals(t.name)
                && modificationDate.equals(t.modificationDate) && publicationDate.equals(t.publicationDate)
                && checksumAlgorithm.equals(t.checksumAlgorithm) && checksumValue.equalsIgnoreCase(t.checksumValue);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, name, modificationDate, publicationDate, contentLength, checksumAlgorithm,
                checksumValue.toLowerCase());
    }

    @Override
    public String toString() {
        return "TileSourceInfo[" + name + ", modified " + modificationDate + ", " + contentLength + " bytes]";
    }

    /**
     * Creates the source info from one product entry of a catalog response.
     *
     * @param product The product entry of the catalog response.
     * @return Info record representing the catalog metadata.
     * @throws IllegalArgumentException if a required attribute is missing or
     *                                  malformed.
     */
    public static CopernicusTileSourceInfo fromCatalogJson(JsonObject product) throws IllegalArgumentException {
        try {
            String id = requireString(product, "Id");
            String name = requireString(product, "Name");
            Instant publication = Instant.parse(requireString(product, "PublicationDate"));
            // ModificationDate can be absent in some responses: fall back to the
            // publication date
            Instant modification = product.containsKey("ModificationDate") && !product.isNull("ModificationDate")
                    ? Instant.parse(requireString(product, "ModificationDate"))
                    : publication;
            long length = product.getJsonNumber("ContentLength").longValueExact();

            JsonObject checksum = pickChecksum(product.getJsonArray("Checksum"));
            return new CopernicusTileSourceInfo(id, name, modification, publication, length,
                    requireString(checksum, "Algorithm"), requireString(checksum, "Value"));
        } catch (RuntimeException e) { // missing key, wrong type, bad date, ArithmeticException
            throw new IllegalArgumentException("Unusable catalog entry: " + e.getMessage(), e);
        }
    }

    private static String requireString(JsonObject o, String key) {
        JsonString s = o.getJsonString(key);
        if (s == null) {
            throw new IllegalArgumentException("Missing or non-string attribute '" + key + "'");
        }
        return s.getString();
    }

    /**
     * Parses the entries of a query response, skipping and reporting unusable ones.
     *
     * @param response          A CDSE catalog response.
     * @param parsingExceptions A list where any exceptions upon parsing the JSON
     *                          response will be stored.
     * @return A list with info records storing the catalog metadata from the
     *         provided JSON responcse.
     */
    public static List<CopernicusTileSourceInfo> fromCatalogResponse(JsonObject response,
            List<Exception> parsingExceptions) {
        JsonArray entries = response.getJsonArray("value");
        if (entries == null) {
            return new ArrayList<>(0);
        }

        List<CopernicusTileSourceInfo> result = new ArrayList<>(entries.size());
        for (JsonValue entry : entries) {
            try {
                result.add(fromCatalogJson(entry.asJsonObject()));
            } catch (RuntimeException e) {
                parsingExceptions.add(e);
            }
        }
        return result;
    }

    /**
     * Picks a preferred checksum algorithm if checksums using multiple algorithms
     * are provided.<b> Prefers an algorithm the JDK can verify. The CDSE catalog
     * can list several.
     *
     * @param checksums A JSON array containing the file checksums as retrieved from
     *                  the CDSE catalog.
     * @return A JSON object with the checksum using one of the preferred algorithms
     *         if available.
     * @throws IllegalArgumentException if the provided JSON array is {@code null}
     *                                  or empty.
     */
    private static JsonObject pickChecksum(JsonArray checksums) {
        if (checksums == null || checksums.isEmpty()) {
            throw new IllegalArgumentException("No checksum");
        }
        for (String preferred : PREFERRED_CHECKSUM_ALGORITHMS) {
            for (JsonValue checksum : checksums) {
                JsonObject c = checksum.asJsonObject();
                if (preferred.equalsIgnoreCase(c.getString("Algorithm", ""))) {
                    return c;
                }
            }
        }
        return checksums.getJsonObject(0);
    }
}