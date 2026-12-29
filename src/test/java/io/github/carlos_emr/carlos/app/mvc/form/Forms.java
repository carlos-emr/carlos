/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.form;

import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.springframework.beans.BeanUtils;

/**
 * Makes a form for a test from the fields the test cares about.
 *
 * @since 2026-12-29
 */
public final class Forms {

    private Forms() {
    }

    /**
     * A form record with these values. A field that is not here has the value of one the request did not send.
     *
     * @throws IllegalArgumentException if the form has no field of one of the names
     */
    public static <T extends Record> T of(Class<T> form, Map<String, ?> values) {
        RecordComponent[] fields = form.getRecordComponents();
        Set<String> unknown = new TreeSet<>(values.keySet());
        unknown.removeAll(Arrays.stream(fields).map(RecordComponent::getName).collect(Collectors.toSet()));
        if (!unknown.isEmpty()) {
            throw new IllegalArgumentException(form.getSimpleName() + " has no field " + unknown);
        }
        Object[] arguments = Arrays.stream(fields).map(field -> {
            Object value = values.get(field.getName());
            return value == null && field.getType() == boolean.class ? Boolean.FALSE : value;
        }).toArray();
        return BeanUtils.instantiateClass(BeanUtils.getResolvableConstructor(form), arguments);
    }
}
