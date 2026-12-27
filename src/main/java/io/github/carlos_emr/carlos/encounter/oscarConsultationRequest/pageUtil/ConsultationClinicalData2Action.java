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
import io.github.carlos_emr.carlos.casemgmt.web.CaseManagementView2Action;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

public class ConsultationClinicalData2Action extends ActionSupport {
    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();


    private static Logger logger = MiscUtils.getLogger();
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
    private PrescriptionManager prescriptionManager = SpringUtils.getBean(PrescriptionManager.class);
    private CaseManagementManager caseManagementManager = SpringUtils.getBean(CaseManagementManager.class);
    private AllergyManager allergyManager = SpringUtils.getBean(AllergyManager.class);

    public ConsultationClinicalData2Action() {
        // Default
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

    private List<CaseManagementNote> visibleNotes(LoggedInInfo login, String patient, Issue issue) {
        if (issue.getCode() == null
                || !CaseManagementView2Action.canReadIssueCode(securityInfoManager, login, patient, issue.getCode())) {
            throw new SecurityException("Clinical section access denied");
        }
        String program = ChartProgramContext.resolveForPatient(request, Integer.parseInt(patient));
        List<CaseManagementNote> notes = caseManagementManager.getActiveNotes(login, patient,
                new String[]{String.valueOf(issue.getId())});
        return caseManagementManager.filterNotes(login, login.getLoggedInProviderNo(), notes, program);
    }

    private static final ObjectMapper objectMapper = new ObjectMapper();

    public String execute() {
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        String patient = PatientRecordAccess.canonicalizePositiveDemographicNo(request.getParameter("demographicNo"));
        if (patient == null) {
            if (login == null || !securityInfoManager.hasPrivilege(login, "_con", "r", (String) null)) {
                throw new SecurityException("missing required sec object (_con)");
            }
            logger.warn("Invalid consultation patient identifier");
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        PatientRecordAccess.require(securityInfoManager, login, patient, "_con", "r");
        String method = request.getParameter("method");
        if ("fetchLongTermMedications".equals(method)) {
            return fetchLongTermMedications();
        } else if ("fetchAllergies".equals(method)) {
            return fetchAllergies();
        } else if ("fetchRiskFactors".equals(method)) {
            return fetchRiskFactors();
        } else if ("fetchIssueNote".equals(method)) {
            return fetchIssueNote();
        }
        return fetchMedications();
    }

    @SuppressWarnings("unused")
    private String fetchMedications() {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String demographicNo = request.getParameter("demographicNo");

        PatientRecordAccess.require(securityInfoManager, loggedInInfo, demographicNo, "_rx", "r");
        requireProgram(loggedInInfo, demographicNo);
        List<Drug> medications = prescriptionManager.getActiveMedications(loggedInInfo, demographicNo);

        if (medications != null) {
            medicationToJson(response, medications, "Medications");
        }

        return null;
    }

    @SuppressWarnings("unused")
    private String fetchLongTermMedications() {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String demographicNo = request.getParameter("demographicNo");
        if (demographicNo == null || demographicNo.isBlank()) {
            logger.warn("fetchLongTermMedications called without demographicNo");
            return null;
        }
        int demoId;
        try {
            demoId = Integer.parseInt(demographicNo);
        } catch (NumberFormatException e) {
            logger.warn("fetchLongTermMedications: invalid demographicNo");
            return null;
        }
        PatientRecordAccess.require(securityInfoManager, loggedInInfo, demographicNo, "_rx", "r");
        requireProgram(loggedInInfo, demographicNo);
        List<Drug> medications = prescriptionManager.getLongTermDrugs(loggedInInfo, demoId);

        if (medications != null) {
            medicationToJson(response, medications, "LongTermMedications");
        }

        return null;
    }

    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    @SuppressWarnings("unused")
    private String fetchAllergies() {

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
    private String fetchRiskFactors() {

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
        List<CaseManagementNote> riskFactors = visibleNotes(loggedInInfo, demographicNo, issue);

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
    private String fetchIssueNote() {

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

        List<CaseManagementNote> issueNoteList = visibleNotes(loggedInInfo, demographicNo, issue);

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

    /** Use the same medication selection as the initial consultation form. */
    static String currentMedicationText(List<Drug> medications) {
        StringBuilder text = new StringBuilder();
        // A renewal without display text must not displace a usable copy of the same regimen.
        List<Drug> printable = medications.stream().filter(drug -> drug.getSpecial() != null).toList();
        for (Drug medication : UniqueMedicationList.select(printable)) {
            if (!UniqueMedicationList.isActive(medication)) continue;
            String prescription = medication.getSpecial().replace('\n', ' ').replace('\r', ' ');
            text.append(WordUtils.capitalizeFully(prescription)).append('\n');
        }
        return text.toString();
    }

    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    private void medicationToJson(HttpServletResponse response, List<Drug> medications, String notetype) {

        ObjectNode json = objectMapper.createObjectNode();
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
