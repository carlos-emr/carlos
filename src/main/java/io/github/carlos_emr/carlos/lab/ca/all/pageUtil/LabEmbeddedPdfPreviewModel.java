/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026.
 * Derived from WEB-INF/jspf/lab-embedded-pdf-preview.jspf.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.lab.service.LabPdfPreviewSettings;
import io.github.carlos_emr.carlos.utility.LocaleUtils;

/**
 * View model for the inline preview row of a PDF embedded in an HL7 {@code ED} OBX (#3977).
 *
 * <p>Derived from {@code WEB-INF/jspf/lab-embedded-pdf-preview.jspf} so the fragment renders purely
 * with JSTL and CARLOS encoding tags without scriptlets.</p>
 *
 * @param visible boolean {@code true} when a preview frame or over-limit notice row should render
 * @param tooLarge boolean {@code true} when the PDF exceeds the configured inline preview limit
 * @param rendersFrame boolean {@code true} when an {@code <iframe>} preview is rendered and consumes an open slot
 * @param colspan int result table column span for the preview row
 * @param open boolean {@code true} when the {@code <details>} disclosure starts expanded
 * @param sizeMb String document size in whole mebibytes, rounded up, without locale grouping
 * @param maxMb String configured preview size limit in whole mebibytes, rounded up, without locale grouping
 * @param viewHref String unencoded {@code /lab/ViewEmbeddedDocumentFromLab} URL
 * @param locale Locale negotiated bundle locale for localized fragment messages, or {@code null} when hidden
 * @since 2026-09-30
 */
public record LabEmbeddedPdfPreviewModel(
        boolean visible,
        boolean tooLarge,
        boolean rendersFrame,
        int colspan,
        boolean open,
        String sizeMb,
        String maxMb,
        String viewHref,
        Locale locale) {

    /** Number of inline preview frames that start expanded on a single lab page. */
    public static final int MAX_PREVIEWS_OPEN = 3;

    private static final long BYTES_PER_MIB = 1024L * 1024L;
    private static final LabEmbeddedPdfPreviewModel HIDDEN =
            new LabEmbeddedPdfPreviewModel(false, false, false, 0, false, "0", "0", "", null);

    /**
     * Prepares the preview row model for one OBX row.
     *
     * @param embeddedDocument EmbeddedLabDocumentLoader.Inspection for this OBX, or {@code null}
     * @param embeddedDocumentViewHref String unencoded viewer URL for this OBX
     * @param labPdfPreviewSettings LabPdfPreviewSettings page-level inline preview settings
     * @param labPdfPreviewColspan int column span of the enclosing lab table
     * @param labPdfPreviewCount int count of preview frames already rendered earlier on the page
     * @param request HttpServletRequest used to resolve the negotiated bundle locale
     * @return LabEmbeddedPdfPreviewModel prepared for the fragment; never {@code null}
     */
    public static LabEmbeddedPdfPreviewModel prepare(
            EmbeddedLabDocumentLoader.Inspection embeddedDocument,
            String embeddedDocumentViewHref,
            LabPdfPreviewSettings labPdfPreviewSettings,
            int labPdfPreviewColspan,
            int labPdfPreviewCount,
            HttpServletRequest request) {
        if (embeddedDocument == null || !embeddedDocument.isPdf()
                || labPdfPreviewSettings == null || !labPdfPreviewSettings.inlinePreviewEnabled()) {
            return HIDDEN;
        }
        Locale locale = LocaleUtils.resolveBundleLocale(request);
        String maxMb = String.valueOf(labPdfPreviewSettings.maxMegabytes());
        if (embeddedDocument.status() == EmbeddedLabDocumentLoader.Status.TOO_LARGE) {
            long sizeMb = (embeddedDocument.sizeBytes() + (BYTES_PER_MIB - 1)) / BYTES_PER_MIB;
            return new LabEmbeddedPdfPreviewModel(true, true, false, labPdfPreviewColspan, false,
                    String.valueOf(sizeMb), maxMb, "", locale);
        }
        boolean open = labPdfPreviewCount + 1 <= MAX_PREVIEWS_OPEN;
        return new LabEmbeddedPdfPreviewModel(true, false, true, labPdfPreviewColspan, open,
                "0", maxMb, embeddedDocumentViewHref == null ? "" : embeddedDocumentViewHref, locale);
    }
}
