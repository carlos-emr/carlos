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
package io.github.carlos_emr.carlos.hospitalReportManager.view;

import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Immutable active request parameters for {@code /hospitalReportManager/Display}.
 *
 * @param reportId               Integer parsed positive HRM document ID (or {@code null} when missing/invalid)
 * @param requestedDemographicNo String optional demographic context parameter
 * @param duplicateLabIds        String optional earlier-versions CSV hint
 * @param inboxInline            boolean UI layout hint indicating inline inbox rendering
 * @param inWindow               boolean UI layout hint indicating inbox popup window rendering
 * @param inboxProviderNo        String optional inbox navigation provider context for version-history links
 * @param inboxStatus            String optional inbox navigation status context for version-history links
 * @since 2026-12-19
 */
public record HrmReportDisplayRequest(
        Integer reportId,
        String requestedDemographicNo,
        String duplicateLabIds,
        boolean inboxInline,
        boolean inWindow,
        String inboxProviderNo,
        String inboxStatus) {

    /**
     * Parses active display parameters from {@code request}.
     *
     * @param request HttpServletRequest incoming servlet request
     * @return HrmReportDisplayRequest parsed immutable request
     */
    public static HrmReportDisplayRequest from(HttpServletRequest request) {
        if (request == null) {
            return new HrmReportDisplayRequest(null, null, null, false, false, null, null);
        }
        String rawId = firstNonBlank(
                request.getParameter("id"),
                request.getParameter("segmentID"),
                request.getParameter("segmentId"));
        Integer parsedId = HRMReportAccess.number(rawId);
        if (parsedId != null && parsedId <= 0) {
            parsedId = null;
        }
        return new HrmReportDisplayRequest(
                parsedId,
                trimToNull(request.getParameter("demographicNo")),
                trimToNull(request.getParameter("duplicateLabIds")),
                Boolean.parseBoolean(request.getParameter("inboxInline")),
                Boolean.parseBoolean(request.getParameter("inWindow")),
                trimToNull(request.getParameter("providerNo")),
                trimToNull(request.getParameter("status")));
    }

    private static String firstNonBlank(String... candidates) {
        for (String candidate : candidates) {
            if (candidate != null && !candidate.isBlank()) {
                return candidate.trim();
            }
        }
        return null;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
