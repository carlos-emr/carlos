/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.messenger.pageUtil;

import java.util.Locale;

/**
 * View model for {@code messenger/generatePreviewPDF.jsp}.
 *
 * @param locale              Locale negotiated bundle locale matching {@link MsgAttachPDFController}
 * @param language            String language code for the HTML {@code lang} attribute
 * @param demographicNo       String canonical integer demographic number
 * @param attachmentKey       String validated compose-window attachment key, or empty string
 * @param demoName            String patient display name when demographic item is offered, otherwise empty
 * @param canDemographic      boolean whether the demographic item may be offered
 * @param canCurrentEncounter boolean whether current chart notes and CPP may be offered
 * @param hasEncounter        boolean whether a historical legacy encounter exists and may be offered
 * @param encounterTitle      String resolved title of the historical encounter, or empty string
 * @param canPrescriptions    boolean whether the prescriptions item may be offered
 * @param settings            Settings endpoint URLs and localized prompts for {@code js/messenger/generatePreviewPdf.js}
 * @since 2026-12-31
 */
public record PreviewPdfViewModel(
        Locale locale,
        String language,
        String demographicNo,
        String attachmentKey,
        String demoName,
        boolean canDemographic,
        boolean canCurrentEncounter,
        boolean hasEncounter,
        String encounterTitle,
        boolean canPrescriptions,
        Settings settings) {

    /**
     * Settings passed to {@code js/messenger/generatePreviewPdf.js}.
     *
     * @param previewUrl  String POST URL for previewing a single chart item as PDF
     * @param attachUrl   String POST URL for attaching selected chart items as PDFs
     * @param exitConfirm String localized close confirmation prompt
     */
    public record Settings(String previewUrl, String attachUrl, String exitConfirm) {
    }
}
