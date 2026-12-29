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
 * @since 2026-12-29
 */
@ControllerAdvice("io.github.carlos_emr.carlos.billings.ca.on")
public final class OntarioBillingFailures {

    @ExceptionHandler
    public String invalidClaim(BillingValidationException failure, HandlerMethod handler, HttpServletRequest request) {
        IncidentLog.expected(failure, handler, request);
        return "billing/CA/ON/billingValidationError";
    }

    /** The claim file could not be written, or its data could not be read. */
    @ExceptionHandler({BillingFileWriteException.class, BillingDataLoadException.class})
    public String unfinishedClaimFile(Exception failure, HandlerMethod handler, HttpServletRequest request) {
        IncidentLog.expected(failure, handler, request);
        return "billing/CA/ON/billingFileWriteError";
    }
}
