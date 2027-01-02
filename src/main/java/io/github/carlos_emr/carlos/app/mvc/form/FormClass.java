/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.form;

import java.beans.PropertyDescriptor;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Collectors;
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
 * <p>The types are a closed list, down to what a {@link List} is made of. Spring would try to make
 * anything else out of a text: it loads a class, opens a file or an address, compiles a pattern, or
 * calls a constructor.</p>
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
        if (!isMadeForForms(form)) {
            throw new IllegalArgumentException(form.getSimpleName() + " is not a class made for a form");
        }
        if (!form.isRecord() && !startsEmpty(form)) {
            throw new IllegalArgumentException(form.getSimpleName() + " needs a constructor without arguments");
        }
        Map<String, Class<?>> fields = new TreeMap<>();
        types(form).forEach((name, type) -> {
            Class<?> raw = type.toClass();
            if (raw.isPrimitive() && raw != boolean.class) {
                throw new IllegalArgumentException(form.getSimpleName() + "." + name + " is a "
                        + raw.getSimpleName() + ", but an empty field has no number");
            }
            if (!isReadable(type)) {
                throw new IllegalArgumentException(form.getSimpleName() + "." + name
                        + " cannot be read from a request as " + nameOf(type));
            }
            fields.put(name, raw);
        });
        if (fields.isEmpty()) {
            throw new IllegalArgumentException(form.getSimpleName() + " has no field that a request can fill in");
        }
        return fields;
    }

    /** The declared types of the fields, with what a list is made of. */
    public static Stream<ResolvableType> fieldTypes(Class<?> form) {
        return types(form).values().stream();
    }

    private static Map<String, ResolvableType> types(Class<?> form) {
        Map<String, ResolvableType> types = new TreeMap<>();
        if (form.isRecord()) {
            for (RecordComponent component : form.getRecordComponents()) {
                types.put(component.getName(), ResolvableType.forType(component.getGenericType()));
            }
            return types;
        }
        for (PropertyDescriptor property : BeanUtils.getPropertyDescriptors(form)) {
            if (property.getWriteMethod() != null) {
                types.put(property.getName(), ResolvableType.forMethodParameter(property.getWriteMethod(), 0, form));
            }
        }
        return types;
    }

    /** Whether CARLOS wrote this class. */
    static boolean isOwn(Class<?> type) {
        return type != null && type.getName().startsWith(OWN_CODE);
    }

    /** A class that extends an entity has the setters for its columns as well. */
    static boolean isMadeForForms(Class<?> form) {
        return isOwn(form) && !form.isEnum() && !Modifier.isAbstract(form.getModifiers())
                && Stream.<Class<?>>iterate(form, Objects::nonNull, Class::getSuperclass)
                        .noneMatch(type -> type.isAnnotationPresent(Entity.class));
    }

    /** Spring would fill in the arguments of the constructor from the request, whatever they are. */
    private static boolean startsEmpty(Class<?> form) {
        try {
            return BeanUtils.getResolvableConstructor(form).getParameterCount() == 0;
        } catch (IllegalStateException _) {
            // It cannot tell which of several it should take.
            return false;
        }
    }

    /**
     * Whether what a request has under one name can be read as this type: one value, several of them in
     * an array or a {@link List}, or uploaded files.
     */
    public static boolean isReadable(ResolvableType type) {
        Class<?> raw = type.toClass();
        if (raw == List.class) {
            Class<?> element = type.getGeneric().toClass();
            return isSingleValue(element) || element == MultipartFile.class;
        }
        return FormValues.supports(raw) || isSingleValue(raw) || raw == MultipartFile.class;
    }

    /** Whether one text can be read as this type, as in an address, which has one place for each value. */
    public static boolean isSingleValue(Class<?> type) {
        return type.isEnum() || FormValues.supports(type) && !type.isArray();
    }

    /** The type as it is written in the source. */
    public static String nameOf(ResolvableType type) {
        String name = type.toClass().getSimpleName();
        return type.getType() instanceof ParameterizedType
                ? name + Arrays.stream(type.getGenerics()).map(FormClass::nameOf).collect(Collectors.joining(", ", "<", ">"))
                : name;
    }
}
