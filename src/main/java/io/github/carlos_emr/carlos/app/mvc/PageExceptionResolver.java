/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.util.Map;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.ErrorResponse;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;

import io.github.carlos_emr.carlos.app.PublicExceptionDetails;
import io.github.carlos_emr.carlos.sec.SessionEndedDuringRequest;

/**
 * Decides what the user gets when a controller or a page fails, and logs the failure.
 *
 * <p>Nothing of the exception itself reaches the page: the error page shows an incident id that
 * leads to the log entry.</p>
 *
 * @since 2026-12-28
 */
final class PageExceptionResolver implements HandlerExceptionResolver {

    /** Request attribute with the incident id for the error pages. */
    static final String INCIDENT_ATTRIBUTE = "carlosIncidentId";

    private static final OutcomeView REFUSAL_PAGE = new DispatchView("/WEB-INF/jsp/error/securityError.jsp");
    private static final OutcomeView ERROR_PAGE = new DispatchView("/WEB-INF/jsp/error/errorpage.jsp");
    private static final ModelAndView ANSWERED = new ModelAndView();

    private final PageHandlerMapping mapping;
    private final Map<Class<? extends Exception>, OutcomeView> expected;

    /**
     * @param expected exceptions that tell the user something specific, each with its own answer
     */
    PageExceptionResolver(PageHandlerMapping mapping, Map<Class<? extends Exception>, OutcomeView> expected) {
        this.mapping = mapping;
        this.expected = Map.copyOf(expected);
    }

    /** @return the answer; empty when the response is complete */
    @Override
    public ModelAndView resolveException(HttpServletRequest request, HttpServletResponse response, Object handler,
                                         Exception failure) {
        Throwable cause = cause(failure);
        try {
            if (SessionEndedDuringRequest.answer(cause, request, response)) {
                return ANSWERED;
            }
            if (cause instanceof ErrorResponse known) {
                response.sendError(known.getStatusCode().value());
                return ANSWERED;
            }
        } catch (IOException disconnected) {
            // The browser is gone; the original failure is still worth its log entry.
        }
        String controller = handler instanceof HandlerMethod method ? method.getBeanType().getName() : "none";
        if (cause instanceof SecurityException || isSpringRefusal(cause)) {
            show(request, IncidentLog.refusal(cause, controller, request));
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return new ModelAndView(REFUSAL_PAGE);
        }
        for (Class<?> type = cause.getClass(); type != Throwable.class; type = type.getSuperclass()) {
            OutcomeView answer = expected.get(type);
            if (answer != null) {
                show(request, IncidentLog.expected(cause, controller, request));
                request.setAttribute("exception", PublicExceptionDetails.forView((Exception) cause));
                return new ModelAndView(answer);
            }
        }
        show(request, IncidentLog.fault(cause, controller, request));
        response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        return new ModelAndView(failurePage(handler));
    }

    private OutcomeView failurePage(Object handler) {
        OutcomeView own = handler instanceof HandlerMethod method
                ? mapping.route(method.getMethod()).failurePage() : null;
        return own == null ? ERROR_PAGE : own;
    }

    private static void show(HttpServletRequest request, String incident) {
        request.setAttribute(INCIDENT_ATTRIBUTE, incident);
    }

    private static boolean isSpringRefusal(Throwable cause) {
        return cause instanceof org.springframework.security.access.AccessDeniedException;
    }

    /** A page wraps what its Java code throws, and Spring wraps an {@link Error}. */
    private static Throwable cause(Throwable failure) {
        Throwable cause = failure;
        while (cause instanceof ServletException && !(cause instanceof ErrorResponse) && cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause;
    }
}
