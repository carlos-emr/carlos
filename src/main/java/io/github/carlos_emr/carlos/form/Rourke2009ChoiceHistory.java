/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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

import static io.github.carlos_emr.carlos.form.LegacyRourkeRevision.identifier;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.form.model.FormRourke2009;
import io.github.carlos_emr.carlos.util.JDBCUtil;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.persistence.Column;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import java.beans.Introspector;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import javax.xml.parsers.ParserConfigurationException;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Carry untouched physical flags forward in the legacy, full-post 2009 editor. */
public final class Rourke2009ChoiceHistory {
    private static final String TABLE = "formRourke2009";
    private static final DateTimeFormatter DISPLAY_DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.ROOT);
    private static final DateTimeFormatter POSTED_DATE = DateTimeFormatter.ofPattern("d/M/uuuu", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter COMPACT_TIME = DateTimeFormatter.ofPattern("uuuuMMddHHmmss", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);
    private static final String VACCINE_OK = "p1_hepatitisVaccine1mOk";
    private static final String VACCINE_NO = "p1_hepatitisVaccine1mNo";
    private static final Set<String> FLAGS = mappedColumns(true);
    private static final Set<String> CONTROLS = formControls();
    // The combined JSP has no controls for these columns. The report can still read family history.
    private static final Set<String> UNRENDERED_TEXT = Set.of("c_famHistory", "c_lastVisited");
    private static final Map<String, String> OLD_BINDINGS = Map.of(
            "p3_introCowMilk9mOk", "p3_cereal9mOk",
            "p3_introCowMilk9mOkConcerns", "p3_cereal9mOkConcerns");

    private Rourke2009ChoiceHistory() {}

    // Reuse the legacy entity's physical names without materializing nullable values as primitives.
    static Set<String> mappedColumns(boolean flagsOnly) {
        var result = new HashSet<String>();
        for (var method : FormRourke2009.class.getDeclaredMethods()) {
            if (!method.getName().startsWith("get") || method.getReturnType() == void.class || method.getParameterCount() != 0) continue;
            if (flagsOnly && method.getReturnType() != byte.class) continue;
            var column = method.getAnnotation(Column.class);
            result.add(column == null ? Introspector.decapitalize(method.getName().substring(3)) : column.name());
        }
        return Set.copyOf(result);
    }

    // The BC-only flags and three columns with no editor must never be supplied by the browser.
    private static Set<String> formControls() {
        var result = new HashSet<>(FLAGS);
        result.removeAll(Set.of("p2_liquids6mNo", "p3_reachesNo", "p3_reachesOk"));
        return Set.copyOf(result);
    }

    // Add zero so JDBC cannot collapse a non-binary TINYINT(1) to true. Read just the
    // latest revision per visit, as the legacy export does, before loading its primitive fields.
    private static final String EXPORT_FLAGS = String.join(",", FLAGS.stream().sorted()
            .map(name -> LegacyFormColumns.quote(name) + " + 0").toList());

    /** The original XML builder loads the whole legacy entity. Some sites still have an older, narrower table. */
    public static boolean missingExportColumns(EntityManager em) {
        var names = new java.util.TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        LegacyFormColumns.read(em, TABLE).forEach(column -> names.add(column.name()));
        return !names.containsAll(mappedColumns(false));
    }

    public static boolean hasUnexportableVisit(EntityManager em, int patient) {
        var rows = em.createNativeQuery("""
                SELECT CAST(formCreated AS CHAR(10)), %s
                FROM formRourke2009
                WHERE demographic_no = ? AND (formCreated IS NULL OR ID IN (
                      SELECT MAX(ID) FROM formRourke2009 WHERE demographic_no = ? GROUP BY formCreated))
                """.formatted(EXPORT_FLAGS), Object[].class).setParameter(1, patient).setParameter(2, patient).getResultList();
        for (Object row : rows) {
            Object[] values = (Object[]) row;
            if (values[0] == null || values[0].toString().startsWith("0000-")) return true;
            for (int i = 1; i < values.length; i++) {
                if (!(values[i] instanceof Number flag) || (flag.intValue() != 0 && flag.intValue() != 1)) return true;
            }
        }
        return false;
    }

    /** Only the fixed relation's physical metadata and the read operation determine the SQL. */
    private static String visitSql(EntityManager em, List<LegacyFormColumns.Column> columns, boolean latest) {
        // The projection aliases the text representation as ID. Order by the physical number so 10 follows 9.
        String condition = latest ? " ORDER BY v.ID DESC LIMIT 1 FOR UPDATE" : " AND v.ID = ?";
        return "SELECT " + LegacyFormColumns.projection(em, columns) + " FROM formRourke2009 v WHERE v.demographic_no = ?" + condition;
    }

    /** Nullable TINYINT fields and site-added flags cannot be hydrated as primitive entity properties. */
    private static Map<String, String> visit(EntityManager em, List<LegacyFormColumns.Column> columns, int patient, int id, boolean latest) {
        var query = em.createNativeQuery(visitSql(em, columns, latest), Tuple.class).setParameter(1, patient);
        if (!latest) query.setParameter(2, id);
        return values(columns, (Tuple) query.getSingleResultOrNull());
    }

    private static Map<String, String> values(List<LegacyFormColumns.Column> columns, Tuple row) {
        Map<String, String> result = new LinkedHashMap<>();
        if (row != null) {
            for (var column : columns) result.put(column.name(), Objects.toString(row.get(column.name()), null));
        }
        return result;
    }

    public static Properties read(EntityManager em, int patient, int id) {
        var columns = LegacyFormColumns.read(em, TABLE);
        var values = visit(em, columns, patient, id, false);
        if (values.isEmpty()) throw new SecurityException("Exact form revision unavailable");
        var properties = new Properties();
        for (var column : columns) {
            String value = values.get(column.name());
            if (FrmRecordHelp.isBooleanColumnType(column.type())) {
                value = "1".equals(value) ? "checked='checked'" : "";
            } else if (column.type().equals("date")) {
                value = value == null || value.startsWith("0000-") ? "" : LocalDate.parse(value).format(DISPLAY_DATE);
            } else if (column.type().equals("timestamp")) {
                value = value == null || value.startsWith("0000-") ? "" : UtilDateUtilities.DateToString(Timestamp.valueOf(value), "yyyy/MM/dd HH:mm:ss");
            } else {
                value = Objects.toString(value, "").trim();
            }
            properties.setProperty(column.name(), value);
        }
        return properties;
    }

    /** Keep the binding order with its placeholders. Posted fields cannot add a column or set the generated ID. */
    private record VisitInsert(String statement, List<LegacyFormColumns.Column> inputs) {
        static VisitInsert prepare(EntityManager em, List<LegacyFormColumns.Column> columns, boolean returning) {
            var inputs = columns.stream().filter(column -> !column.name().equalsIgnoreCase("ID")).toList();
            var fields = String.join(",", inputs.stream().map(LegacyFormColumns.Column::quoted).toList());
            var bindings = String.join(",", Collections.nCopies(inputs.size(), "?"));
            String prefix = LegacyFormColumns.isH2(em) ? "" : "SET STATEMENT sql_mode='STRICT_ALL_TABLES,ALLOW_INVALID_DATES' FOR ";
            String result = returning ? " RETURNING " + LegacyFormColumns.projection(em, columns) : "";
            return new VisitInsert(prefix + "INSERT INTO formRourke2009 (" + fields + ") VALUES (" + bindings + ")" + result, inputs);
        }
    }

    /**
     * Append on the locked chart. The SQL identifiers come exclusively from the fixed table's physical schema.
     *
     * @param em                EntityManager bound to the active writable transaction
     * @param posted            Properties submitted form values
     * @param originalFormTable OriginalFormTable guard ensuring the engine does not own this table
     * @return int generated row id
     * @throws SQLException if the table is not writable or insert fails
     */
    public static int append(EntityManager em, Properties posted, OriginalFormTable originalFormTable) throws SQLException {
        var columns = LegacyFormColumns.read(em, TABLE);
        var retained = retained(em, columns, posted);
        originalFormTable.requireWritable(TABLE);
        int patient = identifier(posted.getProperty("demographic_no"));
        NativeFormArchive archive = NativeFormArchive.enabled() ? reserve(em, patient) : null;
        boolean durable = archive != null && !canRollBackInsert(em);
        var plan = VisitInsert.prepare(em, columns, durable);
        var insert = durable ? em.createNativeQuery(plan.statement(), Tuple.class) : em.createNativeQuery(plan.statement());
        for (int i = 0; i < plan.inputs().size(); i++) {
            var column = plan.inputs().get(i);
            Object value = retained.containsKey(column.name()) ? retained.get(column.name()) : input(column, posted, archive);
            insert.setParameter(i + 1, value);
        }
        if (durable) {
            // Aria and MyISAM cannot undo this insert. Obtain the ID and snapshot in that same statement.
            Tuple saved = (Tuple) insert.getSingleResult();
            int id = Integer.parseInt(saved.get("ID").toString());
            try {
                scheduleCopy(archive, values(columns, saved));
            } catch (RuntimeException | ParserConfigurationException failure) {
                // Match NativeFormArchive's optional-copy policy. Retrying a durable insert could duplicate a visit.
                MiscUtils.getLogger().error("Unable to prepare XML for a saved Rourke visit ({})", failure.getClass().getSimpleName());
            }
            return id;
        }
        if (insert.executeUpdate() != 1) throw new FormStorageUnavailableException();
        String sql = FrmRecordHelp.lastInsertedIdSql(CarlosProperties.getInstance().getProperty("db_type", ""));
        int id = ((Number) em.createNativeQuery(sql).getSingleResult()).intValue();
        if (id <= 0) throw new FormStorageUnavailableException();
        if (archive != null) {
            try {
                scheduleCopy(archive, visit(em, columns, patient, id, false));
            } catch (ParserConfigurationException failure) {
                throw new IllegalStateException(failure);
            }
        }
        return id;
    }

    private static NativeFormArchive reserve(EntityManager em, int patient) {
        Timestamp now = NativeFormArchive.currentSecond();
        var occupied = new ArrayList<Date>();
        for (Object value : em.createNativeQuery("SELECT formEdited FROM formRourke2009 WHERE demographic_no = ? AND formEdited >= ?")
                .setParameter(1, patient).setParameter(2, now).getResultList()) {
            occupied.add(value instanceof LocalDateTime time ? Timestamp.valueOf(time) : (Date) value);
        }
        return NativeFormArchive.reserve(TABLE, patient, now, occupied);
    }

    private static void scheduleCopy(NativeFormArchive archive, Map<String, String> row) throws ParserConfigurationException {
        String storedTime = row.get("formEdited");
        if (storedTime == null || !archive.timestamp().equals(Timestamp.valueOf(storedTime))) throw new FormStorageUnavailableException();
        archive.afterCommit(JDBCUtil.formDocument(row));
    }

    // The reservation query pins the table definition. Reject triggers that could change the edit
    // time after an irreversible insert. Transactional tables can still roll the entire visit back.
    private static boolean canRollBackInsert(EntityManager em) {
        if (LegacyFormColumns.isH2(em)) return true;
        var engines = em.createNativeQuery("""
                SELECT t.ENGINE FROM information_schema.TABLES t
                 WHERE t.TABLE_SCHEMA = DATABASE() AND t.TABLE_NAME = ? AND t.TABLE_TYPE = 'BASE TABLE'
                   AND (t.ENGINE = 'InnoDB' OR NOT EXISTS (
                        SELECT 1 FROM information_schema.TRIGGERS g
                         WHERE g.EVENT_OBJECT_SCHEMA = t.TABLE_SCHEMA AND g.EVENT_OBJECT_TABLE = t.TABLE_NAME
                           AND g.EVENT_MANIPULATION = 'INSERT'))
                """).setParameter(1, TABLE).getResultList();
        if (engines.size() != 1) throw new FormStorageUnavailableException();
        return "InnoDB".equals(engines.getFirst());
    }

    private static Object input(LegacyFormColumns.Column column, Properties posted, NativeFormArchive archive) {
        String value = posted.getProperty(column.name());
        if (FrmRecordHelp.isBooleanColumnType(column.type())) return "on".equalsIgnoreCase(value) || "checked='checked'".equalsIgnoreCase(value) ? 1 : 0;
        boolean edited = "formEdited".equalsIgnoreCase(column.name());
        // SimpleDateFormat would silently roll an impossible visit date forward, or discard invalid text.
        try {
            if (column.type().equals("date")) {
                if (edited) return LocalDate.now();
                if (value == null || value.isBlank()) return null;
                return LocalDate.parse(value.strip(), value.contains("/") ? POSTED_DATE : DateTimeFormatter.ISO_LOCAL_DATE);
            }
            if (column.type().equals("timestamp")) {
                if (edited) return archive == null ? NativeFormArchive.currentSecond() : archive.timestamp();
                if (value == null || value.isBlank()) return null;
                return LocalDateTime.parse(value.strip(), COMPACT_TIME);
            }
        } catch (DateTimeParseException invalid) {
            throw new IllegalArgumentException("Invalid Rourke visit date or time");
        }
        return value;
    }

    /** Only the exact current revision on the authorized chart can supply missing form controls. */
    static Map<String, Object> retained(EntityManager em, List<LegacyFormColumns.Column> columns, Properties posted) throws SQLException {
        int patient = identifier(posted.getProperty("demographic_no"));
        String id = posted.getProperty("ID");
        String selected = posted.getProperty("formId");
        int source = identifier(selected == null || selected.isEmpty() ? id : selected);
        if (patient == 0 || id != null && identifier(id) != source) throw new StaleFormRevisionException();
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly() || !em.isJoinedToTransaction()) {
            throw new SQLException("Rourke 2009 requires a writable transaction");
        }
        Number chart = (Number) em.createNativeQuery("SELECT demographic_no FROM demographic WHERE demographic_no = ? FOR UPDATE")
                .setParameter(1, patient).getSingleResultOrNull();
        if (chart == null || chart.intValue() != patient) throw new StaleFormRevisionException();
        if (source == 0) {
            refuseIf(conflictingVaccination(posted, Map.of()));
            return Map.of();
        }
        var row = visit(em, columns, patient, source, true);
        if (!Integer.toString(source).equals(row.get("ID"))) throw new StaleFormRevisionException();
        return preservedValues(columns, row, posted);
    }

    private static Map<String, Object> preservedValues(List<LegacyFormColumns.Column> columns, Map<String, String> row, Properties posted) {
        String marker = posted.getProperty("__clearedChoices");
        var cleared = clearList(marker);
        boolean filtered = marker != null && "2".equals(posted.getProperty("__choiceHistoryVersion"));
        var submitted = new HashSet<>(posted.stringPropertyNames());
        submitted.retainAll(CONTROLS);
        var retained = new HashMap<String, Integer>();
        var values = new HashMap<String, Object>();
        for (var column : columns) {
            String key = column.name();
            if (UNRENDERED_TEXT.contains(key)) values.put(key, row.get(key));
            if (!FrmRecordHelp.isBooleanColumnType(column.type())) continue;
            Integer raw = row.get(key) == null ? null : Integer.valueOf(row.get(key));
            String answer = posted.getProperty(key);
            submitted.remove(key);
            if (marker == null) checkOriginalBinding(row, key, raw, answer != null);
            if (!filtered) verifyHistoricalHint(key, raw, answer);
            if (keep(key, raw, answer, cleared.remove(key), marker == null)) {
                retained.put(key, raw);
            }
        }
        refuseIf(!cleared.isEmpty() || !submitted.isEmpty());
        verifyVaccination(row, posted, retained);
        values.putAll(retained);
        return values;
    }

    private static Set<String> clearList(String marker) {
        var cleared = new HashSet<String>();
        if (marker != null && !marker.isEmpty()) cleared.addAll(Arrays.asList(marker.split(" ", -1)));
        return cleared;
    }

    // A pre-upgrade or cached handler can submit a displayed hint without a deliberate selection.
    private static void verifyHistoricalHint(String key, Integer raw, String answer) {
        refuseIf(answer != null && key.endsWith("NotDiscussed") && !Integer.valueOf(1).equals(raw));
    }

    // An older Guide I window could leave both options checked. Accept only a conflict
    // already present in the source. A deliberate correction to one answer is permitted.
    private static void verifyVaccination(Map<String, String> row, Properties posted, Map<String, Integer> retained) {
        if (conflictingVaccination(posted, retained)) {
            refuseIf(!"1".equals(row.get(VACCINE_OK)) || !"1".equals(row.get(VACCINE_NO)));
        }
    }

    private static boolean conflictingVaccination(Properties posted, Map<String, Integer> retained) {
        return selected(VACCINE_OK, posted, retained) && selected(VACCINE_NO, posted, retained);
    }

    private static boolean selected(String key, Properties posted, Map<String, Integer> retained) {
        if (Integer.valueOf(1).equals(retained.get(key))) return true;
        return switch (posted.getProperty(key, "").toLowerCase(Locale.ROOT)) {
            case "on", "checked='checked'" -> true;
            default -> false;
        };
    }

    // Older Guide III windows displayed the cereal answers in two milk controls. A changed answer
    // matching that display is ambiguous. An edit away from it is an intentional change.
    private static void checkOriginalBinding(Map<String, String> row, String key, Integer raw, boolean checked) {
        var displayed = OLD_BINDINGS.get(key);
        if (displayed != null && checked != Integer.valueOf(1).equals(raw) && checked == "1".equals(row.get(displayed))) {
            throw new StaleFormRevisionException();
        }
    }

    private static boolean keep(String key, Integer raw, String posted, boolean cleared, boolean oldWindow) {
        boolean selected = Integer.valueOf(1).equals(raw);
        boolean unknown = raw != null && !selected && raw != 0;
        if (!CONTROLS.contains(key) || unknown) {
            refuseIf(cleared || posted != null);
            return true;
        }
        if (cleared) {
            refuseIf(!selected || posted != null);
            return false;
        }
        if (posted == null) return !oldWindow || !selected;
        refuseIf(!"on".equals(posted) && !"checked='checked'".equals(posted));
        return false;
    }

    private static void refuseIf(boolean ambiguous) {
        if (ambiguous) throw new StaleFormRevisionException();
    }
}
