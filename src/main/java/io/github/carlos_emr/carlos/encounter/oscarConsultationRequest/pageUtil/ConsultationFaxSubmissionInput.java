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
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import io.github.carlos_emr.carlos.fax.core.FaxCoverForm;
import io.github.carlos_emr.carlos.fax.core.FaxRecipient;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;

/**
 * Immutable snapshot of consultation fax cover-page parameters read directly from an
 * {@link HttpServletRequest} without Struts parameter binding.
 *
 * @since 2026-12-19
 */
public record ConsultationFaxSubmissionInput(
        String method,
        String recipient,
        String from,
        String recipientFaxNumber,
        String sendersPhone,
        String senderFaxNumber,
        String comments,
        String note,
        String requestId,
        String reqIdAlias,
        String transType,
        String demographicNo,
        String consultResponsePage,
        boolean coverpage,
        List<String> faxRecipientFragments,
        List<FaxRecipient> nativeCopies) {

    /**
     * Reads all consultation fax form fields posted by {@code CoverPage.jsp} directly
     * from {@code request}.
     *
     * @param request HttpServletRequest incoming HTTP request
     * @return ConsultationFaxSubmissionInput immutable parameter snapshot
     */
    public static ConsultationFaxSubmissionInput fromRequest(HttpServletRequest request) {
        String senderFax = firstNonBlank(
                request.getParameter("senderFaxNumber"),
                request.getParameter("sendersFax"));
        String requestId = firstNonBlank(
                request.getParameter("requestId"),
                request.getParameter("reqId"));
        String[] rawFragments = request.getParameterValues("faxRecipients");
        List<String> fragments = rawFragments == null ? List.of() : List.of(rawFragments);
        List<FaxRecipient> nativeCopies = List.copyOf(FaxCoverForm.nativeCopies(request));
        boolean coverpage = "true".equalsIgnoreCase(trimToEmpty(request.getParameter("coverpage")));

        return new ConsultationFaxSubmissionInput(
                trimToEmpty(request.getParameter("method")),
                trimToEmpty(request.getParameter("recipient")),
                trimToEmpty(request.getParameter("from")),
                trimToEmpty(request.getParameter("recipientFaxNumber")),
                trimToEmpty(request.getParameter("sendersPhone")),
                trimToEmpty(senderFax),
                nullToEmpty(request.getParameter("comments")),
                nullToEmpty(request.getParameter("note")),
                trimToEmpty(requestId),
                request.getParameter("reqId"),
                trimToEmpty(request.getParameter("transType")),
                trimToEmpty(request.getParameter("demographicNo")),
                trimToEmpty(request.getParameter("consultResponsePage")),
                coverpage,
                fragments,
                nativeCopies);
    }

    /**
     * Returns the effective cover-page note text, falling back to {@code comments} when
     * {@code note} is blank (matching {@code CoverPage.jsp}).
     *
     * @return String effective cover-page note text
     */
    public String effectiveCoverNote() {
        return !note.isBlank() ? note : comments;
    }

    @Override
    public String toString() {
        return "ConsultationFaxSubmissionInput[protected]";
    }

    private static String firstNonBlank(String primary, String fallback) {
        if (primary != null && !primary.isBlank()) {
            return primary;
        }
        return fallback;
    }

    private static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
