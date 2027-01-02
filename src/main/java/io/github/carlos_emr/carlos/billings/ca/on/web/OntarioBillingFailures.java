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
 * The page for each failure comes from struts-billing.xml.
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.HandlerMethod;

import io.github.carlos_emr.carlos.app.PublicExceptionDetails;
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

    /** Request attribute carrying the fixed public guidance message for billing error JSPs. */
    static final String MESSAGE_ATTRIBUTE = "billingErrorMessage";
    /** Request attribute carrying the fixed {@link BillingDataLoadException.Phase} name, if any. */
    static final String PHASE_ATTRIBUTE = "billingErrorPhase";
    /** Request attribute indicating a non-claim-file data load failure. */
    static final String DATA_LOAD_ONLY_ATTRIBUTE = "billingDataLoadOnly";

    @ExceptionHandler
    public String invalidClaim(BillingValidationException failure, HandlerMethod handler, HttpServletRequest request) {
        publish(failure, handler, request);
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
        publish(failure, handler, request);
        return "billing/CA/ON/billingFileWriteError";
    }

    private static void publish(Exception failure, HandlerMethod handler, HttpServletRequest request) {
        IncidentLog.expected(failure, handler, request);
        Throwable visible = request.getAttribute("exception") instanceof Throwable t ? t : null;
        request.setAttribute(MESSAGE_ATTRIBUTE, PublicExceptionDetails.message(visible));
        String phase = "";
        boolean dataLoadOnly = false;
        if (visible instanceof BillingDataLoadException dataFailure) {
            phase = dataFailure.phase().name();
            dataLoadOnly = !dataFailure.duringClaimFileGeneration();
        }
        request.setAttribute(PHASE_ATTRIBUTE, phase);
        request.setAttribute(DATA_LOAD_ONLY_ATTRIBUTE, dataLoadOnly);
    }
}
