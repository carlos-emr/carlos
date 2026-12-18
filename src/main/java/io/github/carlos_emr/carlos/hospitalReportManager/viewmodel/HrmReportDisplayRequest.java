/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager.viewmodel;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;

/**
 * Immutable request-criteria record parsed from an incoming {@code hospitalReportManager/Display}
 * HTTP request or server-side {@code RequestDispatcher.INCLUDE}.
 *
 * @since 2026-12-18
 */
public record HrmReportDisplayRequest(
        Integer reportId,
        String providerNo,
        String searchProviderNo,
        String status,
        String demoName,
        String demographicNo,
        String duplicateLabIds,
        boolean listView,
        boolean inboxInline,
        boolean inWindow,
        boolean serverSideInclude) {

    /**
     * Parses display criteria from the servlet request. Server-side include status is derived
     * strictly from {@link RequestDispatcher#INCLUDE_REQUEST_URI} — never from client parameters.
     */
    public static HrmReportDisplayRequest from(HttpServletRequest request) {
        String rawId = request.getParameter("id");
        if (rawId == null || rawId.isBlank()) {
            rawId = request.getParameter("segmentID");
        }
        if (rawId == null || rawId.isBlank()) {
            rawId = request.getParameter("segmentId");
        }
        Integer parsedId = HRMReportAccess.number(rawId);
        boolean serverInclude = request.getAttribute(RequestDispatcher.INCLUDE_REQUEST_URI) != null;

        return new HrmReportDisplayRequest(
                parsedId,
                request.getParameter("providerNo"),
                request.getParameter("searchProviderNo"),
                request.getParameter("status"),
                request.getParameter("demoName"),
                request.getParameter("demographicNo"),
                request.getParameter("duplicateLabIds"),
                "true".equals(request.getParameter("isListView")),
                "true".equals(request.getParameter("inboxInline")),
                "true".equals(request.getParameter("inWindow")),
                serverInclude);
    }
}
