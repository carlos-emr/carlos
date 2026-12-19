/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.util.JDBCUtil;
import io.github.carlos_emr.carlos.utility.XmlUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

/**
 * Independent, read-only companion to a database backup. Recreate missing native XML
 * copies and verify restored receipts against the very same catalogue and clinic zone.
 * No archive content is used as SQL, a filesystem path or authority to write a chart.
 */
public final class NativeFormRecovery {
    private static final ObjectMapper JSON = new ObjectMapper().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    private static final Set<String> XML_FAMILIES = Set.of("native-row", "native-paged-row", "native-visit-row",
            "native-variant-row", "pregnancy-prevention", "rehab", "vascular-tracker");
    private static final Set<String> RECEIPT_FAMILIES = Set.of("native-medication-review", "native-row-and-flags",
            "page-value-service", "bc-wcb");
    private static final String RECEIPTS = """
            SELECT native_table, demographic_no, record_id, form_key, edition, LOWER(HEX(manifest_sha256)),
                   origin, source_id, security_no, provider_no, editor_id, LOWER(HEX(command_sha256)),
                   UNIX_TIMESTAMP(created_at), lastUpdateUser, UNIX_TIMESTAMP(lastUpdateDate)
              FROM native_form_ledger
             ORDER BY native_table, demographic_no, record_id
            """;

    private record Package(String table, String family, Set<String> digests) {}
    private record Receipt(String table, int patient, int id, String form, String edition, String digest,
                           String origin, Integer source, int account, String provider, String editor,
                           String command, String created, String user, String updated) {
        @Override public String toString() { return "Receipt[redacted]"; }
    }
    private record Metadata(int version, Receipt receipt, Long epochSecond, String clinicZone,
                            String xmlSha256, String scope) {}
    private record Totals(int version, String catalogueSha256, String clinicZone, int receipts, int rows) {}
    private record Snapshot(long epoch, byte[] xml) {}

    private NativeFormRecovery() {}

    /** Arguments never contain JDBC credentials or chart identifiers. */
    public static void main(String[] args) {
        try {
            if (args.length < 4 || args.length > 5) throw new IllegalArgumentException("arguments");
            String url = System.getenv("CARLOS_RECOVERY_JDBC");
            if (url == null || !url.startsWith("jdbc:mariadb:")) throw new IllegalArgumentException("database");
            try (var db = DriverManager.getConnection(url, System.getenv("CARLOS_RECOVERY_USER"),
                    System.getenv("CARLOS_RECOVERY_PASSWORD"))) {
                run(db, args);
            }
        } catch (Exception e) {
            // Driver, XML and path diagnostics can all contain personal information.
            System.err.println("Recovery check stopped (" + e.getClass().getSimpleName()
                    + "). Verify the backup, matching releases, physical tables and receipt links. See README.md.");
            System.exit(1);
        }
    }

    static void run(Connection db, String[] args) throws Exception {
        boolean verify = "verify".equals(args[0]) && args.length == 5;
        if (!verify && !("capture".equals(args[0]) && args.length == 4)) throw new IllegalArgumentException("mode");
        Path catalogue = Path.of(args[1]);
        ZoneId zone = ZoneId.of(args[2]);
        Path file = Path.of(args[3]).toAbsolutePath();
        db.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
        db.setReadOnly(true);
        try (var statement = db.createStatement()) {
            statement.execute("SET SESSION time_zone='+00:00'");
            statement.execute("START TRANSACTION WITH CONSISTENT SNAPSHOT, READ ONLY");
        }
        try {
            if (verify) {
                if (!digest(file).equals(args[4])) throw new IOException("Companion digest mismatch");
                try (var input = new ZipInputStream(Files.newInputStream(file))) {
                    Totals totals = scan(db, catalogue, zone, (name, bytes) -> compare(input, name, bytes));
                    if (input.getNextEntry() != null) throw new IOException("Extra recovery entry");
                    report(totals);
                }
            } else {
                capture(db, catalogue, zone, file);
            }
        } finally {
            try (var statement = db.createStatement()) {
                statement.execute("ROLLBACK");
            }
        }
    }

    private static void capture(Connection db, Path catalogue, ZoneId zone, Path file) throws Exception {
        Path temporary = Files.createTempFile(file.getParent(), ".native-", ".part",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        try {
            Totals totals;
            try (var zip = new ZipOutputStream(Files.newOutputStream(temporary))) {
                totals = scan(db, catalogue, zone, (name, bytes) -> {
                    ZipEntry entry = new ZipEntry(name);
                    entry.setTimeLocal(LocalDateTime.of(2000, 1, 1, 0, 0));
                    zip.putNextEntry(entry);
                    zip.write(bytes);
                    zip.closeEntry();
                });
            }
            String checksum = digest(temporary);
            Files.createLink(file, temporary);
            report(totals);
            System.out.println("SHA-256 " + checksum);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static void compare(ZipInputStream input, String name, byte[] expected) throws IOException {
        ZipEntry entry = input.getNextEntry();
        if (entry == null || !name.equals(entry.getName())
                || !Arrays.equals(expected, input.readNBytes(expected.length + 1))) {
            throw new IOException("Restore differs from companion");
        }
    }

    @FunctionalInterface
    private interface Output {
        void accept(String name, byte[] bytes) throws IOException;
    }

    private static Totals scan(Connection db, Path catalogue, ZoneId zone, Output output) throws Exception {
        byte[] data = Files.readAllBytes(catalogue);
        Map<String, Package> packages = packages(data);
        int count = 0;
        int copies = 0;
        try (var statement = db.prepareStatement(RECEIPTS); var rows = statement.executeQuery()) {
            while (rows.next()) {
                Receipt receipt = receipt(rows);
                Package policy = packages.get(receipt.form());
                if (policy == null || !policy.table().equals(receipt.table()) || !policy.digests().contains(receipt.digest())) {
                    throw new IllegalStateException("Unverified archive release");
                }
                String key = "revision-" + ++count;
                Snapshot snapshot = null;
                if (XML_FAMILIES.contains(policy.family())) {
                    snapshot = snapshot(db, policy.table(), receipt);
                    output.accept(key + ".xml", snapshot.xml());
                    copies++;
                }
                var metadata = new Metadata(1, receipt, snapshot == null ? null : snapshot.epoch(), zone.getId(),
                        snapshot == null ? null : digest(snapshot.xml()), snapshot == null ? "receipt-only" : "xml-and-receipt");
                output.accept(key + ".json", JSON.writeValueAsBytes(metadata));
            }
        }
        Totals totals = new Totals(1, digest(data), zone.getId(), count, copies);
        output.accept("summary.json", JSON.writeValueAsBytes(totals));
        return totals;
    }

    private static Map<String, Package> packages(byte[] data) throws IOException {
        var result = new HashMap<String, Package>();
        var root = JSON.readTree(data);
        if (root.path("format").asInt() != 2 || !root.path("releases").isArray()) throw new IOException("Catalogue format");
        for (var release : root.path("releases")) {
            String table = release.required("table").asText();
            String id = release.required("id").asText();
            if (!table.matches("form[A-Za-z0-9_]{1,60}|wcb") || id.isBlank()) throw new IOException("Invalid release");
            String family = release.required("family").asText();
            if (!XML_FAMILIES.contains(family) && !RECEIPT_FAMILIES.contains(family)) {
                throw new IOException("Unexpected storage family");
            }
            var manifests = release.required("manifests");
            if (!manifests.isArray()) throw new IOException("Invalid manifest list");
            var policy = new Package(table, family, Set.of(JSON.treeToValue(manifests, String[].class)));
            if (policy.digests().stream().anyMatch(digest -> !digest.matches("[0-9a-f]{64}"))
                    || !policy.digests().contains(release.required("active").asText()) || result.put(id, policy) != null) {
                throw new IOException("Conflicting release");
            }
        }
        if (result.isEmpty()) throw new IOException("Missing releases");
        return result;
    }

    private static Receipt receipt(ResultSet rows) throws Exception {
        return new Receipt(rows.getString(1), rows.getInt(2), rows.getInt(3), rows.getString(4), rows.getString(5),
                rows.getString(6), rows.getString(7), rows.getObject(8, Integer.class), rows.getInt(9),
                rows.getString(10), rows.getString(11), rows.getString(12), rows.getString(13), rows.getString(14),
                rows.getString(15));
    }

    private static Snapshot snapshot(Connection db, String table, Receipt receipt) throws Exception {
        // SQL structure is supplied by the operator's reviewed ASCII table catalogue. The archive is never queried.
        String target = " FROM `" + table + "` WHERE demographic_no=? AND ID=?";
        long instant;
        try (var q = db.prepareStatement("SELECT UNIX_TIMESTAMP(formEdited)" + target)) {
            q.setInt(1, receipt.patient());
            q.setInt(2, receipt.id());
            try (var rows = q.executeQuery()) {
                if (!rows.next()) throw new IOException("Missing recorded revision");
                instant = rows.getLong(1);
                if (rows.wasNull() || rows.next()) throw new IOException("Missing edit time or duplicate record");
            }
        }
        try (var q = db.prepareStatement("SELECT *" + target)) {
            q.setInt(1, receipt.patient());
            q.setInt(2, receipt.id());
            try (var rows = q.executeQuery()) {
                var doc = JDBCUtil.toDocument(rows);
                if (doc.getElementsByTagName("Row").getLength() != 1) throw new IOException("Invalid row");
                var bytes = new ByteArrayOutputStream();
                XmlUtils.createSecureTransformerFactory().newTransformer().transform(new DOMSource(doc), new StreamResult(bytes));
                return new Snapshot(instant, bytes.toByteArray());
            }
        }
    }

    private static void report(Totals totals) {
        System.out.printf("Ledger receipts %d, XML copies %d, receipt-only %d%n", totals.receipts(),
                totals.rows(), totals.receipts() - totals.rows());
    }

    private static String digest(Path path) throws Exception {
        var hash = MessageDigest.getInstance("SHA-256");
        try (InputStream in = Files.newInputStream(path)) {
            byte[] buffer = new byte[65536];
            for (int read; (read = in.read(buffer)) != -1;) hash.update(buffer, 0, read);
        }
        return HexFormat.of().formatHex(hash.digest());
    }

    private static String digest(byte[] value) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value));
    }
}
