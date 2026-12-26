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
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.form.model.BooleanValueForm;
import io.github.carlos_emr.carlos.form.model.FormRourke2017;
import io.github.carlos_emr.carlos.form.model.FormRourke2020;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.function.Function;
import org.springframework.beans.PropertyAccessorFactory;

/**
 * Shared concurrency, hidden-column preservation, and supplemental-note helpers for the legacy Rourke 2017 and 2020
 * editors that persist sparse boolean choices.
 *
 * @since 2026-12-25
 */
public final class LegacyRourkeRevision {
    private static final String TABLE_2017 = "formRourke2017";
    private static final String TABLE_2020 = "formRourke2020";
    private static final String NOTE_TABLE = "native_form_note";
    private static final String NOTE_VERSION = "__rourke2017NotesVersion";
    private static final int MEDIUMTEXT_MAX_UTF8_BYTES = 16777215;

    private static final Set<String> NOTES = Set.of("p3_immunization", "p4_immunization");
    private static final Set<String> UNDISPLAYED_2017 = Set.of("c_lastVisited", "c_riskFactors");
    // Only these host-declared columns are absent from all four legacy 2020 pages.
    private static final Set<String> UNDISPLAYED_2020 = undisplayed2020();

    private static final String READ_NOTES = """
            SELECT note_key, note_text FROM native_form_note
            WHERE form_class='Rourke2017' AND demographic_no=? AND form_id=?""";
    private static final String LOCK_NOTES = READ_NOTES + " FOR UPDATE";

    private LegacyRourkeRevision() {}

    private static Set<String> undisplayed2020() {
        var names = new LinkedHashSet<>(UNDISPLAYED_2017);
        String guideV = """
                p5_1GiveDtRota p5_1ExpDtRota p5_1GiveDtHib p5_1ExpDtHib p5_1GiveDtPneu p5_1ExpDtPneu p5_1GiveDtMenCon
                p5_1ExpDtMenCon p5_1GiveDtHepa p5_1ExpDtHepa p5_1GiveDtMMR p5_1ExpDtMMR p5_1GiveDtVaricella
                p5_1ExpDtVaricella p5_1GiveDtdTapIpv p5_1ExpDtdTapIpv p5_1GiveDtdTap p5_1ExpDtdTap
                p5_1GiveDtInfluenza p5_1ExpDtInfluenza p5_1GiveDtHpv p5_1ExpDtHpv p5_1GiveDtOther p5_1ExpDtOther
                p5_2GiveDtRota p5_2ExpDtRota p5_2GiveDtHib p5_2ExpDtHib p5_2GiveDtPneu p5_2ExpDtPneu p5_2GiveDtMenCon
                p5_2ExpDtMenCon p5_2GiveDtHepa p5_2ExpDtHepa p5_2GiveDtMMR p5_2ExpDtMMR p5_2GiveDtVaricella
                p5_2ExpDtVaricella p5_2GiveDtInfluenza p5_2ExpDtInfluenza p5_2GiveDtHpv p5_2ExpDtHpv p5_3GiveDtRota
                p5_3ExpDtRota p5_3GiveDtHib p5_3ExpDtHib p5_3GiveDtPneu p5_3ExpDtPneu p5_3GiveDtMenCon
                p5_3ExpDtMenCon p5_3GiveDtHepa p5_3ExpDtHepa p5_3GiveDtInfluenza p5_3ExpDtInfluenza p5_3GiveDtHpv
                p5_3ExpDtHpv p5_4GiveDtHib p5_4ExpDtHib p5_4GiveDtPneu p5_4ExpDtPneu
                p5_1InjeRota p5_1LotNRota p5_1InitialRota p5_1CommentsRota p5_1InjeHib p5_1LotNHib p5_1InitialHib
                p5_1CommentsHib p5_1InjePneu p5_1LotNPneu p5_1InitialPneu p5_1CommentsPneu p5_1InjeMenCon
                p5_1LotNMenCon p5_1InitialMenCon p5_1CommentsMenCon p5_1InjeHepa p5_1LotNHepa p5_1InitialHepa
                p5_1CommentsHepa p5_1InjeMMR p5_1LotNMMR p5_1InitialMMR p5_1CommentsMMR p5_1InjeVaricella
                p5_1LotNVaricella p5_1InitialVaricella p5_1CommentsVaricella p5_1InjeDTaPIpv p5_1LotNDTaPIpv
                p5_1InitialDTaPIpv p5_1CommentsDTaPIpv p5_1InjeDTap p5_1LotNDTap p5_1InitialDTap p5_1CommentsDTap
                p5_1NaciInfluenza p5_1InjeInfluenza p5_1LotNInfluenza p5_1InitialInfluenza p5_1CommentsInfluenza
                p5_1InjeHPV p5_1LotNHPV p5_1InitialHPV p5_1CommentsHPV p5_1InjeOther p5_1LotNOther p5_1InitialOther
                p5_1CommentsOther p5_1NaciOther p5_2InjeRota p5_2LotNRota p5_2InitialRota p5_2CommentsRota
                p5_2InjeHib p5_2LotNHib p5_2InitialHib p5_2CommentsHib p5_2InjePneu p5_2LotNPneu p5_2InitialPneu
                p5_2CommentsPneu p5_2InjeMenCon p5_2LotNMenCon p5_2InitialMenCon p5_2CommentsMenCon p5_2InjeHepa
                p5_2LotNHepa p5_2InitialHepa p5_2CommentsHepa p5_2InjeMMR p5_2LotNMMR p5_2InitialMMR p5_2CommentsMMR
                p5_2InjeVaricella p5_2LotNVaricella p5_2InitialVaricella p5_2CommentsVaricella p5_2NaciInfluenza
                p5_2InjeInfluenza p5_2LotNInfluenza p5_2InitialInfluenza p5_2CommentsInfluenza p5_2InjeHPV
                p5_2LotNHPV p5_2InitialHPV p5_2CommentsHPV p5_3InjeRota p5_3LotNRota p5_3InitialRota p5_3CommentsRota
                p5_3InjeHib p5_3LotNHib p5_3InitialHib p5_3CommentsHib p5_3InjePneu p5_3LotNPneu p5_3InitialPneu
                p5_3CommentsPneu p5_3InjeMenCon p5_3LotNMenCon p5_3InitialMenCon p5_3CommentsMenCon p5_3InjeHepa
                p5_3LotNHepa p5_3InitialHepa p5_3CommentsHepa p5_3NaciInfluenza p5_3InjeInfluenza p5_3LotNInfluenza
                p5_3InitialInfluenza p5_3CommentsInfluenza p5_3InjeHPV p5_3LotNHPV p5_3InitialHPV p5_3CommentsHPV
                p5_4InjeHib p5_4LotNHib p5_4InitialHib p5_4CommentsHib p5_4InjePneu p5_4LotNPneu p5_4InitialPneu
                p5_4CommentsPneu""";
        names.addAll(Arrays.asList(guideV.trim().split("\\s+")));
        return Set.copyOf(names);
    }

    /**
     * Ensures supplemental note parameters are not submitted more than once.
     *
     * @param submitted Function mapping a parameter name to its submitted values array
     */
    public static void check2017Parameters(Function<String, String[]> submitted) {
        for (String key : NOTES) requireSingleValue(submitted.apply(key));
        requireSingleValue(submitted.apply(NOTE_VERSION));
    }

    private static void requireSingleValue(String[] values) {
        if (values != null && values.length != 1) throw new IllegalArgumentException("Ambiguous note control");
    }

    /**
     * Preserves the two 2017 columns that have no input on the four legacy guide pages.
     *
     * @param source FormRourke2017 locked source revision
     * @param draft FormRourke2017 new revision draft
     */
    public static void retain2017Fields(FormRourke2017 source, FormRourke2017 draft) {
        draft.setC_lastVisited(source.getC_lastVisited());
        draft.setC_riskFactors(source.getC_riskFactors());
    }

    /**
     * Reads supplemental 2017 immunization notes after chart ownership has been authorized.
     *
     * @param connection Connection JDBC connection
     * @param patient int demographic number
     * @param id int form revision ID
     * @return Map of supplemental note keys and values
     * @throws SQLException if querying note storage fails
     */
    public static Map<String, String> read2017Notes(Connection connection, int patient, int id) throws SQLException {
        if (patient <= 0 || id <= 0) throw new SecurityException("Missing form identity");
        var notes = new HashMap<String, String>();
        if (legacyNotesAvailable(connection)) readNotes(connection, patient, id, false, notes);
        return Map.copyOf(notes);
    }

    /**
     * Locks the patient, latest 2017 parent row, and supplemental notes in deterministic order.
     *
     * @param connection Connection transaction-bound JDBC connection
     * @param draft FormRourke2017 new revision draft
     * @param posted Properties submitted form properties
     * @return Locked2017 handle holding the validated source ID and merged notes
     * @throws SQLException if a locking read fails
     */
    public static Locked2017 lock2017(Connection connection, FormRourke2017 draft, Properties posted)
            throws SQLException {
        String version = posted.getProperty(NOTE_VERSION);
        if ((version != null && !"1".equals(version))
                || posted.stringPropertyNames().stream().anyMatch(UNDISPLAYED_2017::contains)) {
            throw new StaleFormRevisionException();
        }
        int source = lockSource(connection, draft, posted.getProperty("formId"));
        int patient = draft.choiceOwner();
        boolean available = legacyNotesAvailable(connection);
        var notes = new HashMap<String, String>();
        if (available && source != 0) readNotes(connection, patient, source, true, notes);
        for (String key : NOTES) {
            mergeNote(notes, key, posted.getProperty(key), version != null);
        }
        if (!notes.isEmpty()) {
            if (!available) throw new FormStorageUnavailableException();
            String provider = draft.getProviderNo();
            if (provider == null || provider.isBlank() || provider.length() > 6) {
                throw new IllegalArgumentException("Missing or invalid provider");
            }
        }
        return new Locked2017(patient, source, available, notes);
    }

    private static void mergeNote(Map<String, String> notes, String key, String posted, boolean bound) {
        if (posted == null) return;
        String prior = notes.get(key);
        if (prior == null && posted.isEmpty()) return;
        // A textarea normalizes CRLF and bare CR on display. Keep storage byte-for-byte on a no-op.
        if (prior != null && lines(prior).equals(lines(posted))) return;
        // A cached legacy form showed an empty textarea even for previously recorded text.
        // It cannot safely replace that text. Reopen before allowing a change or an explicit clear.
        if (!bound && prior != null && !prior.isEmpty()) throw new StaleFormRevisionException();
        notes.put(key, normalizeNote(posted));
    }

    private static String normalizeNote(String value) {
        if (value == null || value.indexOf(0) >= 0 || !StandardCharsets.UTF_8.newEncoder().canEncode(value)) {
            throw new IllegalArgumentException("Invalid text input");
        }
        if (value.getBytes(StandardCharsets.UTF_8).length > MEDIUMTEXT_MAX_UTF8_BYTES) {
            throw new IllegalArgumentException("Note too long");
        }
        return value;
    }

    private static String lines(String text) {
        return text.replace("\r\n", "\n").replace('\r', '\n');
    }

    /** Contents are retained only until the transactional append, never in a session or a log. */
    public static final class Locked2017 {
        private final int patient;
        private final int source;
        private final boolean available;
        private final Map<String, String> notes;

        private Locked2017(int patient, int source, boolean available, Map<String, String> notes) {
            this.patient = patient;
            this.source = source;
            this.available = available;
            this.notes = Map.copyOf(notes);
        }

        public int source() {
            return source;
        }

        /** Append only to the newly generated revision, then detect truncation or orphaned rows. */
        public void appendNotes(Connection connection, FormRourke2017 draft) throws SQLException {
            if (draft.getId() == null || draft.getId() <= source || !Integer.valueOf(patient).equals(draft.choiceOwner())) {
                throw new SecurityException("Invalid saved revision");
            }
            if (!available) return;
            if (!notes.isEmpty()) writeNotes(connection, patient, draft.getId(), draft.getProviderNo(), notes);
            var persisted = new HashMap<String, String>();
            readNotes(connection, patient, draft.getId(), true, persisted);
            if (!persisted.equals(notes)) throw new FormStorageUnavailableException();
        }
    }

    /**
     * Rejects a mismatched 2020 editor before any hidden Guide V date or text can enter a draft.
     *
     * @param posted Properties submitted legacy parameters
     */
    public static void check2020Fields(Properties posted) {
        if (posted.stringPropertyNames().stream().anyMatch(UNDISPLAYED_2020::contains)) {
            throw new StaleFormRevisionException();
        }
    }

    /**
     * Copies undisplayed Guide V and tracking columns from the locked, owner-checked 2020 entity.
     *
     * @param source FormRourke2020 locked source revision
     * @param draft FormRourke2020 new revision draft
     */
    public static void retain2020Fields(FormRourke2020 source, FormRourke2020 draft) {
        var stored = PropertyAccessorFactory.forBeanPropertyAccess(source);
        var target = PropertyAccessorFactory.forBeanPropertyAccess(draft);
        for (String key : UNDISPLAYED_2020) {
            Object value = stored.getPropertyValue(key);
            target.setPropertyValue(key, value instanceof Date day ? day.clone() : value);
        }
    }

    /** Check stale writes for callers that do not need the original form ID. */
    public static void requireCurrent(Connection connection, BooleanValueForm draft, String submitted) throws SQLException {
        lockSource(connection, draft, submitted);
    }

    /**
     * Acquires the patient and latest-row locks on the DAO's own connection.
     * The caller must keep the transaction open through the parent and choice inserts.
     *
     * @param connection Connection the writable transaction used for the append
     * @param draft BooleanValueForm the new entity built from this submission
     * @param submitted String the editor's most recently acknowledged formId, or an explicit new-visit sentinel
     * @return int the checked source ID, or zero for an independent new visit
     * @throws SQLException if a locking read fails
     */
    public static int lockSource(Connection connection, BooleanValueForm draft, String submitted) throws SQLException {
        boolean is2020;
        String table;
        if (draft instanceof FormRourke2017) {
            is2020 = false;
            table = TABLE_2017;
        } else if (draft instanceof FormRourke2020) {
            is2020 = true;
            table = TABLE_2020;
        } else {
            throw new IllegalArgumentException("Unsupported Rourke edition");
        }
        Integer patient = draft.choiceOwner();
        if (patient == null || patient <= 0 || draft.getId() != null) throw new SecurityException("Invalid visit");
        int source = identifier(submitted);
        // These are common to every append. The 2017 writer also checks the supplemental table.
        if (!availableTables(connection, Set.of("demographic", table, "form_boolean_value"))) {
            throw new FormStorageUnavailableException();
        }
        int latest = lockLatest(connection, is2020, patient);
        if (source > 0) verifyActive(connection, is2020, patient, source, latest);
        return source;
    }

    static boolean availableTables(Connection connection, Set<String> tables) throws SQLException {
        String sql = switch (connection.getMetaData().getDatabaseProductName()) {
            case "MariaDB", "MySQL" -> """
                    SELECT TABLE_NAME FROM information_schema.TABLES
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?
                      AND TABLE_TYPE = 'BASE TABLE' AND ENGINE = 'InnoDB'
                    """;
            // Embedded integration tests use transactional H2 base tables.
            case "H2" -> """
                    SELECT TABLE_NAME FROM INFORMATION_SCHEMA.TABLES
                    WHERE TABLE_SCHEMA = CURRENT_SCHEMA() AND TABLE_NAME = UPPER(?)
                      AND TABLE_TYPE = 'BASE TABLE'
                    """;
            default -> throw new IllegalStateException("Unsupported native form database");
        };
        try (var query = connection.prepareStatement(sql)) {
            for (String name : tables) {
                query.setString(1, name);
                try (var rows = query.executeQuery()) {
                    if (!rows.next() || rows.next()) return false;
                }
            }
        }
        return true;
    }

    private static int lockLatest(Connection connection, boolean is2020, int patient) throws SQLException {
        if (connection.getAutoCommit() || connection.isReadOnly()) {
            throw new IllegalStateException("Missing form write transaction");
        }
        try (var statement = connection.prepareStatement(
                "SELECT demographic_no FROM demographic WHERE demographic_no=? FOR UPDATE")) {
            statement.setInt(1, patient);
            try (var row = statement.executeQuery()) {
                if (!row.next() || row.getInt(1) != patient) throw new SecurityException("Chart unavailable");
            }
        }
        String latestSql = is2020
                ? "SELECT ID FROM formRourke2020 WHERE demographic_no=? ORDER BY ID DESC LIMIT 1 FOR UPDATE"
                : "SELECT ID FROM formRourke2017 WHERE demographic_no=? ORDER BY ID DESC LIMIT 1 FOR UPDATE";
        try (var statement = connection.prepareStatement(latestSql)) {
            statement.setInt(1, patient);
            try (var row = statement.executeQuery()) {
                return row.next() ? row.getInt(1) : 0;
            }
        }
    }

    private static void verifyActive(Connection connection, boolean is2020, int patient,
                                     int source, int latest) throws SQLException {
        if (source == latest && !is2020) return;

        // The 2020 entity omits archived. Lock the exact physical row and never fall back to
        // the preceding visit if the most recent row was archived. A different chart is refused.
        try (var query = connection.prepareStatement(is2020
                ? "SELECT archived FROM formRourke2020 WHERE demographic_no=? AND ID=? FOR UPDATE"
                : "SELECT 0 FROM formRourke2017 WHERE demographic_no=? AND ID=? FOR UPDATE")) {
            query.setInt(1, patient);
            query.setInt(2, source);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) throw new SecurityException("Exact form revision unavailable");
                if (source != latest || rows.getInt(1) != 0 || rows.wasNull()) throw new StaleFormRevisionException();
            }
        }
    }

    private static boolean legacyNotesAvailable(Connection connection) throws SQLException {
        if (availableTables(connection, Set.of(NOTE_TABLE))) return true;
        String sql = switch (connection.getMetaData().getDatabaseProductName()) {
            case "MariaDB", "MySQL" -> """
                    SELECT TABLE_NAME FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE()
                      AND TABLE_NAME IN ('native_form_note', 'native_form_ledger')
                    """;
            case "H2" -> """
                    SELECT TABLE_NAME FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = CURRENT_SCHEMA()
                      AND TABLE_NAME IN ('NATIVE_FORM_NOTE', 'NATIVE_FORM_LEDGER')
                    """;
            default -> throw new FormStorageUnavailableException();
        };
        try (var query = connection.prepareStatement(sql); var rows = query.executeQuery()) {
            if (rows.next()) throw new FormStorageUnavailableException();
        }
        return false;
    }

    private static void readNotes(Connection connection, int patient, int id, boolean lock, Map<String, String> notes)
            throws SQLException {
        try (var statement = connection.prepareStatement(lock ? LOCK_NOTES : READ_NOTES)) {
            statement.setInt(1, patient);
            statement.setInt(2, id);
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    String key = rows.getString(1);
                    String value = rows.getString(2);
                    if (!NOTES.contains(key) || value == null || notes.put(key, value) != null) {
                        throw new IllegalStateException("Ambiguous native note");
                    }
                }
            }
        }
    }

    private static void writeNotes(Connection connection, int patient, int id, String provider, Map<String, String> notes)
            throws SQLException {
        try (var statement = connection.prepareStatement("""
                INSERT INTO native_form_note(form_class,demographic_no,form_id,note_key,note_text,lastUpdateUser)
                VALUES ('Rourke2017',?,?,?,?,?)""")) {
            if (!notes.isEmpty()) {
                statement.setInt(1, patient);
                statement.setInt(2, id);
                statement.setString(5, provider);
            }
            for (var entry : notes.entrySet()) {
                statement.setString(3, entry.getKey());
                statement.setString(4, entry.getValue());
                statement.addBatch();
            }
            verifyBatch(statement, notes.size());
        }
    }

    private static void verifyBatch(PreparedStatement statement, int expected) throws SQLException {
        if (expected == 0) return;
        int[] counts = statement.executeBatch();
        if (counts.length != expected) throw new IllegalStateException("Incomplete native batch");
        for (int count : counts) {
            if (count != 1 && count != Statement.SUCCESS_NO_INFO) {
                throw new IllegalStateException("Failed native insert");
            }
        }
    }

    /**
     * Parses a legacy chart or visit identifier. Only a visit may use the new-record sentinel ({@code 0} or {@code -1}).
     *
     * @param submitted String submitted numeric identifier
     * @return int parsed positive ID, or {@code 0} for a new-visit sentinel
     */
    public static int identifier(String submitted) {
        if ("0".equals(submitted) || "-1".equals(submitted)) return 0;
        if (submitted == null || !submitted.matches("[1-9]\\d{0,9}")) throw new StaleFormRevisionException();
        long source = Long.parseLong(submitted);
        if (source > Integer.MAX_VALUE) throw new StaleFormRevisionException();
        return (int) source;
    }
}
