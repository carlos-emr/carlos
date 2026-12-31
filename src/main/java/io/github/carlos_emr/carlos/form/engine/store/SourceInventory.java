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
package io.github.carlos_emr.carlos.form.engine.store;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource.Access;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource.Listing;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource.Relation;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource.Write;
import io.github.carlos_emr.carlos.form.model.nativeforms.NativeFormSource;
import jakarta.persistence.LockModeType;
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
    private final FormPersistence persistence;
    private final LiveTableLoader tables;
    private final TransactionTemplate own;

    SourceInventory(FormPersistence persistence, LiveTableLoader tables, PlatformTransactionManager transactions) {
        this.persistence = persistence;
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

    /**
     * Resolve the site's approved writers. Each activation has its own {@code REQUIRES_NEW},
     * read-committed transaction. A {@link StoreRefusal} during one activation becomes a
     * decision with a problem for that form. A subsequent failure cannot undo earlier commits.
     * Read-only callers and empty plan lists only read the existing bindings.
     *
     * @param plans List of approved, uncontested active FormPlans
     * @param inventory JsonNode containing the approved inventory, or null if none is supplied
     * @param refused List of String source keys rejected while applying that inventory
     * @param readOnly boolean indicating a reader such as the CDS CLI
     * @return Map from logical form id to the saved or newly evaluated writer decision
     * @throws StoreRefusal if the initial binding or site history query fails
     * @throws org.springframework.transaction.TransactionException if a transaction cannot start or finish
     */
    public Map<String, WriterBindings.Decision> writers(List<FormPlan> plans, JsonNode inventory, List<String> refused, boolean readOnly) {
        var bindings = new WriterBindings(persistence, tables, this);
        if (readOnly || plans.isEmpty()) return persistence.read(bindings::saved);
        var decisions = new LinkedHashMap<>(persistence.read(bindings::saved));
        var history = persistence.read(bindings::history);
        for (var plan : plans) {
            try {
                decisions.put(plan.id(), own.execute(status -> persistence.write(() -> bindings.activate(plan, inventory, refused, history))));
            } catch (StoreRefusal unavailable) {
                var prior = decisions.get(plan.id());
                decisions.put(plan.id(), new WriterBindings.Decision(prior != null && prior.generic(),
                        "Cannot inspect " + plan.registration().historySources() + ". Check database access and reconcile before activation."));
            }
        }
        return Map.copyOf(decisions);
    }

    List<HistorySource> all() {
        return persistence.read(() -> persistence.em.createQuery("select s from NativeFormSource s order by s.sourceKey", NativeFormSource.class)
                .getResultList().stream().map(SourceInventory::source).toList());
    }

    Optional<HistorySource> find(String key) {
        if (key == null) return Optional.empty();
        return persistence.read(() -> Optional.ofNullable(persistence.em.find(NativeFormSource.class, key)).map(SourceInventory::source));
    }

    /** Sources that {@link #apply} took from the inventory of the site. */
    Set<String> siteKeys() {
        return persistence.read(() -> Set.copyOf(persistence.em.createQuery(
                "select s.sourceKey from NativeFormSource s where s.lastUpdateUser = 'inventory'", String.class).getResultList()));
    }

    /** Source that owns this row of a record relation. Several sources can share a relation with different fixed columns. */
    Optional<String> keyOf(String table, int demographicNo, int record) {
        var candidates = all().stream().filter(source -> source.relations().get("record").table().equals(table)).toList();
        if (candidates.size() == 1) return Optional.of(candidates.getFirst().key());
        for (HistorySource source : candidates) {
            if (persistence.em.createQuery("""
                    select count(r) from NativeFormRevision r where r.sourceKey = :source and r.sourceRecordId = :record and r.demographicNo = :patient
                    """, Long.class).setParameter("source", source.key()).setParameter("record", record)
                    .setParameter("patient", demographicNo).getSingleResult() > 0) return Optional.of(source.key());
            try {
                LiveTable live = tables.find(table).orElseThrow();
                var scope = MappedLayout.scope(live, source.relations().get("record"));
                if (!persistence.rows("SELECT 1 FROM " + live.quoted() + scope.where(), scope.values(record, demographicNo)).isEmpty()) {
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
        for (int attempt = 1; ; attempt++) {
            try {
                return own.execute(status -> persistence.write(() -> allocateLocked(key)));
            } catch (StoreRefusal failure) {
                // MariaDB can reject a locking read if a competing allocator just committed.
                // Only retry that rolled-back counter transaction, never the caller's chart save.
                if (attempt >= 5 || !failure.recordChanged()) throw failure;
            }
        }
    }

    private int allocateLocked(String key) {
        // A source never changes tables or thaws. Discover keys without hydrating any counters,
        // then lock by primary key in the same order for every partition of this physical table.
        var keys = persistence.rows("""
                SELECT source_key FROM native_form_source
                 WHERE write_mode = 'frozen' AND LOWER(JSON_VALUE(relations, '$.record.table')) =
                       (SELECT LOWER(JSON_VALUE(s.relations, '$.record.table')) FROM native_form_source s WHERE s.source_key = ?)
                 ORDER BY source_key
                """, List.of(key));
        NativeFormSource selected = null;
        int next = 0;
        for (var result : keys) {
            var row = persistence.em.find(NativeFormSource.class, result.get(0, String.class), LockModeType.PESSIMISTIC_WRITE);
            if (row == null || !"frozen".equals(row.writeMode()) || row.nextId() == null) {
                throw new StoreRefusal(StoreRefusal.Code.READ_ONLY, "Source " + key + " is not frozen");
            }
            if (key.equals(row.sourceKey())) selected = row;
            next = Math.max(next, row.nextId());
        }
        if (selected == null) throw new StoreRefusal(StoreRefusal.Code.READ_ONLY, "Source " + key + " is not frozen");
        int allocated = selected.allocate(next);
        persistence.em.flush();
        return allocated;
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
        // A database error marks the JPA transaction rollback-only. Retry with a fresh persistence context.
        for (int attempt = 1; ; attempt++) {
            try {
                return own.execute(status -> persistence.write(() -> applyInventory(inventory, province)));
            } catch (StoreRefusal failure) {
                if (attempt >= 5 || !failure.tableDefinitionChanged()) throw failure;
            }
        }
    }

    /**
     * Checks whether the site has already applied this inventory. Unlike {@link #apply}, it never registers new
     * relations, takes a write lock or changes a source. In particular, a new access policy must not be ignored.
     */
    public List<Problem> verify(JsonNode inventory, String province) {
        if (inventory == null) return List.of();
        return persistence.read(() -> {
            var problems = new ArrayList<Problem>();
            for (JsonNode source : inventory.path("sources")) {
                if (source.has("provinces") && !contains(source.get("provinces"), province)) continue;
                String key = source.get("key").asText();
                NativeFormSource entity = persistence.em.find(NativeFormSource.class, key);
                if (absentFrozen(entity, source)) continue;
                if (entity == null || !entity.claimed() || !matches(settings(entity), source)) {
                    problems.add(new Problem(key, "The site has not applied this inventory"));
                }
            }
            return List.copyOf(problems);
        });
    }

    private boolean matches(Row stored, JsonNode given) {
        return stored.equals(configured(stored, given, relations(stored.relations(), given.get("relations")),
                given.path("write").asText(stored.write()), stored.highWater(), stored.next()));
    }

    private List<Problem> applyInventory(JsonNode inventory, String province) {
        persistence.update(REGISTERED, List.of());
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
    }

    /** A row of the table with its JSON columns as trees. */
    private record Row(String label, JsonNode names, String origin, ObjectNode relations, JsonNode access, String counts, String listed, String write,
                       Integer highWater, Integer next) { }

    private static Row settings(NativeFormSource row) {
        return new Row(row.label(), json(row.formNames()), row.origin(), (ObjectNode) json(row.relations()), json(row.accessPolicy()),
                row.counts(), row.listed(), row.writeMode(), row.highWaterId(), row.nextId());
    }

    /** An absent source has no high-water mark to freeze. Never skip a previously registered source. */
    private boolean absentFrozen(NativeFormSource entity, JsonNode given) {
        return entity == null && "frozen".equals(given.path("write").asText())
                && tables.confirmedAbsent(given.at("/relations/record/table").asText());
    }

    private void apply(String key, JsonNode given) throws Refused {
        var entity = persistence.em.find(NativeFormSource.class, key, LockModeType.PESSIMISTIC_WRITE);
        if (absentFrozen(entity, given)) return;
        Optional<Row> stored = Optional.ofNullable(entity).map(SourceInventory::settings);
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
        var row = configured(old, given, relations, write, highWater, next);
        // Repeating the shipped policy is also a site decision. Mark it as such without rewriting equivalent JSON.
        if (row.equals(old)) {
            entity.claim();
            return;
        }
        if (entity == null) entity = new NativeFormSource(key);
        entity.configure(row.label(), row.names().toString(), row.origin(), row.relations().toString(), row.access().toString(),
                row.counts(), row.listed(), row.write(), row.highWater(), row.next());
        if (stored.isEmpty()) persistence.em.persist(entity);
        persistence.em.flush();
        persistence.em.refresh(entity);
        if (!row.equals(settings(entity))) throw new StoreRefusal(StoreRefusal.Code.ALTERED, "The site inventory was not stored as written");
    }

    private static Row configured(Row old, JsonNode given, ObjectNode relations, String write, Integer highWater, Integer next) {
        var names = new TreeSet<String>();
        old.names().forEach(name -> names.add(name.asText()));
        given.path("names").forEach(name -> names.add(name.asText()));
        return new Row(given.get("label").asText(), JSON.valueToTree(names), given.path("origin").asText(old.origin()), relations,
                given.has("access") ? given.get("access") : old.access(), given.path("counts").asText(old.counts()), given.path("listed").asText(old.listed()),
                write, highWater, next);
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
        if (!persistence.rows("SELECT 1 FROM " + table.quoted() + " WHERE " + had + " AND NOT " + keeps + " LIMIT 1", values).isEmpty()) {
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
        return persistence.scalar("SELECT GREATEST(COALESCE((SELECT MAX(" + id.quoted() + ") FROM " + table.quoted() + "), 0), COALESCE((SELECT CASE WHEN AUTO_INCREMENT > 0 THEN AUTO_INCREMENT - 1 ELSE 0 END FROM information_schema.TABLES"
                + " WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?), 0))", List.of(table.name()), Number.class).intValue();
    }

    private static HistorySource source(NativeFormSource row) {
        var relations = new LinkedHashMap<String, Relation>();
        json(row.relations()).properties().forEach(role -> relations.put(role.getKey(), relation(role.getValue())));
        var names = new LinkedHashSet<String>();
        json(row.formNames()).forEach(name -> names.add(name.asText()));
        boolean frozen = row.writeMode().equals("frozen");
        return new HistorySource(row.sourceKey(), row.label(), names, row.origin(), relations,
                row.counts().equals("revisions"), access(row.accessPolicy()), Listing.valueOf(row.listed().toUpperCase(Locale.ROOT)),
                Write.valueOf(row.writeMode().toUpperCase(Locale.ROOT)), frozen ? row.highWaterId() + 1 : 0);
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
