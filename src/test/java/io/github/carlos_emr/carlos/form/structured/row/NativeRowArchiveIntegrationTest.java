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

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.ArchiveTimeMismatch;
import io.github.carlos_emr.carlos.util.JDBCUtil;
import org.h2.api.Trigger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.util.List;

import static io.github.carlos_emr.carlos.form.structured.row.NativeRowStorageIntegrationTest.*;
import static org.junit.jupiter.api.Assertions.*;

@Tag("integration")
@Tag("form")
@ResourceLock("CarlosProperties")
class NativeRowArchiveIntegrationTest {
    private static final NativeRowForm FORM = NativeRowForm.SELF_ASSESSMENT;
    @TempDir Path folder;
    private String previousPath;
    private String previousEnabled;
    private Connection db;
    private TransactionTemplate transactions;

    @BeforeEach
    void setup() throws SQLException {
        var configuration = CarlosProperties.getInstance();
        previousPath = configuration.getProperty("form_record_path");
        previousEnabled = configuration.getProperty("save_as_xml");
        configuration.setProperty("form_record_path", folder.toString());
        configuration.setProperty("save_as_xml", "true");
        db = database();
        install(db, FORM);
        db.commit();
        db.setAutoCommit(true);
        transactions = new TransactionTemplate(new DataSourceTransactionManager(new SingleConnectionDataSource(db, true)));
    }

    @AfterEach
    void cleanup() throws SQLException {
        restore("form_record_path", previousPath);
        restore("save_as_xml", previousEnabled);
        if (db != null) db.close();
    }

    private static void restore(String key, String value) {
        if (value == null) CarlosProperties.getInstance().remove(key);
        else CarlosProperties.getInstance().setProperty(key, value);
    }

    private List<Path> files() {
        try (var paths = Files.list(folder)) {
            return paths.sorted().toList();
        } catch (IOException failure) {
            throw new AssertionError(failure);
        }
    }

    private int append(String label) {
        try {
            var store = new NativeRowStore(db, FORM);
            var row = imported(FORM);
            row.put("faculty", label);
            return store.append(22, store.latest(22, true), row);
        } catch (SQLException failure) {
            throw new AssertionError(failure);
        }
    }

    @Test
    void aDifferentDatabaseWallClockCannotCommitAStaleRevisionOrArchive() throws Exception {
        transactions.executeWithoutResult(_ -> append("first"));
        var baseline = files();
        assertEquals(1, baseline.size());
        try (var statement = db.createStatement()) {
            statement.execute(java.time.OffsetDateTime.now().getOffset().getTotalSeconds() >= 0
                    ? "SET TIME ZONE '-11:00'" : "SET TIME ZONE '+12:00'");
            assertThrows(ArchiveTimeMismatch.class, () ->
                    transactions.executeWithoutResult(_ -> append("must not persist")));
            assertEquals(baseline, files());
            try (var rows = statement.executeQuery("SELECT faculty FROM formSelfAssessment")) {
                assertTrue(rows.next());
                assertEquals("first", rows.getString(1));
                assertFalse(rows.next());
            }
            CarlosProperties.getInstance().setProperty("save_as_xml", "false");
            transactions.executeWithoutResult(_ -> append("database timestamp"));
            assertEquals(baseline, files());
        }
    }

    @Test
    void aTriggerCannotChangeTheStoredTimeAndPublishUnderTheReservedSecond() throws SQLException {
        transactions.executeWithoutResult(_ -> append("first"));
        var baseline = files();
        assertEquals(1, baseline.size());
        try (var statement = db.createStatement()) {
            statement.execute("CREATE TRIGGER shiftEditTime BEFORE INSERT ON formSelfAssessment FOR EACH ROW CALL '"
                    + ShiftEditTime.class.getName() + "'");
            assertThrows(ArchiveTimeMismatch.class, () ->
                    transactions.executeWithoutResult(_ -> append("must roll back")));
            assertEquals(baseline, files());
            try (var rows = statement.executeQuery("SELECT faculty FROM formSelfAssessment")) {
                assertTrue(rows.next());
                assertEquals("first", rows.getString(1));
                assertFalse(rows.next());
            }
        }
    }

    public static final class ShiftEditTime implements Trigger {
        @Override
        public void fire(Connection connection, Object[] original, Object[] inserted) {
            int column = List.copyOf(FORM.columns.keySet()).indexOf("formEdited");
            inserted[column] = ((java.time.LocalDateTime) inserted[column]).plusSeconds(1);
        }
    }

    @Test
    void committedCopiesUseExactStoredRowsAndDistinctReservedEditSeconds() throws Exception {
        int[] ids = transactions.execute(_ -> {
            int first = append("A & B");
            int second = append("École");
            assertTrue(files().isEmpty());
            return new int[] {first, second};
        });
        assertNotNull(ids);
        assertEquals(2, files().size());
        for (int id : ids) {
            try (var query = db.prepareStatement("SELECT * FROM " + FORM.table + " WHERE demographic_no=22 AND ID=?")) {
                query.setInt(1, id);
                String stamp;
                try (var rows = query.executeQuery()) {
                    assertTrue(rows.next());
                    stamp = new SimpleDateFormat("yyyyMMddHHmmss").format(rows.getTimestamp("formEdited"));
                }
                var saved = folder.resolve(FORM.table + "_22_" + stamp + ".xml");
                assertTrue(Files.isRegularFile(saved));
                var expected = folder.resolve("expected-" + id + ".xml");
                try (var rows = query.executeQuery()) {
                    JDBCUtil.saveAsXML(JDBCUtil.toDocument(rows), expected.toString());
                }
                assertEquals(-1L, Files.mismatch(expected, saved));
            }
        }
    }

    @Test
    void rollbackNeverPublishesTheCapturedRow() throws SQLException {
        transactions.executeWithoutResult(status -> {
            append("rollback");
            status.setRollbackOnly();
        });
        assertTrue(files().isEmpty());
        try (var statement = db.createStatement(); var rows = statement.executeQuery("SELECT COUNT(*) FROM " + FORM.table)) {
            assertTrue(rows.next());
            assertEquals(0, rows.getInt(1));
        }
    }

    @Test
    void disabledArchiveDoesNotChangeOrdinaryPersistence() {
        CarlosProperties.getInstance().setProperty("save_as_xml", "false");
        transactions.executeWithoutResult(_ -> assertTrue(append("disabled") > 0));
        assertTrue(files().isEmpty());
    }
}
