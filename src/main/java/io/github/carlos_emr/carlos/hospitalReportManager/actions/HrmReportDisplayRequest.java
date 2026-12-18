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
package io.github.carlos_emr.carlos.hospitalReportManager.actions;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Immutable active request parameters for {@code /hospitalReportManager/Display}.
 *
 * <p>Carries only active parameters ({@code id}/{@code segmentID}/{@code segmentId},
 * {@code demographicNo}, {@code duplicateLabIds}, {@code inboxInline}, {@code inWindow}) and
 * the unforgeable server-side {@link RequestDispatcher#INCLUDE_REQUEST_URI} flag.</p>
 *
 * @param rawReportId       raw {@code id} (falling back to {@code segmentID} / {@code segmentId})
 * @param demographicNo     optional {@code demographicNo} hint for patient-link selection
 * @param duplicateLabIds   optional comma-separated earlier version IDs
 * @param inboxInline       UI layout flag from {@code inboxInline=true} (never used for authz)
 * @param inWindow          UI layout flag from {@code inWindow=true}
 * @param serverSideInclude {@code true} strictly when invoked via server-side {@code INCLUDE}
 * @since 2026-12-18
 */
public record HrmReportDisplayRequest(
        String rawReportId,
        String demographicNo,
        String duplicateLabIds,
        boolean inboxInline,
        boolean inWindow,
        boolean serverSideInclude) {

    /**
     * Parses active display parameters from {@code request}.
     *
     * @param request current HTTP request
     * @return immutable display request
     */
    public static HrmReportDisplayRequest from(HttpServletRequest request) {
        boolean include = request.getAttribute(RequestDispatcher.INCLUDE_REQUEST_URI) != null;
        String id = firstNonBlank(
                request.getParameter("id"),
                request.getParameter("segmentID"),
                request.getParameter("segmentId"));
        return new HrmReportDisplayRequest(
                id,
                request.getParameter("demographicNo"),
                request.getParameter("duplicateLabIds"),
                "true".equals(request.getParameter("inboxInline")),
                "true".equals(request.getParameter("inWindow")),
                include);
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return null;
    }
}
