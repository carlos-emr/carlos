/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.servlet.mvc.method.annotation.ExceptionHandlerExceptionResolver;
import org.springframework.web.servlet.mvc.method.annotation.ServletInvocableHandlerMethod;

import io.github.carlos_emr.carlos.utility.ClientAbort;
import io.github.carlos_emr.carlos.utility.LogSafe;

/**
 * Finds the {@code @ExceptionHandler} for an exception. Spring would log what such a method throws itself with its
 * text, which can hold anything, a patient's name included. Here only the trace is logged.
 *
 * @since 2026-12-31
 */
final class DeclaredFailureResolver extends ExceptionHandlerExceptionResolver {

    private static final Logger LOGGER = LogManager.getLogger(DeclaredFailureResolver.class);

    @Override
    protected ServletInvocableHandlerMethod getExceptionHandlerMethod(HandlerMethod handler, Exception failure,
                                                                      ServletWebRequest request) {
        ServletInvocableHandlerMethod declared = super.getExceptionHandlerMethod(handler, failure, request);
        return declared == null ? null : new DiscreetMethod(declared, failure);
    }

    /** Spring puts this into its debug log, with the text of the exception. */
    @Override
    protected String buildLogMessage(Exception failure, HttpServletRequest request) {
        return failure.getClass().getName() + " has been answered";
    }

    /** Throws nothing but the exception it was to answer, about which Spring is silent. */
    private static final class DiscreetMethod extends ServletInvocableHandlerMethod {

        private final Exception failure;

        DiscreetMethod(HandlerMethod declared, Exception failure) {
            super(declared);
            this.failure = failure;
        }

        @Override
        public void invokeAndHandle(ServletWebRequest request, ModelAndViewContainer answer, Object... provided)
                throws Exception {
            try {
                super.invokeAndHandle(request, answer, provided);
            } catch (Exception | Error second) {
                if (ClientAbort.isClientAbort(second)) {
                    // Nobody reads an answer any more.
                    answer.setRequestHandled(true);
                    return;
                }
                if (!ExceptionUtils.getThrowableList(failure).contains(second)) {
                    LOGGER.error("{}.{} could not answer {}:{}", getBeanType().getName(), getMethod().getName(),
                            failure.getClass().getName(), LogSafe.exceptionTrace(second));
                }
                throw failure;
            }
        }
    }
}
