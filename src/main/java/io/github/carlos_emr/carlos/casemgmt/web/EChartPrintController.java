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
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.print.OscarChartPrinter;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.ChartIssueAccess;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.CdsLegacyProjectionException;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.prevention.PreventionDateService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.openpdf.text.DocumentException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.server.ResponseStatusException;

/**
 * Prints the whole chart of a patient as a PDF: master record, appointments, the cumulative patient profile,
 * allergies, prescriptions, preventions, ticklers, disease registry, issues and clinical notes.
 *
 * <p>It needs the right to read the demographic, the chart and the notes of the patient. The other sections are left
 * out for a user who may not read them.
 *
 * @see OscarChartPrinter
 * @see io.github.carlos_emr.carlos.casemgmt.service.CaseManagementPrintPdf
 * @since 2011-08-16
 */
@Controller
public class EChartPrintController {

    /** The sections of the cumulative patient profile in the order of the print, with the code of their issue. */
    private enum ProfileSection {
        SOCIAL_HISTORY("Social History", "SocHistory"),
        MEDICAL_HISTORY("Medical History", "MedHistory"),
        ONGOING_CONCERNS("Ongoing Concerns", "Concerns"),
        REMINDERS("Reminders", "Reminders"),
        FAMILY_HISTORY("Family History", "FamHistory"),
        RISK_FACTORS("Risk Factors", "RiskFactors"),
        OTHER_MEDICATIONS("Other Medications", "OMeds");

        private final String title;
        private final String issueCode;

        ProfileSection(String title, String issueCode) {
            this.title = title;
            this.issueCode = issueCode;
        }
    }

    private final CaseManagementNoteDAO caseManagementNoteDao;
    private final AllergyDao allergyDao;
    private final SecurityInfoManager securityInfoManager;
    private final CaseManagementManager caseManagementManager;
    private final CdsLegacyProjectionService cdsLegacyProjectionService;
    private final DemographicDao demographicDao;
    private final CaseManagementIssueDAO caseManagementIssueDAO;
    private final ProviderDao providerDao;
    private final DemographicCustDao demographicCustDao;
    private final OscarAppointmentDao appointmentDao;
    private final PreventionDao preventionDao;
    private final DemographicExtDao demographicExtDao;
    private final TicklerManager ticklerManager;
    private final DxresearchDAO dxresearchDao;
    private final IssueDAO issueDao;
    private final ObjectProvider<PreventionDateService> preventionDates;
    private final ObjectProvider<CdsTemporalReadService> cdsTemporalReads;

    public EChartPrintController(@Qualifier("caseManagementNoteDAO") CaseManagementNoteDAO caseManagementNoteDao,
            @Qualifier("allergyDao") AllergyDao allergyDao, SecurityInfoManager securityInfoManager,
            CaseManagementManager caseManagementManager, CdsLegacyProjectionService cdsLegacyProjectionService,
            DemographicDao demographicDao,
            @Qualifier("caseManagementIssueDAO") CaseManagementIssueDAO caseManagementIssueDAO,
            ProviderDao providerDao, DemographicCustDao demographicCustDao, OscarAppointmentDao appointmentDao,
            PreventionDao preventionDao, DemographicExtDao demographicExtDao, TicklerManager ticklerManager,
            DxresearchDAO dxresearchDao, IssueDAO issueDao,
            ObjectProvider<PreventionDateService> preventionDates,
            ObjectProvider<CdsTemporalReadService> cdsTemporalReads) {
        this.caseManagementNoteDao = caseManagementNoteDao;
        this.allergyDao = allergyDao;
        this.securityInfoManager = securityInfoManager;
        this.caseManagementManager = caseManagementManager;
        this.cdsLegacyProjectionService = cdsLegacyProjectionService;
        this.demographicDao = demographicDao;
        this.caseManagementIssueDAO = caseManagementIssueDAO;
        this.providerDao = providerDao;
        this.demographicCustDao = demographicCustDao;
        this.appointmentDao = appointmentDao;
        this.preventionDao = preventionDao;
        this.demographicExtDao = demographicExtDao;
        this.ticklerManager = ticklerManager;
        this.dxresearchDao = dxresearchDao;
        this.issueDao = issueDao;
        this.preventionDates = preventionDates;
        this.cdsTemporalReads = cdsTemporalReads;
    }

    /** Sends nothing before the print is complete and entered in the log. */
    @GetOrPostMapping("/OscarChartPrint")
    @RequiresSignIn("checks _demographic, _eChart, _casemgmt.notes, _allergy, _rx, _prevention, _tickler, _dxresearch and _casemgmt.issues, for the patient when the request names one")
    public void print(HttpServletRequest request, LoggedInInfo user, HttpServletResponse response)
            throws IOException, DocumentException {
        String demographicNo = EncounterPatientContext.requireDemographicNo(request);
        String program = ChartProgramContext.resolveForPrint(request, user);
        PatientRecordAccess.require(securityInfoManager, user, demographicNo, "_demographic", SecurityInfoManager.READ);
        PatientRecordAccess.require(securityInfoManager, user, demographicNo, "_eChart", SecurityInfoManager.READ);
        PatientRecordAccess.require(securityInfoManager, user, demographicNo, "_casemgmt.notes", SecurityInfoManager.READ);
        if (!caseManagementManager.isClientInProgramDomain(user.getLoggedInProviderNo(), demographicNo)) {
            throw new SecurityException("Patient program domain access denied");
        }
        int patient = Integer.parseInt(demographicNo);
        try {
            cdsLegacyProjectionService.requireWholeChartSupported(patient);
        } catch (CdsLegacyProjectionException unsupported) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            response.setContentType("text/plain;charset=UTF-8");
            // A fixed text for the user, without anything of the record.
            response.getWriter().write(unsupported.getMessage());
            return;
        }
        Demographic demographic = demographicDao.getClientByDemographicNo(patient);
        if (demographic == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }

        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        try (OscarChartPrinter printer = new OscarChartPrinter(request, pdf, new OscarChartPrinter.Collaborators(
                providerDao, demographicCustDao, demographicDao, appointmentDao, preventionDao,
                demographicExtDao, ticklerManager, dxresearchDao, issueDao,
                () -> preventionDates == null ? null : preventionDates.getObject(),
                () -> cdsTemporalReads == null ? null : cdsTemporalReads.getObject()))) {
            printChart(printer, demographic, user, program);
        }
        LogAction.addLogSynchronous(user, "print echart", demographicNo);
        response.setContentType("application/pdf");
        response.setHeader("Content-Disposition", "attachment; filename=\"" + patient + ".pdf\"");
        pdf.writeTo(response.getOutputStream());
    }

    private void printChart(OscarChartPrinter printer, Demographic demographic, LoggedInInfo user, String program)
            throws DocumentException {
        int patient = demographic.getDemographicNo();
        String demographicNo = String.valueOf(patient);
        printer.setDemographic(demographic);
        printer.setNewPage(true);
        printer.printDocHeaderFooter();

        printer.printMasterRecord();
        printer.setNewPage(true);
        printer.printAppointmentHistory();
        printer.setNewPage(true);

        for (ProfileSection section : ProfileSection.values()) {
            printProfileSection(printer, section, patient, user, program);
        }
        printer.setNewPage(true);

        if (mayRead(user, "_allergy", demographicNo)) {
            List<Allergy> allergies = allergyDao.findAllergies(patient);
            if (!allergies.isEmpty()) {
                printer.printAllergies(allergies);
            }
        }
        if (mayRead(user, "_rx", demographicNo)) {
            printer.printRx(demographicNo);
        }
        if (mayRead(user, "_prevention", demographicNo)) {
            printer.printPreventions();
        }
        if (mayRead(user, "_tickler", demographicNo)) {
            printer.printTicklers(user);
        }
        if (mayRead(user, "_dxresearch", demographicNo)) {
            printer.printDiseaseRegistry();
        }
        if (mayRead(user, "_casemgmt.issues", demographicNo)) {
            printer.printCurrentIssues(readableIssues(user, demographicNo, program));
        }
        List<CaseManagementNote> notes = readableNotes(user, caseManagementNoteDao.getMostRecentNotes(patient), program)
                .stream().filter(note -> !isPartOfTheProfile(note)).toList();
        if (!notes.isEmpty()) {
            printer.printNotes(notes, true);
        }
    }

    private boolean mayRead(LoggedInInfo user, String object, String demographicNo) {
        return securityInfoManager.hasPrivilege(user, object, SecurityInfoManager.READ, demographicNo);
    }

    private void printProfileSection(OscarChartPrinter printer, ProfileSection section, int patient, LoggedInInfo user,
                                     String program) throws DocumentException {
        if (!ChartIssueAccess.canReadIssueCode(securityInfoManager, user, String.valueOf(patient), section.issueCode)) {
            return;
        }
        List<CaseManagementNote> notes = readableNotes(user, caseManagementNoteDao
                .findNotesByDemographicAndIssueCode(patient, new String[]{section.issueCode}), program);
        if (!notes.isEmpty()) {
            printer.printCPPItem(section.title, notes);
            printer.printBlankLine();
        }
    }

    private List<CaseManagementIssue> readableIssues(LoggedInInfo user, String demographicNo, String program) {
        return caseManagementManager.filterIssues(user, user.getLoggedInProviderNo(),
                        caseManagementIssueDAO.getIssuesByDemographic(demographicNo), program).stream()
                .filter(item -> item.getIssue() != null && item.getIssue().getCode() != null
                        && ChartIssueAccess.canReadIssueCode(securityInfoManager, user, demographicNo, item.getIssue().getCode()))
                .toList();
    }

    /** Apply the originating chart's role/facility policy without restricting legitimate shared-program notes. */
    private List<CaseManagementNote> readableNotes(LoggedInInfo user, Collection<CaseManagementNote> notes, String program) {
        return caseManagementManager.filterNotes(user, user.getLoggedInProviderNo(), notes, program);
    }

    /** The profile has sections of its own, so its notes are not printed among the clinical ones again. */
    private static boolean isPartOfTheProfile(CaseManagementNote note) {
        return note.getIssues().stream().map(CaseManagementIssue::getIssue).filter(Objects::nonNull).map(Issue::getCode)
                .anyMatch(code -> Stream.of(ProfileSection.values()).anyMatch(section -> section.issueCode.equals(code)));
    }
}
