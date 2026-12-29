/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.util.List;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.tomcat.util.http.InvalidParameterException;
import org.springframework.http.HttpStatus;
import org.springframework.web.ErrorResponse;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;

import io.github.carlos_emr.carlos.app.MalformedRequestParameters;
import io.github.carlos_emr.carlos.app.PublicExceptionDetails;
import io.github.carlos_emr.carlos.report.data.ReportBusyNotice;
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

    private static final OutcomeView REFUSAL_PAGE = new DispatchView("/WEB-INF/jsp/error/securityError.jsp");
    private static final OutcomeView ERROR_PAGE = new DispatchView("/WEB-INF/jsp/error/errorpage.jsp");
    private static final ModelAndView ANSWERED = new ModelAndView();

    private final PageHandlerMapping mapping;
    private final List<ExpectedFailure> expected;

    /**
     * An exception that tells the user something specific, with its own answer.
     *
     * @param controllers the package whose controllers mean this answer; elsewhere it is a fault
     */
    record ExpectedFailure(String controllers, Class<? extends Exception> type, OutcomeView answer) {
    }

    PageExceptionResolver(PageHandlerMapping mapping, List<ExpectedFailure> expected) {
        this.mapping = mapping;
        this.expected = List.copyOf(expected);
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
            InvalidParameterException unreadable = MalformedRequestParameters.in(cause);
            if (unreadable != null) {
                MalformedRequestParameters.refuse(unreadable, request, response);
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
            return page(REFUSAL_PAGE, HttpStatus.FORBIDDEN, request, response);
        }
        for (ExpectedFailure known : expected) {
            if (known.type().isInstance(cause) && controller.startsWith(known.controllers() + '.')) {
                show(request, IncidentLog.expected(cause, controller, request));
                request.setAttribute("exception", PublicExceptionDetails.forView((Exception) cause));
                return new ModelAndView(known.answer());
            }
        }
        if (ReportBusyNotice.causedBy(cause)) {
            show(request, IncidentLog.busy(controller, request));
            request.setAttribute(ReportBusyNotice.ATTRIBUTE, Boolean.TRUE);
            return page(failurePage(handler), HttpStatus.SERVICE_UNAVAILABLE, request, response);
        }
        show(request, IncidentLog.fault(cause, controller, request));
        return page(failurePage(handler), HttpStatus.INTERNAL_SERVER_ERROR, request, response);
    }

    /** The container ignores the status of an included address, so the page around it finds it as an attribute. */
    private static ModelAndView page(OutcomeView view, HttpStatus status, HttpServletRequest request,
                                     HttpServletResponse response) {
        request.setAttribute(IncidentLog.STATUS_ATTRIBUTE, status.value());
        response.setStatus(status.value());
        return new ModelAndView(view);
    }

    private OutcomeView failurePage(Object handler) {
        OutcomeView own = handler instanceof HandlerMethod method
                ? mapping.route(method.getMethod()).failurePage() : null;
        return own == null ? ERROR_PAGE : own;
    }

    private static void show(HttpServletRequest request, String incident) {
        request.setAttribute(IncidentLog.ATTRIBUTE, incident);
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
