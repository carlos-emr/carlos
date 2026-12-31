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
import java.util.Objects;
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

    Decision activate(FormPlan plan, JsonNode inventory, List<String> refused) {
        Writer bound = writer(persistence, plan.id(), " FOR UPDATE");
        var keys = new TreeSet<String>();
        Stream.concat(Stream.of(plan), plan.alternates().values().stream()).forEach(reader -> {
            keys.addAll(reader.registration().historySources());
            if (reader.storage().source() != null) keys.add(reader.storage().source());
        });
        if (plan.storage().backend() == Backend.GENERIC) keys.remove(plan.id());
        boolean generic = exists("SELECT 1 FROM native_form_instance WHERE form_key = ? AND source_key IS NULL LIMIT 1", plan.id());
        Writer prior = bound == null ? generic ? SHARED : Writer.of(plan) : bound;
        var evidence = JSON.createObjectNode().put("generic", generic);
        var records = evidence.putObject("sources");
        var occupied = new TreeSet<String>();
        Set<String> physical = new TreeSet<>();
        if (keys.contains(plan.id()) || keys.stream().anyMatch(refused::contains)) {
            return conflict(prior, keys, "conflicting or refused inventory");
        }
        for (String key : keys) {
            var source = sources.find(key).orElse(null);
            if (source == null) {
                // A reviewed source may be present only in the other province. This grants no data access.
                var absent = absentInProvince(inventory, key);
                if (absent == null || !covers(plan, SourceInventory.access(absent.path("access").toString()))) {
                    return conflict(prior, keys, "incomplete inventory or access policy");
                }
                records.put(key, "absent");
                continue;
            }
            var root = source.relations().get("record");
            physical.add(root.table());
            String state = state(root);
            if ("unknown".equals(state)) return conflict(prior, keys, "cannot verify " + key);
            records.put(key, state);
            if ("populated".equals(state)) occupied.add(key);
            else if (!covers(plan, source.access())) return conflict(prior, keys, "shared revisions would lose restrictions");
        }
        for (var row : persistence.rows("SELECT DISTINCT native_table FROM native_form_ledger WHERE form_key = ?", List.of(plan.id()))) {
            String table = row.get(0, String.class);
            if (FormLedgerDao.REVISIONS.equals(table) ? !generic : !physical.contains(table) || occupied.isEmpty()) {
                return conflict(prior, keys, "saved identifiers disagree with the inventory");
            }
        }
        for (var row : persistence.rows("SELECT DISTINCT source_key FROM native_form_instance WHERE form_key = ? AND source_key IS NOT NULL", List.of(plan.id()))) {
            String source = row.get(0, String.class);
            if (!Objects.equals(source, plan.storage().source()) || plan.storage().backend() != Backend.CONTINUED) {
                return conflict(prior, keys, "unmatched continuation " + source);
            }
            occupied.add(source);
        }
        Writer proposed = occupied.isEmpty() ? SHARED : Writer.of(plan);
        if (!occupied.isEmpty() && (generic || occupied.size() != 1 || !occupied.first().equals(proposed.source()))) {
            return conflict(prior, keys, "mixed history or unmatched reader");
        }
        if (bound != null) {
            return bound.equals(proposed) ? bound.decision(null) : conflict(bound, keys, "history differs from " + bound.backend());
        }
        persistence.update("""
                INSERT INTO native_form_binding (form_key, backend, source_key, manifest_sha256, evidence, lastUpdateUser)
                VALUES (?, ?, ?, ?, ?, 'activation') ON DUPLICATE KEY UPDATE form_key = form_key""",
                Arrays.asList(plan.id(), proposed.backend().name(), proposed.source(), HexFormat.of().parseHex(plan.manifest()), evidence.toString()));
        Writer winner = writer(persistence, plan.id(), " FOR UPDATE");
        return proposed.equals(winner) ? proposed.decision(null) : conflict(winner, keys, "concurrent activation");
    }

    private static Decision conflict(Writer prior, Set<String> keys, String reason) {
        return prior.decision("Reconcile " + keys + " before enabling saves: " + reason + ". Review native_form_binding and the site inventory.");
    }

    private boolean exists(String query, String form) {
        return !persistence.rows(query, List.of(form)).isEmpty();
    }

    /** A missing metadata row alone cannot distinguish absence from a restricted database account. */
    private boolean confirmedAbsent(String table) {
        if (exists("SELECT 1 FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND LOWER(TABLE_NAME) = LOWER(?) LIMIT 1", table)) return false;
        return !persistence.rows("""
                SELECT 1 FROM information_schema.SCHEMA_PRIVILEGES
                 WHERE TABLE_SCHEMA = DATABASE() AND REPLACE(GRANTEE, CHAR(39), '') = CURRENT_USER() AND PRIVILEGE_TYPE = 'SELECT'
                UNION ALL SELECT 1 FROM information_schema.USER_PRIVILEGES
                 WHERE REPLACE(GRANTEE, CHAR(39), '') = CURRENT_USER() AND PRIVILEGE_TYPE = 'SELECT' LIMIT 1""", List.of()).isEmpty();
    }

    private JsonNode absentInProvince(JsonNode inventory, String key) {
        if (inventory == null) return null;
        JsonNode found = null;
        for (var entry : inventory.path("sources")) {
            if (!key.equals(entry.path("key").asText())) continue;
            if (found != null || !confirmedAbsent(entry.at("/relations/record/table").asText())) return null;
            found = entry;
        }
        return found;
    }

    private String state(HistorySource.Relation root) {
        var table = tables.find(root.table()).orElse(null);
        if (table == null) return confirmedAbsent(root.table()) ? "absent" : "unknown";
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
