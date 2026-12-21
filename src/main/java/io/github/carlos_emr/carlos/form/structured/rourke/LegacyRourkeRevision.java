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
package io.github.carlos_emr.carlos.form.structured.rourke;

import io.github.carlos_emr.carlos.form.model.BooleanValueForm;
import io.github.carlos_emr.carlos.form.model.FormRourke2017;
import io.github.carlos_emr.carlos.form.model.FormRourke2020;
import io.github.carlos_emr.carlos.form.structured.persistence.TransactionalFormTables;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.StorageUnavailable;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.PropertyAccessorFactory;

/** Shared concurrency checks for the two legacy editors that persist sparse choices. */
public final class LegacyRourkeRevision {

    private LegacyRourkeRevision() {}

    private static final String NOTE_VERSION = "__rourke2017NotesVersion";
    private static final Set<String> UNDISPLAYED_2017 = Set.of("c_lastVisited", "c_riskFactors");

    // Only these host-declared columns are absent from all four legacy 2020 pages.
    private static final Set<String> UNDISPLAYED_2020 = RourkeEdition.GUIDE_2020.types.keySet().stream()
            .filter(key -> key.startsWith("p5_") || UNDISPLAYED_2017.contains(key))
            .collect(Collectors.toUnmodifiableSet());

    /** The original servlet API returns only the first value when a control is repeated. */
    public static void check2017Parameters(Function<String, String[]> submitted) {
        for (String key : RourkeSchema.NOTES) requireSingleValue(submitted.apply(key));
        requireSingleValue(submitted.apply(NOTE_VERSION));
    }

    private static void requireSingleValue(String[] values) {
        if (values != null && values.length != 1) throw new IllegalArgumentException("Ambiguous note control");
    }

    /** These two columns have no input in the four 2017 guides, even when an old visit has values. */
    public static void retain2017Fields(FormRourke2017 source, FormRourke2017 draft) {
        draft.setC_lastVisited(source.getC_lastVisited());
        draft.setC_riskFactors(source.getC_riskFactors());
    }

    /** Read only after the record handler has authorized the chart and checked exact ownership. */
    public static Map<String, String> read2017Notes(Connection connection, int patient, int id) throws SQLException {
        if (patient <= 0 || id <= 0) throw new SecurityException("Missing form identity");
        var store = new RourkeStore(connection, RourkeEdition.GUIDE_2017);
        var notes = new HashMap<String, String>();
        if (store.legacyNotesAvailable()) store.readNotes(patient, id, false, notes);
        return Map.copyOf(notes);
    }

    /** Lock the patient, latest parent and its notes in the same order as the installed editor. */
    public static Locked2017 lock2017(Connection connection, FormRourke2017 draft, Properties posted)
            throws SQLException {
        String version = posted.getProperty(NOTE_VERSION);
        if ((version != null && !"1".equals(version))
                || posted.stringPropertyNames().stream().anyMatch(UNDISPLAYED_2017::contains)) {
            throw new RehabSubmission.Stale();
        }
        int source = lockSource(connection, draft, posted.getProperty("formId"));
        int patient = draft.choiceOwner();
        var store = new RourkeStore(connection, RourkeEdition.GUIDE_2017);
        boolean available = store.legacyNotesAvailable();
        var notes = new HashMap<String, String>();
        if (available && source != 0) store.readNotes(patient, source, true, notes);
        for (String key : RourkeSchema.NOTES) {
            mergeNote(notes, key, posted.getProperty(key), version != null);
        }
        if (!notes.isEmpty()) {
            if (!available) throw new StorageUnavailable();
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
        if (!bound && prior != null && !prior.isEmpty()) throw new RehabSubmission.Stale();
        notes.put(key, RourkeSchema.normalize(key, posted));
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
            var store = new RourkeStore(connection, RourkeEdition.GUIDE_2017);
            if (!notes.isEmpty()) store.appendNotes(patient, draft.getId(), draft.getProviderNo(), notes);
            var persisted = new HashMap<String, String>();
            store.readNotes(patient, draft.getId(), true, persisted);
            if (!persisted.equals(notes)) throw new StorageUnavailable();
        }
    }

    /** Reject a mismatched editor before any hidden date or text can enter a draft. */
    public static void check2020Fields(Properties posted) {
        if (posted.stringPropertyNames().stream().anyMatch(UNDISPLAYED_2020::contains)) {
            throw new RehabSubmission.Stale();
        }
    }

    /** Copy from the locked, owner-checked entity. Its print properties collapse NULL and empty text. */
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
     * Acquire the same patient and latest-row locks as the installed editor, on the DAO's own connection.
     * The caller must keep the transaction open through the parent and choice inserts.
     *
     * @param connection the writable transaction used for the append
     * @param draft the new entity built from this submission
     * @param submitted the editor's most recently acknowledged formId, or an explicit new-visit sentinel
     * @return the checked source ID, or zero for an independent new visit
     * @throws SQLException if a locking read fails
     */
    public static int lockSource(Connection connection, BooleanValueForm draft, String submitted) throws SQLException {
        RourkeEdition edition = switch (draft) {
            case FormRourke2017 _ -> RourkeEdition.GUIDE_2017;
            case FormRourke2020 _ -> RourkeEdition.GUIDE_2020;
            default -> throw new IllegalArgumentException("Unsupported Rourke edition");
        };
        Integer patient = draft.choiceOwner();
        if (patient == null || patient <= 0 || draft.getId() != null) throw new SecurityException("Invalid visit");
        int source = identifier(submitted);
        // These are common to every append. The 2017 writer also checks the supplemental table.
        if (!TransactionalFormTables.available(connection, Set.of("demographic", edition.table, "form_boolean_value"))) {
            throw new StorageUnavailable();
        }
        int latest = new RourkeStore(connection, edition).latest(patient, true);
        if (source > 0) verifyActive(connection, edition, patient, source, latest);
        return source;
    }

    private static void verifyActive(Connection connection, RourkeEdition edition, int patient,
                                     int source, int latest) throws SQLException {
        if (source == latest && edition == RourkeEdition.GUIDE_2017) return;

        // The 2020 entity omits archived. Lock the exact physical row and never fall back to
        // the preceding visit if the most recent row was archived. A different chart is refused.
        try (var query = connection.prepareStatement(edition == RourkeEdition.GUIDE_2020
                ? "SELECT archived FROM formRourke2020 WHERE demographic_no=? AND ID=? FOR UPDATE"
                : "SELECT 0 FROM formRourke2017 WHERE demographic_no=? AND ID=? FOR UPDATE")) {
            query.setInt(1, patient);
            query.setInt(2, source);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) throw new SecurityException("Exact form revision unavailable");
                if (source != latest || rows.getInt(1) != 0 || rows.wasNull()) throw new RehabSubmission.Stale();
            }
        }
    }

    /**
     * Parse a legacy chart or visit identifier. Only a visit may use the new-record sentinel.
     * The patient check in each writer requires a positive number.
     */
    public static int identifier(String submitted) {
        if ("0".equals(submitted) || "-1".equals(submitted)) return 0;
        if (submitted == null || !submitted.matches("[1-9]\\d{0,9}")) throw new RehabSubmission.Stale();
        long source = Long.parseLong(submitted);
        if (source > Integer.MAX_VALUE) throw new RehabSubmission.Stale();
        return (int) source;
    }
}
