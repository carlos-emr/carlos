/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.form;

import java.beans.PropertyDescriptor;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Stream;

import jakarta.persistence.Entity;
import org.springframework.beans.BeanUtils;
import org.springframework.core.ResolvableType;
import org.springframework.web.multipart.MultipartFile;

/**
 * What a handler can be given from the parameters of a request: single values, and form objects.
 *
 * <p>A form class exists for one form and has exactly the fields that form sends, because everything
 * in it can be filled in by whoever sends the request. That is why it is never an entity: the caller
 * could then set the fields the page does not show as well.</p>
 *
 * @since 2026-12-29
 */
public final class FormClass {

    private static final String OWN_CODE = "io.github.carlos_emr.";

    private FormClass() {
    }

    /**
     * Every field a request can fill in, with its type, in alphabetical order.
     *
     * @throws IllegalArgumentException if the class cannot be a form; the message says why
     */
    public static Map<String, Class<?>> fields(Class<?> form) {
        if (!form.getName().startsWith(OWN_CODE) || form.isAnnotationPresent(Entity.class) || form.isInterface()) {
            throw new IllegalArgumentException(form.getSimpleName() + " is not a class made for a form");
        }
        Map<String, Class<?>> fields = form.isRecord() ? components(form) : properties(form);
        if (fields.isEmpty()) {
            throw new IllegalArgumentException(form.getSimpleName() + " has no field that a request can fill in");
        }
        fields.forEach((name, type) -> {
            if (type.isPrimitive() && type != boolean.class) {
                throw new IllegalArgumentException(form.getSimpleName() + "." + name + " is a "
                        + type.getSimpleName() + ", but an empty field has no number");
            }
            if (!isReadable(type)) {
                throw new IllegalArgumentException(form.getSimpleName() + "." + name
                        + " cannot be read from a request as " + type.getSimpleName());
            }
        });
        return new TreeMap<>(fields);
    }

    /** The declared types of the fields, with what a list is made of. */
    public static Stream<ResolvableType> fieldTypes(Class<?> form) {
        if (form.isRecord()) {
            return Arrays.stream(form.getRecordComponents()).map(RecordComponent::getGenericType)
                    .map(ResolvableType::forType);
        }
        return Arrays.stream(BeanUtils.getPropertyDescriptors(form)).map(PropertyDescriptor::getWriteMethod)
                .filter(Objects::nonNull).map(setter -> ResolvableType.forMethodParameter(setter, 0));
    }

    private static Map<String, Class<?>> components(Class<?> form) {
        Map<String, Class<?>> fields = new LinkedHashMap<>();
        for (RecordComponent component : form.getRecordComponents()) {
            fields.put(component.getName(), component.getType());
        }
        return fields;
    }

    private static Map<String, Class<?>> properties(Class<?> form) {
        Map<String, Class<?>> fields = new LinkedHashMap<>();
        for (PropertyDescriptor property : BeanUtils.getPropertyDescriptors(form)) {
            if (property.getWriteMethod() != null) {
                fields.put(property.getName(), property.getPropertyType());
            }
        }
        return fields;
    }

    /** Whether a parameter or an uploaded file can be read as this type. */
    public static boolean isReadable(Class<?> type) {
        return FormValues.supports(type) || type.isEnum() || type == List.class || type == MultipartFile.class;
    }
}
