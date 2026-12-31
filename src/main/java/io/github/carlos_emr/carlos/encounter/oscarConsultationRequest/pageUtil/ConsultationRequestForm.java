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
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import org.apache.commons.lang3.StringUtils;

/**
 * What the form of a consultation request sends.
 *
 * <p>A text that was not sent reads as an empty one, and the blanks around a text are cut off. Some fields keep
 * {@code null}, because the form leaves them out when the clinic does not use them, and saving then keeps what is
 * stored: {@code appointmentInstructions}, {@code followUpDate}, {@code patientWillBookRendered} and
 * {@code letterheadTitleShown}.</p>
 *
 * @param consultationVersion the version of the stored request that the form shows, see {@link ConsultationEditVersion}
 * @param signatureImg the number of a stored signature, or the token of a drawing
 * @param newSignature whether the user signed again in this form
 * @param newSignatureImg the token of the drawing on the signature pad
 * @param patientWillBookRendered sent when the form shows the box of {@code patientWillBook}
 * @param letterheadTitleShown sent when the form shows the box of the title in the letterhead
 * @param faxRecipients further recipients, each a JSON object with a name and a fax number
 * @since 2026-12-29
 */
public record ConsultationRequestForm(
        String requestId, String demographicNo, String[] consultationVersion,
        String providerNo, String service, String specialist, String urgency, String status, String sendTo,
        String siteName, String referalDate, String followUpDate,
        String appointmentDate, String appointmentHour, String appointmentMinute, String appointmentPm,
        String appointmentNotes, String appointmentInstructions, String patientWillBook, String patientWillBookRendered,
        String reasonForConsultation, String clinicalInformation, String concurrentProblems,
        String currentMedications, String allergies,
        String letterheadName, String letterheadAddress, String letterheadPhone, String letterheadFax,
        String letterheadTitleShown,
        String signatureImg, boolean newSignature, String newSignatureImg, String signatureProviderNo,
        String[] docNo, String[] labNo, String[] formNo, String[] eFormNo, String[] hrmNo,
        String faxAccount, String[] faxRecipients) {

    private static final String[] NONE = {};

    public ConsultationRequestForm {
        requestId = StringUtils.trimToEmpty(requestId);
        demographicNo = StringUtils.trimToEmpty(demographicNo);
        providerNo = StringUtils.trimToEmpty(providerNo);
        service = StringUtils.trimToEmpty(service);
        specialist = StringUtils.trimToEmpty(specialist);
        urgency = StringUtils.trimToEmpty(urgency);
        status = StringUtils.trimToEmpty(status);
        sendTo = StringUtils.trimToEmpty(sendTo);
        siteName = Objects.toString(siteName, "");
        referalDate = StringUtils.trimToEmpty(referalDate);
        appointmentDate = StringUtils.trimToEmpty(appointmentDate);
        appointmentHour = StringUtils.trimToEmpty(appointmentHour);
        appointmentMinute = StringUtils.trimToEmpty(appointmentMinute);
        appointmentPm = StringUtils.trimToEmpty(appointmentPm);
        appointmentNotes = StringUtils.trimToEmpty(appointmentNotes);
        reasonForConsultation = StringUtils.trimToEmpty(reasonForConsultation);
        clinicalInformation = StringUtils.trimToEmpty(clinicalInformation);
        concurrentProblems = StringUtils.trimToEmpty(concurrentProblems);
        currentMedications = StringUtils.trimToEmpty(currentMedications);
        allergies = StringUtils.trimToEmpty(allergies);
        consultationVersion = orNone(consultationVersion);
        docNo = orNone(docNo);
        labNo = orNone(labNo);
        formNo = orNone(formNo);
        eFormNo = orNone(eFormNo);
        hrmNo = orNone(hrmNo);
        faxRecipients = orNone(faxRecipients);
    }

    private static String[] orNone(String[] values) {
        return values == null ? NONE : values;
    }

    /** What the user entered, under the names that the page's own form object has for it. */
    Map<String, Object> entered() {
        Map<String, Object> values = new HashMap<>();
        values.put("allergies", allergies);
        values.put("appointmentDate", appointmentDate);
        values.put("appointmentHour", appointmentHour);
        values.put("appointmentMinute", appointmentMinute);
        values.put("appointmentNotes", appointmentNotes);
        values.put("appointmentPm", appointmentPm);
        values.put("clinicalInformation", clinicalInformation);
        values.put("concurrentProblems", concurrentProblems);
        values.put("currentMedications", currentMedications);
        values.put("patientWillBook", patientWillBook);
        values.put("providerNo", providerNo);
        values.put("reasonForConsultation", reasonForConsultation);
        values.put("referalDate", referalDate);
        values.put("sendTo", sendTo);
        values.put("service", service);
        values.put("status", status);
        values.put("urgency", urgency);
        values.put("siteName", siteName);
        values.put("signatureImg", signatureImg);
        values.put("followUpDate", followUpDate);
        values.put("letterheadName", letterheadName);
        values.put("letterheadAddress", letterheadAddress);
        values.put("letterheadPhone", letterheadPhone);
        values.put("letterheadFax", letterheadFax);
        values.put("appointmentInstructions", appointmentInstructions);
        values.put("specialist", specialist);
        values.put("docNo", docNo);
        values.put("labNo", labNo);
        values.put("formNo", formNo);
        values.put("eFormNo", eFormNo);
        values.put("hrmNo", hrmNo);
        values.put("faxAccount", faxAccount);
        return values;
    }
}
