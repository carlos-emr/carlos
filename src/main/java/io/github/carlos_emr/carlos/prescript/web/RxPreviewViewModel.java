/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.web;

import java.util.List;

/**
 * View model for {@code WEB-INF/jsp/rx/Preview2.jsp} and {@code WEB-INF/jsp/carlosrx/Preview2.jsp}.
 *
 * @param carlosRx {@code true} for CARLOS Rx preview, {@code false} for classic Rx preview
 * @param demographicNo patient demographic id
 * @param scriptId saved script id (empty when none)
 * @param printReview print review fingerprint (CARLOS Rx)
 * @param rxDateLong formatted prescription date in request locale ({@code MMMM d, yyyy})
 * @param rxDateHidden formatted prescription date for hidden form field ({@code MMMM d, yyyy})
 * @param patientFirstName patient first name
 * @param patientSurname patient surname
 * @param patientDob formatted patient DOB ({@code MMM d, yyyy})
 * @param showPatientDob whether DOB should be shown on the printed prescription
 * @param patientAddress patient street address
 * @param patientCityPostal formatted patient city, province, postal code
 * @param patientPhone patient phone number
 * @param patientHin patient health insurance number
 * @param showRxHin whether {@code showRxHin} is not {@code "false"}
 * @param showRxBandNumber whether {@code showRxBandNumber=true}
 * @param bandNumber First Nations band number when module enabled
 * @param doctorName prescriber signature display name
 * @param pracNo practitioner number
 * @param clinicDisplayName clinic name stripped of 6-digit code
 * @param clinicAddress clinic street address
 * @param clinicCity clinic city
 * @param clinicProvince clinic province
 * @param clinicPostal clinic postal code
 * @param clinicTitleHidden clinic title with newline separators for PDF servlet
 * @param clinicPhone clinic phone (respecting {@code rxPhone} property)
 * @param clinicFax clinic fax (respecting {@code faxnumber} property)
 * @param clinicFaxHidden hidden {@code clinicFax} input value ({@code ""} in classic Rx)
 * @param rxFaxEnabled whether {@code RXFAX=yes}
 * @param infirmaryAddress infirmary program address when set in request/session
 * @param pharmacyId requested pharmacy id
 * @param pharmaFax destination pharmacy fax
 * @param pharmaName destination pharmacy name
 * @param hasVoidedOrder whether any line in the preview is voided or superseded
 * @param historyComment read-only saved comment for voided historical orders
 * @param reprint whether rendering a reprint
 * @param reprintedBy display name of user reprinting
 * @param originalPrintDate original print date text
 * @param numPrints print count
 * @param signatureId stored digital signature id (empty when unsigned)
 * @param signatureUrl signature image URL
 * @param medications prescription lines rendered in order
 * @param rxForPdf newline-separated prescription text for PDF servlet
 * @param rxNoNewlines single-line-per-drug text for encounter paste
 * @param rxFooterRows configured {@code RX_FOOTER} rows parsed for encoded rendering (empty when unset)
 * @param promoText configured {@code FORMS_PROMOTEXT} value (empty when unset)
 * @param faxDisclaimer configured {@code DEFAULT_FAX_COVERPAGE_COMMENT}
 * @param halfLetterMethod {@code "rePrint"} or {@code "print"}
 * @since 2027-01-01
 */
public record RxPreviewViewModel(
        boolean carlosRx,
        int demographicNo,
        String scriptId,
        String printReview,
        String rxDateLong,
        String rxDateHidden,
        String patientFirstName,
        String patientSurname,
        String patientDob,
        boolean showPatientDob,
        String patientAddress,
        String patientCityPostal,
        String patientPhone,
        String patientHin,
        boolean showRxHin,
        boolean showRxBandNumber,
        String bandNumber,
        String doctorName,
        String pracNo,
        String clinicDisplayName,
        String clinicAddress,
        String clinicCity,
        String clinicProvince,
        String clinicPostal,
        String clinicTitleHidden,
        String clinicPhone,
        String clinicFax,
        String clinicFaxHidden,
        boolean rxFaxEnabled,
        String infirmaryAddress,
        String pharmacyId,
        String pharmaFax,
        String pharmaName,
        boolean hasVoidedOrder,
        String historyComment,
        boolean reprint,
        String reprintedBy,
        String originalPrintDate,
        int numPrints,
        String signatureId,
        String signatureUrl,
        List<MedicationLine> medications,
        String rxForPdf,
        String rxNoNewlines,
        List<FooterRow> rxFooterRows,
        String promoText,
        String faxDisclaimer,
        String halfLetterMethod) {

    /**
     * One medication row in the preview table.
     *
     * @param rawOutLine raw semicolon-delimited outline
     * @param lines outline lines split on {@code ";"} for safe encoded rendering
     * @param error {@code true} when outline is missing or too short
     * @param lastDrug {@code true} for the final medication row (grouped with notes/QR/footer)
     * @param showQr {@code true} when QR image should be rendered
     * @param qrUrl URL for the prescription QR code image
     */
    public record MedicationLine(
            String rawOutLine,
            List<String> lines,
            boolean error,
            boolean lastDrug,
            boolean showQr,
            String qrUrl) {
    }

    /**
     * One rendered row of the configured {@code RX_FOOTER} markup.
     *
     * @param cssClass CSS class attribute of the row, or empty when absent
     * @param cells footer cells in column order
     */
    public record FooterRow(String cssClass, List<FooterCell> cells) {

        public FooterRow {
            cssClass = cssClass == null ? "" : cssClass;
            cells = cells == null ? List.of() : List.copyOf(cells);
        }
    }

    /**
     * One rendered cell of a configured {@code RX_FOOTER} row.
     *
     * @param colspan HTML {@code colspan} attribute value, or empty when absent
     * @param cssClass CSS class attribute of the cell, or empty when absent
     * @param text decoded plain text content of the cell
     */
    public record FooterCell(String colspan, String cssClass, String text) {

        public FooterCell {
            colspan = colspan == null ? "" : colspan;
            cssClass = cssClass == null ? "" : cssClass;
            text = text == null ? "" : text;
        }
    }
}
