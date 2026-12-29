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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.io.IOException;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.text.WordUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager.IssueType;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.managers.AllergyManager;
import io.github.carlos_emr.carlos.managers.PrescriptionManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.UniqueMedicationList;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.web.CaseManagementViewController;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;


@PageController
public class ConsultationClinicalDataController extends PageSupport {
    private static Logger logger = MiscUtils.getLogger();
    private final SecurityInfoManager securityInfoManager;
    private final PrescriptionManager prescriptionManager;
    private final CaseManagementManager caseManagementManager;
    private final AllergyManager allergyManager;

    public ConsultationClinicalDataController(SecurityInfoManager securityInfoManager,
            PrescriptionManager prescriptionManager, CaseManagementManager caseManagementManager,
            AllergyManager allergyManager) {
        // Default
        this.securityInfoManager = securityInfoManager;
        this.prescriptionManager = prescriptionManager;
        this.caseManagementManager = caseManagementManager;
        this.allergyManager = allergyManager;
    }

    
    private void requireChart(LoggedInInfo login, String patient) {
        PatientRecordAccess.require(securityInfoManager, login, patient, "_eChart", "r");
        PatientRecordAccess.require(securityInfoManager, login, patient, "_casemgmt.notes", "r");
        requireProgram(login, patient);
    }

    private void requireProgram(LoggedInInfo login, String patient) {
        String provider = login.getLoggedInProviderNo();
        if (!caseManagementManager.isClientInProgramDomain(provider, patient)) {
            throw new SecurityException("Patient program domain access denied");
        }
    }

    private List<CaseManagementNote> visibleNotes(HttpServletRequest request,
            LoggedInInfo login, String patient, Issue issue) {
        if (issue.getCode() == null
                || !CaseManagementViewController.canReadIssueCode(securityInfoManager, login, patient, issue.getCode())) {
            throw new SecurityException("Clinical section access denied");
        }
        String program = ChartProgramContext.resolveForPatient(request, Integer.parseInt(patient));
        List<CaseManagementNote> notes = caseManagementManager.getActiveNotes(login, patient,
                new String[]{String.valueOf(issue.getId())});
        // A chart-visible note may still be locked against copying into another clinical document.
        return caseManagementManager.filterNotes(login, login.getLoggedInProviderNo(), notes, program).stream()
                .filter(note -> !note.isLocked() && !note.isArchived())
                .toList();
    }

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @GetOrPostMapping("/oscarConsultationRequest/consultationClinicalData")
    @RequiresSignIn("checks _con, _rx, _demographic, _allergy, _eChart and _casemgmt.notes, for the patient when the request names one")
    public String execute(HttpServletRequest request, HttpServletResponse response) {
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        String patient = PatientRecordAccess.canonicalizePositiveDemographicNo(request.getParameter("demographicNo"));
        if (patient == null) {
            if (!securityInfoManager.hasPrivilege(login, "_con", "r", (String) null)) {
                throw new SecurityException("missing required sec object (_con)");
            }
            logger.warn("Invalid consultation patient identifier");
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        PatientRecordAccess.require(securityInfoManager, login, patient, "_con", "r");
        String method = request.getParameter("method");
        if ("fetchLongTermMedications".equals(method)) {
            return fetchLongTermMedications(request, response);
        } else if ("fetchAllergies".equals(method)) {
            return fetchAllergies(request, response);
        } else if ("fetchRiskFactors".equals(method)) {
            return fetchRiskFactors(request, response);
        } else if ("fetchIssueNote".equals(method)) {
            return fetchIssueNote(request, response);
        }
        return fetchMedications(request, response);
    }

    @SuppressWarnings("unused")
    private String fetchMedications(HttpServletRequest request, HttpServletResponse response) {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String demographicNo = request.getParameter("demographicNo");

        PatientRecordAccess.require(securityInfoManager, loggedInInfo, demographicNo, "_rx", "r");
        requireProgram(loggedInInfo, demographicNo);
        requireMedicationList(loggedInInfo, demographicNo);
        // The chart summary groups by structured regimen. An explicit import also needs the
        // written directions of each active row, which can specify different application sites.
        medicationToJson(response, prescriptionManager.getActiveMedications(loggedInInfo, demographicNo), "Medications");

        return null;
    }

    @SuppressWarnings("unused")
    private String fetchLongTermMedications(HttpServletRequest request, HttpServletResponse response) {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String demographicNo = request.getParameter("demographicNo");
        if (demographicNo == null || demographicNo.isBlank()) {
            logger.warn("fetchLongTermMedications called without demographicNo");
            return null;
        }
        PatientRecordAccess.require(securityInfoManager, loggedInInfo, demographicNo, "_rx", "r");
        requireProgram(loggedInInfo, demographicNo);
        requireMedicationList(loggedInInfo, demographicNo);
        // Chosen among the long-term rows only: a drug prescribed again by searching for it leaves the
        // earlier row in place, and a newer row without the flag must not hide it.
        List<Drug> longTerm = prescriptionManager.getLongTermDrugs(loggedInInfo, Integer.valueOf(demographicNo));
        medicationToJson(response, longTerm, "LongTermMedications");

        return null;
    }

    /** Both imports must refuse a missing read privilege instead of showing an empty medication list. */
    private void requireMedicationList(LoggedInInfo login, String patient) {
        PatientRecordAccess.require(securityInfoManager, login, patient, "_demographic", "r");
        if (!securityInfoManager.hasPrivilege(login, "_demographic", "r", (String) null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
    }

    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    @SuppressWarnings("unused")
    private String fetchAllergies(HttpServletRequest request, HttpServletResponse response) {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String demographicNo = request.getParameter("demographicNo");
        PatientRecordAccess.require(securityInfoManager, loggedInInfo, demographicNo, "_allergy", "r");
        requireProgram(loggedInInfo, demographicNo);

        if (demographicNo == null || demographicNo.isBlank()) {
            logger.warn("fetchAllergies called without demographicNo");
            return null;
        }
        int demoId;
        try {
            demoId = Integer.parseInt(demographicNo);
        } catch (NumberFormatException e) {
            logger.warn("fetchAllergies: invalid demographicNo");
            return null;
        }
        List<Allergy> allergies = allergyManager.getActiveAllergies(loggedInInfo, demoId);

        ObjectNode json = objectMapper.createObjectNode();
        json.put("noteType", "Allergies");
        StringBuilder stringBuilder = new StringBuilder();
        String allergin = null;
        String reaction = null;

        for (Allergy allergy : allergies) {

            allergin = allergy.getDescription();
            reaction = allergy.getReaction();

            if (allergin != null) {
                stringBuilder.append(WordUtils.capitalizeFully(allergin));
            }

            if (reaction != null) {
                reaction = reaction.replace("\n", " ").replace("\r", " ");
                stringBuilder.append(" Reaction: ");
                stringBuilder.append(reaction);
            }

            stringBuilder.append("\n");
        }

        json.put("note", stringBuilder.toString());

        response.setContentType("application/json");

        try {
            response.getWriter().write(json.toString());
        } catch (IOException e) {
            logger.error("Authentication error: ", e);
        }

        return null;
    }

    @Deprecated
    @SuppressWarnings("unused")
    /**
     * @Deprecated Use the FetchIssueNote method with a RiskFactor issueType parameter
     * @param mapping
     * @param form
     * @param request
     * @param response
     * @return
     */
    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    private String fetchRiskFactors(HttpServletRequest request, HttpServletResponse response) {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String demographicNo = request.getParameter("demographicNo");
        String noteType = "RiskFactors";

        requireChart(loggedInInfo, demographicNo);
        Issue issue = caseManagementManager.getIssueByCode(noteType);
        if (issue == null) {
            ObjectNode emptyJson = objectMapper.createObjectNode();
            emptyJson.put("noteType", noteType);
            emptyJson.put("note", "");
            response.setContentType("application/json");
            try {
                response.getWriter().write(emptyJson.toString());
            } catch (IOException e) {
                logger.error("Error writing empty response for missing issue code: ", e);
            }
            return null;
        }
        List<CaseManagementNote> riskFactors = visibleNotes(request, loggedInInfo, demographicNo, issue);

        ObjectNode json = objectMapper.createObjectNode();
        json.put("noteType", noteType);
        StringBuilder stringBuilder = new StringBuilder();

        if (riskFactors != null) {
            for (CaseManagementNote riskFactor : riskFactors) {
                stringBuilder.append(riskFactor.getNote());
                stringBuilder.append("\n");
            }
        }

        json.put("note", stringBuilder.toString());

        response.setContentType("application/json");
        try {
            response.getWriter().write(json.toString());
        } catch (IOException e) {
            logger.error("Authentication error: ", e);
        }

        return null;
    }

    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    @SuppressWarnings("unused")
    private String fetchIssueNote(HttpServletRequest request, HttpServletResponse response) {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String issueType = request.getParameter("issueType");
        String demographicNo = request.getParameter("demographicNo");
        if (issueType == null || issueType.isBlank()) {
            logger.warn("fetchIssueNote called without issueType");
            return null;
        }
        IssueType issueTypeEnum;
        try {
            issueTypeEnum = IssueType.valueOf(issueType.toUpperCase());
        } catch (IllegalArgumentException e) {
            logger.warn("fetchIssueNote: unrecognised issueType");
            return null;
        }
        requireChart(loggedInInfo, demographicNo);
        Issue issue = caseManagementManager.getIssueByCode(issueTypeEnum);

        if (issue == null) {
            // Issue code not seeded in this database (e.g. FamHistory requires CAISI data).
            // Return empty note so the client doesn't receive a 500 error.
            ObjectNode emptyJson = objectMapper.createObjectNode();
            emptyJson.put("noteType", issueTypeEnum.name());
            emptyJson.put("note", "");
            response.setContentType("application/json");
            try {
                response.getWriter().write(emptyJson.toString());
            } catch (IOException e) {
                logger.error("Error writing empty response for missing issue code: ", e);
            }
            return null;
        }

        List<CaseManagementNote> issueNoteList = visibleNotes(request, loggedInInfo, demographicNo, issue);

        ObjectNode json = objectMapper.createObjectNode();
        json.put("noteType", issueTypeEnum.name());
        StringBuilder stringBuilder = new StringBuilder();

        if (issueNoteList != null) {
            for (CaseManagementNote issueNote : issueNoteList) {
                stringBuilder.append(issueNote.getNote());
                stringBuilder.append("\n");
            }
        }

        json.put("note", stringBuilder.toString());

        response.setContentType("application/json");
        try {
            response.getWriter().write(json.toString());
        } catch (IOException e) {
            logger.error("Authentication error: ", e);
        }

        return null;
    }

    /** Preserve distinct written directions (including application sites) on explicit chart imports. */
    static String currentMedicationText(List<Drug> medications) {
        StringBuilder text = new StringBuilder();
        for (String line : UniqueMedicationList.currentImportLines(medications)) text.append(line).append('\n');
        return text.toString();
    }

    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    private void medicationToJson(HttpServletResponse response, List<Drug> medications, String notetype) {

        ObjectNode json = objectMapper.createObjectNode();
        if (medications == null) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        json.put("noteType", notetype);
        json.put("note", currentMedicationText(medications));

        response.setContentType("application/json");
        try {
            response.getWriter().write(json.toString());
        } catch (IOException e) {
            logger.error("Authentication error: ", e);
        }
    }

}
