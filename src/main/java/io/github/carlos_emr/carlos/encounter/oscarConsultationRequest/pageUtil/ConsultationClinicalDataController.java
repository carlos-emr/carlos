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

import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager.IssueType;
import io.github.carlos_emr.carlos.casemgmt.service.ChartIssueAccess;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.managers.AllergyManager;
import io.github.carlos_emr.carlos.managers.PrescriptionManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.UniqueMedicationList;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.EnumUtils;
import org.apache.commons.text.WordUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.List;

/**
 * Text from the chart that a user copies into a consultation request or into the attachments of the BC antenatal
 * record: medications, allergies and the notes of one section.
 *
 * <p>Each answer is JSON with the kind of text ({@code noteType}) and the text ({@code note}), one line for each entry.
 * A missing right is refused. An empty text always means that the chart has nothing to copy, because a specialist reads
 * the request and not the chart.</p>
 */
@Controller
@RequiresSignIn("checks _con and the right for the section for the patient, and the program of the patient")
public class ConsultationClinicalDataController {
    private static final String RISK_FACTORS = "RiskFactors";

    private final SecurityInfoManager securityInfoManager;
    private final PrescriptionManager prescriptionManager;
    private final CaseManagementManager caseManagementManager;
    private final AllergyManager allergyManager;

    public ConsultationClinicalDataController(SecurityInfoManager securityInfoManager,
            PrescriptionManager prescriptionManager, CaseManagementManager caseManagementManager,
            AllergyManager allergyManager) {
        this.securityInfoManager = securityInfoManager;
        this.prescriptionManager = prescriptionManager;
        this.caseManagementManager = caseManagementManager;
        this.allergyManager = allergyManager;
    }

    /**
     * The medications that the patient takes now. The chart shows one line for each regimen; here every active row keeps
     * its written directions, which can name different places on the body.
     */
    @PostMapping("/oscarConsultationRequest/consultationClinicalDataMedications")
    public void medications(@RequestParam(required = false) String demographicNo, LoggedInInfo user,
            HttpServletResponse response) throws IOException {
        String patient = patientOfConsultation(demographicNo, user);
        requireMedicationList(user, patient);
        write(response, "Medications", medicationText(prescriptionManager.getActiveMedications(user, patient)));
    }

    /**
     * The long-term medications. They are chosen among the long-term rows only: a drug that was prescribed again leaves
     * its earlier row in place, and a newer row without the mark must not hide it.
     */
    @PostMapping("/oscarConsultationRequest/consultationClinicalDataLongTermMedications")
    public void longTermMedications(@RequestParam(required = false) String demographicNo, LoggedInInfo user,
            HttpServletResponse response) throws IOException {
        String patient = patientOfConsultation(demographicNo, user);
        requireMedicationList(user, patient);
        write(response, "LongTermMedications",
                medicationText(prescriptionManager.getLongTermDrugs(user, Integer.valueOf(patient))));
    }

    @PostMapping("/oscarConsultationRequest/consultationClinicalDataAllergies")
    public void allergies(@RequestParam(required = false) String demographicNo, LoggedInInfo user,
            HttpServletResponse response) throws IOException {
        String patient = patientOfConsultation(demographicNo, user);
        PatientRecordAccess.require(securityInfoManager, user, patient, "_allergy", "r");
        requireProgram(user, patient);

        StringBuilder text = new StringBuilder();
        for (Allergy allergy : allergyManager.getActiveAllergies(user, Integer.valueOf(patient))) {
            if (allergy.getDescription() != null) {
                text.append(WordUtils.capitalizeFully(allergy.getDescription()));
            }
            if (allergy.getReaction() != null) {
                text.append(" Reaction: ").append(allergy.getReaction().replace('\n', ' ').replace('\r', ' '));
            }
            text.append('\n');
        }
        write(response, "Allergies", text.toString());
    }

    /** The risk factors of the patient. Unlike {@link #issueNote}, the name in the answer is the code of the issue. */
    @PostMapping("/oscarConsultationRequest/consultationClinicalDataRiskFactors")
    public void riskFactors(@RequestParam(required = false) String demographicNo, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        String patient = patientOfConsultation(demographicNo, user);
        requireChart(user, patient);
        write(response, RISK_FACTORS,
                notesOf(caseManagementManager.getIssueByCode(RISK_FACTORS), patient, user, request));
    }

    /** The notes of one section of the chart, for example the social history. */
    @PostMapping("/oscarConsultationRequest/consultationClinicalDataIssueNote")
    public void issueNote(@RequestParam(required = false) String demographicNo,
            @RequestParam(required = false) String issueType, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        String patient = patientOfConsultation(demographicNo, user);
        IssueType section = EnumUtils.getEnumIgnoreCase(IssueType.class, issueType);
        if (section == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        requireChart(user, patient);
        write(response, section.name(), notesOf(caseManagementManager.getIssueByCode(section), patient, user, request));
    }

    /** A user without any right for consultations is refused before an unreadable number is. */
    private String patientOfConsultation(String demographicNo, LoggedInInfo user) {
        String patient = PatientRecordAccess.canonicalizePositiveDemographicNo(demographicNo);
        if (patient == null) {
            if (!securityInfoManager.hasPrivilege(user, "_con", SecurityInfoManager.READ, (String) null)) {
                throw new SecurityException("missing required sec object (_con)");
            }
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        PatientRecordAccess.require(securityInfoManager, user, patient, "_con", "r");
        return patient;
    }

    private void requireMedicationList(LoggedInInfo user, String patient) {
        PatientRecordAccess.require(securityInfoManager, user, patient, "_rx", "r");
        requireProgram(user, patient);
        PatientRecordAccess.require(securityInfoManager, user, patient, "_demographic", "r");
        if (!securityInfoManager.hasPrivilege(user, "_demographic", SecurityInfoManager.READ, (String) null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
    }

    private void requireChart(LoggedInInfo user, String patient) {
        PatientRecordAccess.require(securityInfoManager, user, patient, "_eChart", "r");
        PatientRecordAccess.require(securityInfoManager, user, patient, "_casemgmt.notes", "r");
        requireProgram(user, patient);
    }

    private void requireProgram(LoggedInInfo user, String patient) {
        if (!caseManagementManager.isClientInProgramDomain(user.getLoggedInProviderNo(), patient)) {
            throw new SecurityException("Patient program domain access denied");
        }
    }

    /**
     * The visible notes of a section. A note that the chart shows can still be locked, and then it may not be copied.
     *
     * @param issue {@code null} if this database has no such section, as in one without the CAISI data
     */
    private String notesOf(Issue issue, String patient, LoggedInInfo user, HttpServletRequest request) {
        if (issue == null) {
            return "";
        }
        if (issue.getCode() == null
                || !ChartIssueAccess.canReadIssueCode(securityInfoManager, user, patient, issue.getCode())) {
            throw new SecurityException("Clinical section access denied");
        }
        List<CaseManagementNote> notes = caseManagementManager.filterNotes(user, user.getLoggedInProviderNo(),
                caseManagementManager.getActiveNotes(user, patient, new String[]{String.valueOf(issue.getId())}),
                ChartProgramContext.resolveForPatient(request, Integer.parseInt(patient)));
        StringBuilder text = new StringBuilder();
        for (CaseManagementNote note : notes) {
            if (!note.isLocked() && !note.isArchived()) {
                text.append(note.getNote()).append('\n');
            }
        }
        return text.toString();
    }

    /** @param medications {@code null} if the patient may not be read */
    private static String medicationText(List<Drug> medications) {
        if (medications == null) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        return currentMedicationText(medications);
    }

    /** Different written directions of one drug stay apart. */
    static String currentMedicationText(List<Drug> medications) {
        StringBuilder text = new StringBuilder();
        for (String line : UniqueMedicationList.currentImportLines(medications)) {
            text.append(line).append('\n');
        }
        return text.toString();
    }

    private static void write(HttpServletResponse response, String noteType, String note) throws IOException {
        JsonResponseWriter.write(response, new ClinicalText(noteType, note));
    }

    private record ClinicalText(String noteType, String note) {
    }
}
