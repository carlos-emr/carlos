/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.model;

import io.github.carlos_emr.carlos.integration.cms.model.CmsContextLog;
import io.github.carlos_emr.carlos.integration.cms.model.CmsContextSession;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.test.support.MappedColumnRoundTrip;
import io.github.carlos_emr.carlos.test.support.ProjectTestPaths;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The DHDR and context management entities map exactly the columns that
 * {@code on/V1.0.84__dhdr_integration.sql} creates, with the same types, lengths and
 * nullability, each column named after its field, the same unique keys, and a new settings row
 * carrying the values the migration seeds. The production persistence unit scans their packages.
 *
 * <p>Why this test exists: the DAO integration tests run on schemas built from these same
 * entities (H2, and the generated MariaDB lane), so they show that an entity agrees with itself.
 * The schema contract job compares the contract file with a migrated database and never reads an
 * entity. Without this test, a column renamed, retyped or shortened on one side only would pass
 * every check and fail in production with "Unknown column" or a cut value.</p>
 *
 * <p>The migration is read as text, so the test needs no database.</p>
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
@DisplayName("DHDR and context management entities match the migration")
class DhdrEntitySchemaContractUnitTest {

    private static final String MIGRATION_FILE = "V1.0.59.87__cms_and_dhdr_pcoi_foundation.sql";
    private static final Pattern CREATE_TABLE = Pattern.compile(
            "CREATE TABLE IF NOT EXISTS `(\\w+)` \\((.*?)\\n\\) ENGINE=", Pattern.DOTALL);
    private static final Pattern COLUMN_LINE = Pattern.compile("^`(\\w+)`\\s+([A-Z]+(?:\\(\\d+\\))?)(.*)$");
    private static final Pattern ADD_COLUMN = Pattern.compile(
            "ALTER TABLE `(\\w+)`\\s+ADD COLUMN IF NOT EXISTS `(\\w+)`\\s+([A-Z]+(?:\\(\\d+\\))?)([^;]*);");
    private static final Pattern DEFAULT_CLAUSE = Pattern.compile("\\bDEFAULT\\s+('(?:[^']*)'|\\S+)");
    private static final Pattern SEED = Pattern.compile(
            "INSERT INTO `dhdr_config` \\((.*?)\\)\\s*SELECT (.*?)\\s*WHERE NOT EXISTS", Pattern.DOTALL);
    private static final Pattern UNIQUE_KEY_LINE = Pattern.compile("^UNIQUE KEY `(\\w+)` \\(([^)]*)\\),?$");
    private static final Pattern PACKAGES_TO_SCAN = Pattern.compile(
            "<property name=\"packagesToScan\">\\s*<list>(.*?)</list>", Pattern.DOTALL);
    private static final Pattern VALUE = Pattern.compile("<value>([^<]+)</value>");
    /** The project's two audit columns keep their historical camel-case names in every table. */
    private static final List<String> AUDIT_COLUMNS = List.of("lastUpdateUser", "lastUpdateDate");

    /** One column as the migration declares it. */
    private record DdlColumn(String name, String type, boolean notNull, boolean autoIncrement, String defaultLiteral) {
    }

    static Stream<Class<?>> entities() {
        return Stream.of(DhdrConfig.class, DhdrTransactionLog.class, DhdrConsentOverride.class,
                DhdrViewletAttempt.class, CmsContextSession.class, CmsContextLog.class);
    }

    @Test
    @DisplayName("should have one entity for every table the migration creates")
    void shouldMapEveryCreatedTable_withOneEntity() throws IOException {
        List<String> mapped = entities().map(type -> type.getAnnotation(Table.class).name()).toList();

        assertThat(mapped).doesNotHaveDuplicates();
        assertThat(createdTables().keySet()).containsExactlyInAnyOrderElementsOf(mapped);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("entities")
    @DisplayName("should map every column of its table once, with the column's type, length and nullability")
    void shouldMapEveryColumnOnce_withItsPhysicalDefinition(Class<?> entity) throws IOException {
        assertThat(entity.getAnnotation(Entity.class)).as("%s is an entity", entity.getSimpleName()).isNotNull();
        String table = entity.getAnnotation(Table.class).name();
        Map<String, DdlColumn> ddl = createdTables().get(table);
        assertThat(ddl).as("CREATE TABLE of %s in %s", table, MIGRATION_FILE).isNotNull();

        Map<String, Field> mapped = new LinkedHashMap<>();
        for (Field field : MappedColumnRoundTrip.mappedFields(entity)) {
            String column = MappedColumnRoundTrip.columnName(field);
            assertThat(mapped.put(column, field)).as("%s.%s mapped twice", table, column).isNull();
        }
        // Every instance field maps a column: nothing is silently left out of the row.
        for (Field field : entity.getDeclaredFields()) {
            if (!java.lang.reflect.Modifier.isStatic(field.getModifiers())) {
                assertThat(mapped).as("instance field %s.%s is mapped", entity.getSimpleName(), field.getName())
                        .containsValue(field);
            }
        }
        assertThat(mapped.keySet()).as("columns of %s", table).containsExactlyInAnyOrderElementsOf(ddl.keySet());

        for (Map.Entry<String, Field> entry : mapped.entrySet()) {
            assertMatches(table, ddl.get(entry.getKey()), entry.getValue());
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("entities")
    @DisplayName("should name every column after the field that maps it")
    void shouldNameEveryColumn_afterItsField(Class<?> entity) {
        // A round trip cannot show this: two fields whose column names are exchanged each
        // store and return their own value, while every reader of the table sees them swapped.
        for (Field field : MappedColumnRoundTrip.mappedFields(entity)) {
            String column = MappedColumnRoundTrip.columnName(field);
            String expected = AUDIT_COLUMNS.contains(field.getName()) ? field.getName() : snakeCase(field.getName());
            assertThat(column).as("column of %s.%s", entity.getSimpleName(), field.getName()).isEqualTo(expected);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("entities")
    @DisplayName("should declare the unique keys of its table, so a schema built from the entity has them")
    void shouldDeclareTheUniqueKeys_ofItsTable(Class<?> entity) throws IOException {
        Table table = entity.getAnnotation(Table.class);
        Map<String, List<String>> declared = new LinkedHashMap<>();
        for (UniqueConstraint constraint : table.uniqueConstraints()) {
            assertThat(declared.put(constraint.name(), Arrays.asList(constraint.columnNames())))
                    .as("%s declared twice on %s", constraint.name(), entity.getSimpleName()).isNull();
        }

        // Same names, same columns, same column order: the order is part of the key.
        assertThat(declared).as("unique keys of %s", table.name())
                .isEqualTo(createdUniqueKeys().getOrDefault(table.name(), Map.of()));
        // A key declared on a column instead would be missed by the comparison above.
        for (Field field : MappedColumnRoundTrip.mappedFields(entity)) {
            Column column = field.getAnnotation(Column.class);
            assertThat(column != null && column.unique())
                    .as("%s.%s declares its unique key on the table, not on the column",
                            entity.getSimpleName(), field.getName())
                    .isFalse();
        }
    }

    @Test
    @DisplayName("should rely on a unique key for each rule the design gives the database")
    void shouldCreateTheUniqueKeys_theDesignReliesOn() throws IOException {
        Map<String, Map<String, List<String>>> keys = createdUniqueKeys();

        assertThat(keys.get("dhdr_consent_override")).as("one decision for a blocked search")
                .containsEntry("uq_dhdr_override_search", List.of("search_transaction_id"));
        assertThat(keys.get("dhdr_consent_override")).as("one open consent session for a user")
                .containsEntry("uq_dhdr_override_open", List.of("open_provider_no"));
        assertThat(keys.get("dhdr_viewlet_attempt")).as("attempt numbers do not repeat")
                .containsEntry("uq_dhdr_viewlet_attempt", List.of("override_id", "attempt_no"));
        assertThat(keys.get("cms_context_session")).as("one topic for a grant")
                .containsEntry("uq_cms_session_grant", List.of("grant_id"));
        // The open-session key works because the column is empty outside an open session.
        assertThat(createdTables().get("dhdr_consent_override").get("open_provider_no").notNull())
                .as("open_provider_no is nullable").isFalse();
    }

    @Test
    @DisplayName("should have the production persistence unit scan the package of every entity")
    void shouldScanEveryEntityPackage_inTheProductionPersistenceUnit() throws IOException {
        // The test contexts scan the whole application package, so an entity package missing
        // from the production list passes every other test and fails at start-up.
        Path file = ProjectTestPaths.directory("src/main/resources").resolve("spring_jpa.xml");
        Matcher list = PACKAGES_TO_SCAN.matcher(Files.readString(file, StandardCharsets.UTF_8));
        assertThat(list.find()).as("packagesToScan in spring_jpa.xml").isTrue();
        List<String> scanned = new ArrayList<>();
        Matcher value = VALUE.matcher(list.group(1));
        while (value.find()) {
            scanned.add(value.group(1).strip());
        }

        Stream.concat(entities(), Stream.of(OneIdBrowserGrant.class)).forEach(entity -> {
            String entityPackage = entity.getPackageName();
            assertThat(scanned).as("a scanned package that holds %s", entity.getName())
                    .anyMatch(root -> entityPackage.equals(root) || entityPackage.startsWith(root + "."));
        });
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("entities")
    @DisplayName("should start a new row with the defaults the migration declares for its columns")
    void shouldStartNewRow_withTheDeclaredColumnDefaults(Class<?> entity) throws Exception {
        String table = entity.getAnnotation(Table.class).name();
        Map<String, DdlColumn> ddl = createdTables().get(table);
        Object fresh = entity.getDeclaredConstructor().newInstance();

        for (Field field : MappedColumnRoundTrip.mappedFields(entity)) {
            DdlColumn column = ddl.get(MappedColumnRoundTrip.columnName(field));
            if (column.defaultLiteral() == null || "NULL".equals(column.defaultLiteral())) {
                continue;
            }
            assertThat(field.get(fresh))
                    .as("initial value of %s.%s against its DEFAULT %s", table, column.name(), column.defaultLiteral())
                    .isEqualTo(literalAs(field.getType(), column.defaultLiteral()));
        }
    }

    @Test
    @DisplayName("should give a new settings row the values the migration seeds")
    void shouldGiveNewSettings_theSeededValues() throws Exception {
        String sql = migrationWithoutComments();
        Matcher seed = SEED.matcher(sql);
        assertThat(seed.find()).as("the guarded seed of dhdr_config").isTrue();
        List<String> columns = Stream.of(seed.group(1).split(","))
                .map(name -> name.strip().replace("`", "")).toList();
        List<String> values = splitOutsideQuotes(seed.group(2));
        assertThat(values).as("one seeded value for each seeded column").hasSameSizeAs(columns);

        Map<String, Field> fields = MappedColumnRoundTrip.mappedFields(DhdrConfig.class).stream()
                .collect(Collectors.toMap(MappedColumnRoundTrip::columnName, f -> f));
        DhdrConfig fresh = new DhdrConfig();
        for (int i = 0; i < columns.size(); i++) {
            Field field = fields.get(columns.get(i));
            assertThat(field).as("seeded column %s is mapped", columns.get(i)).isNotNull();
            String literal = values.get(i);
            if (literal.startsWith("UTC_TIMESTAMP")) {
                // The time of the write, which the code that saves a row supplies.
                assertThat(field.getType()).isEqualTo(Instant.class);
                continue;
            }
            assertThat(field.get(fresh)).as("new DhdrConfig().%s against the seeded %s", field.getName(), literal)
                    .isEqualTo(literalAs(field.getType(), literal));
        }

        // A column the seed leaves out must be able to take no value.
        for (DdlColumn column : createdTables().get("dhdr_config").values()) {
            if (!columns.contains(column.name())) {
                assertThat(column.notNull() && column.defaultLiteral() == null)
                        .as("%s is left out of the seed, so it is nullable or has a default", column.name())
                        .isFalse();
            }
        }
    }

    @Test
    @DisplayName("should map every column the migration adds to the ONE ID browser grant")
    void shouldMapAddedGrantColumns_onTheGrantEntity() throws IOException {
        Matcher added = ADD_COLUMN.matcher(migrationWithoutComments());
        Map<String, Field> grantFields = MappedColumnRoundTrip.mappedFields(OneIdBrowserGrant.class).stream()
                .collect(Collectors.toMap(MappedColumnRoundTrip::columnName, f -> f));
        List<String> names = new ArrayList<>();
        while (added.find()) {
            assertThat(added.group(1)).as("table altered by %s", MIGRATION_FILE).isEqualTo("oneid_browser_grant");
            DdlColumn column = ddlColumn(added.group(2), added.group(3), added.group(4));
            names.add(column.name());
            Field field = grantFields.get(column.name());
            assertThat(field).as("OneIdBrowserGrant maps %s", column.name()).isNotNull();
            assertMatches("oneid_browser_grant", column, field);
        }
        assertThat(names).containsExactlyInAnyOrder("encrypted_launch_context", "token_uao_upi");
    }

    private static void assertMatches(String table, DdlColumn ddl, Field field) {
        String where = table + "." + ddl.name();
        Column column = field.getAnnotation(Column.class);
        Class<?> javaType = field.getType();
        boolean identifier = field.isAnnotationPresent(Id.class);

        if (identifier) {
            assertThat(ddl.notNull()).as("%s is the key, so NOT NULL", where).isTrue();
        } else {
            assertThat(column).as("%s carries @Column", where).isNotNull();
            assertThat(column.nullable()).as("%s nullable", where).isEqualTo(!ddl.notNull());
        }
        if (javaType.isPrimitive()) {
            assertThat(ddl.notNull()).as("%s is a primitive, so its column is NOT NULL", where).isTrue();
        }
        GeneratedValue generated = field.getAnnotation(GeneratedValue.class);
        assertThat(generated != null).as("%s generated identifier against AUTO_INCREMENT", where)
                .isEqualTo(ddl.autoIncrement());
        if (generated != null) {
            assertThat(generated.strategy()).isEqualTo(GenerationType.IDENTITY);
        }
        if (field.isAnnotationPresent(Version.class)) {
            assertThat(ddl.type()).as("%s is the version column", where).isEqualTo("BIGINT");
            assertThat(ddl.notNull()).isTrue();
            assertThat(ddl.defaultLiteral()).isEqualTo("0");
        }

        String type = ddl.type();
        Matcher varchar = Pattern.compile("VARCHAR\\((\\d+)\\)").matcher(type);
        if (varchar.matches()) {
            assertThat(javaType).as("%s Java type", where).isEqualTo(String.class);
            assertThat(column.length()).as("%s length", where).isEqualTo(Integer.parseInt(varchar.group(1)));
            assertThat(column.columnDefinition()).as("%s has no column definition", where).isEmpty();
            return;
        }
        switch (type) {
            case "TEXT", "MEDIUMTEXT", "LONGTEXT" -> {
                assertThat(javaType).as("%s Java type", where).isEqualTo(String.class);
                assertThat(column.columnDefinition().toUpperCase(Locale.ROOT)).as("%s column definition", where)
                        .isEqualTo(type);
            }
            case "INT" -> assertThat(javaType).as("%s Java type", where).isIn(int.class, Integer.class);
            case "BIGINT" -> assertThat(javaType).as("%s Java type", where).isIn(long.class, Long.class);
            case "TINYINT(1)" -> assertThat(javaType).as("%s Java type", where).isIn(boolean.class, Boolean.class);
            // Every time in these tables is an instant, stored in UTC to the millisecond.
            case "DATETIME(3)" -> assertThat(javaType).as("%s Java type", where).isEqualTo(Instant.class);
            case "DATE" -> assertThat(javaType).as("%s Java type", where).isEqualTo(LocalDate.class);
            default -> throw new AssertionError(where + " has type " + type + ", which this test does not know");
        }
    }

    private static Object literalAs(Class<?> javaType, String literal) {
        if ("NULL".equals(literal)) {
            return null;
        }
        String text = literal.startsWith("'") ? literal.substring(1, literal.length() - 1) : literal;
        if (javaType == String.class) {
            assertThat(literal).as("a text default is quoted").startsWith("'");
            return text;
        }
        if (javaType == int.class || javaType == Integer.class) {
            return Integer.valueOf(text);
        }
        if (javaType == long.class || javaType == Long.class) {
            return Long.valueOf(text);
        }
        if (javaType == boolean.class || javaType == Boolean.class) {
            assertThat(text).isIn("0", "1");
            return "1".equals(text);
        }
        if (javaType == LocalDate.class) {
            return LocalDate.parse(text);
        }
        throw new AssertionError("no literal reading for " + javaType.getSimpleName() + " " + literal);
    }

    private static Map<String, Map<String, DdlColumn>> createdTables() throws IOException {
        Map<String, Map<String, DdlColumn>> tables = new LinkedHashMap<>();
        Matcher create = CREATE_TABLE.matcher(migrationWithoutComments());
        while (create.find()) {
            Map<String, DdlColumn> columns = new LinkedHashMap<>();
            for (String line : create.group(2).split("\n")) {
                String trimmed = line.strip();
                if (!trimmed.startsWith("`")) {
                    continue; // a key, index or constraint line
                }
                if (trimmed.endsWith(",")) {
                    trimmed = trimmed.substring(0, trimmed.length() - 1);
                }
                Matcher column = COLUMN_LINE.matcher(trimmed);
                assertThat(column.matches()).as("column line understood: %s", trimmed).isTrue();
                DdlColumn parsed = ddlColumn(column.group(1), column.group(2), column.group(3));
                assertThat(columns.put(parsed.name(), parsed)).as("%s declared twice", parsed.name()).isNull();
            }
            assertThat(tables.put(create.group(1), columns)).as("%s created twice", create.group(1)).isNull();
        }
        assertThat(tables).as("tables created by %s", MIGRATION_FILE).isNotEmpty();
        return tables;
    }

    /** The unique keys each CREATE TABLE declares: table, then key name, then its columns in order. */
    private static Map<String, Map<String, List<String>>> createdUniqueKeys() throws IOException {
        Map<String, Map<String, List<String>>> tables = new LinkedHashMap<>();
        Matcher create = CREATE_TABLE.matcher(migrationWithoutComments());
        while (create.find()) {
            Map<String, List<String>> keys = new LinkedHashMap<>();
            for (String line : create.group(2).split("\n")) {
                String trimmed = line.strip();
                if (!trimmed.startsWith("UNIQUE")) {
                    continue;
                }
                Matcher key = UNIQUE_KEY_LINE.matcher(trimmed);
                assertThat(key.matches()).as("unique key line understood: %s", trimmed).isTrue();
                List<String> columns = Stream.of(key.group(2).split(","))
                        .map(name -> name.strip().replace("`", "")).toList();
                assertThat(keys.put(key.group(1), columns)).as("%s declared twice", key.group(1)).isNull();
            }
            tables.put(create.group(1), keys);
        }
        return tables;
    }

    private static String snakeCase(String fieldName) {
        StringBuilder column = new StringBuilder();
        for (char c : fieldName.toCharArray()) {
            if (Character.isUpperCase(c)) {
                column.append('_').append(Character.toLowerCase(c));
            } else {
                column.append(c);
            }
        }
        return column.toString();
    }

    private static DdlColumn ddlColumn(String name, String type, String rest) {
        Matcher defaultClause = DEFAULT_CLAUSE.matcher(rest);
        String defaultLiteral = defaultClause.find() ? defaultClause.group(1) : null;
        return new DdlColumn(name, type, rest.contains("NOT NULL"), rest.contains("AUTO_INCREMENT"), defaultLiteral);
    }

    /** The migration with its comment lines removed, so a comment can never be read as SQL. */
    private static String migrationWithoutComments() throws IOException {
        Path file = ProjectTestPaths.directory("database/mysql/migration/on").resolve(MIGRATION_FILE);
        return Files.readAllLines(file, StandardCharsets.UTF_8).stream()
                .filter(line -> !line.strip().startsWith("--"))
                .collect(Collectors.joining("\n"));
    }

    private static List<String> splitOutsideQuotes(String list) {
        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (char c : list.toCharArray()) {
            if (c == '\'') {
                quoted = !quoted;
            }
            if (c == ',' && !quoted) {
                parts.add(current.toString().strip());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        parts.add(current.toString().strip());
        return parts;
    }
}
