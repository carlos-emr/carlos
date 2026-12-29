/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.HandlerMethod;

import io.github.carlos_emr.carlos.app.mvc.IncidentLog;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingDataLoadException;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFileWriteException;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;

/**
 * The failures of Ontario billing that a user can do something about. Each has a page that says what;
 * every other failure gets the general error page.
 *
 * <p>A failure can come inside another exception. Spring looks for the method among the causes too, and gives it
 * the first exception of the type that its parameter has. So each method takes exactly the failure it answers: a
 * parameter of a wider type would get the exception around it, and the page could not say what went wrong.</p>
 *
 * @since 2026-12-29
 */
@ControllerAdvice("io.github.carlos_emr.carlos.billings.ca.on")
public final class OntarioBillingFailures {

    @ExceptionHandler
    public String invalidClaim(BillingValidationException failure, HandlerMethod handler, HttpServletRequest request) {
        IncidentLog.expected(failure, handler, request);
        return "billing/CA/ON/billingValidationError";
    }

    /** The claim file could not be written. */
    @ExceptionHandler
    public String unwrittenClaimFile(BillingFileWriteException failure, HandlerMethod handler,
                                     HttpServletRequest request) {
        return unfinished(failure, handler, request);
    }

    /** Data could not be read. The page asks the failure whether that was for a claim file. */
    @ExceptionHandler
    public String unreadData(BillingDataLoadException failure, HandlerMethod handler, HttpServletRequest request) {
        return unfinished(failure, handler, request);
    }

    private static String unfinished(Exception failure, HandlerMethod handler, HttpServletRequest request) {
        IncidentLog.expected(failure, handler, request);
        return "billing/CA/ON/billingFileWriteError";
    }
}
