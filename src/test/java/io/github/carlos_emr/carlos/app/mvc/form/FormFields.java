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
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.util.StringUtils;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.ServletRequestDataBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.context.request.ServletWebRequest;

/**
 * What a request can fill in, for tests: the fields of a page controller and the form objects of its handlers.
 *
 * @since 2026-12-29
 */
public final class FormFields {

    private FormFields() {
    }

    /** The name and type of every value a page controller takes from a form, the first letter in lower case. */
    public static Map<String, Class<?>> of(Class<?> controller) {
        Map<String, Class<?>> fields = new TreeMap<>();
        FormShape.of(controller).names().forEach((name, type) -> fields.put(StringUtils.uncapitalize(name), type));
        for (Method handler : controller.getMethods()) {
            for (Parameter taken : handler.getParameters()) {
                if (taken.isAnnotationPresent(ModelAttribute.class)) {
                    FormClass.fields(taken.getType())
                            .forEach((name, type) -> fields.put(StringUtils.uncapitalize(name), type));
                }
            }
        }
        return fields;
    }

    /** The form class of a page controller. */
    public static Class<?> formOf(Class<?> controller) {
        Set<Class<?>> forms = Arrays.stream(controller.getMethods()).flatMap(handler -> Arrays.stream(handler.getParameters()))
                .filter(taken -> taken.isAnnotationPresent(ModelAttribute.class)).map(Parameter::getType)
                .collect(Collectors.toSet());
        if (forms.size() != 1) {
            throw new AssertionError(controller.getName() + " has the forms " + forms);
        }
        return forms.iterator().next();
    }

    /**
     * Fills in a form as the page servlet does before it calls the handler.
     *
     * @return the names of the fields whose text could not be read
     */
    public static List<String> fill(Object form, HttpServletRequest request, Locale language) {
        Locale before = LocaleContextHolder.getLocale();
        LocaleContextHolder.setLocale(language);
        try {
            ServletWebRequest web = new ServletWebRequest(request);
            ServletRequestDataBinder binder =
                    (ServletRequestDataBinder) new FormDataBinderFactory(List.of()).createBinder(web, form, "form");
            binder.bind(request);
            return binder.getBindingResult().getFieldErrors().stream().map(FieldError::getField).toList();
        } catch (Exception impossible) {
            throw new AssertionError(impossible);
        } finally {
            LocaleContextHolder.setLocale(before);
        }
    }
}
