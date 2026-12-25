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
package io.github.carlos_emr.carlos.integration.hrm.model;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.test.support.MappedColumnRoundTrip;
import io.github.carlos_emr.carlos.test.support.ProjectTestPaths;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Verifies 1:1 structural alignment between the five Ontario HRM SFTP JPA entities and
 * Flyway migration {@code on/V1.0.59.88__hrm_sftp_transport_and_audit.sql} and every column that
 * {@code on/V1.0.59.117__recognise_replaced_hrm_files.sql} adds, plus
 * production persistence unit package scanning in {@code spring_jpa.xml}.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("hrm")
@DisplayName("HRM SFTP Entities Match Their Flyway Migrations")
class HrmEntitySchemaContractUnitTest {

    private static final String MIGRATION_FILE = "V1.0.59.88__hrm_sftp_transport_and_audit.sql";
    private static final String ADDED_COLUMNS_FILE = "V1.0.59.117__recognise_replaced_hrm_files.sql";
    private static final Pattern ALTER_TABLE = Pattern.compile("ALTER TABLE `(\\w+)`(.*?);", Pattern.DOTALL);
    private static final String ADD_COLUMN = "ADD COLUMN IF NOT EXISTS ";
    private static final Pattern CREATE_TABLE = Pattern.compile(
            "CREATE TABLE IF NOT EXISTS `(\\w+)` \\((.*?)\\n\\) ENGINE=", Pattern.DOTALL);
    private static final Pattern COLUMN_LINE = Pattern.compile("^`(\\w+)`\\s+([A-Z]+(?:\\(\\d+\\))?)(.*)$");
    private static final Pattern DEFAULT_CLAUSE = Pattern.compile("\\bDEFAULT\\s+('(?:[^']*)'|\\S+)");
    private static final List<String> AUDIT_COLUMNS = List.of("lastUpdateUser", "lastUpdateDate");

    private record DdlColumn(String name, String type, boolean notNull, boolean autoIncrement, String defaultLiteral) {
    }

    static Stream<Class<?>> entities() {
        return Stream.of(
                HrmSftpConfig.class,
                HrmPollLock.class,
                HrmPollRun.class,
                HrmPollItem.class,
                HrmAlertEvent.class);
    }

    @Test
    void shouldMapEveryCreatedTable_withExactlyOneEntity() throws IOException {
        List<String> mapped = entities().map(type -> type.getAnnotation(Table.class).name()).toList();
        assertThat(mapped).doesNotHaveDuplicates();
        assertThat(createdTables().keySet()).containsExactlyInAnyOrderElementsOf(mapped);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("entities")
    void shouldMapEveryColumnOnce_withMatchingPhysicalTypeLengthAndNullability(Class<?> entity) throws IOException {
        assertThat(entity.getAnnotation(Entity.class)).isNotNull();
        String table = entity.getAnnotation(Table.class).name();
        Map<String, DdlColumn> ddl = createdTables().get(table);
        assertThat(ddl).isNotNull();

        Map<String, Field> mapped = new LinkedHashMap<>();
        for (Field field : MappedColumnRoundTrip.mappedFields(entity)) {
            String column = MappedColumnRoundTrip.columnName(field);
            assertThat(mapped.put(column, field)).as("%s.%s mapped twice", table, column).isNull();
        }
        assertThat(mapped.keySet()).containsExactlyInAnyOrderElementsOf(ddl.keySet());

        for (Map.Entry<String, Field> entry : mapped.entrySet()) {
            assertMatches(table, ddl.get(entry.getKey()), entry.getValue());
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("entities")
    void shouldNameEveryColumn_afterItsField(Class<?> entity) {
        for (Field field : MappedColumnRoundTrip.mappedFields(entity)) {
            String column = MappedColumnRoundTrip.columnName(field);
            String expected = AUDIT_COLUMNS.contains(field.getName()) ? field.getName() : snakeCase(field.getName());
            assertThat(column).as("column of %s.%s", entity.getSimpleName(), field.getName()).isEqualTo(expected);
        }
    }

    @Test
    void shouldScanHrmModelPackage_inProductionSpringJpaXml() throws IOException {
        Path springJpa = ProjectTestPaths.directory("src/main/resources").resolve("spring_jpa.xml");
        String content = Files.readString(springJpa, StandardCharsets.UTF_8);
        assertThat(content).contains("<value>io.github.carlos_emr.carlos.integration.hrm.model</value>");
    }

    private static void assertMatches(String table, DdlColumn ddl, Field field) {
        String where = table + "." + ddl.name();
        Column column = field.getAnnotation(Column.class);
        Class<?> javaType = field.getType();
        boolean isId = field.isAnnotationPresent(Id.class);

        if (isId) {
            assertThat(ddl.notNull()).as("%s primary key NOT NULL", where).isTrue();
        } else {
            assertThat(column).as("%s has @Column", where).isNotNull();
            assertThat(column.nullable()).as("%s nullable", where).isEqualTo(!ddl.notNull());
        }

        GeneratedValue generated = field.getAnnotation(GeneratedValue.class);
        assertThat(generated != null).as("%s AUTO_INCREMENT matches @GeneratedValue", where).isEqualTo(ddl.autoIncrement());
        if (generated != null) {
            assertThat(generated.strategy()).isEqualTo(GenerationType.IDENTITY);
        }

        String type = ddl.type();
        Matcher varchar = Pattern.compile("VARCHAR\\((\\d+)\\)").matcher(type);
        if (varchar.matches()) {
            assertThat(javaType).isEqualTo(String.class);
            assertThat(column.length()).isEqualTo(Integer.parseInt(varchar.group(1)));
            return;
        }
        Matcher charType = Pattern.compile("CHAR\\((\\d+)\\)").matcher(type);
        if (charType.matches()) {
            assertThat(javaType).isEqualTo(String.class);
            assertThat(column.length()).isEqualTo(Integer.parseInt(charType.group(1)));
            assertThat(column.columnDefinition().toUpperCase(Locale.ROOT)).isEqualTo(type);
            return;
        }
        switch (type) {
            case "TEXT", "MEDIUMTEXT" -> {
                assertThat(javaType).isEqualTo(String.class);
                assertThat(column.columnDefinition().toUpperCase(Locale.ROOT)).isEqualTo(type);
            }
            case "INT" -> assertThat(javaType).isIn(int.class, Integer.class);
            case "BIGINT" -> assertThat(javaType).isIn(long.class, Long.class);
            case "TINYINT(1)" -> assertThat(javaType).isIn(boolean.class, Boolean.class);
            case "DATETIME(3)" -> assertThat(javaType).isEqualTo(Instant.class);
            default -> throw new AssertionError("Unsupported DDL type for " + where + ": " + type);
        }
    }

    private static Map<String, Map<String, DdlColumn>> createdTables() throws IOException {
        Map<String, Map<String, DdlColumn>> tables = new LinkedHashMap<>();
        Matcher create = CREATE_TABLE.matcher(statements(MIGRATION_FILE));
        while (create.find()) {
            Map<String, DdlColumn> columns = new LinkedHashMap<>();
            for (String line : create.group(2).split("\n")) {
                String trimmed = line.strip();
                if (!trimmed.startsWith("`")) {
                    continue;
                }
                addColumn(columns, trimmed);
            }
            assertThat(tables.put(create.group(1), columns)).isNull();
        }
        Matcher alter = ALTER_TABLE.matcher(statements(ADDED_COLUMNS_FILE));
        while (alter.find()) {
            for (String line : alter.group(2).strip().split("\n")) {
                assertThat(line.strip()).startsWith(ADD_COLUMN);
                addColumn(tables.get(alter.group(1)), line.strip().substring(ADD_COLUMN.length()));
            }
        }
        return tables;
    }

    private static String statements(String migration) throws IOException {
        Path file = ProjectTestPaths.directory("database/mysql/migration/on").resolve(migration);
        return Files.readAllLines(file, StandardCharsets.UTF_8).stream()
                .filter(line -> !line.strip().startsWith("--"))
                .collect(Collectors.joining("\n"));
    }

    private static void addColumn(Map<String, DdlColumn> columns, String line) {
        String definition = line.endsWith(",") ? line.substring(0, line.length() - 1) : line;
        Matcher col = COLUMN_LINE.matcher(definition);
        assertThat(col.matches()).as("DDL line parsed: %s", definition).isTrue();
        Matcher def = DEFAULT_CLAUSE.matcher(col.group(3));
        String defVal = def.find() ? def.group(1) : null;
        DdlColumn parsed = new DdlColumn(
                col.group(1),
                col.group(2),
                col.group(3).contains("NOT NULL"),
                col.group(3).contains("AUTO_INCREMENT"),
                defVal);
        assertThat(columns.put(parsed.name(), parsed)).isNull();
    }

    private static String snakeCase(String fieldName) {
        StringBuilder sb = new StringBuilder();
        for (char c : fieldName.toCharArray()) {
            if (Character.isUpperCase(c)) {
                sb.append('_').append(Character.toLowerCase(c));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
