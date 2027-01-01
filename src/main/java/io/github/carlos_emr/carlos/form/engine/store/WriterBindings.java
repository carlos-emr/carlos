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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Backend;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * Site-wide writer selection. Only activation creates a binding. A census may identify
 * disagreement with a previous decision but cannot replace it, even for an empty table.
 */
public final class WriterBindings {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final FormPersistence persistence;
    private final LiveTableLoader tables;
    private final SourceInventory sources;

    WriterBindings(FormPersistence persistence, LiveTableLoader tables, SourceInventory sources) {
        this.persistence = persistence;
        this.tables = tables;
        this.sources = sources;
    }

    /** A problem prevents new edits but does not take away a previously approved reader. */
    public record Decision(boolean generic, String problem) { }

    private record Writer(Backend backend, String source) {
        static Writer of(FormPlan plan) {
            return new Writer(plan.storage().backend(), plan.storage().source());
        }

        Decision decision(String problem) {
            return new Decision(backend == Backend.GENERIC, problem);
        }
    }

    private static final Writer SHARED = new Writer(Backend.GENERIC, null);

    Map<String, Decision> saved() {
        Map<String, Decision> decisions = new HashMap<>();
        for (var row : persistence.rows("SELECT form_key, backend FROM native_form_binding", List.of())) {
            decisions.put(row.get(0, String.class), new Decision(Backend.valueOf(row.get(1, String.class)) == Backend.GENERIC, null));
        }
        return decisions;
    }

    /** Scan each shared relation once per activation, independent of the number of packages or patients. */
    record History(Set<String> shared, Map<String, Set<String>> continuations, Map<String, Set<String>> ledger) { }

    History history() {
        Set<String> shared = new TreeSet<>();
        Map<String, Set<String>> continued = new HashMap<>();
        Map<String, Set<String>> ledger = new HashMap<>();
        for (var row : persistence.rows("SELECT DISTINCT form_key, source_key FROM native_form_instance", List.of())) {
            String form = row.get(0, String.class);
            String key = row.get(1, String.class);
            if (key == null) shared.add(form);
            else continued.computeIfAbsent(form, _ -> new TreeSet<>()).add(key);
        }
        for (var row : persistence.rows("SELECT DISTINCT form_key, native_table FROM native_form_ledger", List.of())) {
            ledger.computeIfAbsent(row.get(0, String.class), _ -> new TreeSet<>()).add(row.get(1, String.class));
        }
        return new History(shared, continued, ledger);
    }

    private static Writer writer(FormPersistence persistence, String form, String lock) {
        var rows = persistence.rows("SELECT backend, source_key FROM native_form_binding WHERE form_key = ?" + lock, List.of(form));
        if (rows.isEmpty()) return null;
        var row = rows.getFirst();
        return new Writer(Backend.valueOf(row.get(0, String.class)), row.get(1, String.class));
    }

    /** A still-open editor or a historical presentation cannot commit to the wrong backend. */
    static void checkWriter(FormPersistence persistence, FormPlan plan) {
        Writer bound = writer(persistence, plan.id(), " LOCK IN SHARE MODE");
        if (bound != null && !bound.equals(Writer.of(plan))) {
            throw new StoreRefusal(StoreRefusal.Code.READ_ONLY, "The site writer differs from this presentation");
        }
    }

    /**
     * A server without packages can still use an original page before the first shared save. Lock
     * each source against that writer and repeat the census in the save's read-committed transaction.
     * Include sources approved by other releases, even when this editor predates the approval.
     */
    void checkFirstSharedSave(String form) {
        var keys = persistence.rows("""
                SELECT s.source_key FROM native_form_binding b
                  JOIN native_form_source s ON JSON_CONTAINS(JSON_KEYS(b.evidence, '$.sources'), JSON_QUOTE(s.source_key))
                 WHERE b.form_key = ? AND b.backend = 'GENERIC'
                   AND NOT EXISTS (SELECT 1 FROM native_form_release r
                                   STRAIGHT_JOIN native_form_revision v ON v.release_id = r.release_id
                                   WHERE r.form_key = b.form_key AND v.source_key IS NULL)
                 ORDER BY s.source_key
                """, List.of(form));
        for (var row : keys) {
            String key = row.get(0, String.class);
            lockSource(key);
            var source = sources.find(key).orElseThrow(() -> new StoreRefusal(StoreRefusal.Code.UNAVAILABLE, "Missing original source"));
            for (var relation : source.relations().values()) {
                String current = state(relation);
                if (!"empty".equals(current) && !"absent".equals(current)) {
                    throw new StoreRefusal(StoreRefusal.Code.READ_ONLY, "Reconcile original records before the first shared save");
                }
            }
        }
    }

    private void lockSource(String key) {
        persistence.rows("SELECT source_key FROM native_form_source WHERE source_key = ? FOR UPDATE", List.of(key));
    }

    Decision activate(FormPlan plan, JsonNode inventory, List<String> refused, History history) {
        Writer bound = writer(persistence, plan.id(), " FOR UPDATE");
        var keys = new TreeSet<String>();
        Stream.concat(Stream.of(plan), plan.alternates().values().stream()).forEach(reader -> {
            keys.addAll(reader.registration().historySources());
            if (reader.storage().source() != null) keys.add(reader.storage().source());
        });
        boolean generic = history.shared().contains(plan.id());
        Writer prior = bound == null ? generic ? SHARED : Writer.of(plan) : bound;
        var evidence = JSON.createObjectNode().put("generic", generic);
        var records = evidence.putObject("sources");
        var occupied = new TreeSet<String>();
        Set<String> populatedTables = new TreeSet<>();
        if (keys.contains(plan.id()) || keys.stream().anyMatch(refused::contains)) {
            return conflict(prior, keys, "conflicting or refused inventory");
        }
        if (inventory != null && !SourceGrantValidator.mismatches(plan, inventory, true).isEmpty()) {
            return conflict(prior, keys, "mapping differs from the approved inventory");
        }
        var continuations = history.continuations().getOrDefault(plan.id(), Set.of());
        for (String key : keys) {
            lockSource(key);
            var source = sources.find(key).orElse(null);
            if (source == null) {
                // A reviewed source may be present only in the other province. This grants no data access.
                var absent = absentInProvince(inventory, key);
                if (absent == null || !covers(plan, SourceInventory.access(absent.has("access") ? absent.get("access").toString() : "{}"))) {
                    return conflict(prior, keys, "incomplete inventory or access policy");
                }
                records.put(key, "absent");
                continue;
            }
            var root = source.relations().get("record");
            String state = state(root);
            if ("unknown".equals(state)) return conflict(prior, keys, "cannot verify " + key);
            records.put(key, state);
            if (continuations.contains(key)) {
                if (plan.storage().backend() != Backend.CONTINUED || !key.equals(plan.storage().source())
                        || "absent".equals(state) || source.write() != HistorySource.Write.FROZEN
                        || "empty".equals(state) && source.firstNewId() > 1) {
                    return conflict(prior, keys, "unmatched continuation " + key);
                }
                evidence.put("continued", key);
            }
            if ("populated".equals(state) || continuations.contains(key)) {
                occupied.add(key);
                populatedTables.add(root.table());
            } else {
                if (!covers(plan, source.access())) return conflict(prior, keys, "shared revisions would lose restrictions");
                for (var child : source.relations().entrySet()) {
                    if (child.getKey().equals("record")) continue;
                    String childState = state(child.getValue());
                    if ("populated".equals(childState) || "unknown".equals(childState)) {
                        return conflict(prior, keys, "unverified child rows in " + key + "/" + child.getKey());
                    }
                }
            }
        }
        if (!occupied.containsAll(continuations)) return conflict(prior, keys, "unmatched continuation " + continuations);
        for (String table : history.ledger().getOrDefault(plan.id(), Set.of())) {
            if (FormLedgerDao.REVISIONS.equals(table) ? !generic : !populatedTables.contains(table)) {
                return conflict(prior, keys, "saved identifiers disagree with the inventory");
            }
        }
        Writer proposed = occupied.isEmpty() ? SHARED : Writer.of(plan);
        if (!occupied.isEmpty() && (generic || occupied.size() != 1 || !occupied.first().equals(proposed.source()))) {
            return conflict(prior, keys, "mixed history or unmatched reader");
        }
        if (proposed.backend() != Backend.GENERIC) {
            try {
                var source = sources.find(proposed.source()).orElseThrow();
                MappedLayout.requireWritable(plan.storage(), source.write(), source.key());
                MappedLayout.resolve(plan, source, tables);
            } catch (StorageMismatch mismatch) {
                return conflict(prior, keys, "cannot write " + proposed.source() + " (" + mismatch.reason() + ")");
            }
        }
        if (bound == null) {
            persistence.update("""
                    INSERT INTO native_form_binding (form_key, backend, source_key, manifest_sha256, evidence, lastUpdateUser)
                    VALUES (?, ?, ?, ?, ?, 'activation') ON DUPLICATE KEY UPDATE form_key = form_key""",
                    Arrays.asList(plan.id(), proposed.backend().name(), proposed.source(), HexFormat.of().parseHex(plan.manifest()), evidence.toString()));
            bound = writer(persistence, plan.id(), " FOR UPDATE");
            if (!proposed.equals(bound)) return conflict(proposed, keys, "concurrent activation");
        }
        if (!bound.equals(proposed)) return conflict(bound, keys, "history differs from " + bound.backend());
        if (bound.equals(SHARED) && !keys.isEmpty()) {
            // Keep the original decision, manifest and observations. A later approved presentation can
            // add sources, but retiring one must never hand its table back to an original writer.
            persistence.update("""
                    UPDATE native_form_binding SET evidence = JSON_MERGE_PATCH(?, evidence), lastUpdateUser = 'activation'
                     WHERE form_key = ? AND NOT JSON_CONTAINS(JSON_KEYS(evidence, '$.sources'), ?)
                    """, List.of(evidence.toString(), plan.id(), JSON.valueToTree(keys).toString()));
        }
        return bound.decision(null);
    }

    private static Decision conflict(Writer prior, Set<String> keys, String reason) {
        return prior.decision("Reconcile " + keys + " before enabling saves: " + reason + ". Review native_form_binding and the site inventory.");
    }

    private JsonNode absentInProvince(JsonNode inventory, String key) {
        if (inventory == null) return null;
        JsonNode found = null;
        for (var entry : inventory.path("sources")) {
            if (!key.equals(entry.path("key").asText())) continue;
            if (found != null || !tables.confirmedAbsent(entry.at("/relations/record/table").asText())) return null;
            for (var relation : entry.path("relations")) {
                if (!relation.equals(entry.at("/relations/record")) && !tables.confirmedAbsent(relation.path("table").asText())) return null;
            }
            found = entry;
        }
        return found;
    }

    private String state(HistorySource.Relation root) {
        var table = tables.find(root.table()).orElse(null);
        if (table == null) return tables.confirmedAbsent(root.table()) ? "absent" : "unknown";
        var values = new ArrayList<Object>();
        var conditions = new ArrayList<String>();
        for (var fixed : root.match().entrySet()) {
            var column = table.columns().get(fixed.getKey());
            if (column == null) return "unknown";
            conditions.add(column.is());
            values.addAll(column.isValues(fixed.getValue()));
        }
        String predicate = conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions);
        return persistence.rows("SELECT 1 FROM " + table.quoted() + predicate + " LIMIT 1", values).isEmpty() ? "empty" : "populated";
    }

    /** Generic records keep the restrictions recorded with their release even without the package. */
    private static boolean covers(FormPlan plan, HistorySource.Access source) {
        Registration.Access access = plan.registration().access();
        if (source.right() != null && !source.right().equals(plan.right())) return false;
        if (access == null) return source.require().isEmpty() && source.denyWhenExcluded().isEmpty() && !source.authorOnly();
        return (!source.authorOnly() || access.authorOnly()) && access.denyWhenExcluded().containsAll(source.denyWhenExcluded())
                && source.require().stream().allMatch(required -> access.require().stream().anyMatch(rule -> rule.object().equals(required) && rule.read()));
    }
}
