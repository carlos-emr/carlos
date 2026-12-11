/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.phone.PhoneField.Store;
import jakarta.persistence.Access;
import jakarta.persistence.AccessType;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Every contact column is mapped the one way the design allows: by field, through the stored
 * form converter, wide enough for the stored form, with a {@code String} getter and a
 * {@code <field>AsNumber()} that a bean reader (JSP EL, Jackson, BeanUtils) does not see.
 *
 * <p>An extension column ({@link PhoneFieldKind#EXTENSION}) holds one to ten digits, not a number:
 * it carries {@link StoredPhoneExtensionConverter}, needs a width of 10, and has no
 * {@code AsNumber()} of its own, because its number is the one of the column it extends
 * ({@code Contact.workPhoneAsNumber()} adds it through {@code withFieldExtension}).
 *
 * <p>The pairs not mapped that way yet are listed in section {@code [mapping]} of
 * {@code phone-mapping-pending.txt} as {@code <table>.<column> | <entity class>}. A listed pair
 * that now passes fails the test, so the list can only shrink.
 */
@Tag("unit")
@DisplayName("Phone entity mapping policy")
class PhoneMappingPolicyUnitTest {

    /** The narrowest column a stored number fits in: the longest stored form is 31 characters. */
    private static final int NUMBER_MIN_LENGTH = 32;

    /** The narrowest column a stored extension fits in: one to ten digits. */
    private static final int EXTENSION_MIN_LENGTH = 10;

    /**
     * The converter a contact column must carry, by its kind: an extension column holds digits and
     * has its own; every other kind holds a number.
     */
    private static Class<?> converterFor(PhoneFieldKind kind) {
        return kind == PhoneFieldKind.EXTENSION
                ? StoredPhoneExtensionConverter.class : StoredPhoneNumberConverter.class;
    }

    @Test
    @DisplayName("every contact column is mapped by field with the stored form converter")
    void shouldMapEveryContactColumn_withTheConverterByField() throws IOException {
        List<String> pendingLines = PhonePolicySupport.section(PhonePolicySupport.MAPPING_PENDING, "mapping");
        Set<String> pending = new LinkedHashSet<>(pendingLines);
        assertThat(pending).as("no duplicate lines in [mapping]").hasSameSizeAs(pendingLines);

        Set<String> pairs = new HashSet<>();
        List<String> failing = new ArrayList<>();
        Set<String> nowPassing = new TreeSet<>();
        int checked = 0;
        for (PhoneField field : PhoneFields.contact()) {
            if (field.store() != Store.COLUMN) {
                continue;
            }
            assertThat(field.entityClasses()).as("entity classes of %s.%s", field.table(), field.column())
                    .isNotEmpty();
            for (String entity : field.entityClasses()) {
                checked++;
                String pair = field.table() + "." + field.column() + " | " + entity;
                pairs.add(pair);
                List<String> problems = problems(PhonePolicySupport.entityClass(entity), field.column(),
                        field.kind());
                if (pending.contains(pair)) {
                    if (problems.isEmpty()) {
                        nowPassing.add(pair);
                    }
                } else if (!problems.isEmpty()) {
                    failing.add(pair + ": " + String.join("; ", problems));
                }
            }
        }
        assertThat(checked).as("(column, entity) pairs checked").isGreaterThan(30);
        assertThat(failing).as("contact columns not mapped by field with the converter of their kind").isEmpty();
        assertThat(nowPassing)
                .as("[mapping] lines of %s that pass now; remove them (the section only shrinks)",
                        PhonePolicySupport.MAPPING_PENDING)
                .isEmpty();
        Set<String> unknown = new TreeSet<>(pending);
        unknown.removeAll(pairs);
        assertThat(unknown).as("[mapping] lines that name no COLUMN contact field and entity class").isEmpty();
    }

    /** What is wrong with how {@code type} maps {@code column}; empty when nothing is. */
    private static List<String> problems(Class<?> type, String column, PhoneFieldKind kind) {
        Class<?> converter = converterFor(kind);
        boolean extension = kind == PhoneFieldKind.EXTENSION;
        int minimumLength = extension ? EXTENSION_MIN_LENGTH : NUMBER_MIN_LENGTH;
        List<String> problems = new ArrayList<>();
        Optional<PhonePolicySupport.Attribute> located = PhonePolicySupport.locate(type, column);
        if (located.isEmpty()) {
            problems.add("no attribute maps the column");
            return problems;
        }
        Field field = located.get().field();
        if (field == null) {
            problems.add("mapped by getter " + located.get().getter().getName() + ", not by field");
            return problems;
        }
        Convert convert = field.getAnnotation(Convert.class);
        if (convert == null || convert.converter() != converter) {
            problems.add("no @Convert(converter = " + converter.getSimpleName() + ".class)");
        }
        Access access = field.getAnnotation(Access.class);
        if (access == null || access.value() != AccessType.FIELD) {
            problems.add("no @Access(AccessType.FIELD)");
        }
        Column annotation = field.getAnnotation(Column.class);
        if (annotation == null || annotation.length() < minimumLength) {
            problems.add("no @Column(length >= " + minimumLength + ")");
        }
        if (field.getType() != String.class) {
            problems.add("field is not a String");
        }
        String name = field.getName();
        String capitalized = Character.toUpperCase(name.charAt(0)) + name.substring(1);
        Method getter = publicMethod(type, "get" + capitalized);
        if (getter == null || getter.getReturnType() != String.class) {
            problems.add("no public String get" + capitalized + "()");
        }
        String asNumber = name + "AsNumber";
        Method number = publicMethod(type, asNumber);
        if (extension) {
            if (number != null) {
                problems.add("an extension column has no " + asNumber + "(); its number is the extended column's");
            }
            return problems;
        }
        if (number == null || !number.getReturnType().getName().equals(PhoneNumber.class.getName())) {
            problems.add("no public PhoneNumber " + asNumber + "()");
        }
        if (asNumber.startsWith("get") || asNumber.startsWith("is")) {
            problems.add(asNumber + "() reads as a bean property");
        }
        return problems;
    }

    private static Method publicMethod(Class<?> type, String name) {
        try {
            Method m = type.getMethod(name);
            return Modifier.isPublic(m.getModifiers()) ? m : null;
        } catch (NoSuchMethodException e) {
            return null;
        }
    }
}
