/**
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import java.util.List;

/**
 * View model rendered by {@code ConfirmConsultationRequest.jsp}.
 *
 * @param transType           String transaction code ({@code "1"} updated, {@code "2"} created, or empty)
 * @param signatureNotApplied boolean true when the save succeeded without applying the submitted signature
 * @param infoMessages        List&lt;String&gt; session informational messages popped for display
 * @param previewReady        boolean true when the page represents a print-preview response
 * @param downloadPreview     boolean true when both preview PDF bytes and filename are ready to download
 * @param previewPdfName      String PDF filename for print-preview downloads, or empty
 * @param previewPdf          String base64-encoded PDF content for print-preview downloads, or empty
 * @param fallbackUrl         String context-relative fallback URL for returning to consultations
 * @since 2027-01-02
 */
public record CarlosConfirmConsultationViewModel(
        String transType,
        boolean signatureNotApplied,
        List<String> infoMessages,
        boolean previewReady,
        boolean downloadPreview,
        String previewPdfName,
        String previewPdf,
        String fallbackUrl) {

    /** Compact constructor ensuring immutable message list and non-null strings. */
    public CarlosConfirmConsultationViewModel {
        transType = transType == null ? "" : transType;
        infoMessages = infoMessages == null ? List.of() : List.copyOf(infoMessages);
        previewPdfName = previewPdfName == null ? "" : previewPdfName;
        previewPdf = previewPdf == null ? "" : previewPdf;
        fallbackUrl = fallbackUrl == null ? "" : fallbackUrl;
    }
}
