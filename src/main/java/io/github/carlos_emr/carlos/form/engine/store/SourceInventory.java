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
package io.github.carlos_emr.carlos.form.engine.store;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource.Access;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource.Listing;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource.Relation;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource.Write;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Where this site keeps historical form records ({@code native_form_source}). It decides which relations may be read and
 * written at all. Packages only cite its keys.
 */
@Service
public class SourceInventory {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String SELECT = "SELECT * FROM native_form_source";
    /** The same statement as in the migration that creates the table. */
    static final String REGISTERED = """
            INSERT IGNORE INTO native_form_source (source_key, label, form_names, origin, relations, access_policy, counts, listed,
                                            write_mode, lastUpdateUser)
            SELECT found.relation, found.label, found.form_names, 'carlos',
                   JSON_COMPACT(JSON_MERGE_PATCH('{}', JSON_OBJECT('record', JSON_OBJECT('table', found.relation,
                       'id', found.id_column, 'patient', found.patient_column, 'created', found.created_column,
                       'edited', found.edited_column, 'author', found.author_column)))),
                   '{}', 'revisions', 'listed', 'none', 'system'
              FROM (SELECT c.relation, MIN(e.form_name) AS label,
                           JSON_ARRAYAGG(DISTINCT e.form_name ORDER BY e.form_name) AS form_names,
                           MAX(c.id_column) AS id_column, MAX(c.patient_column) AS patient_column, MAX(c.created_column) AS created_column,
                           MAX(c.edited_column) AS edited_column, MAX(c.author_column) AS author_column
                      FROM encounterForm e
                      JOIN (SELECT TABLE_NAME AS relation,
                                   MAX(IF(EXTRA LIKE '%auto_increment%', COLUMN_NAME, NULL)) AS id_column,
                                   MAX(IF(LOWER(COLUMN_NAME) = 'demographic_no' AND DATA_TYPE IN ('int', 'bigint'), COLUMN_NAME, NULL)) AS patient_column,
                                   MAX(IF(LOWER(COLUMN_NAME) = 'formcreated', COLUMN_NAME, NULL)) AS created_column,
                                   MAX(IF(LOWER(COLUMN_NAME) = 'formedited', COLUMN_NAME, NULL)) AS edited_column,
                                   MAX(IF(LOWER(COLUMN_NAME) = 'provider_no', COLUMN_NAME, NULL)) AS author_column
                              FROM information_schema.COLUMNS
                             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME NOT LIKE 'native\\\\_form\\\\_%'
                             GROUP BY TABLE_NAME
                            HAVING id_column IS NOT NULL AND patient_column IS NOT NULL) c ON BINARY c.relation = BINARY e.form_table
                     WHERE e.form_name <> '' AND e.form_table REGEXP '^[A-Za-z][A-Za-z0-9_]{0,63}$'
                     GROUP BY c.relation) found
              LEFT JOIN native_form_source known ON known.source_key = found.relation
             WHERE known.source_key IS NULL
            """;
    private final StoreJdbc jdbc;
    private final LiveTableLoader tables;
    private final TransactionTemplate own;

    SourceInventory(StoreJdbc jdbc, LiveTableLoader tables, PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.tables = tables;
        own = new TransactionTemplate(transactions);
        own.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        own.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /** Why one source of a site inventory was not applied. The stored source stays as it was. */
    public record Problem(String source, String message) { }

    /** Thrown for one source, before anything of it is written. */
    private static final class Refused extends Exception {
        private static final long serialVersionUID = 1L;

        Refused(String message) {
            super(message);
        }
    }

    List<HistorySource> all() {
        return jdbc.read(() -> jdbc.sql(SELECT + " ORDER BY source_key").query((row, index) -> source(row)).list());
    }

    Optional<HistorySource> find(String key) {
        if (key == null) return Optional.empty();
        return jdbc.read(() -> jdbc.sql(SELECT + " WHERE source_key = ?").param(key).query((row, index) -> source(row)).optional());
    }

    /** Sources that {@link #apply} took from the inventory of the site. */
    Set<String> siteKeys() {
        return jdbc.read(() -> Set.copyOf(jdbc.sql("SELECT source_key FROM native_form_source WHERE lastUpdateUser = 'inventory'").query(String.class).list()));
    }

    /** Source that owns this row of a record relation. Several sources can share a relation with different fixed columns. */
    Optional<String> keyOf(String table, int demographicNo, int record) {
        var candidates = all().stream().filter(source -> source.relations().get("record").table().equals(table)).toList();
        if (candidates.size() == 1) return Optional.of(candidates.getFirst().key());
        for (HistorySource source : candidates) {
            if (jdbc.sql("SELECT COUNT(*) FROM native_form_revision WHERE source_key = ? AND source_record_id = ? AND demographic_no = ?")
                    .params(source.key(), record, demographicNo).query(Integer.class).single() > 0) return Optional.of(source.key());
            try {
                LiveTable live = tables.find(table).orElseThrow();
                var scope = MappedLayout.scope(live, source.relations().get("record"));
                if (!jdbc.sql("SELECT 1 FROM " + live.quoted() + scope.where()).params(scope.values(record, demographicNo)).query(Integer.class).list().isEmpty()) {
                    return Optional.of(source.key());
                }
            } catch (StorageMismatch unreadable) {
                // Another source of the same relation can still match.
            }
        }
        return Optional.empty();
    }

    /**
     * Next identifier of a frozen source, allocated in its own short {@code REQUIRES_NEW} transaction so the row lock
     * on {@code native_form_source} is released immediately rather than held across the caller's full save transaction.
     */
    int nextId(String key) {
        return own.execute(status -> jdbc.write(() -> {
            int rows = jdbc.sql("UPDATE native_form_source SET next_id = LAST_INSERT_ID(next_id) + 1 WHERE source_key = ? AND write_mode = 'frozen' AND next_id IS NOT NULL").param(key).update();
            if (rows != 1) throw new StoreRefusal(StoreRefusal.Code.READ_ONLY, "Source " + key + " is not frozen");
            return jdbc.sql("SELECT LAST_INSERT_ID()").query(Integer.class).single();
        }));
    }

    /**
     * Registers new relations of {@code encounterForm} as history, then adds what a reviewed inventory says. It can be
     * repeated at any time. It never deletes a source, never points a source at another relation, never thaws a frozen one and
     * never lowers its high-water mark. It uses a transaction of its own.
     *
     * @param inventory content of {@code inventory.json} that has passed its schema, null when the site has none
     * @param province two-letter code of this site
     * @return sources that were refused; the others are applied
     */
    public List<Problem> apply(JsonNode inventory, String province) {
        return own.execute(status -> jdbc.write(() -> {
            registerEncounterForms();
            var problems = new ArrayList<Problem>();
            if (inventory == null) return problems;
            var touchedTables = new LinkedHashSet<String>();
            for (JsonNode source : inventory.path("sources")) {
                if (source.has("provinces") && !contains(source.get("provinces"), province)) continue;
                source.path("relations").fields().forEachRemaining(entry -> {
                    String table = entry.getValue().path("table").asText("");
                    if (!table.isEmpty()) touchedTables.add(table);
                });
            }
            if (!touchedTables.isEmpty()) tables.forget(touchedTables);
            for (JsonNode source : inventory.path("sources")) {
                if (source.has("provinces") && !contains(source.get("provinces"), province)) continue;
                String key = source.get("key").asText();
                try {
                    apply(key, source);
                } catch (Refused refused) {
                    problems.add(new Problem(key, refused.getMessage()));
                }
            }
            return problems;
        }));
    }

    private void registerEncounterForms() {
        for (int attempt = 1; ; attempt++) {
            try {
                jdbc.update(REGISTERED, List.of());
                return;
            } catch (RuntimeException failure) {
                if (attempt >= 5 || !isTableDefinitionChanged(failure)) throw failure;
            }
        }
    }

    private static boolean isTableDefinitionChanged(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && (sql.getErrorCode() == 1684 || sql.getErrorCode() == 1412)) return true;
        }
        return false;
    }

    /** A row of the table with its JSON columns as trees. */
    private record Row(String label, JsonNode names, String origin, ObjectNode relations, JsonNode access, String counts, String listed, String write,
                       Integer highWater, Integer next) { }

    private void apply(String key, JsonNode given) throws Refused {
        Optional<Row> stored = jdbc.sql(SELECT + " WHERE source_key = ? FOR UPDATE").param(key).query((row, index) -> new Row(row.getString("label"),
                json(row.getString("form_names")), row.getString("origin"), (ObjectNode) json(row.getString("relations")), json(row.getString("access_policy")),
                row.getString("counts"), row.getString("listed"), row.getString("write_mode"), row.getObject("high_water_id", Integer.class),
                row.getObject("next_id", Integer.class))).optional();
        Row old = stored.orElseGet(() -> new Row(null, JSON.createArrayNode(), "carlos", JSON.createObjectNode(), JSON.createObjectNode(), "revisions", "listed", "none", null, null));
        ObjectNode relations = relations(old.relations(), given.get("relations"));
        JsonNode record = relations.get("record");
        if (stored.isPresent() && !record.get("table").equals(old.relations().at("/record/table"))) throw new Refused("The record relation of a source cannot change");
        Map<String, String> match = texts(record.path("match"));
        for (HistorySource other : all()) {
            Relation theirs = other.relations().get("record");
            if (!other.key().equals(key) && theirs.table().equalsIgnoreCase(record.get("table").asText()) && !areSeparate(theirs.match(), match)) {
                throw new Refused("The relation " + theirs.table() + " is registered as " + other.key() + "; use that key");
            }
        }
        if (stored.isPresent()) verifyNoneLost(record, texts(old.relations().at("/record/match")), match);
        String write = given.path("write").asText(old.write());
        if (old.write().equals("frozen") && !write.equals("frozen")) throw new Refused("A frozen source cannot be written again");
        Integer highWater = old.highWater();
        Integer next = old.next();
        if (write.equals("frozen")) {
            int last = lastIdentifier(record);
            if (highWater == null || last > highWater) {
                if (highWater != null && (next == null || next != highWater + 1)) throw new Refused("The source has new rows after records continued elsewhere");
                highWater = last;
                next = last + 1;
            }
        }
        var names = new TreeSet<String>();
        old.names().forEach(name -> names.add(name.asText()));
        given.path("names").forEach(name -> names.add(name.asText()));
        var row = new Row(given.get("label").asText(), JSON.valueToTree(names), given.path("origin").asText(old.origin()), relations,
                given.has("access") ? given.get("access") : old.access(), given.path("counts").asText(old.counts()), given.path("listed").asText(old.listed()),
                write, highWater, next);
        if (row.equals(old)) {
            // Also a clinic that repeats what CARLOS had decided has made a choice of its own, see siteKeys.
            jdbc.sql("UPDATE native_form_source SET lastUpdateUser = 'inventory' WHERE source_key = ? AND lastUpdateUser <> 'inventory'").param(key).update();
            return;
        }
        jdbc.sql("""
                INSERT INTO native_form_source (label, form_names, origin, relations, access_policy, counts, listed, write_mode, high_water_id, next_id, lastUpdateUser, source_key)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'inventory', ?)
                ON DUPLICATE KEY UPDATE label = VALUES(label), form_names = VALUES(form_names), origin = VALUES(origin), relations = VALUES(relations),
                    access_policy = VALUES(access_policy), counts = VALUES(counts), listed = VALUES(listed), write_mode = VALUES(write_mode),
                    high_water_id = VALUES(high_water_id), next_id = VALUES(next_id), lastUpdateUser = VALUES(lastUpdateUser)""")
                .params(row.label(), row.names().toString(), row.origin(), row.relations().toString(), row.access().toString(), row.counts(), row.listed(), row.write(),
                        row.highWater(), row.next(), key).update();
    }

    /** Whether no row can belong to both sources. Otherwise the chart would list a record twice, under two names. */
    private static boolean areSeparate(Map<String, String> one, Map<String, String> other) {
        return one.entrySet().stream().anyMatch(column -> other.containsKey(column.getKey()) && !other.get(column.getKey()).equals(column.getValue()));
    }

    /** Fixed columns that an inventory adds later must not take saved records out of the chart. */
    private void verifyNoneLost(JsonNode record, Map<String, String> before, Map<String, String> after) throws Refused {
        if (before.entrySet().containsAll(after.entrySet())) return;
        LiveTable table = tables.find(record.get("table").asText()).orElseThrow(() -> new Refused("The rows of a missing relation cannot be limited"));
        var values = new ArrayList<Object>();
        String had = condition(table, before, values);
        String keeps = condition(table, after, values);
        if (!jdbc.sql("SELECT 1 FROM " + table.quoted() + " WHERE " + had + " AND NOT " + keeps + " LIMIT 1").params(values).query(Integer.class).list().isEmpty()) {
            throw new Refused("The source has saved records that do not match");
        }
    }

    /** Never NULL, so that a row without a value counts as one that does not match. */
    private static String condition(LiveTable table, Map<String, String> match, List<Object> values) throws Refused {
        var parts = new ArrayList<String>(List.of("TRUE"));
        for (var fixed : match.entrySet()) {
            LiveTable.Column column = table.columns().get(fixed.getKey());
            if (column == null) throw new Refused("The relation has no column " + fixed.getKey());
            parts.add("COALESCE(" + column.is() + ", FALSE)");
            values.addAll(column.isValues(fixed.getValue()));
        }
        return "(" + String.join(" AND ", parts) + ")";
    }

    /** A given role replaces the stored one. Identifying columns that the inventory leaves out come from the live relation. */
    private ObjectNode relations(ObjectNode stored, JsonNode given) {
        ObjectNode relations = stored.deepCopy();
        given.properties().forEach(role -> {
            ObjectNode relation = role.getValue().deepCopy();
            if (relation.has("match")) relation.set("match", JSON.valueToTree(texts(relation.get("match"))));
            if (role.getKey().equals("record")) {
                stored.path("record").properties().forEach(known -> {
                    if (!known.getKey().equals("match") && !relation.has(known.getKey())) relation.set(known.getKey(), known.getValue());
                });
                tables.find(relation.get("table").asText()).ifPresent(live -> live.columns().values().forEach(column -> {
                    if (column.automatic() && !relation.has("id")) relation.put("id", column.name());
                    if (column.name().equalsIgnoreCase("demographic_no") && !relation.has("patient")) relation.put("patient", column.name());
                }));
            }
            // A relation that this site never had is not granted. One that it had stays, so that its absence is noticed.
            boolean isAbsent = !role.getKey().equals("record") && !stored.has(role.getKey()) && tables.find(relation.path("table").asText()).isEmpty();
            if (!isAbsent) relations.set(role.getKey(), relation);
        });
        return relations;
    }

    private int lastIdentifier(JsonNode record) throws Refused {
        LiveTable table = tables.find(record.get("table").asText()).orElseThrow(() -> new Refused("A missing relation cannot be frozen"));
        LiveTable.Column id = table.columns().get(record.path("id").asText());
        if (id == null) throw new Refused("The relation has no identifier column " + record.path("id").asText());
        // The counter also covers rows that were deleted, whose numbers may still be in links and audit records.
        return jdbc.sql("SELECT GREATEST(COALESCE((SELECT MAX(" + id.quoted() + ") FROM " + table.quoted() + "), 0), COALESCE((SELECT CASE WHEN AUTO_INCREMENT > 0 THEN AUTO_INCREMENT - 1 ELSE 0 END FROM information_schema.TABLES"
                + " WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?), 0))").param(table.name()).query(Integer.class).single();
    }

    private static HistorySource source(ResultSet row) throws SQLException {
        var relations = new LinkedHashMap<String, Relation>();
        json(row.getString("relations")).properties().forEach(role -> relations.put(role.getKey(), relation(role.getValue())));
        var names = new LinkedHashSet<String>();
        json(row.getString("form_names")).forEach(name -> names.add(name.asText()));
        boolean frozen = row.getString("write_mode").equals("frozen");
        return new HistorySource(row.getString("source_key"), row.getString("label"), names, row.getString("origin"), relations,
                row.getString("counts").equals("revisions"), access(row.getString("access_policy")), Listing.valueOf(row.getString("listed").toUpperCase(Locale.ROOT)),
                Write.valueOf(row.getString("write_mode").toUpperCase(Locale.ROOT)), frozen ? row.getInt("high_water_id") + 1 : 0);
    }

    static Relation relation(JsonNode relation) {
        return new Relation(text(relation, "table"), text(relation, "id"), text(relation, "patient"), text(relation, "owner"), text(relation, "created"),
                text(relation, "edited"), text(relation, "author"), texts(relation.path("match")));
    }

    static Access access(String json) {
        JsonNode access = json(json);
        var require = new ArrayList<String>();
        access.path("require").forEach(object -> require.add(object.asText()));
        Set<String> excluded = new LinkedHashSet<>();
        access.path("denyWhenExcluded").forEach(object -> excluded.add(object.asText()));
        String right = access.path("right").isTextual() ? access.get("right").asText() : null;
        return new Access(require, excluded, access.path("authorOnly").asBoolean(), right);
    }

    private static String text(JsonNode relation, String member) {
        return relation.path(member).isTextual() ? relation.get(member).asText() : null;
    }

    private static Map<String, String> texts(JsonNode match) {
        var texts = new LinkedHashMap<String, String>();
        match.properties().forEach(column -> texts.put(column.getKey(), column.getValue().asText()));
        return texts;
    }

    private static boolean contains(JsonNode list, String text) {
        for (JsonNode element : list) if (element.asText().equals(text)) return true;
        return false;
    }

    private static JsonNode json(String text) {
        try {
            return JSON.readTree(text);
        } catch (JsonProcessingException damaged) {
            // The message would quote the stored text.
            throw new IllegalStateException("A JSON column of native_form_source is damaged");
        }
    }
}
