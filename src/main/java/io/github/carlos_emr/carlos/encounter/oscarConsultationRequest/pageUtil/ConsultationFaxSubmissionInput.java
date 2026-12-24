/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 3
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import io.github.carlos_emr.carlos.fax.core.FaxCoverForm;
import io.github.carlos_emr.carlos.fax.core.FaxRecipient;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Immutable snapshot of posted consultation fax cover-page inputs extracted directly
 * from an {@link HttpServletRequest}.
 *
 * @param comments              String raw cover-page comments (preserving line breaks)
 * @param coverpage             boolean whether a fax cover page should be prepended
 * @param demographicNo         String trimmed patient demographic identifier
 * @param faxRecipientFragments List of JSON copy-to recipient fragments from {@code faxRecipients}
 * @param from                  String trimmed sender display name
 * @param method                String trimmed requested dispatch method
 * @param nativeCopies          List of native structured {@link FaxRecipient} copies
 * @param note                  String raw cover-page note text
 * @param recipient             String trimmed primary recipient display name
 * @param recipientFaxNumber    String trimmed primary recipient fax number
 * @param reqIdAlias            String raw {@code reqId} parameter preserved for anti-alias validation
 * @param requestId             String trimmed consultation request identifier ({@code requestId} or {@code reqId})
 * @param senderFaxNumber       String trimmed sender fax account ({@code senderFaxNumber} or {@code sendersFax})
 * @param sendersPhone          String trimmed sender telephone number
 * @param transType             String trimmed fax transaction type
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

    /**
     * Compact constructor defensively copying collection components to unmodifiable lists.
     */
    public ConsultationFaxSubmissionInput {
        faxRecipientFragments = faxRecipientFragments == null ? List.of() : List.copyOf(faxRecipientFragments);
        nativeCopies = nativeCopies == null ? List.of() : List.copyOf(nativeCopies);
    }

    /**
     * Extracts an immutable {@link ConsultationFaxSubmissionInput} directly from the posted
     * cover-page HTTP servlet request.
     *
     * @param request HttpServletRequest incoming POST request
     * @return ConsultationFaxSubmissionInput normalized snapshot of active cover-page parameters
     * @since 2026-12-19
     */
    public static ConsultationFaxSubmissionInput fromRequest(HttpServletRequest request) {
        Objects.requireNonNull(request, "request must not be null");

        String comments = coalesceRaw(request.getParameter("comments"));
        boolean coverpage = "true".equalsIgnoreCase(trimmed(request.getParameter("coverpage")));
        String demographicNo = trimmed(request.getParameter("demographicNo"));

        String[] rawFragments = request.getParameterValues("faxRecipients");
        List<String> faxRecipientFragments = rawFragments == null
                ? List.of()
                : Arrays.stream(rawFragments).filter(Objects::nonNull).toList();

        String from = trimmed(request.getParameter("from"));
        String method = trimmed(request.getParameter("method"));

        List<FaxRecipient> extractedCopies = FaxCoverForm.nativeCopies(request);
        List<FaxRecipient> nativeCopies = extractedCopies == null ? List.of() : List.copyOf(extractedCopies);

        String note = coalesceRaw(request.getParameter("note"));
        String recipient = trimmed(request.getParameter("recipient"));
        String recipientFaxNumber = trimmed(request.getParameter("recipientFaxNumber"));
        String reqIdAlias = request.getParameter("reqId");
        String requestId = firstNonBlankTrimmed(request.getParameter("requestId"), reqIdAlias);
        String rawSenderFax = request.getParameter("senderFaxNumber");
        String senderFaxNumber = rawSenderFax != null
                ? trimmed(rawSenderFax)
                : trimmed(request.getParameter("sendersFax"));
        String sendersPhone = trimmed(request.getParameter("sendersPhone"));
        String transType = trimmed(request.getParameter("transType"));

        return new ConsultationFaxSubmissionInput(
                comments,
                coverpage,
                demographicNo,
                faxRecipientFragments,
                from,
                method,
                nativeCopies,
                note,
                recipient,
                recipientFaxNumber,
                reqIdAlias,
                requestId,
                senderFaxNumber,
                sendersPhone,
                transType);
    }

    /**
     * Resolves the effective cover-page note, preferring {@link #note()} when non-blank and
     * falling back to {@link #comments()}.
     *
     * @return String effective cover-page message text, never {@code null}
     * @since 2026-12-19
     */
    public String effectiveCoverNote() {
        if (note != null && !note.isBlank()) {
            return note;
        }
        return comments == null ? "" : comments;
    }

    /**
     * Returns a constant non-PHI placeholder so logs and exception messages never disclose
     * patient identifiers, fax numbers, recipient names, or clinical notes.
     *
     * @return String constant redacted representation
     * @since 2026-12-19
     */
    @Override
    public String toString() {
        return "ConsultationFaxSubmissionInput[protected]";
    }

    private static String coalesceRaw(String value) {
        return value == null ? "" : value;
    }

    private static String trimmed(String value) {
        return value == null ? "" : value.trim();
    }

    private static String firstNonBlankTrimmed(String primary, String fallback) {
        String primaryTrimmed = trimmed(primary);
        if (!primaryTrimmed.isEmpty()) {
            return primaryTrimmed;
        }
        return trimmed(fallback);
    }
}
