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

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.fax.core.FaxCoverForm;
import io.github.carlos_emr.carlos.fax.core.FaxRecipient;

/**
 * Immutable capture of active POST fields accepted by {@link ConsultationFax2Action}.
 *
 * @since 2026-12-18
 */
public record ConsultationFaxSubmissionRequest(
        String method,
        String recipient,
        String from,
        String recipientFaxNumber,
        String sendersPhone,
        String senderFaxNumber,
        String comments,
        String requestId,
        String transType,
        String demographicNo,
        List<String> faxRecipients,
        boolean coverpage,
        String reqIdAlias,
        String consultResponsePage,
        String note,
        List<FaxRecipient> nativeCopies) {

    public ConsultationFaxSubmissionRequest {
        faxRecipients = faxRecipients == null ? List.of() : List.copyOf(faxRecipients);
        nativeCopies = nativeCopies == null ? List.of() : List.copyOf(nativeCopies);
    }

    /**
     * Reads strictly the active consultation fax POST parameters directly from the request.
     *
     * @param request incoming HTTP request
     * @return immutable submission record
     */
    public static ConsultationFaxSubmissionRequest fromRequest(HttpServletRequest request) {
        String[] rawRecipients = request.getParameterValues("faxRecipients");
        List<String> recipientList = rawRecipients == null ? List.of() : List.of(rawRecipients);
        boolean cover = Boolean.parseBoolean(request.getParameter("coverpage"));
        return new ConsultationFaxSubmissionRequest(
                request.getParameter("method"),
                request.getParameter("recipient"),
                request.getParameter("from"),
                request.getParameter("recipientFaxNumber"),
                request.getParameter("sendersPhone"),
                request.getParameter("senderFaxNumber"),
                request.getParameter("comments"),
                request.getParameter("requestId"),
                request.getParameter("transType"),
                request.getParameter("demographicNo"),
                recipientList,
                cover,
                request.getParameter("reqId"),
                request.getParameter("consultResponsePage"),
                request.getParameter("note"),
                FaxCoverForm.nativeCopies(request));
    }
}
