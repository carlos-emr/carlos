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
 * The answer to an invalid id comes from struts-integration.xml.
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
