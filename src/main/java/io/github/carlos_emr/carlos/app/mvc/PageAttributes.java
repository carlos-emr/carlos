/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.beans.Introspector;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.util.ObjectUtils;

/**
 * Hands the values of a controller to the page it answers with, as request attributes: the results
 * of its {@link PageAttribute} getters and its messages.
 *
 * <p>An attribute the application set itself always wins. When a second controller answers the same
 * request, its values replace those of the first, and a {@code null} takes the older value away.
 * Messages stay until there are new ones: after a forward nobody else shows them. After an include
 * the values of the page around it are back.</p>
 *
 * @since 2026-12-28
 */
public final class PageAttributes {

    private static final Logger LOGGER = LogManager.getLogger(PageAttributes.class);

    private static final ClassValue<Map<String, Method>> GETTERS = new ClassValue<>() {
        @Override
        protected Map<String, Method> computeValue(Class<?> type) {
            return getters(type);
        }
    };

    /** The values published for the request so far. */
    private final Map<String, Object> published = new HashMap<>();

    private PageAttributes() {
    }

    /** The attributes a controller class can publish, apart from its messages. */
    static Set<String> names(Class<?> controller) {
        return GETTERS.get(controller).keySet();
    }

    private static Map<String, Method> getters(Class<?> controller) {
        Map<String, Method> getters = new LinkedHashMap<>();
        for (Class<?> type = controller; type != null; type = type.getSuperclass()) {
            for (Method method : type.getDeclaredMethods()) {
                if (method.isAnnotationPresent(PageAttribute.class)) {
                    // A subclass comes first, so a getter it overrides is not added again.
                    getters.putIfAbsent(name(method), method);
                }
            }
        }
        return getters;
    }

    private static String name(Method getter) {
        String method = getter.getName();
        int prefix = method.startsWith("is") ? 2 : 3;
        if (!Modifier.isPublic(getter.getModifiers()) || Modifier.isStatic(getter.getModifiers())
                || getter.getParameterCount() > 0 || getter.getReturnType() == void.class
                || !method.matches("(?:is|get)[A-Z].*")) {
            throw new InvalidPageException(getter.getDeclaringClass().getName() + "." + method,
                    "@PageAttribute belongs on a public getter");
        }
        return Introspector.decapitalize(method.substring(prefix));
    }

    /**
     * Publishes the values of a controller. The page servlet does this for every declared outcome;
     * a handler calls it only when it includes or forwards to a page itself.
     */
    public static void publish(Object controller, HttpServletRequest request) {
        PageAttributes attributes = of(request);
        GETTERS.get(controller.getClass()).forEach(
                (name, getter) -> attributes.put(request, name, value(controller, getter)));
        if (controller instanceof PageSupport page) {
            attributes.putMessages(request, "actionErrors", page.getActionErrors());
            attributes.putMessages(request, "actionMessages", page.getActionMessages());
            attributes.putMessages(request, "fieldErrors", page.getFieldErrors());
        }
    }

    private void putMessages(HttpServletRequest request, String name, Object messages) {
        boolean silent = ObjectUtils.isEmpty(messages) && !ObjectUtils.isEmpty(request.getAttribute(name));
        if (!silent || request.getDispatcherType() != DispatcherType.FORWARD) {
            put(request, name, messages);
        }
    }

    private static PageAttributes of(HttpServletRequest request) {
        String name = PageAttributes.class.getName();
        if (request.getAttribute(name) instanceof PageAttributes present) {
            return present;
        }
        PageAttributes attributes = new PageAttributes();
        request.setAttribute(name, attributes);
        return attributes;
    }

    private void put(HttpServletRequest request, String name, Object value) {
        Object present = request.getAttribute(name);
        if (present != null && present != published.get(name)) {
            return;
        }
        if (value == null) {
            request.removeAttribute(name);
            published.remove(name);
        } else {
            request.setAttribute(name, value);
            published.put(name, value);
        }
    }

    private static Object value(Object controller, Method getter) {
        try {
            return getter.invoke(controller);
        } catch (InvocationTargetException failure) {
            if (failure.getCause() instanceof Error error) {
                throw error;
            }
            LOGGER.warn("{}.{} could not provide a value for the page: {}", controller.getClass().getName(),
                    getter.getName(), failure.getCause().getClass().getName());
            return null;
        } catch (IllegalAccessException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** Takes note of the model that a view is about to hand over. The next controller can then replace its values. */
    static void expose(Map<String, Object> model, HttpServletRequest request) {
        of(request).published.putAll(model);
    }

    /** What is published now, to be put back after an include. */
    static Map<String, Object> remember(HttpServletRequest request) {
        return new HashMap<>(of(request).published);
    }

    static void restore(HttpServletRequest request, Map<String, Object> before) {
        PageAttributes attributes = of(request);
        Map<String, Object> now = new HashMap<>(attributes.published);
        now.keySet().forEach(name -> attributes.put(request, name, before.get(name)));
        before.forEach((name, value) -> attributes.put(request, name, value));
        attributes.published.clear();
        attributes.published.putAll(before);
    }

    /** Form printers write every request attribute into the form's data as text. */
    @Override
    public String toString() {
        return "";
    }
}
