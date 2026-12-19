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

import io.github.carlos_emr.carlos.fax.core.FaxRecipient;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;

/**
 * Clean-Room v2 pending compile stub for {@code ConsultationFaxSubmissionInput}.
 *
 * @since 2026-12-19
 */
public record ConsultationFaxSubmissionInput(
        String comments,
        boolean coverpage,
        String demographicNo,
        List<String> faxRecipientFragments,
        String from,
        String method,
        List<FaxRecipient> nativeCopies,
        String note,
        String recipient,
        String recipientFaxNumber,
        String reqIdAlias,
        String requestId,
        String senderFaxNumber,
        String sendersPhone,
        String transType) {

    public static ConsultationFaxSubmissionInput fromRequest(HttpServletRequest request) {
        throw new UnsupportedOperationException("Clean-Room v2 pending batch implementation");
    }

    public String effectiveCoverNote() {
        throw new UnsupportedOperationException("Clean-Room v2 pending batch implementation");
    }
}
