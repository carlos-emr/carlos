/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.smart.web;

import java.io.IOException;

import io.github.carlos_emr.carlos.app.mvc.IncidentLog;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.HandlerMethod;

/**
 * Answers a request that a SMART service refuses. The service says with the exception which status that is.
 *
 * @since 2026-12-31
 */
@ControllerAdvice(basePackageClasses = SmartFailures.class)
public final class SmartFailures {

    @ExceptionHandler
    public void refused(SmartProtocolException refusal, HandlerMethod handler, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        IncidentLog.expected(refusal, handler, request);
        response.sendError(refusal.getHttpStatus());
    }
}
