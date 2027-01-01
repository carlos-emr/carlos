/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2023. Magenta Health. All Rights Reserved.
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
 * This software was written for
 * Magenta Health
 * Toronto, Ontario, Canada
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.lab.service.LabPatientAccess;
import io.github.carlos_emr.carlos.managers.FormsManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;

/**
 * Shows a record as a PDF before it is attached to a consultation request, an eForm or a tickler. The window in which
 * the user chooses the attachments gets the PDF as JSON ({@code base64Data}), or a message that it shows
 * ({@code errorCode}, {@code errorMessage}).
 *
 * <p>The user needs the right to that kind of record for the patient, and the record must belong to the patient that
 * the request names. The rights are asked before the record is looked up, so that the answer does not tell whether it
 * exists.</p>
 *
 * @since 2026-12-31
 */
@Controller
public class AttachmentPreviewController {
    private static final Logger logger = MiscUtils.getLogger();

    private static final String HL7 = "HL7";

    /** The PDF of a record, whose making can fail. */
    @FunctionalInterface
    private interface Preview {
        Path render() throws PDFGenerationException;
    }

    private final SecurityInfoManager rights;
    private final DocumentAttachmentManager attachments;
    private final FormsManager forms;
    private final PatientLabRoutingDao labPatients;
    private final HRMDocumentToDemographicDao hospitalReportPatients;

    public AttachmentPreviewController(SecurityInfoManager rights, DocumentAttachmentManager attachments,
            FormsManager forms, PatientLabRoutingDao labPatients, HRMDocumentToDemographicDao hospitalReportPatients) {
        this.rights = rights;
        this.attachments = attachments;
        this.forms = forms;
        this.labPatients = labPatients;
        this.hospitalReportPatients = hospitalReportPatients;
    }

    @GetOrPostMapping("/previewStoredDocument")
    @RequiresSignIn("checks _edoc and the record of the patient, and the access to the stored document")
    public void previewDocument(@RequestParam int eDocId, @RequestParam int demographicNo, LoggedInInfo user,
            HttpServletResponse response) throws IOException {
        requireRight(user, "_edoc", demographicNo);
        requirePatientRecord(user, demographicNo);
        requireOwner(patientOf(EDocUtil.getEDocFromDocId(String.valueOf(eDocId))), demographicNo, "document");
        IncomingDocumentCapacityResponse.requireStoredDocumentReadAccess(rights, user, eDocId);

        send(response, () -> attachments.renderDocument(user, DocumentType.DOC, eDocId),
                eDocId, "edoc_render_failed", "Failed to render document PDF.");
    }

    @GetOrPostMapping("/previewHrmReport")
    @RequiresSignIn("checks _hrm for the patient and the records of all patients of the report")
    public void previewHospitalReport(@RequestParam int hrmId, @RequestParam int demographicNo, LoggedInInfo user,
            HttpServletResponse response) throws IOException {
        requireRight(user, "_hrm", demographicNo);
        requirePatientsOfHospitalReport(user, hrmId, demographicNo);

        send(response, () -> attachments.renderDocument(user, DocumentType.HRM, hrmId),
                hrmId, "hrm_render_failed", "Failed to render HRM PDF.");
    }

    /** @param labType an older page does not send it and means HL7. Other kinds have numbers of their own. */
    @GetOrPostMapping("/previewLabReport")
    @RequiresSignIn("checks _lab and the record of the patient, and the access to the report")
    public void previewLabReport(@RequestParam int segmentId, @RequestParam int demographicNo,
            @RequestParam(defaultValue = HL7) String labType, LoggedInInfo user, HttpServletResponse response)
            throws IOException {
        requireRight(user, "_lab", demographicNo);
        if (!HL7.equals(labType)) {
            JsonResponseWriter.write(response, HttpServletResponse.SC_BAD_REQUEST, message("lab_source_unsupported",
                    "PDF preview is unavailable for this laboratory source. Open the original lab report."));
            return;
        }
        requirePatientRecord(user, demographicNo);
        if (labPatients.findByLabNoAndLabType(segmentId, HL7).stream()
                .noneMatch(route -> Integer.valueOf(demographicNo).equals(route.getDemographicNo()))) {
            throw new SecurityException("lab does not match demographic");
        }
        LabPatientAccess.requireLab(rights, labPatients, user, segmentId, HL7);

        send(response, () -> attachments.renderDocument(user, DocumentType.LAB, segmentId),
                segmentId, "lab_render_failed", "Failed to render lab PDF.");
    }

    @GetOrPostMapping("/previewEncounterForm")
    @RequiresSignIn("checks _form and the record of the patient")
    public void previewEncounterForm(@RequestParam int formId, @RequestParam String formName,
            @RequestParam int demographicNo, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        if (formName.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        requireRight(user, "_form", demographicNo);
        requirePatientRecord(user, demographicNo);
        requireFormOfPatient(user, formId, formName, demographicNo);

        // The printed page of a form is made from the request: it reads formId, formName and demographicNo itself.
        send(response, () -> attachments.renderDocument(request, response, DocumentType.FORM),
                formId, "form_render_failed", "Failed to render form PDF.");
    }

    private void send(HttpServletResponse response, Preview preview, int number, String errorCode,
            String errorMessage) throws IOException {
        String pdf;
        try {
            pdf = attachments.convertPDFToBase64(preview.render());
        } catch (PDFGenerationException e) {
            logger.error("Preview of record {} failed ({}): {}", number, errorCode, LogSafe.exceptionTrace(e));
            JsonResponseWriter.write(response, message(errorCode, errorMessage));
            return;
        }
        JsonResponseWriter.write(response, Map.of("base64Data", pdf));
    }

    private static Map<String, String> message(String code, String text) {
        return Map.of("errorCode", code, "errorMessage", text);
    }

    private void requireRight(LoggedInInfo user, String securityObject, int demographicNo) {
        if (!rights.hasPrivilege(user, securityObject, SecurityInfoManager.READ, String.valueOf(demographicNo))) {
            throw new SecurityException("missing required sec object (" + securityObject + ")");
        }
    }

    private void requirePatientRecord(LoggedInInfo user, Integer demographicNo) {
        if (demographicNo <= 0 || !rights.isAllowedAccessToPatientRecord(user, demographicNo)) {
            throw new SecurityException("Patient record access denied");
        }
    }

    private static void requireOwner(String owner, int demographicNo, String kind) {
        if (!String.valueOf(demographicNo).equals(owner)) {
            throw new SecurityException(kind + " does not match demographic");
        }
    }

    private static String patientOf(EDoc document) {
        return document != null && "demographic".equals(document.getModule()) ? document.getModuleId() : null;
    }

    /** A hospital can send one report for several patients. Whoever sees it must be allowed to see all of them. */
    private void requirePatientsOfHospitalReport(LoggedInInfo user, int hrmId, int demographicNo) {
        List<HRMDocumentToDemographic> links = hospitalReportPatients.findByHrmDocumentId(hrmId);
        boolean belongs = false;
        for (HRMDocumentToDemographic link : links == null ? List.<HRMDocumentToDemographic>of() : links) {
            if (link == null) {
                throw new SecurityException("HRM document ownership could not be resolved");
            }
            Integer patient = link.getDemographicNo();
            if (patient != null && patient > 0) {
                requirePatientRecord(user, patient);
                belongs |= patient == demographicNo;
            }
        }
        if (!belongs) {
            throw new SecurityException("HRM document does not match demographic");
        }
    }

    private void requireFormOfPatient(LoggedInInfo user, int formId, String formName, Integer demographicNo) {
        List<EctFormData.PatientForm> found =
                forms.getEncounterFormsbyDemographicNumber(user, demographicNo, true, true);
        if (found == null || found.stream().noneMatch(form -> form != null
                && String.valueOf(formId).equals(form.getFormId())
                && demographicNo.equals(form.demographicId)
                && formName.equals(form.getFormName()))) {
            throw new SecurityException("form does not match demographic");
        }
    }
}
