/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv.rest.util;

import io.github.carlos_emr.carlos.webserv.rest.RestRequestContext;
import jakarta.servlet.http.HttpServletRequest;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.aopalliance.intercept.MethodInvocation;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * What a REST call was about, for its access audit row: the identifiers it passed as request parameters, and the
 * patient whose record it opened.
 *
 * <p>The audit row keeps the URL without its query string, so a call that names its patient in the query string would
 * otherwise leave no trace of whom it was about. Only the identifiers listed here are kept: the other parameters are
 * search text, health card numbers and options, which the audit trail must not collect. A value that is not shaped
 * like an identifier is left out too, because an anonymous caller chooses it and could forge further entries with
 * it.</p>
 */
public final class RestAuditIdentifiers {

    /** Request attribute with the patient a resource named in {@link #patientOpened(Integer)}. */
    private static final String OPENED_PATIENT = RestAuditIdentifiers.class.getName() + ".openedPatient";

    /**
     * Calls that take a patient number and open no chart: they answer with a clinic setting, whether a health card
     * number is taken, or what the caller may do.
     */
    private static final Set<String> NO_CHART = Set.of("PatientDetailStatusService.getStatus",
            "PatientDetailStatusService.isUniqueHC", "PersonaService.hasRight");

    /** The query and path parameters that name a patient. */
    private static final List<String> PATIENT = List.of("demographicNo", "demographicId", "demoNo");

    /** The query parameters of the REST resources that name another record. */
    private static final List<String> RECORD = List.of("requestId", "responseId", "noteUUID", "drugId", "parentId",
            "childId", "childsId", "programId", "specId", "securityId", "id");

    private static final Pattern IDENTIFIER = Pattern.compile("[0-9A-Za-z-]{1,40}");

    private RestAuditIdentifiers() {
    }

    /** @return String the identifiers as {@code name=value} separated by spaces, or {@code null} without any */
    static String describe(HttpServletRequest request) {
        Map<String, String[]> parameters;
        try {
            parameters = request.getParameterMap();
        } catch (RuntimeException failure) {
            // The exception quotes raw input. Omit optional identifiers, never the audit row.
            if (io.github.carlos_emr.carlos.app.MalformedRequestParameters.in(failure) != null) return null;
            throw failure;
        }
        List<String> identifiers = new ArrayList<>();
        for (List<String> names : List.of(PATIENT, RECORD)) {
            for (String name : names) {
                String value = first(parameters, name);
                if (value != null && IDENTIFIER.matcher(value).matches()) {
                    identifiers.add(name + "=" + value);
                }
            }
        }
        return identifiers.isEmpty() ? null : String.join(" ", identifiers);
    }

    /**
     * Names the patient whose record the running call opens. A resource has to say so when that patient is not simply
     * the value of its patient parameter, above all where a stored record decides whose data the caller gets.
     *
     * @param demographicNo Integer the patient whose record the call works on
     */
    public static void patientOpened(Integer demographicNo) {
        HttpServletRequest request = RestRequestContext.current();
        if (request != null) {
            request.setAttribute(OPENED_PATIENT, demographicNo);
        }
    }

    /**
     * The patient whose record the call opened: the one the resource named, otherwise the one its own patient
     * query or path parameter was given. A patient number that the caller only added to the address counts for
     * nothing, because the audit row would then stand on the page of a patient whose record nobody opened.
     *
     * @return Integer the patient, or {@code null} when the call opened no chart or does not say whose
     */
    static Integer patient(MethodInvocation call, HttpServletRequest request) {
        if (request.getAttribute(OPENED_PATIENT) instanceof Integer opened) {
            return opened;
        }
        Method method = call.getMethod();
        if (method == null
                || NO_CHART.contains(method.getDeclaringClass().getSimpleName() + "." + method.getName())) {
            return null;
        }
        Annotation[][] annotations = method.getParameterAnnotations();
        Object[] args = call.getArguments();
        for (int i = 0; i < annotations.length; i++) {
            for (Annotation annotation : annotations[i]) {
                String paramName = null;
                if (annotation instanceof RequestParam query) {
                    paramName = !query.value().isEmpty() ? query.value() : query.name();
                } else if (annotation instanceof PathVariable path) {
                    paramName = !path.value().isEmpty() ? path.value() : path.name();
                }
                if (paramName != null && PATIENT.contains(paramName)) {
                    return parsePositivePatientId(args != null && i < args.length ? args[i] : null);
                }
            }
        }
        return null;
    }

    private static Integer parsePositivePatientId(Object arg) {
        if (arg instanceof Integer patient) {
            return patient > 0 ? patient : null;
        }
        if (arg instanceof String raw && !raw.isBlank()) {
            try {
                int parsed = Integer.parseInt(raw.trim());
                return parsed > 0 ? parsed : null;
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    /** The first value of a repeated parameter is the one a resource method gets. */
    private static String first(Map<String, String[]> parameters, String name) {
        String[] values = parameters.get(name);
        return values == null || values.length == 0 ? null : values[0];
    }
}
