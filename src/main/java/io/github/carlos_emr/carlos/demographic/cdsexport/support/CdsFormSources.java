/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * <p>This software is published under the GPL GNU General Public License. This program is free
 * software; you can redistribute it and/or modify it under the terms of the GNU General Public
 * License as published by the Free Software Foundation; either version 3 of the License, or (at
 * your option) any later version.
 *
 * <p>This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * <p>You should have received a copy of the GNU General Public License along with this program; if
 * not, write to the Free Software Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA
 * 02111-1307, USA.
 *
 * <p>CARLOS EMR Project https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsexport.support;

import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Physical ownership and lock contract for historical summaries, including when no
 * package is installed. Only this application resource can supply SQL identifiers.
 * A package may interpret a captured subset through its separately granted inventory.
 */
public record CdsFormSources(int format, String pinnedRoot, List<String> roots, List<Child> children,
                             Map<String, List<String>> uniqueKeys, Map<String, List<String>> asciiKeys,
                             String created, String edited) {
    private static final CdsFormSources REVIEWED = load();

    public record Child(String table, List<Join> links, String date, String time, String owner) {
        public Child {
            links = List.copyOf(links);
            if (links.isEmpty() || time != null && date == null) throw invalid();
            if (date != null) identifier(date);
            if (time != null) identifier(time);
            if (owner != null) {
                identifier(owner);
                Set<String> values = new HashSet<>();
                for (var link : links) {
                    if (link.childColumns().size() != 1) throw invalid();
                    if (links.size() > 1 && (link.constantColumn() == null
                            || !link.constantColumn().equals(links.getFirst().constantColumn())
                            || !values.add(link.discriminator()))) throw invalid();
                }
            }
        }
    }

    public record Join(String parent, List<String> childColumns, List<String> parentColumns,
                       String constantColumn, String discriminator) {
        public Join {
            identifier(parent);
            if (constantColumn != null) {
                identifier(constantColumn);
                identifier(discriminator);
            }
            childColumns.forEach(CdsFormSources::identifier);
            parentColumns.forEach(CdsFormSources::identifier);
            childColumns = List.copyOf(childColumns);
            parentColumns = List.copyOf(parentColumns);
            if (childColumns.isEmpty() || childColumns.size() != parentColumns.size()
                    || (constantColumn == null) != (discriminator == null)) throw invalid();
        }
    }

    public CdsFormSources {
        identifier(created);
        identifier(edited);
        roots.forEach(CdsFormSources::identifier);
        roots = List.copyOf(roots);
        children = List.copyOf(children);
        Set<String> names = new HashSet<>(roots);
        if (format != 1 || !roots.contains(pinnedRoot) || names.size() != roots.size()) throw invalid();
        for (Child child : children) {
            identifier(child.table());
            if (!names.add(child.table())) throw invalid();
            for (Join join : child.links()) {
                // A separately pinned table cannot participate in a snapshot join.
                if (!roots.contains(join.parent()) || pinnedRoot.equals(join.parent())) throw invalid();
            }
        }
        uniqueKeys = columns(names, uniqueKeys);
        asciiKeys = columns(names, asciiKeys);
    }

    private static Map<String, List<String>> columns(Set<String> names, Map<String, List<String>> keys) {
        return keys.entrySet().stream().collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, entry -> {
            var columns = entry.getValue();
            if (!names.contains(entry.getKey()) || columns.isEmpty() || new HashSet<>(columns).size() != columns.size()) throw invalid();
            columns.forEach(CdsFormSources::identifier);
            return List.copyOf(columns);
        }));
    }

    private static void identifier(String name) {
        if (name == null || !name.matches("[A-Za-z][A-Za-z0-9_]{0,63}")) throw invalid();
    }

    public static CdsFormSources reviewed() {
        return REVIEWED;
    }

    private static CdsFormSources load() {
        try (var input = CdsFormSources.class.getResourceAsStream("/cds-export/form-sources.json")) {
            if (input == null) throw invalid();
            return JsonMapper.builder()
                    .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                    .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .build().readValue(input, CdsFormSources.class);
        } catch (IOException failure) {
            throw new IllegalStateException("CDS_EXPORT_FORM_SOURCES_UNREADABLE", failure);
        }
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("CDS_EXPORT_FORM_SOURCES_INVALID");
    }
}
