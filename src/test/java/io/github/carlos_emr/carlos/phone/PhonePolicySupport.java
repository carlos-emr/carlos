/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.Column;
import jakarta.persistence.Transient;
import java.io.IOException;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Shared reading for the phone field policy tests: the physical schema contracts, the
 * allowance files under {@code src/test/resources/policy/}, and the entity attribute that maps
 * a column. Reads repository files at fixed paths only; nothing here is built from input.
 */
final class PhonePolicySupport {

    /** The two physical schema contracts. The {@code o19-pre-copy-*} files are not read. */
    static final List<String> PROVINCES = List.of("on", "bc");

    static final Path MAPPING_PENDING = Paths.get("src/test/resources/policy/phone-mapping-pending.txt");
    static final Path RAW_READERS = Paths.get("src/test/resources/policy/phone-raw-readers.txt");

    private static Map<String, Map<String, Map<String, String>>> contracts;

    private PhonePolicySupport() {
    }

    /**
     * The column types of each province's contract: province, then table, then column, to the
     * type text as the contract records it ({@code varchar(20)}, {@code mediumtext}, ...).
     */
    static synchronized Map<String, Map<String, Map<String, String>>> contracts() throws IOException {
        if (contracts == null) {
            Map<String, Map<String, Map<String, String>>> read = new LinkedHashMap<>();
            ObjectMapper mapper = new ObjectMapper();
            for (String province : PROVINCES) {
                Path file = Paths.get("database/mysql/schema-contract", province + ".json");
                assertThat(Files.isRegularFile(file)).as("schema contract %s exists", file.toAbsolutePath()).isTrue();
                JsonNode columns = mapper.readTree(file.toFile()).path("schema").path("columns");
                // An empty array would make every check pass without reading anything.
                assertThat(columns.isArray() && columns.size() > 0).as("columns of %s", file).isTrue();
                Map<String, Map<String, String>> tables = new LinkedHashMap<>();
                for (JsonNode column : columns) {
                    tables.computeIfAbsent(column.get(0).asText(), t -> new LinkedHashMap<>())
                            .put(column.get(1).asText(), column.get(2).asText());
                }
                read.put(province, Collections.unmodifiableMap(tables));
            }
            contracts = Collections.unmodifiableMap(read);
        }
        return contracts;
    }

    /** The type of {@code table.column} in one province's contract, if the column is there. */
    static Optional<String> columnType(String province, String table, String column) throws IOException {
        Map<String, String> columns = contracts().get(province).get(table);
        return Optional.ofNullable(columns == null ? null : columns.get(column));
    }

    /**
     * The width a column type can hold: the declared length of a {@code char}/{@code varchar},
     * {@link Integer#MAX_VALUE} for a text type, and -1 for anything that is not text.
     */
    static int width(String type) {
        String lower = type.toLowerCase(Locale.ROOT);
        if (lower.endsWith("text")) {
            return Integer.MAX_VALUE;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(?:var)?char\\((\\d+)\\)").matcher(lower);
        return m.find() ? Integer.parseInt(m.group(1)) : -1;
    }

    /**
     * The non-comment lines of one {@code [section]} of an allowance file, trimmed, in file
     * order. A missing section reads as empty; a missing file fails.
     */
    static List<String> section(Path file, String section) throws IOException {
        assertThat(Files.isRegularFile(file)).as("allowance file %s exists", file.toAbsolutePath()).isTrue();
        List<String> lines = new ArrayList<>();
        String current = null;
        for (String raw : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            if (line.startsWith("[") && line.endsWith("]")) {
                current = line.substring(1, line.length() - 1);
            } else if (section.equals(current)) {
                lines.add(line);
            }
        }
        return lines;
    }

    /** Loads an entity class by name without running its static initialisers. */
    static Class<?> entityClass(String name) {
        try {
            return Class.forName(name, false, PhonePolicySupport.class.getClassLoader());
        } catch (ClassNotFoundException e) {
            throw new AssertionError("entity class " + name + " named by PhoneFields does not exist", e);
        }
    }

    /**
     * The attribute of an entity class that maps a column.
     *
     * @param field the Java field, when the column is mapped on a field (explicitly by
     *        {@code @Column(name)}, or implicitly by a field of the column's name); else null
     * @param getter the getter carrying the mapping, when the class maps the column by property
     *        access; else null
     * @param name the attribute name (the field's, or the property's)
     */
    record Attribute(Field field, Method getter, String name) {
    }

    /**
     * Finds the attribute of {@code type} (or a superclass) that maps {@code column}: a field
     * with {@code @Column(name = column)}, then a getter with it, then a non-transient field or
     * getter named after the column. Column names compare without case and backticks, as
     * MariaDB compares them.
     */
    static Optional<Attribute> locate(Class<?> type, String column) {
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && namesColumn(f, column)) {
                    return Optional.of(new Attribute(f, null, f.getName()));
                }
            }
            for (Method m : c.getDeclaredMethods()) {
                if (isGetter(m) && namesColumn(m, column)) {
                    return Optional.of(new Attribute(null, m, propertyName(m)));
                }
            }
        }
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && !f.isAnnotationPresent(Transient.class)
                        && !Modifier.isTransient(f.getModifiers()) && !hasColumnName(f)
                        && f.getName().equalsIgnoreCase(column)) {
                    return Optional.of(new Attribute(f, null, f.getName()));
                }
            }
            for (Method m : c.getDeclaredMethods()) {
                if (isGetter(m) && !m.isAnnotationPresent(Transient.class) && !hasColumnName(m)
                        && propertyName(m).equalsIgnoreCase(column)) {
                    return Optional.of(new Attribute(null, m, propertyName(m)));
                }
            }
        }
        return Optional.empty();
    }

    private static boolean namesColumn(AnnotatedElement element, String column) {
        Column annotation = element.getAnnotation(Column.class);
        return annotation != null && !annotation.name().isEmpty()
                && annotation.name().replace("`", "").equalsIgnoreCase(column);
    }

    private static boolean hasColumnName(AnnotatedElement element) {
        Column annotation = element.getAnnotation(Column.class);
        return annotation != null && !annotation.name().isEmpty();
    }

    private static boolean isGetter(Method m) {
        return !Modifier.isStatic(m.getModifiers()) && m.getParameterCount() == 0
                && m.getName().startsWith("get") && m.getName().length() > 3 && m.getReturnType() != void.class;
    }

    private static String propertyName(Method getter) {
        String rest = getter.getName().substring(3);
        return Character.toLowerCase(rest.charAt(0)) + rest.substring(1);
    }
}
