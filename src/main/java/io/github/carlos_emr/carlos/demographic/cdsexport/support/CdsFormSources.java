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

    /**
     * A related table grouped with its captured parent records. If the child has no direct
     * patient key, ownership is determined through the parent selected by its discriminator.
     *
     * @param table String physical child table
     * @param links List of Join alternatives, in selection order
     * @param date String ordering date column, or null when the parent supplies ordering
     * @param time String optional time column accompanying the date
     * @param owner String patient key on the parent, or null when the child is scoped directly
     */
    public record Child(String table, List<Join> links, String date, String time, String owner) {
        /**
         * Freeze the links and validate indirect ownership. Each alternative must identify
         * one parent key and, for multiple alternatives, a distinct value of the same column.
         *
         * @throws IllegalArgumentException for absent links, invalid identifiers or ambiguous ownership
         */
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

    /**
     * Pair child and parent columns by position. A discriminator restricts the match to
     * records naming that parent, even if a different table has the same numeric id.
     *
     * @param parent String reviewed root table
     * @param childColumns List of String columns on the child
     * @param parentColumns List of String columns on the parent in corresponding order
     * @param constantColumn String optional discriminator column on the child
     * @param discriminator String exact value required in that column, or null when no column is given
     */
    public record Join(String parent, List<String> childColumns, List<String> parentColumns,
                       String constantColumn, String discriminator) {
        /**
         * Validate and copy the key pairs and the optional discriminator as a unit.
         *
         * @throws IllegalArgumentException for invalid identifiers, mismatched or empty keys or an incomplete discriminator
         */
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

    /**
     * Validate the capture contract before it can contribute SQL. A separately locked
     * source cannot be the parent of a child read from the transactional snapshot.
     *
     * @param format int metadata version, currently 1
     * @param pinnedRoot String root requiring a separate read lock
     * @param roots List of String root table names
     * @param children List of Child tables and their ownership rules
     * @param uniqueKeys Map from table to ordered String columns identifying a row without a primary key
     * @param asciiKeys Map from table to String columns permitted to use binary-collated ASCII
     * @param created String creation date column on roots
     * @param edited String last edit column on roots
     * @throws IllegalArgumentException for invalid or duplicate identifiers, unsafe joins or unsupported metadata
     */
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

    /**
     * Return the single validated application resource used by both capture and grouping.
     *
     * @return CdsFormSources containing the reviewed physical mappings
     * @throws ExceptionInInitializerError if the resource could not be read or validated on first use
     */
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
