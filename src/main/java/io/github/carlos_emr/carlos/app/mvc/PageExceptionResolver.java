/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * What it tells apart, and in which order, comes from CarlosExceptionMappingInterceptor.java.
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.util.List;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.springframework.beans.ConversionNotSupportedException;
import org.springframework.beans.TypeMismatchException;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.ErrorResponse;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.method.annotation.MethodArgumentConversionNotSupportedException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.support.RequestContextUtils;

import io.github.carlos_emr.carlos.app.MalformedRequestParameters;
import io.github.carlos_emr.carlos.app.mvc.upload.MultipartRequest;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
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
    private static final OutcomeView REFUSED_FORM_PAGE = new DispatchView("/WEB-INF/jsp/common/uploadRejected.jsp");
    private static final ModelAndView ANSWERED = new ModelAndView();

    private final PageHandlerMapping mapping;
    private final HandlerExceptionResolver declared;
    private final MessageSource texts;

    /** @param declared finds the answers that controllers declare themselves for certain exceptions */
    PageExceptionResolver(PageHandlerMapping mapping, HandlerExceptionResolver declared, MessageSource texts) {
        this.mapping = mapping;
        this.declared = declared;
        this.texts = texts;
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
            if (cause instanceof Exception exception && !isCircular(exception)) {
                withholdFiles(request);
                ModelAndView own = declared.resolveException(request, response, handler, exception);
                if (own != null) {
                    return own;
                }
            }
            if (cause instanceof UploadRefusedException refused) {
                return reasons(refused, request, response);
            }
            // Once a part of the answer has left, these are failures like any other.
            if (cause instanceof ErrorResponse known && !response.isCommitted()) {
                response.sendError(known.getStatusCode().value());
                return ANSWERED;
            }
            if (isUnreadableRequest(cause) && !response.isCommitted()) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return ANSWERED;
            }
        } catch (IOException _) {
            // The browser is gone, and what it was to be told is no fault of the server.
            return ANSWERED;
        }
        String controller = handler instanceof HandlerMethod method ? method.getBeanType().getName() : "none";
        if (cause instanceof SecurityException || isSpringRefusal(cause)) {
            show(request, IncidentLog.refusal(cause, controller, request));
            return page(REFUSAL_PAGE, HttpStatus.FORBIDDEN, response);
        }
        if (ReportBusyNotice.causedBy(cause)) {
            show(request, IncidentLog.busy(controller, request));
            request.setAttribute(ReportBusyNotice.ATTRIBUTE, Boolean.TRUE);
            return fault(handler, HttpStatus.SERVICE_UNAVAILABLE, request, response);
        }
        show(request, IncidentLog.fault(cause, controller, request));
        return fault(handler, HttpStatus.INTERNAL_SERVER_ERROR, request, response);
    }

    /**
     * Spring looks among the files for every argument of an {@code @ExceptionHandler}, also for a text,
     * and would meet the refused file, which is what the handler is to explain, a second time.
     */
    private static void withholdFiles(HttpServletRequest request) {
        MultipartRequest form = MultipartRequest.of(request);
        if (form != null) {
            form.offerFiles(false);
        }
    }

    /** Why a form was refused, for a user whose controller has no page of its own for that. */
    private ModelAndView reasons(UploadRefusedException refused, HttpServletRequest request,
                                 HttpServletResponse response) {
        PageMessages messages = new PageMessages(texts, RequestContextUtils.getLocale(request));
        messages.addErrors(refused);
        ModelAndView page = page(REFUSED_FORM_PAGE, HttpStatus.BAD_REQUEST, response);
        messages.publish(page.getModel());
        return page;
    }

    private static ModelAndView page(OutcomeView view, HttpStatus status, HttpServletResponse response) {
        response.setStatus(status.value());
        return new ModelAndView(view);
    }

    /** The page that the controller has for its faults, or the general error page. */
    private ModelAndView fault(Object handler, HttpStatus status, HttpServletRequest request,
                               HttpServletResponse response) {
        OutcomeView named = handler instanceof HandlerMethod method
                ? mapping.route(method.getMethod()).failurePage() : null;
        ModelAndView general = page(named == null ? ERROR_PAGE : named, status, response);
        ModelAndView own = named == null
                ? declared.resolveException(request, response, handler, new PageFault()) : null;
        return own == null ? general : own;
    }

    private static void show(HttpServletRequest request, String incident) {
        request.setAttribute(IncidentLog.ATTRIBUTE, incident);
    }

    private static boolean isSpringRefusal(Throwable cause) {
        return cause instanceof org.springframework.security.access.AccessDeniedException;
    }

    /** Java lets an exception be the cause of its own cause, and Spring follows the causes to the end. */
    private static boolean isCircular(Throwable failure) {
        return ExceptionUtils.getThrowableList(failure).getLast().getCause() != null;
    }

    /**
     * What Spring throws without a status when it cannot give a handler its arguments. That there is no way
     * from what was sent to an argument is a mistake in the code for Spring. Here it can only be a file under
     * the name of a text, because {@link PageDeclaration} lets no other argument through.
     */
    private static boolean isUnreadableRequest(Throwable cause) {
        return cause instanceof MultipartException || cause instanceof MethodArgumentConversionNotSupportedException
                || cause instanceof TypeMismatchException && !(cause instanceof ConversionNotSupportedException);
    }

    /** A page wraps what its Java code throws, and Spring wraps an {@link Error}. */
    private static Throwable cause(Throwable failure) {
        List<Throwable> chain = ExceptionUtils.getThrowableList(failure);
        return chain.stream().filter(cause -> !(cause instanceof ServletException) || cause instanceof ErrorResponse)
                .findFirst().orElseGet(chain::getLast);
    }
}
