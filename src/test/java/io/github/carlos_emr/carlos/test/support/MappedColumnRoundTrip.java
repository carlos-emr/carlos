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
package io.github.carlos_emr.carlos.test.support;

import jakarta.persistence.Column;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Version;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Writes a different value to every mapped column of an entity and compares two entities column
 * by column, so a "stores every column" test cannot leave a column out.
 *
 * <p>A test that sets and asserts fields by hand covers the fields its author remembered. A
 * column added later, or two fields mapped to one column, pass such a test unnoticed. Here the
 * fields come from the entity itself: every field that carries {@link Column} takes part, each
 * gets a value no other field has, and a field of a type this class cannot fill fails the test
 * instead of being skipped.</p>
 *
 * <p>What a round trip cannot show is that a field is mapped to the right column. Two fields
 * whose column names are exchanged each store and return their own value. A test that compares
 * the column names with the field names catches that; for the DHDR and context management
 * entities it is {@code DhdrEntitySchemaContractUnitTest}.</p>
 *
 * <p>Left alone: a generated identifier and the {@link Version} field, which the persistence
 * provider owns, and any field the caller names (a foreign key that must point at a real row,
 * say), which the caller sets itself.</p>
 *
 * @since 2026-12-08
 */
public final class MappedColumnRoundTrip {

    private static final Instant BASE_INSTANT = Instant.parse("2026-12-01T15:00:00Z");
    private static final LocalDate BASE_DATE = LocalDate.of(2020, 1, 1);

    private MappedColumnRoundTrip() {
    }

    /**
     * Sets every mapped field of the entity, apart from those left alone, to a value of its own.
     *
     * @param entity     T the entity to fill
     * @param leaveAlone String... names of Java fields the caller sets itself
     * @param <T>        the entity type
     * @return T the same entity, for chaining
     */
    public static <T> T fill(T entity, String... leaveAlone) {
        Set<String> skipped = Set.of(leaveAlone);
        List<Field> fields = mappedFields(entity.getClass());
        for (String name : skipped) {
            assertThat(fields).as("field %s named to be left alone", name).anyMatch(f -> f.getName().equals(name));
        }
        int index = 0;
        for (Field field : fields) {
            index++;
            if (skipped.contains(field.getName()) || isProviderOwned(field)) {
                continue;
            }
            write(entity, field, valueFor(field, index));
        }
        return entity;
    }

    /**
     * Asserts that every mapped field of the stored entity holds what the written entity held.
     * The provider-owned fields are compared too, so the identifier and version read back are
     * the ones the write produced.
     *
     * @param written Object the entity as it was written
     * @param stored  Object the entity as it was read back
     */
    public static void assertSameColumns(Object written, Object stored) {
        assertThat(stored).as("stored entity").isNotNull();
        assertThat(stored).as("a second instance, not the one that was written").isNotSameAs(written);
        assertThat(stored.getClass()).isEqualTo(written.getClass());
        List<Field> fields = mappedFields(written.getClass());
        assertThat(fields).as("mapped fields of %s", written.getClass().getSimpleName()).isNotEmpty();
        for (Field field : fields) {
            assertThat(read(stored, field))
                    .as("column %s (field %s)", columnName(field), field.getName())
                    .isEqualTo(read(written, field));
        }
    }

    /**
     * Returns the fields of an entity class that map a column: those carrying {@link Column} and
     * the identifier.
     *
     * @param type Class&lt;?&gt; the entity class
     * @return List&lt;Field&gt; its mapped fields, in declaration order
     */
    public static List<Field> mappedFields(Class<?> type) {
        List<Field> fields = new ArrayList<>();
        for (Field field : type.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) {
                continue;
            }
            if (field.isAnnotationPresent(Column.class) || field.isAnnotationPresent(Id.class)) {
                field.setAccessible(true);
                fields.add(field);
            }
        }
        return fields;
    }

    /**
     * Returns the column a mapped field stores.
     *
     * @param field Field a mapped field
     * @return String the column name
     */
    public static String columnName(Field field) {
        Column column = field.getAnnotation(Column.class);
        return column != null && !column.name().isEmpty() ? column.name() : field.getName();
    }

    private static boolean isProviderOwned(Field field) {
        return field.isAnnotationPresent(Version.class)
                || field.isAnnotationPresent(GeneratedValue.class)
                || field.isAnnotationPresent(Id.class);
    }

    private static Object valueFor(Field field, int index) {
        Class<?> type = field.getType();
        if (type == String.class) {
            Column column = field.getAnnotation(Column.class);
            // The index comes first, so two values stay different after a short column cuts them.
            String value = index + "-" + columnName(field);
            int length = column != null ? column.length() : 255;
            return value.length() <= length ? value : value.substring(0, length);
        }
        if (type == int.class || type == Integer.class) {
            return 1000 + index;
        }
        if (type == long.class || type == Long.class) {
            return 100_000L + index;
        }
        if (type == boolean.class || type == Boolean.class) {
            return Boolean.TRUE;
        }
        if (type == Instant.class) {
            // Whole milliseconds: the columns are DATETIME(3).
            return BASE_INSTANT.plusSeconds(index * 60L).plusMillis(index);
        }
        if (type == LocalDate.class) {
            return BASE_DATE.plusDays(index);
        }
        throw new AssertionError("MappedColumnRoundTrip cannot fill " + type.getSimpleName()
                + " field " + field.getName() + "; add the type here");
    }

    private static void write(Object entity, Field field, Object value) {
        try {
            field.set(entity, value);
        } catch (IllegalAccessException e) {
            throw new AssertionError("cannot write " + field, e);
        }
    }

    private static Object read(Object entity, Field field) {
        try {
            return field.get(entity);
        } catch (IllegalAccessException e) {
            throw new AssertionError("cannot read " + field, e);
        }
    }
}
