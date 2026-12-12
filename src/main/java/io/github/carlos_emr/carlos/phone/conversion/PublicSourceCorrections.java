/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.conversion;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.phone.PhoneNumber;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The reviewed corrections from public sources (spec "Corrections from public sources"): values in
 * CARLOS's own BC directory that are malformed beyond any rule, each replaced by the number a public
 * source lists for that clinic or hospital. The list is {@code phone/public-source-corrections.json} on
 * the class path, copied by the build from {@code scripts/fixtures/phone/public-source-corrections.json},
 * where it is reviewed.
 *
 * <p>The conversion looks an entry up before the rules, by table, key, field and the exact stored value:
 * a value a clinic has edited since, or the same key holding anything else, is left to the rules. Machine
 * interfaces and the CDS import never use it. Its values are directory numbers, not patient data, but the
 * class still logs nothing.
 */
public final class PublicSourceCorrections {

    private static final String RESOURCE = "/phone/public-source-corrections.json";

    /**
     * A correction.
     *
     * @param corrected the number in the stored form
     * @param error what was wrong with the stored value
     * @param source the public source's address
     * @param checkedOn the date the source was checked, ISO 8601
     */
    public record Correction(String corrected, String error, String source, String checkedOn) {
    }

    /**
     * One entry of the list: where it applies and what it writes.
     *
     * @param table the table, as the schema names it
     * @param key the row's primary key, as text
     * @param field the column
     * @param stored the value the column must hold, exactly
     * @param correction what replaces it
     */
    public record Entry(String table, String key, String field, String stored, Correction correction) {
    }

    private final List<Entry> entries;

    private PublicSourceCorrections(List<Entry> entries) {
        this.entries = List.copyOf(entries);
    }

    /**
     * Reads the list from the class path.
     *
     * @return the list
     * @throws IllegalStateException when the list is missing, an entry lacks a field or its source, or a
     *     correction is not in the stored form
     */
    public static PublicSourceCorrections load() {
        try (InputStream in = PublicSourceCorrections.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException(RESOURCE + " is missing from the class path");
            }
            return parse(new ObjectMapper().readTree(in));
        } catch (IOException e) {
            throw new UncheckedIOException(RESOURCE + " cannot be read", e);
        }
    }

    private static PublicSourceCorrections parse(JsonNode file) {
        List<Entry> entries = new ArrayList<>();
        for (JsonNode node : file.path("corrections")) {
            Correction correction = new Correction(required(node, "corrected"), required(node, "error"),
                    required(node, "source"), required(node, "checkedOn"));
            Entry entry = new Entry(required(node, "table"), required(node, "key"), required(node, "field"),
                    required(node, "stored"), correction);
            // A correction is written as it stands, so it must already be in the stored form.
            if (!PhoneNumber.isStoredShape(correction.corrected())) {
                throw new IllegalStateException(RESOURCE + ": the correction for " + entry.table() + " "
                        + entry.key() + " " + entry.field() + " is not in the stored form");
            }
            entries.add(entry);
        }
        return new PublicSourceCorrections(entries);
    }

    private static String required(JsonNode node, String name) {
        String value = node.path(name).asText("");
        if (value.isBlank()) {
            throw new IllegalStateException(RESOURCE + ": an entry has no " + name);
        }
        return value;
    }

    /** @return every entry, in the file's order */
    public List<Entry> entries() {
        return entries;
    }

    /**
     * The correction for a column of a row, only while it still holds exactly the value that was checked.
     *
     * @param table the table
     * @param key the row's primary key, as text
     * @param field the column
     * @param storedExactly what the column holds now, compared character for character
     * @return the correction, or empty
     */
    public Optional<Correction> find(String table, String key, String field, String storedExactly) {
        for (Entry entry : entries) {
            if (entry.table().equals(table) && entry.key().equals(key) && entry.field().equals(field)
                    && Objects.equals(entry.stored(), storedExactly)) {
                return Optional.of(entry.correction());
            }
        }
        return Optional.empty();
    }
}
