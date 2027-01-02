/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.form;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Fills in the marked fields of a controller from the parameters of a request.
 *
 * @since 2026-12-28
 */
public final class FormBinder {

    private static final Logger LOGGER = LogManager.getLogger(FormBinder.class);

    private FormBinder() {
    }

    /**
     * Sets every field the request has a value for, in the alphabetical order of the parameter
     * names. The order matters where one setter builds on another: the chart note's text can only
     * be stored once {@code caseNote.program_no} has created the note.
     *
     * <p>If the controller takes no parameter, the request is not asked for any. The ONE ID callback
     * reads its body as it arrived, which is impossible once somebody has asked for a parameter.</p>
     *
     * @param controller the controller object of this request
     * @param request    the request, with the form fields of an upload among its parameters
     * @param locale     the language numbers are written in
     * @return the names of the parameters whose text is not a value of the field's type; their
     *         fields are left as they were
     */
    public static List<String> bind(Object controller, HttpServletRequest request, Locale locale) {
        FormShape shape = FormShape.of(controller.getClass());
        if (shape.isEmpty()) {
            return List.of();
        }
        List<String> unreadable = new ArrayList<>();
        for (String name : new TreeSet<>(request.getParameterMap().keySet())) {
            FormShape.Slot slot = shape.slot(name);
            if (slot != null && !fillIn(controller, slot, request.getParameterValues(name), locale)) {
                unreadable.add(name);
            }
        }
        return unreadable;
    }

    private static boolean fillIn(Object controller, FormShape.Slot slot, String[] texts, Locale locale) {
        Object value;
        try {
            value = FormValues.read(slot.type(), texts, locale);
        } catch (IllegalArgumentException | ArithmeticException notAValue) {
            return false;
        }
        if (value == FormValues.UNCHANGED) {
            return true;
        }
        // Not within the try: without the form object, the controller cannot go on with the other values.
        Object target = slot.target(controller);
        try {
            slot.setter().invoke(target, value);
        } catch (InvocationTargetException refused) {
            if (refused.getCause() instanceof Error error) {
                throw error;
            }
            if (refused.getCause() instanceof SecurityException refusal) {
                throw refusal;
            }
            // The field keeps its value and the controller goes on, which is what it was written
            // for. The exception's message can hold the posted text, so only its type is logged.
            LOGGER.warn("{}.{} did not take a posted value ({})", slot.setter().getDeclaringClass().getName(),
                    slot.setter().getName(), refused.getCause().getClass().getName());
        } catch (IllegalAccessException notPublic) {
            throw new IllegalStateException(slot.setter() + " is not accessible", notPublic);
        }
        return true;
    }
}
