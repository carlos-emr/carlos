/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.form;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import io.github.carlos_emr.carlos.app.mvc.InvalidPageException;

import org.springframework.beans.BeanUtils;
import org.springframework.core.BridgeMethodResolver;
import org.springframework.util.ReflectionUtils;

/**
 * The closed list of request parameters one controller class takes, read from its
 * {@link FormField} marks.
 *
 * @since 2026-12-28
 */
public final class FormShape {

    private static final ClassValue<FormShape> SHAPES = new ClassValue<>() {
        @Override
        protected FormShape computeValue(Class<?> controller) {
            return new FormShape(controller);
        }
    };

    private final Class<?> controller;
    private final Map<String, Slot> slots = new TreeMap<>();

    private FormShape(Class<?> controller) {
        this.controller = controller;
        for (Class<?> type = controller; type != null && type != Object.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (field.isAnnotationPresent(FormField.class)) {
                    addField(field);
                }
            }
            for (Method method : type.getDeclaredMethods()) {
                if (method.getParameterCount() == 1 && !method.isBridge()
                        && method.getParameters()[0].isAnnotationPresent(FormField.class)) {
                    addSetter(method);
                }
            }
        }
    }

    /**
     * The list for a controller class.
     *
     * @throws InvalidPageException if a mark is on something a request cannot fill in
     */
    public static FormShape of(Class<?> controller) {
        return SHAPES.get(controller);
    }

    /** Every accepted parameter name with the type its value is converted to, in alphabetical order. */
    public Map<String, Class<?>> names() {
        Map<String, Class<?>> names = new TreeMap<>();
        slots.forEach((name, slot) -> names.put(name, slot.type()));
        return names;
    }

    /** The classes of the form objects that the controller holds. */
    Set<Class<?>> formClasses() {
        return slots.values().stream().map(Slot::holder).filter(Objects::nonNull)
                .map(holder -> holder.constructor().getDeclaringClass()).collect(Collectors.toSet());
    }

    /** Whether the controller takes no parameter at all. */
    boolean isEmpty() {
        return slots.isEmpty();
    }

    /** Where the value of a parameter goes, or {@code null} if the controller does not take it. */
    Slot slot(String parameterName) {
        return slots.get(parameterName);
    }

    private void addField(Field field) {
        List<Method> setters = setters(controller, field.getName());
        Class<?> type = setters.size() == 1 ? setters.get(0).getParameterTypes()[0] : field.getType();
        if (FormValues.supports(type)) {
            if (setters.size() != 1) {
                throw mistake(field.getName(), "needs exactly one public setter, not " + setters.size());
            }
            addPlain(setters.get(0));
        } else {
            addFormObject(field, setters);
        }
    }

    private void addSetter(Method setter) {
        if (!Modifier.isPublic(setter.getModifiers()) || !isSetter(setter)
                || !FormValues.supports(setter.getParameterTypes()[0])) {
            throw mistake(setter.getName(), "is not a public setter for text, a yes/no value or a number");
        }
        addPlain(callable(setter));
    }

    /** One value of the controller itself. The first letter of the name may have either case. */
    private void addPlain(Method setter) {
        String name = setter.getName().substring("set".length());
        Slot slot = new Slot(null, setter);
        add(name, slot);
        String lowered = lowerFirst(name);
        if (!lowered.equals(name)) {
            add(lowered, slot);
        }
    }

    private void addFormObject(Field field, List<Method> setters) {
        String root = field.getName();
        Class<?> type = field.getType();
        // The setters of a library class are not a form.
        if (!FormClass.isOwn(type) || type.isInterface() || type.isEnum() || type.isArray()) {
            throw mistake(root, "a request cannot fill in a " + type.getSimpleName());
        }
        Method store = setters.stream().filter(setter -> setter.getParameterTypes()[0] == type).findAny().orElse(null);
        Holder holder = new Holder(getter(root), store, constructor(root, type));
        for (Method setter : type.getMethods()) {
            if (isSetter(setter) && isWritten(setter) && FormValues.supports(setter.getParameterTypes()[0])) {
                add(root + "." + lowerFirst(setter.getName().substring("set".length())), new Slot(holder, setter));
            }
        }
    }

    private void add(String name, Slot slot) {
        Slot other = slots.putIfAbsent(name, slot);
        if (other != null && !other.setter().getName().equals(slot.setter().getName())) {
            throw mistake(name, "is claimed by two setters");
        }
        if (other != null && other.type() != slot.type()) {
            throw mistake(name, "has two setters that take different types");
        }
    }

    private Method getter(String property) {
        for (Method method : controller.getMethods()) {
            if (method.getParameterCount() == 0 && isWritten(method) && !Modifier.isStatic(method.getModifiers())
                    && method.getName().equalsIgnoreCase("get" + property)) {
                return method;
            }
        }
        throw mistake(property, "needs a public getter");
    }

    /**
     * Whether somebody wrote this method. The compiler repeats the public methods of a package-private
     * base class in each public subclass; such a copy counts, because it is the only one that can be
     * called from here. A copy with another type, made for a generic base class, does not count.
     */
    private static boolean isWritten(Method method) {
        Method original = BridgeMethodResolver.findBridgedMethod(method);
        return original.getReturnType() == method.getReturnType()
                && Arrays.equals(original.getParameterTypes(), method.getParameterTypes());
    }

    private Constructor<?> constructor(String property, Class<?> type) {
        try {
            return type.getConstructor();
        } catch (NoSuchMethodException _) {
            throw new InvalidPageException(controller.getName() + "." + property,
                    type.getSimpleName() + " needs a public constructor without arguments");
        }
    }

    /** The version of a public method that can be called although its class is package-private. */
    private Method callable(Method method) {
        try {
            return controller.getMethod(method.getName(), method.getParameterTypes());
        } catch (NoSuchMethodException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static List<Method> setters(Class<?> type, String property) {
        String expected = "set" + property;
        List<Method> setters = new ArrayList<>();
        for (Method method : type.getMethods()) {
            // Only the first letter of the property may differ: setGn and setGN are two properties.
            if (isSetter(method) && isWritten(method) && method.getName().length() == expected.length()
                    && lowerFirst(method.getName().substring("set".length())).equals(lowerFirst(property))) {
                setters.add(method);
            }
        }
        return Collections.unmodifiableList(setters);
    }

    /** A static method would fill in the value for every request at once. */
    private static boolean isSetter(Method method) {
        return method.getName().startsWith("set") && method.getName().length() > "set".length()
                && method.getParameterCount() == 1 && !Modifier.isStatic(method.getModifiers());
    }

    private InvalidPageException mistake(String member, String what) {
        return new InvalidPageException(controller.getName() + "." + member, what);
    }

    private static String lowerFirst(String name) {
        return name.substring(0, 1).toLowerCase(Locale.ROOT) + name.substring(1);
    }

    /**
     * The place of one value.
     *
     * @param holder the form object the setter belongs to, or {@code null} for the controller itself
     * @param setter the setter that takes the value
     */
    record Slot(Holder holder, Method setter) {

        Class<?> type() {
            return setter.getParameterTypes()[0];
        }

        /** The object whose setter it is; a form object is created when its first value arrives. */
        Object target(Object controller) {
            return holder == null ? controller : holder.formObject(controller);
        }
    }

    /**
     * A field that holds a form object.
     *
     * @param getter      reads the form object
     * @param setter      stores a new form object; {@code null} if the controller starts with one
     * @param constructor creates a new form object
     */
    record Holder(Method getter, Method setter, Constructor<?> constructor) {

        Object formObject(Object controller) {
            Object existing = ReflectionUtils.invokeMethod(getter, controller);
            if (existing != null) {
                return existing;
            }
            if (setter == null) {
                throw new IllegalStateException(getter + " gave no form object, and there is no setter for a new one");
            }
            Object created = BeanUtils.instantiateClass(constructor);
            ReflectionUtils.invokeMethod(setter, controller, created);
            return created;
        }
    }
}
