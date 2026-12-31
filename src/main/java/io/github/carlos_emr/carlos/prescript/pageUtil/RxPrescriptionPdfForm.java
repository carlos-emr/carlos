/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026. Derived from FrmCustomedPDFServlet.
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.util.List;

import org.springframework.web.bind.annotation.BindParam;

/**
 * What the preview of a prescription sends to print or to fax it.
 *
 * @param method {@code oscarRxFax} faxes the prescription, everything else prints it
 * @param pharmacyInfo the number of the pharmacy that the page is addressed to
 * @param imgFile the key of a signature that was drawn in this session and is not stored yet
 * @param previewReview what the preview showed, see {@link RxPreviewSnapshot#printReview}
 * @param pdfId the attempt to fax, which is part of the names of the files
 */
public record RxPrescriptionPdfForm(@BindParam("__title") String title, @BindParam("__method") String method, String scriptId,
                                    @BindParam("demographic_no") String patientNo, String rxPageSize, String pharmacyInfo,
                                    boolean useSC, String scAddress, String clinicName, String clinicPhone, String clinicFax,
                                    String patientName, @BindParam("patientDOB") String birthDate,
                                    @BindParam("showPatientDOB") boolean showBirthDate, String patientAddress,
                                    String patientCityPostal, @BindParam("patientHIN") String healthNumber, String patientPhone,
                                    String patientChartNo, String sigDoctorName, String pracNo, String rxDate, String rx,
                                    String additNotes, String rxReprint, String origPrintDate, String numPrints, String imgFile,
                                    String previewSignatureId, String previewReview, String previewCommentHash,
                                    List<String> previewMedication, String pharmaFax, String pharmaName, String faxPharmacyId,
                                    String pdfId) {

    boolean fax() {
        return "oscarRxFax".equals(method);
    }

    /** @return the number of the prescription; -1 for none */
    int script() {
        return positive(scriptId);
    }

    /** @return the patient's number; -1 for none */
    int patient() {
        return positive(patientNo);
    }

    private static int positive(String text) {
        if (text == null || !text.matches("\\d{1,10}")) {
            return -1;
        }
        long number = Long.parseLong(text);
        return number > 0 && number <= Integer.MAX_VALUE ? (int) number : -1;
    }

    /** What the user saw. A fax never shows this. */
    PrintedPrescription asShown() {
        return new PrintedPrescription(
                useSC ? PrintedPrescription.Clinic.satellite(scAddress)
                        : new PrintedPrescription.Clinic(clinicName, clinicPhone, clinicFax, false),
                new PrintedPrescription.Patient(patientName, birthDate, patientAddress, patientCityPostal, healthNumber,
                        patientPhone, patientChartNo),
                sigDoctorName, pracNo, rxDate, rx, additNotes,
                "true".equals(rxReprint) ? new PrintedPrescription.Reprint(origPrintDate, numPrints) : null);
    }
}
