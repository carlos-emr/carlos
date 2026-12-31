/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.mcedt;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.HandlerMethod;

import io.github.carlos_emr.carlos.app.mvc.IncidentLog;

/**
 * The answer of the MCEDT pages to an id of a file that is not one.
 *
 * @since 2026-12-29
 */
@ControllerAdvice("io.github.carlos_emr.carlos.integration.mcedt")
public final class McedtFailures {

    @ExceptionHandler
    public void invalidId(McedtResourceIdException failure, HandlerMethod handler, HttpServletRequest request,
                          HttpServletResponse response) throws IOException {
        IncidentLog.expected(failure, handler, request);
        if (!response.isCommitted()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
        }
    }
}
