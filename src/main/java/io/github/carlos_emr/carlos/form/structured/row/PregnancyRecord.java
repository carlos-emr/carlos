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

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.FrmRhImmuneGlobulinRecord;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.form.structured.service.SubmissionFingerprint;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.workflow.WorkFlowState;
import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/** Patient-bound native form and pregnancy workflow. Both writes join the ledger transaction. */
public final class PregnancyRecord {
    private static final String FORM_EDITED = "formEdited";
    private static final String STATE_FIELD = "state";
    private static final String WORKFLOW_ID = "workflowId";
    private static final String MOTHER_ABO = "motherABO";

    private static final Set<String> STATES = Set.of("1", "2", "3", "4", "5", "C");
    private static final NativeRowStore.Schema SCHEMA = schema();

    private PregnancyRecord() {}

    private static NativeRowStore.Schema schema() {
        var columns = new LinkedHashMap<String, NativeRowForm.Column>();
        fields(columns, NativeRowForm.Column.INT_10, false, null,
                "ID demographic_no");
        fields(columns, NativeRowForm.Column.INT_10, true, null,
                "provider_no workflowId");
        fields(columns, "date", true, null,
                "formCreated");
        fields(columns, NativeRowForm.Column.TIMESTAMP, false, null,
                FORM_EDITED);
        fields(columns, NativeRowForm.Column.fixedChar(1), true, Kind.SELECT,
                STATE_FIELD);
        fields(columns, "datetime", true, Kind.TEXT,
                "dateOfReferral edd");
        fields(columns, NativeRowForm.Column.varchar(30), true, Kind.TEXT,
                "motherSurname motherFirstname motherVC refPhySurname refPhyFirstname famPhySurname");
        fields(columns, NativeRowForm.Column.varchar(30), true, Kind.TEXT,
                "famPhyFirstname");
        fields(columns, "date", true, Kind.TEXT,
                "dob");
        fields(columns, NativeRowForm.Column.varchar(20), true, Kind.TEXT,
                "motherHIN refPhyPhone refPhyFax famPhyPhone famPhyFax");
        fields(columns, NativeRowForm.Column.varchar(60), true, Kind.TEXT,
                "motherAddress motherCity motherProvince refPhyAddress refPhyCity refPhyProvince");
        fields(columns, NativeRowForm.Column.varchar(60), true, Kind.TEXT,
                "famPhyAddress famPhyCity famPhyProvince");
        fields(columns, NativeRowForm.Column.varchar(10), true, Kind.TEXT,
                "motherPostalCode refPhyPostalCode obsHisG obsHisP obsHisT obsHisA obsHisL");
        fields(columns, NativeRowForm.Column.varchar(10), true, Kind.TEXT,
                "famPhyPostalCode");
        fields(columns, NativeRowForm.Column.fixedChar(3), true, Kind.SELECT,
                "motherABO fatherABO");
        fields(columns, NativeRowForm.Column.varchar(4), true, Kind.SELECT,
                "motherRHtype motherAntibodies fatherRHtype");
        fields(columns, NativeRowForm.Column.varchar(255), true, Kind.TEXT,
                "hospitalForDelivery");
        fields(columns, NativeRowForm.Column.MEDIUMTEXT, true, Kind.TEXTAREA,
                "comments");
        fields(columns, NativeRowForm.Column.TINYINT_1, true, Kind.CHECKBOX,
                "obsHisTubMolPregYes obsHisTubMolPregNo obsHisMisAbortionYes obsHisMisAbortionNo");
        fields(columns, NativeRowForm.Column.TINYINT_1, true, Kind.CHECKBOX,
                "obsHisReceiveAntiDYes obsHisReceiveAntiDNo pmHisBlClDisordersYes pmHisBlClDisordersNo");
        fields(columns, NativeRowForm.Column.TINYINT_1, true, Kind.CHECKBOX,
                "pmHisBlPlTransfusYes pmHisBlPlTransfusNo allReactionsYes allReactionsNo");
        fields(columns, NativeRowForm.Column.TINYINT_1, true, Kind.CHECKBOX,
                "curPregDueDateChangeYes curPregDueDateChangeNo curPregProceduresYes");
        fields(columns, NativeRowForm.Column.TINYINT_1, true, Kind.CHECKBOX,
                "curPregProceduresNo curPregBleedingYes curPregBleedingNo curPregBleedingContYes");
        fields(columns, NativeRowForm.Column.TINYINT_1, true, Kind.CHECKBOX,
                "curPregBleedingContNo curPregTraumaYes curPregTraumaNo curPregAntiDYes curPregAntiDNo");
        fields(columns, NativeRowForm.Column.TINYINT_1, true, Kind.CHECKBOX,
                "curPregAntiDReactionYes curPregAntiDReactionNo curPregBloodDrawnYes");
        fields(columns, NativeRowForm.Column.TINYINT_1, true, Kind.CHECKBOX,
                "curPregBloodDrawnNo");
        fields(columns, NativeRowForm.Column.MEDIUMTEXT, true, Kind.TEXT,
                "pmHisBlClDisordersComment pmHisBlPlTransfusComment allReactionsComment");
        fields(columns, NativeRowForm.Column.MEDIUMTEXT, true, Kind.TEXT,
                "curPregProceduresComment curPregBleedingComment curPregAntiDComment");
        fields(columns, NativeRowForm.Column.MEDIUMTEXT, true, Kind.TEXT,
                "curPregDueDateChangeComment");

        var insert = columns.values().stream().filter(c -> !Set.of("ID", FORM_EDITED).contains(c.name())).toList();
        return new NativeRowStore.Schema("formRhImmuneGlobulin", "ID", columns, insert);
    }

    private static void fields(Map<String, NativeRowForm.Column> columns, String type,
                               boolean nullable, Kind kind, String keys) {
        for (var key : keys.split(" ")) {
            if (columns.put(key, new NativeRowForm.Column(key, type, nullable, kind)) != null) {
                throw new IllegalStateException("Duplicate pregnancy column");
            }
        }
    }

    public static void verify(Definition d) throws IOException {
        var expected = new HashSet<String>();
        SCHEMA.columns().forEach((key, col) -> { if (col.kind() != null) expected.add(key); });
        for (var field : d.bindings().fields()) {
            if (field.page() != 1) continue;
            if (!expected.remove(field.key()) || field.readOnly() || SCHEMA.columns().get(field.key()).kind() != field.kind()) {
                throw new IOException("Invalid pregnancy field");
            }
        }
        if (!expected.isEmpty()) throw new IOException("Missing pregnancy fields");
    }

    public record Active(String id, String state, String edd, String weeks) {
        public boolean present() { return !id.isEmpty(); }
        public boolean closed() { return "C".equals(state); }
        @Override public String toString() { return "Active[redacted]"; }
    }

    public record Snapshot(Map<String, String> raw, Active active, String baseline, boolean superseded) {
        public boolean readOnly() { return superseded || active.closed(); }
        @Override public String toString() { return "PregnancySnapshot[redacted]"; }
    }

    public static Snapshot load(LoggedInInfo actor, int patient, int source, String requested) {
        return NativeRowTransaction.authorized(actor, patient, false, (connection, _) -> {
            var store = new NativeRowStore(connection, SCHEMA);
            store.verify();
            return read(store, actor, patient, source, requested, store.latest(patient, false), false);
        });
    }

    /** Called only inside the same transaction as a prevention insert or retirement. */
    public static Active lockEvent(LoggedInInfo actor, int patient, int source, String workflow, String baseline) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("Prevention write transaction required");
        }
        return NativeRowTransaction.authorized(actor, patient, false, (connection, security) -> {
            PatientRecordAccess.require(security, actor, Integer.toString(patient), "_prevention", "w");
            var store = new NativeRowStore(connection, SCHEMA);
            store.verify();
            var snapshot = read(store, actor, patient, source, workflow, store.latest(patient, true), true);
            if (snapshot.readOnly() || !snapshot.active().present() || !snapshot.active().id().equals(workflow)
                    || !snapshot.baseline().equals(baseline)) throw new ConcurrentModificationException();
            return snapshot.active();
        });
    }

    private static boolean newerRevision(Connection connection, int patient, int source, String workflow,
                                         boolean lock) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT ID FROM formRhImmuneGlobulin
                WHERE demographic_no=? AND workflowId=? AND ID>? LIMIT 1
                """ + (lock ? " FOR UPDATE" : ""))) {
            query.setInt(1, patient);
            query.setInt(2, Integer.parseInt(workflow));
            query.setInt(3, source);
            try (var result = query.executeQuery()) {
                return result.next();
            }
        }
    }

    private static Active historical(String id, Map<String, String> values) {
        String state = java.util.Objects.toString(values.get(STATE_FIELD), "");
        String end = values.get("edd");
        String edit = values.get(FORM_EDITED);
        if (end == null || end.length() < 10) return new Active(id, state, "", "");
        String due = end.substring(0, 10);
        return new Active(id, state, due, edit == null || edit.length() < 10
                ? "" : weeks(edit.substring(0, 10), due));
    }

    /** Completed weeks on the clinic calendar. Time of day and daylight saving cannot add a week. */
    public static String weeks(String day, String due) {
        if (day == null || due == null || day.isBlank() || due.isBlank()) return "";
        try {
            var start = LocalDate.parse(due).minusWeeks(40);
            long days = java.time.temporal.ChronoUnit.DAYS.between(start, LocalDate.parse(day));
            return days < 0 ? "Unknown" : Long.toString(days / 7);
        } catch (DateTimeParseException _) {
            // Preserve noncanonical imported dates and withhold the derived result.
            return "Unknown";
        }
    }

    private static Snapshot read(NativeRowStore store, LoggedInInfo actor, int patient, int source,
                                 String requested, int latest, boolean lock) throws SQLException {
        var values = source == 0 ? fresh(actor, patient) : store.read(patient, source, lock);
        String stored = storedWorkflow(values, requested, source);
        String workflow = stored != null ? stored : requested;
        var selected = source > 0 && stored == null ? new Active("", "", "", "")
                : active(store.connection(), patient, workflow, lock, source > 0);
        boolean superseded = stored != null && source > 0 && latest > source
                && newerRevision(store.connection(), patient, source, stored, lock);
        if (superseded || selected.closed()) {
            var past = historical(stored, values);
            selected = superseded ? past : new Active(stored, "C", past.edd(), past.weeks());
        }
        var meta = new HashMap<String, String>();
        meta.put(WORKFLOW_ID, selected.id());
        meta.put("currentState", selected.state());
        meta.put("completionDate", selected.edd());
        meta.put("latest", Integer.toString(latest));
        String fingerprint = SubmissionFingerprint.snapshot(new LegacyFormValues(values, Map.of(), meta));
        return new Snapshot(java.util.Collections.unmodifiableMap(values), selected, fingerprint, superseded);
    }

    private static String storedWorkflow(Map<String, String> values, String requested, int source) {
        String stored = values.get(WORKFLOW_ID);
        if ("0".equals(stored) || "-1".equals(stored)) stored = null;
        if (stored != null && requested != null && !stored.equals(requested)) {
            throw new SecurityException("Unrelated pregnancy");
        }
        // An imported unlinked form must never acquire a later pregnancy when reopened.
        if (source > 0 && stored == null && requested != null) throw new SecurityException("Unlinked form");
        return stored;
    }

    private static Map<String, String> fresh(LoggedInInfo actor, int patient) throws SQLException {
        var props = new FrmRhImmuneGlobulinRecord().getFormRecord(actor, patient, 0);
        if (!Integer.toString(patient).equals(props.getProperty("demographic_no"))) throw new SecurityException("Missing patient");
        var row = new HashMap<String, String>();
        SCHEMA.columns().forEach((key, col) -> row.put(key, props.getProperty(key)));
        for (var key : List.of(MOTHER_ABO, "motherRHtype", "motherAntibodies", "fatherABO", "fatherRHtype")) {
            if (row.get(key) != null && row.get(key).isBlank()) row.put(key, null);
        }
        if ("O".equalsIgnoreCase(row.get(MOTHER_ABO))) row.put(MOTHER_ABO, "o");
        return row;
    }

    private static Active active(Connection connection, int patient, String id, boolean lock, boolean history)
            throws SQLException {
        String sql = "SELECT ID, current_state, completion_date FROM workflow WHERE workflow_type='RH' AND demographic_no=?"
                + (id != null ? " AND ID=?" : " AND current_state <> 'C' ORDER BY ID LIMIT 2")
                + (lock ? " FOR UPDATE" : "");
        try (var query = connection.prepareStatement(sql)) {
            query.setString(1, Integer.toString(patient));
            if (id != null) query.setInt(2, Integer.parseInt(id));
            try (var result = query.executeQuery()) {
                if (result.next()) {
                    var due = result.getDate(3);
                    String state = result.getString(2);
                    if (!STATES.contains(state) || "C".equals(state) && !history) throw new ConcurrentModificationException();
                    var current = new Active(result.getString(1), state, due == null ? "" : due.toString(),
                            due == null ? "" : weeks(LocalDate.now().toString(), due.toString()));
                    if (result.next()) throw new ConcurrentModificationException("Select the matching pregnancy");
                    return current;
                }
            }
        }
        if (id != null) throw new SecurityException("Unavailable pregnancy");
        return new Active("", "", "", "");
    }

    public static int append(LoggedInInfo actor, int patient, int source, String requested, String baseline,
                             Definition d, JsonNode edits) {
        return NativeRowTransaction.authorized(actor, patient, true, (connection, _) -> {
            var store = new NativeRowStore(connection, SCHEMA);
            store.verify();
            int latest = store.latest(patient, true);
            var snapshot = read(store, actor, patient, source, requested, latest, true);
            if (!baseline.equals(snapshot.baseline()) || snapshot.readOnly()) {
                throw new ConcurrentModificationException("Pregnancy workflow changed");
            }
            String provider = actor.getLoggedInProviderNo();
            if (provider == null || !provider.matches("\\d{1,6}")) throw new IllegalArgumentException("Numeric author required");
            var values = apply(snapshot, d.bindings(), edits);
            values.put("provider_no", Integer.toString(Integer.parseInt(provider)));
            updateWorkflow(snapshot, values, edits, provider, patient);
            return store.append(patient, latest, values);
        });
    }

    private static void updateWorkflow(Snapshot snapshot, Map<String, String> values, JsonNode edits,
                                       String provider, int patient) throws SQLException {
        String id = snapshot.active().id();
        String state = values.get(STATE_FIELD);
        String end = values.get("edd");
        java.sql.Date due = end == null || end.isBlank() ? null : java.sql.Date.valueOf(end.substring(0, 10));
        if (!snapshot.active().present()) {
            int created = new WorkFlowState().addToWorkFlow("RH", provider, Integer.toString(patient), due, state);
            if (created <= 0) throw new IllegalStateException("Missing pregnancy");
            id = Integer.toString(created);
        } else if (edits.has("edd") || edits.has(STATE_FIELD)) {
            var workflow = new WorkFlowState();
            if (edits.has("edd")) workflow.updateWorkFlowState(id, state, due);
            else workflow.updateWorkFlowState(id, state);
        }
        values.put(WORKFLOW_ID, id);
    }

    static Map<String, String> apply(Snapshot snapshot, FormBindings bindings, JsonNode edits) {
        var row = new HashMap<>(snapshot.raw());
        row.put(STATE_FIELD, snapshot.active().present() ? snapshot.active().state() : WorkFlowState.INIT_STATE);
        if (!edits.isObject()) throw new IllegalArgumentException("Invalid pregnancy submission");
        var permitted = new HashMap<String, FormBindings.Field>();
        bindings.fields().stream().filter(f -> f.page() == 1 && !f.readOnly()).forEach(f -> permitted.put(f.key(), f));
        for (var entry : edits.properties()) {
            String key = entry.getKey();
            String answer = answer(snapshot, key, permitted.get(key), entry.getValue());
            row.put(key, answer);
        }
        for (var key : permitted.keySet()) {
            if (!key.endsWith("Yes")) continue;
            var opposite = key.substring(0, key.length() - 3) + "No";
            if ((edits.has(key) || edits.has(opposite)) && "1".equals(row.get(key)) && "1".equals(row.get(opposite))) {
                throw new IllegalArgumentException("Conflicting pregnancy answers");
            }
        }
        return row;
    }

    private static String answer(Snapshot snapshot, String key, FormBindings.Field field, JsonNode value) {
        var col = SCHEMA.columns().get(key);
        if (field == null || col == null || col.kind() != field.kind()
                || (col.flag() ? !value.isBoolean() : !value.isTextual())) {
            throw new IllegalArgumentException("Invalid pregnancy edit");
        }
        String answer;
        if (col.flag()) answer = value.booleanValue() ? "1" : "0";
        else answer = value.textValue();
        // The visible placeholder is longer than the legacy three-character blood group.
        if (field.kind() == Kind.SELECT && !STATE_FIELD.equals(key) && "Not Set".equals(answer)) {
            return null;
        }
        validateAnswer(snapshot, key, field, col, answer);
        if (col.type().startsWith("date")) answer = date(answer, "datetime".equals(col.type()));
        return answer;
    }

    private static void validateAnswer(Snapshot snapshot, String key, FormBindings.Field field,
                                       NativeRowForm.Column col, String answer) {
        if (STATE_FIELD.equals(key) && (!snapshot.active().present() || !STATES.contains(answer))
                || field.kind() == Kind.SELECT && !field.optionValues().contains(answer)
                || !col.fits(answer) || answer.indexOf(0) >= 0 || !java.nio.charset.StandardCharsets.UTF_8.newEncoder().canEncode(answer)) {
            throw new IllegalArgumentException("Invalid pregnancy answer");
        }
    }

    public static String date(String value, boolean timed) {
        if (value.isEmpty()) return null;
        try {
            var parsed = LocalDate.parse(value);
            if (parsed.getYear() >= 1900 && parsed.getYear() <= 3100) return parsed + (timed ? " 00:00:00" : "");
        } catch (DateTimeParseException _) {
            // Do not propagate the date or the driver's error to the caller.
        }
        throw new IllegalArgumentException("Invalid pregnancy date");
    }
}
