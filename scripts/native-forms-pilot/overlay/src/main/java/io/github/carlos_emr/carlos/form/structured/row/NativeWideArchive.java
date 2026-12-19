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
import io.github.carlos_emr.carlos.form.structured.persistence.NativePartition;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.StorageUnavailable;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The physical source and the CARLOS questionnaire have independent inventories.
 * A BC legacy No flag is never inferred to mean a newer Concerns or Not discussed flag.
 * Keep the original answer available on the imported revision and all its descendants.
 */
enum NativeWideArchive {
    CARLOS_ON("Aria", "utf8mb4_general_ci"),
    CARLOS_BC("MyISAM", "utf8mb4_general_ci"),
    OSCAR_ON("MyISAM", "latin1_general_ci"),
    OSCAR_BC("MyISAM", "latin1_swedish_ci");

    private static final NativePartitionedStore.Contract BC = NativePartitionedStore.Contract.load(
            NativePartition.FOUR_VISITS, "/native-forms/rourke2009-bc-source.tsv",
            "2c4e10915db3370d58b84a536bb091133d58ffacd5f9b5cd4dda55715a164a84");
    private static final List<String> SUPPLEMENT = supplement();
    private static final String SOURCE_COLUMNS = SUPPLEMENT.stream()
            .map(key -> "CAST(" + NativePartitionedStore.quote(key) + " AS CHAR)")
            .collect(Collectors.joining(","));
    final String engine;
    final String collation;

    NativeWideArchive(String engine, String collation) {
        this.engine = engine;
        this.collation = collation;
    }

    private static List<String> supplement() {
        var names = new ArrayList<String>();
        var current = NativeWideVisitAdapter.CONTRACT.columns();
        for (var entry : BC.columns().entrySet()) {
            if (current.containsKey(entry.getKey())) continue;
            if (!entry.getValue().nullable() || !"tinyint(1)".equals(entry.getValue().type()))
                throw new StorageUnavailable();
            names.add(entry.getKey());
        }
        if (names.size() != 288 || BC.columns().size() != 813 || current.size() != 1227)
            throw new StorageUnavailable();
        return List.copyOf(names);
    }

    static NativeWideArchive identify(Connection connection, NativePartition partition) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT t.ENGINE, c.COLLATION_NAME FROM information_schema.TABLES t
                  JOIN information_schema.COLUMNS c ON c.TABLE_SCHEMA=t.TABLE_SCHEMA AND c.TABLE_NAME=t.TABLE_NAME
                 WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME=? AND t.TABLE_TYPE='BASE TABLE'
                   AND c.COLUMN_NAME='provider_no'
                """)) {
            query.setString(1, partition.archive());
            try (var rows = query.executeQuery()) {
                if (!rows.next()) throw new StorageUnavailable();
                var engine = rows.getString(1);
                var collation = rows.getString(2);
                if (rows.next()) throw new StorageUnavailable();
                for (var profile : values()) {
                    if (profile.engine.equals(engine) && profile.collation.equals(collation)) return profile;
                }
                throw new StorageUnavailable();
            }
        }
    }

    Map<String, NativePartitionedStore.Column> columns(NativePartitionedStore.Contract logical) {
        return this == OSCAR_BC ? BC.columns() : logical.columns();
    }

    String sourceType(String logical) {
        return this == OSCAR_ON && "mediumtext".equals(logical) ? "text" : logical;
    }

    boolean oscarOnly() {
        return this == OSCAR_BC || this == OSCAR_ON;
    }

    /** Read only the fixed BC-only flags from the verified, same-chart historical ancestor. */
    Supplement readSupplement(Connection connection, NativePartition partition, int patient, int ancestor)
            throws SQLException {
        if (this != OSCAR_BC || ancestor == 0) return Supplement.NONE;
        String sql = "SELECT " + SOURCE_COLUMNS + " FROM " + partition.archive()
                + " WHERE demographic_no=? AND ID=?";
        try (var query = connection.prepareStatement(sql)) {
            query.setInt(1, patient);
            query.setInt(2, ancestor);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) throw new StorageUnavailable();
                var result = new LinkedHashMap<String, String>();
                for (var field : SUPPLEMENT) result.put(field, rows.getString(result.size() + 1));
                if (rows.next()) throw new StorageUnavailable();
                return new Supplement(ancestor, result);
            }
        }
    }

    /** Source identifiers are preserved verbatim until a reviewed cross-edition mapping exists. */
    record Supplement(int ancestor, Map<String, String> values) {
        static final Supplement NONE = new Supplement(0, Map.of());

        Supplement {
            if (ancestor < 0 || (ancestor == 0 ? !values.isEmpty()
                    : !List.copyOf(values.keySet()).equals(SUPPLEMENT))) throw new StorageUnavailable();
            values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
        }

        @Override public String toString() { return "Supplement[redacted]"; }

        String disclosure() {
            long selected = Collections.frequency(values.values(), "1");
            long unknown = values.size() - selected - Collections.frequency(values.values(), "0")
                    - Collections.frequency(values.values(), null);
            return "Review the read-only BC flags from revision " + ancestor + " before editing. "
                    + selected + " selected, " + unknown + " unrecognized. "
                    + "Newer fields absent from the source have no imported answer. "
                    + "Guide headings are for reference only. The report includes every original flag.";
        }

        /** Preserve the stored key and raw state. Never infer an answer to the new edition from a No flag. */
        List<Map<String, String>> entries(JsonNode labels) {
            var entries = new ArrayList<Map<String, String>>();
            values.forEach((key, value) -> {
                String topic = "";
                if (key.endsWith("No")) {
                    // A shared Ok companion identifies the topic. Only the package supplies wording.
                    String stem = key.substring(0, key.length() - 2);
                    if (!BC.columns().containsKey(stem + "Ok")
                            || !NativeWideVisitAdapter.CONTRACT.columns().containsKey(stem + "Ok"))
                        throw new StorageUnavailable();
                    topic = labels.path(stem + "NotDiscussed").textValue();
                    if (topic == null || topic.isBlank()) throw new StorageUnavailable();
                }
                entries.add(Map.of("key", key, "topic", topic, "value", describe(value)));
            });
            return List.copyOf(entries);
        }

        static String describe(String value) {
            return switch (value) {
                case null -> "No recorded value";
                case "0" -> "Not selected (0)";
                case "1" -> "Selected (1)";
                default -> "Unrecognized stored value (" + value + ")";
            };
        }
    }
}
