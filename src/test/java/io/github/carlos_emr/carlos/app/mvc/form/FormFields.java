/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.form;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import org.springframework.core.ResolvableType;
import org.springframework.util.StringUtils;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.ServletRequestDataBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.context.request.ServletWebRequest;

/**
 * What a request can fill in, for tests: the fields of a page controller, and the form objects and single values of its
 * handlers.
 *
 * @since 2026-12-29
 */
public final class FormFields {

    private FormFields() {
    }

    /**
     * The name and type of every value a page controller takes from a form, the first letter in lower case. Where its
     * handlers take a value of one name with several types, the first type of the alphabet stands for all of them: the
     * order of the handlers is not the same in every run.
     */
    public static Map<String, Class<?>> of(Class<?> controller) {
        Map<String, Class<?>> fields = new TreeMap<>();
        FormShape.of(controller).names().forEach((name, type) -> fields.put(StringUtils.uncapitalize(name), type));
        for (Method handler : controller.getMethods()) {
            for (Parameter taken : handler.getParameters()) {
                RequestParam single = taken.getAnnotation(RequestParam.class);
                if (taken.isAnnotationPresent(ModelAttribute.class)) {
                    FormClass.fields(taken.getType())
                            .forEach((name, type) -> fields.put(StringUtils.uncapitalize(name), type));
                } else if (single != null) {
                    fields.merge(StringUtils.uncapitalize(single.name().isEmpty() ? taken.getName() : single.name()),
                            taken.getType(), FormFields::firstByName);
                }
            }
        }
        return fields;
    }

    private static Class<?> firstByName(Class<?> one, Class<?> other) {
        return one.getSimpleName().compareTo(other.getSimpleName()) <= 0 ? one : other;
    }

    /** The form class of a page controller, or null when its handlers take single values only. */
    public static Class<?> formOf(Class<?> controller) {
        Set<Class<?>> forms = Arrays.stream(controller.getMethods()).flatMap(handler -> Arrays.stream(handler.getParameters()))
                .filter(taken -> taken.isAnnotationPresent(ModelAttribute.class)).map(Parameter::getType)
                .collect(Collectors.toSet());
        if (forms.size() > 1) {
            throw new AssertionError(controller.getName() + " has the forms " + forms);
        }
        return forms.isEmpty() ? null : forms.iterator().next();
    }

    /**
     * Makes a form as the page servlet does it, from a request that has nothing unreadable.
     */
    public static <T> T read(Class<T> form, HttpServletRequest request, Locale language) {
        try {
            ServletWebRequest web = in(language, request);
            ServletRequestDataBinder binder = (ServletRequestDataBinder) new FormDataBinderFactory(List.of(), null)
                    .createBinder(web, null, "form", ResolvableType.forClass(form));
            binder.construct(request);
            binder.bind(request);
            binder.closeNoCatch();
            return form.cast(binder.getTarget());
        } catch (Exception impossible) {
            throw new AssertionError(impossible);
        }
    }

    /**
     * Fills in a form as the page servlet does before it calls the handler.
     *
     * @return the names of the fields whose text could not be read
     */
    public static List<String> fill(Object form, HttpServletRequest request, Locale language) {
        try {
            ServletWebRequest web = in(language, request);
            ServletRequestDataBinder binder =
                    (ServletRequestDataBinder) new FormDataBinderFactory(List.of(), null).createBinder(web, form, "form");
            binder.bind(request);
            return binder.getBindingResult().getFieldErrors().stream().map(FieldError::getField).toList();
        } catch (Exception impossible) {
            throw new AssertionError(impossible);
        }
    }

    /** The same request from a user with this language, in which numbers and dates are read. */
    private static ServletWebRequest in(Locale language, HttpServletRequest request) {
        return new ServletWebRequest(new HttpServletRequestWrapper(request) {
            @Override
            public Locale getLocale() {
                return language;
            }
        });
    }
}
