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
package io.github.carlos_emr.carlos.form.structured.row;

import io.github.carlos_emr.carlos.form.structured.persistence.NativePartitionTransaction;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.StorageUnavailable;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Collections;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Explicit opt-in two-chart MariaDB rehearsal. Use only a freshly seeded, disposable test server.
 * Every test transaction rolls back. The InnoDB sequence can advance across rollbacks.
 */
@Tag("rehearsal")
@ResourceLock(Resources.SYSTEM_PROPERTIES)
class NativeWideVisitHistoryRehearsal {
    private static final int PATIENT = 555005;
    private static final boolean CAPTURED = Boolean.getBoolean("pilot.captured");
    private static final int LAST = CAPTURED ? 2 : 734017;
    private static final int OTHER = 734009;
    private static final String ROOT = "carlos.forms.root";
    private static final String CATALOG = "carlos.forms.catalog";

    private static DriverManagerDataSource database() {
        String name = System.getProperty("pilot.database", "carlos_rourke_rehearsal");
        assertTrue(name.matches("carlos_rourke_rehearsal(?:_(?:carlos_on|carlos_bc|oscar_on|oscar_5036|oscar_bc|oscar_on_gui|oscar_5036_gui|oscar_bc_gui))?"));
        String socket = System.getProperty("pilot.socket");
        String user = System.getProperty("pilot.user");
        assertNotNull(user);
        String url = "jdbc:mariadb://127.0.0.1:13658/" + name;
        if (socket != null) {
            assertTrue(socket.matches("/[a-zA-Z0-9/_-]+[.]sock"));
            url = "jdbc:mariadb://localhost/" + name + "?localSocket=" + socket;
        }
        return new DriverManagerDataSource(url, user, System.getenv("PILOT_DB_PASSWORD"));
    }

    @Test
    void preservesEveryHistoricalCellAndLinksTwoSubsequentRevisions() throws Exception {
        Path base = Path.of("..").toRealPath();
        String oldRoot = System.getProperty(ROOT);
        String oldCatalog = System.getProperty(CATALOG);
        try {
            System.setProperty(ROOT, base.resolve("stage").toString());
            System.setProperty(CATALOG, base.resolve("catalog.json").toString());
            var definition = NativeFormRegistry.resolve(NativeWideVisitAdapter.VIEW, PATIENT, LAST).orElseThrow();
            var dataSource = database();
            try (var c = dataSource.getConnection()) {
                c.setAutoCommit(false);
                try {
                    assertFixture(c);
                    if (CAPTURED) exerciseCaptured(c, definition);
                    else exercise(c, definition);
                } finally {
                    c.rollback();
                }
                assertFixture(c);
                c.rollback();
            }
            NativePartitionTransaction.verify(dataSource, definition, LAST, "OSCAR_BC".equals(System.getProperty("pilot.profile")));
            try (var after = dataSource.getConnection()) {
                assertFixture(after);
            }
        } finally {
            restore(ROOT, oldRoot);
            restore(CATALOG, oldCatalog);
        }
    }

    private static void restore(String name, String value) {
        if (value == null) System.clearProperty(name);
        else System.setProperty(name, value);
    }

    private static void assertFixture(Connection c) throws SQLException {
        try (var stmt = c.createStatement(); var rows = stmt.executeQuery("""
                SELECT (SELECT COUNT(*) FROM demographic),
                       (SELECT COUNT(*) FROM demographic WHERE demographic_no IN (555005,555006)
                          AND first_name='Sam' AND last_name='DEMO'),
                       (SELECT COUNT(*) FROM native_form_ledger),
                       (SELECT COUNT(*) FROM formRourke2009_archive),
                       (SELECT COUNT(*) FROM native_rourke2009),
                       (SELECT COUNT(*) FROM native_rourke2009_p1),
                       (SELECT COUNT(*) FROM native_rourke2009_p2),
                       (SELECT COUNT(*) FROM native_rourke2009_p3),
                       (SELECT COUNT(*) FROM native_rourke2009_p4)
                """)) {
            assertTrue(rows.next());
            int index = 0;
            int count = CAPTURED ? 2 : 3;
            for (int expected : new int[]{2, 2, count, count, 0, 0, 0, 0, 0}) assertEquals(expected, rows.getInt(++index));
        }
    }

    private static void exerciseCaptured(Connection c, Definition d) throws Exception {
        var contract = NativeWideVisitAdapter.CONTRACT;
        var archive = NativeWideArchive.identify(c, contract.partition());
        assertEquals(System.getProperty("pilot.profile"), archive.name());
        assertTrue(archive.oscarOnly());
        var store = new NativePartitionedStore(c, contract, d.digest());
        int high = store.verify();
        assertEquals(2, high);
        assertEquals(2, store.latest(PATIENT, true, high));
        assertEquals(0, store.latest(555006, false, high));
        var created = store.read(PATIENT, 1, high);
        var updated = store.read(PATIENT, 2, high);
        compareArchive(c, created);
        compareArchive(c, updated);
        assertTrue(created.oscar() && updated.oscar());
        assertEquals("Routine delivery", created.raw().get("c_birthRemarks"));
        assertEquals("Review and update", updated.raw().get("c_birthRemarks"));
        if (archive == NativeWideArchive.OSCAR_BC) {
            assertEquals(288, Collections.frequency(created.supplement().values().values(), "0"));
            assertEquals(288, Collections.frequency(updated.supplement().values().values(), "0"));
            checkPdf(d, updated);
        }
        int third = append(c, store, d, 2, Map.of("p1_pConcern1w", "First follow-up",
                "p2_pConcern2m", "Second", "p3_pConcern9m", "Third", "p4_pConcern24m", "Fourth"));
        int fourth = append(c, store, d, third, Map.of("c_birthRemarks", "CARLOS review"));
        assertEquals(created, store.read(PATIENT, 1, high));
        assertEquals(updated, store.read(PATIENT, 2, high));
        var latest = store.read(PATIENT, fourth, high);
        assertEquals("CARLOS review", latest.raw().get("c_birthRemarks"));
        assertEquals(updated.supplement(), latest.supplement());
        if (archive == NativeWideArchive.OSCAR_BC) checkPdf(d, latest);
    }

    private static void exercise(Connection c, Definition d) throws Exception {
        var contract = NativeWideVisitAdapter.CONTRACT;
        var archive = NativeWideArchive.identify(c, contract.partition());
        assertEquals(System.getProperty("pilot.profile"), archive.name());
        var store = new NativePartitionedStore(c, contract, d.digest());
        int high = store.verify();
        assertEquals(LAST, high);
        assertEquals(LAST, store.latest(PATIENT, true, high));
        assertEquals(OTHER, store.latest(555006, false, high));
        assertThrows(SecurityException.class, () -> store.read(PATIENT, OTHER, high));
        var first = store.read(PATIENT, 734001, high);
        var original = store.read(PATIENT, LAST, high);
        assertEquals(archive.oscarOnly(), original.oscar());
        assertNull(first.raw().get("p1_pConcern1w"));
        var secondChart = store.read(555006, OTHER, high);
        compareArchive(c, first);
        compareArchive(c, secondChart);
        compareArchive(c, original);
        assertEquals("", secondChart.raw().get("p1_pConcern1w"));
        assertEquals(" ", original.raw().get("p1_pConcern1w"));
        assertEquals("Suivi de l'enfant à jour 2", original.raw().get("c_birthRemarks"));
        assertEquals(1227, original.raw().size());
        int parent = LAST;
        if (archive == NativeWideArchive.OSCAR_BC) {
            var extra = original.supplement();
            assertEquals(LAST, extra.ancestor());
            assertFourStates(extra);
            assertNotEquals(first.supplement().values(), extra.values());
            var physical = archive.columns(contract).keySet();
            int missing = 0;
            for (var col : original.raw().entrySet()) {
                if (physical.contains(col.getKey())) continue;
                ++missing;
                assertNull(col.getValue());
            }
            assertEquals(702, missing);
            checkPdf(d, original);
            // A remarks-only edit in OSCAR 19.5036 with BC 5040 SQL zeroed 216 of these 288 flags.
            parent = append(c, store, d, LAST, Map.of("c_birthRemarks", "Amended synthetic BC-only trial"));
            var edited = store.read(PATIENT, parent, high);
            assertFourStates(edited.supplement());
            checkPdf(d, edited);
            compareArchive(c, original);
        } else assertEquals(NativeWideArchive.Supplement.NONE, original.supplement());

        int changed = append(c, store, d, parent, Map.of("p1_pConcern1w", "Premier suivi",
                "p2_pConcern2m", "Deuxième", "p3_pConcern9m", "Troisième", "p4_pConcern24m", "Quatrième"));
        int latest = append(c, store, d, changed, Map.of("p1_pConcern1w", "", "p4_pConcern48m", "Dernier suivi"));
        var reopened = store.read(PATIENT, latest, high);
        assertEquals(original.supplement(), reopened.supplement());
        assertEquals(original, store.read(PATIENT, LAST, high));
        assertEquals(first, store.read(PATIENT, 734001, high));
        if (archive == NativeWideArchive.OSCAR_BC) checkPdf(d, reopened);
        var stale = new NativeWideVisitSnapshot(PATIENT, LAST, latest, original, original.raw(), "Female");
        var opening = stale.opening(d.bindings(), new HashMap<>());
        assertTrue(opening.readOnly());
        assertThrows(ConcurrentModificationException.class,
                () -> stale.apply(d.bindings(), opening.fingerprint(), "999998", Map.of()));

        // Starting an independent record must not inherit an unrelated BC visit's supplemental flags.
        var fresh = new HashMap<>(original.raw());
        fresh.put("ID", null);
        var next = store.append(PATIENT, latest, fresh);
        try (var stmt = c.createStatement()) {
            assertEquals(1, stmt.executeUpdate("""
                    INSERT INTO native_form_ledger(native_table,demographic_no,record_id,form_key,edition,
                        manifest_sha256,origin,security_no,provider_no,editor_id,source_id,command_sha256,lastUpdateUser)
                    SELECT native_table,demographic_no,%d,form_key,edition,manifest_sha256,'MOUNTED',security_no,
                           provider_no,UUID(),0,UNHEX(SHA2(UUID(),256)),lastUpdateUser
                      FROM native_form_ledger WHERE record_id=%d
                    """.formatted(next, latest)));
            assertEquals(NativeWideArchive.Supplement.NONE, store.read(PATIENT, next, high).supplement());
            var immutable = assertThrows(SQLException.class, () -> stmt.executeUpdate(
                    "UPDATE formRourke2009_archive SET provider_no=provider_no WHERE ID=734017"));
            assertEquals("45000", immutable.getSQLState());
            // Severing the intermediate link must invalidate the descendant even if its own receipt still exists.
            assertEquals(1, stmt.executeUpdate("UPDATE native_form_ledger SET source_id=734009 WHERE record_id=" + changed));
            assertThrows(StorageUnavailable.class, () -> store.read(PATIENT, latest, high));
            assertEquals(1, stmt.executeUpdate("DELETE FROM native_form_ledger WHERE record_id=" + latest));
            assertThrows(StorageUnavailable.class, () -> store.latest(PATIENT, false, high));
            assertEquals(1, stmt.executeUpdate("UPDATE native_form_partition_profile SET phase='PREPARING'"));
            assertThrows(StorageUnavailable.class, store::verify);
        }
    }

    private static void assertFourStates(NativeWideArchive.Supplement history) {
        var keys = history.values().keySet().stream().sorted().toList();
        assertEquals(288, keys.size());
        String[] expected = {null, "0", "1", "7"};
        for (int index = 0; index < keys.size(); index++) {
            String key = keys.get(index);
            assertEquals(expected[index % expected.length], history.values().get(key), key);
        }
        assertTrue(history.disclosure().contains("72 selected, 72 unrecognized."));
    }

    /** Read the actual archive independently of the view, including all source-only fields. */
    private static void compareArchive(Connection c, NativePartitionedStore.Source saved) throws SQLException {
        var extras = saved.supplement().values();
        var unseen = new HashSet<>(extras.keySet());
        try (var query = c.prepareStatement(
                "SELECT * FROM formRourke2009_archive WHERE ID=? AND demographic_no=?")) {
            query.setInt(1, Integer.parseInt(saved.raw().get("ID")));
            query.setInt(2, Integer.parseInt(saved.raw().get("demographic_no")));
            try (var rows = query.executeQuery()) {
                assertTrue(rows.next());
                var metadata = rows.getMetaData();
                assertEquals(extras.isEmpty() ? 1227 : 813, metadata.getColumnCount());
                for (int column = 1; column <= metadata.getColumnCount(); column++) {
                    String key = metadata.getColumnName(column);
                    var values = unseen.remove(key) ? extras : saved.raw();
                    assertTrue(values.containsKey(key), key);
                    assertTrue(Objects.equals(rows.getString(column), values.get(key)), key);
                }
                assertTrue(unseen.isEmpty());
                assertFalse(rows.next());
            }
        }
    }

    private static int append(Connection c, NativePartitionedStore store, Definition d, int source,
                              Map<String, String> patch) throws SQLException {
        assertEquals(source, store.latest(PATIENT, true, LAST));
        var prior = store.read(PATIENT, source, LAST);
        var state = new NativeWideVisitSnapshot(PATIENT, source, source, prior, prior.raw(), "Female");
        var opening = state.opening(d.bindings(), new HashMap<>());
        if (prior.supplement().ancestor() > 0) {
            String protectedField = prior.supplement().values().keySet().iterator().next();
            var bindings = d.bindings();
            var fingerprint = opening.fingerprint();
            var attempt = Map.of(protectedField, "on");
            assertThrows(IllegalArgumentException.class, () -> state.apply(bindings, fingerprint, "999998", attempt));
        }
        var update = state.apply(d.bindings(), opening.fingerprint(), "999998", patch);
        long firstAvailable = nextRevision(c);
        int id = store.append(PATIENT, source, update);
        assertTrue(id > source && id >= firstAvailable);
        // A physical row is invisible to a clinical reader until the normal outer ledger step completes.
        assertThrows(StorageUnavailable.class, () -> store.latest(PATIENT, false, LAST));
        try (var receipt = c.prepareStatement("""
                INSERT INTO native_form_ledger(native_table,demographic_no,record_id,form_key,edition,
                    manifest_sha256,origin,security_no,provider_no,editor_id,source_id,command_sha256,lastUpdateUser)
                SELECT 'formRourke2009',555005,?,'rourke-2009','2009',UNHEX(?),'MOUNTED',
                       security_no,provider_no,UUID(),?,UNHEX(SHA2(UUID(),256)),provider_no
                  FROM security WHERE provider_no='999998' AND security_no>0
                """)) {
            receipt.setInt(1, id);
            receipt.setString(2, d.digest());
            receipt.setInt(3, source);
            assertEquals(1, receipt.executeUpdate());
        }
        assertEquals(id, store.latest(PATIENT, false, LAST));
        var child = store.read(PATIENT, id, LAST);
        assertFalse(child.oscar());
        assertEquals(prior.supplement(), child.supplement());
        assertEquals(1227, child.raw().size());
        for (var col : prior.raw().entrySet()) {
            var key = col.getKey();
            if (key.equals("ID") || key.equals("formEdited")) continue;
            assertTrue(Objects.equals(patch.getOrDefault(key, col.getValue()), child.raw().get(key)), key);
        }
        assertEquals(prior, store.read(PATIENT, source, LAST));
        return id;
    }

    /** A sequence gap can represent deleted history. Never recycle an earlier identifier. */
    private static long nextRevision(Connection c) throws SQLException {
        try (var stmt = c.createStatement(); var rows = stmt.executeQuery("""
                SELECT a.AUTO_INCREMENT, h.AUTO_INCREMENT
                FROM information_schema.TABLES a JOIN information_schema.TABLES h
                  ON h.TABLE_SCHEMA = a.TABLE_SCHEMA AND h.TABLE_NAME = 'native_rourke2009'
                WHERE a.TABLE_SCHEMA = DATABASE() AND a.TABLE_NAME = 'formRourke2009_archive'
                """)) {
            assertTrue(rows.next());
            long archivedNext = rows.getLong(1);
            long headerNext = rows.getLong(2);
            assertTrue(archivedNext > 0 && headerNext >= archivedNext);
            assertFalse(rows.next());
            return headerNext;
        }
    }

    private static void checkPdf(Definition d, NativePartitionedStore.Source source) throws Exception {
        var flags = source.supplement().entries(d.asset(NativeWideVisitPdf.LEGEND));
        assertEquals(288, flags.size());
        assertEquals(279, flags.stream().filter(f -> !f.get("topic").isBlank()).count());
        var bytes = NativeWideVisitPdf.render(d, source.raw(), "Female", source.oscar(), source.supplement());
        try (var pdf = Loader.loadPDF(bytes)) {
            var stripper = new PDFTextStripper();
            stripper.setStartPage(5);
            var text = stripper.getText(pdf);
            assertTrue(text.contains("BC source revision " + LAST));
            for (var flag : flags) {
                String key = flag.get("key");
                String expected = switch (source.supplement().values().get(key)) {
                    case null -> "No recorded value";
                    case "0" -> "Not selected (0)";
                    case "1" -> "Selected (1)";
                    case "7" -> "Unrecognized stored value (7)";
                    default -> throw new AssertionError("Unexpected synthetic BC state");
                };
                assertEquals(expected, flag.get("value"), key);
                assertTrue(text.contains(key + " — " + expected), key);
            }
        }
    }
}
