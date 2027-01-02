/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications made by CARLOS Contributors in 2026: render native medication precision.
 */

package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.common.ChartSessionKeys;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementCPP;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.ClientImage;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.ClientImageManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.CustomFilter;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.model.security.Secrole;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService;
import io.github.carlos_emr.carlos.encounter.display.EchartCalculatorResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartHeaderViewModelAssembler;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SelectedRoleAccess;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.services.security.RolesManager;
import io.github.carlos_emr.carlos.util.LabelValueBean;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Shows the chart of a patient, and does what the tabs of the older layout offer: they save the history, print it,
 * search the notes and add a diagnosis to the disease registry.
 *
 * <p>The patient is the one that the request names. The session holds no current patient, no messages of a patient and
 * no rights for a patient, because another chart window of the same login would replace them (issue #4673).</p>
 */
@Controller
public class CaseManagementViewController {
    private static final Logger logger = MiscUtils.getLogger();

    private static final String NEW_CHART = "casemgmt/newEncounterLayout";
    private static final String TABBED_CHART = "casemgmt/encounterLayout";
    private static final String NOTES_PART = "casemgmt/ChartNotes";
    private static final String NOTES_PART_REQUESTED = "ajaxView";
    private static final String OUTSIDE_PROGRAMS = "casemgmt/domain-error";
    private static final String SESSION_EXPIRED = "casemgmt/expired";
    private static final String USER_ROLE = "userrole";

    private final DemographicDao demographicDao;
    private final DemographicManager demographicManager;
    private final TicklerManager ticklerManager;
    private final CaseManagementManager caseManagementMgr;
    private final ClientImageManager clientImageMgr;
    private final ProgramManager programMgr;
    private final RolesManager roleMgr;
    private final SecurityInfoManager securityInfoManager;
    private final SelectedRoleAccess selectedRoles;
    private final CaseManagementIssueListLoader issueList;
    private final ProgressNoteListLoader progressNotes;
    private final ClientHistoryPersister clientHistories;
    private final CdsTemporalReadService cdsTemporalReadService;
    private final ClassicChartViewModelAssembler classicChartAssembler;
    private final UserPropertyDAO userPropertyDao;
    private final SystemPreferencesDao systemPreferencesDao;
    private final ProgramManager2 programManager2;
    private final EchartDisplayPreferenceResolver displayPreferences;
    private final EchartHeaderViewModelAssembler headerAssembler;
    private final EchartCalculatorResolver calculatorResolver;

    @SuppressWarnings("java:S107") // Each part of the chart comes from a service of its own.
    public CaseManagementViewController(DemographicDao demographicDao, DemographicManager demographicManager,
            TicklerManager ticklerManager, CaseManagementManager caseManagementMgr, ClientImageManager clientImageMgr,
            ProgramManager programMgr, RolesManager roleMgr, SecurityInfoManager securityInfoManager,
            SelectedRoleAccess selectedRoles, CaseManagementIssueListLoader issueList, ProgressNoteListLoader progressNotes,
            ClientHistoryPersister clientHistories, CdsTemporalReadService cdsTemporalReadService,
            ClassicChartViewModelAssembler classicChartAssembler, UserPropertyDAO userPropertyDao,
            SystemPreferencesDao systemPreferencesDao, ProgramManager2 programManager2,
            EchartDisplayPreferenceResolver displayPreferences, EchartHeaderViewModelAssembler headerAssembler,
            EchartCalculatorResolver calculatorResolver) {
        this.demographicDao = demographicDao;
        this.demographicManager = demographicManager;
        this.ticklerManager = ticklerManager;
        this.caseManagementMgr = caseManagementMgr;
        this.clientImageMgr = clientImageMgr;
        this.programMgr = programMgr;
        this.roleMgr = roleMgr;
        this.securityInfoManager = securityInfoManager;
        this.selectedRoles = selectedRoles;
        this.issueList = issueList;
        this.progressNotes = progressNotes;
        this.clientHistories = clientHistories;
        this.cdsTemporalReadService = cdsTemporalReadService;
        this.classicChartAssembler = classicChartAssembler;
        this.userPropertyDao = userPropertyDao;
        this.systemPreferencesDao = systemPreferencesDao;
        this.programManager2 = programManager2;
        this.displayPreferences = displayPreferences;
        this.headerAssembler = headerAssembler;
        this.calculatorResolver = calculatorResolver;
    }

    /** Shows the chart, or only its notes for the page that shows it already. A saved note is answered with it as well. */
    @GetOrPostMapping(value = "/CaseManagementView", params = "!method")
    @RequiresSignIn("asks for _eChart and _casemgmt.notes for the patient")
    public String view(@ModelAttribute ChartViewForm chosen, LoggedInInfo user, Model model, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        return showChart(chosen, user, model, request, response);
    }

    @PostMapping("/CaseManagementViewClientHistorySave")
    @RequiresSignIn("asks for write access to _eChart and _casemgmt.notes for the patient")
    public String saveClientHistory(@ModelAttribute ClientHistoryForm history, @ModelAttribute ChartViewForm chosen,
            LoggedInInfo user, Model model, HttpServletRequest request, HttpServletResponse response) throws IOException {
        String patient = EncounterPatientContext.requireDemographicNo(request);
        PatientRecordAccess.require(securityInfoManager, user, patient, "_eChart", SecurityInfoManager.WRITE);
        PatientRecordAccess.require(securityInfoManager, user, patient, "_casemgmt.notes", SecurityInfoManager.WRITE);
        clientHistories.save(patient, user.getLoggedInProviderNo(), history);
        return showChart(chosen, user, model, request, response);
    }

    /** Shows the saved history as a page to print. What the form holds and has not saved is not on it. */
    @PostMapping("/CaseManagementViewClientHistoryPrintPreview")
    @RequiresSignIn("asks for _eChart and _casemgmt.notes for the patient")
    public String previewClientHistory(LoggedInInfo user, Model model, HttpServletRequest request) {
        if (request.getSession().getAttribute(USER_ROLE) == null) {
            return SESSION_EXPIRED;
        }
        String patient = requireReadableChart(user, request);
        if (!caseManagementMgr.isClientInProgramDomain(user.getLoggedInProviderNo(), patient)) {
            return OUTSIDE_PROGRAMS;
        }
        Demographic client = demographicDao.getClientByDemographicNo(Integer.valueOf(patient));
        addPatient(model, client);
        CaseManagementCPP cpp = clientHistory(patient);
        model.addAttribute("cpp", cpp);
        model.addAttribute("history", classicChartAssembler.buildHistoryData(cpp));
        return "casemgmt/client_history_printPreview";
    }

    /** Searches the patient's notes and shows what it found on the tab of the search. */
    @PostMapping("/CaseManagementViewSearch")
    @RequiresSignIn("asks for _eChart and _casemgmt.notes for the patient")
    public String search(@ModelAttribute ChartNoteSearchForm wanted, @ModelAttribute ChartViewForm chosen, LoggedInInfo user,
            Model model, HttpServletRequest request, HttpServletResponse response) throws IOException {
        String program = ChartProgramContext.resolve(request);
        String patient = requireReadableChart(user, request);
        if (!caseManagementMgr.isClientInProgramDomain(user.getLoggedInProviderNo(), patient)) {
            throw new SecurityException("Patient program domain access denied");
        }
        List<CaseManagementNote> found = caseManagementMgr.search(wanted.criteria(patient, choosesNotesByRole()));
        List<CaseManagementNote> readable = new ArrayList<>(
                caseManagementMgr.filterNotes(user, user.getLoggedInProviderNo(), found, program));
        Comparator<CaseManagementNote> order = searchOrder(chosen.note_sort());
        if (order != null) {
            readable.sort(order);
        }
        model.addAttribute("search_results", readable);
        return showChart(chosen, user, model, request, response);
    }

    /** Adds the code of an issue to the disease registry of the patient. */
    @PostMapping("/CaseManagementViewAddToDiseaseRegistry")
    @RequiresSignIn("asks for write access to _dxresearch, and for _eChart and _casemgmt.notes, for the patient")
    public String addToDiseaseRegistry(@RequestParam(name = "issue_code", required = false) String code,
            @ModelAttribute ChartViewForm chosen, LoggedInInfo user, Model model, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        String patient = EncounterPatientContext.requireDemographicNo(request);
        if (!securityInfoManager.hasPrivilege(user, "_dxresearch", SecurityInfoManager.WRITE, patient)
                || !securityInfoManager.isAllowedAccessToPatientRecord(user, Integer.valueOf(patient))) {
            throw new SecurityException("missing required sec object (_dxresearch)");
        }
        caseManagementMgr.saveToDx(user, patient, code, codingSystem(), false);
        return showChart(chosen, user, model, request, response);
    }

    private static String codingSystem() {
        Properties codes = new Properties();
        try (InputStream file = CaseManagementViewController.class.getResourceAsStream("/caisi_issues_dx.properties")) {
            codes.load(file);
        } catch (IOException failure) {
            logger.warn("The coding system of the issues could not be read: {}", LogSafe.exceptionTrace(failure));
        }
        return codes.getProperty("coding_system");
    }

    private String showChart(ChartViewForm chosen, LoggedInInfo user, Model model, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        HttpSession session = request.getSession();
        if (session.getAttribute(USER_ROLE) == null) {
            return SESSION_EXPIRED;
        }
        String patient = requireReadableChart(user, request);
        int patientNo = Integer.parseInt(patient);
        String provider = user.getLoggedInProviderNo();
        if (!caseManagementMgr.isClientInProgramDomain(provider, patient)) {
            return OUTSIDE_PROGRAMS;
        }

        boolean newLayout = opensNewLayout(session, chosen);
        String page = page(newLayout, chosen.ajaxview());
        Demographic demographic;
        ChartNotesPatient loadedNotes = null;
        if (NEW_CHART.equals(page)) {
            demographic = ChartHeaderPatient.prepare(request, response, demographicManager, user, patientNo);
            if (demographic == null) {
                return null;
            }
            model.addAttribute("canViewPhoto", selectedRoles.allows(user,
                    (String) session.getAttribute(USER_ROLE), (String) session.getAttribute("user"),
                    "_newCasemgmt.photo", SecurityInfoManager.READ));
            model.addAttribute("imageMissingPlaceholderUrl", ClientImage.imageMissingPlaceholderUrl);
        } else if (NOTES_PART.equals(page)) {
            // The page checks the roles selected for this session. Here it is done before the audited read of the consent.
            if (!selectedRoles.allows(user, (String) session.getAttribute(USER_ROLE), (String) session.getAttribute("user"),
                    "_casemgmt.notes", SecurityInfoManager.READ)) {
                return "redirect:/securityError?type=_casemgmt.notes";
            }
            loadedNotes = ChartNotesPatient.load(demographicManager, user, patientNo);
            model.addAttribute("chartNotesPatient", loadedNotes);
            demographic = loadedNotes.demographic();
        } else {
            demographic = demographicDao.getClientByDemographicNo(patientNo);
        }
        addPatient(model, demographic);
        model.addAttribute("demographicNo", patient);
        if (clientImageMgr.getClientImage(patientNo) != null) {
            model.addAttribute("image_exists", "true");
        }

        String entered = ChartProgramContext.resolve(request);
        String program = StringUtils.defaultIfEmpty(entered, "0");
        // An unsaved note is offered for restoring, unless this patient's editor is restoring it just now.
        if (caseManagementMgr.getTmpSave(provider, patient, program) != null && offersDraftRestore(session, patient)) {
            model.addAttribute("can_restore", true);
        }
        model.addAttribute("readonly", caseManagementMgr.hasAccessRight("note-read-only", "access", provider, patient, entered));

        Map<String, Dxresearch> registered = new HashMap<>();
        for (Dxresearch diagnosis : caseManagementMgr.getDxByDemographicNo(patient)) {
            registered.put(diagnosis.getDxresearchCode(), diagnosis);
        }
        model.addAttribute("dxMap", registered);
        CaseManagementCPP cpp = clientHistory(patient);
        model.addAttribute("cpp", cpp);

        List<Allergy> allergies = caseManagementMgr.getAllergies(patient);
        model.addAttribute("Allergies", allergies);
        Map<Integer, String> allergyRecordedLabels = cdsTemporalReadService.allergyRecordedLabels(allergies);
        model.addAttribute("AllergyRecordedLabels", allergyRecordedLabels);

        boolean resolvedIssuesHidden = chosen.hidesResolvedIssues();
        boolean expiredPrescriptionsShown = chosen.showsExpiredPrescriptions();
        model.addAttribute("resolvedIssuesHidden", resolvedIssuesHidden);
        model.addAttribute("expiredPrescriptionsShown", expiredPrescriptionsShown);
        switch (chosen.knownTab()) {
            case "Current Issues" -> addCurrentIssues(model, user, patientNo, program, newLayout, chosen);
            case "Prescriptions" -> addPrescriptions(model, user, patientNo, chosen, request);
            case "Ticklers" -> addTicklers(model, user, patient);
            case "Search" -> addSearchChoices(model, user, request);
            default -> {
                // The other tabs show what every tab gets.
            }
        }
        if (NEW_CHART.equals(page)) {
            model.addAttribute("page", EncounterLayoutViewModel.assemble(
                    request, user, demographic, patient, demographicManager,
                    userPropertyDao, displayPreferences, headerAssembler, selectedRoles));
        } else if (NOTES_PART.equals(page)) {
            // Copy model attributes used by ChartNotesViewModel onto request before assembling.
            for (String key : List.of("providers", "roles", "cme_issues")) {
                Object val = model.getAttribute(key);
                if (val != null) {
                    request.setAttribute(key, val);
                }
            }
            model.addAttribute("page", ChartNotesViewModel.assemble(
                    request, user, patient, loadedNotes, demographicManager,
                    programManager2, calculatorResolver, displayPreferences, systemPreferencesDao));
        } else if (!newLayout) {
            boolean imageExists = model.containsAttribute("image_exists");
            boolean canRestore = Boolean.TRUE.equals(model.getAttribute("can_restore"));
            boolean readOnly = Boolean.TRUE.equals(model.getAttribute("readonly"));
            @SuppressWarnings("unchecked")
            List<CheckBoxBean> issues = (List<CheckBoxBean>) model.getAttribute("Issues");
            @SuppressWarnings("unchecked")
            Collection<LabelValueBean> noteProviders = (Collection<LabelValueBean>) model.getAttribute("providers");
            @SuppressWarnings("unchecked")
            List<NoteDisplay> notes = (List<NoteDisplay>) model.getAttribute("Notes");
            @SuppressWarnings("unchecked")
            List<Drug> prescriptions = (List<Drug>) model.getAttribute("Prescriptions");
            @SuppressWarnings("unchecked")
            Map<Integer, String> rxDateLabels = (Map<Integer, String>) model.getAttribute("PrescriptionDateLabels");
            @SuppressWarnings("unchecked")
            List<Tickler> ticklers = (List<Tickler>) model.getAttribute("ticklers");
            @SuppressWarnings("unchecked")
            List<Program> searchPrograms = (List<Program>) model.getAttribute("program_domain");
            @SuppressWarnings("unchecked")
            List<Secrole> searchRoles = (List<Secrole>) model.getAttribute("roles");
            @SuppressWarnings("unchecked")
            List<CaseManagementNote> searchResults = (List<CaseManagementNote>) model.getAttribute("search_results");
            model.addAttribute("page", classicChartAssembler.assemble(
                    request, user, patient, program, chosen.knownTab(), cpp, allergies, allergyRecordedLabels,
                    registered, issues, noteProviders, notes, prescriptions, rxDateLabels, ticklers,
                    searchPrograms, searchRoles, searchResults, imageExists, readOnly, canRestore,
                    resolvedIssuesHidden, expiredPrescriptionsShown,
                    (String) model.getAttribute("casemgmt_demoName"),
                    (String) model.getAttribute("casemgmt_demoAge"),
                    (String) model.getAttribute("casemgmt_demoDOB")));
        }
        return page;
    }

    /** The patient of the request, if the user may read the chart and its notes. */
    private String requireReadableChart(LoggedInInfo user, HttpServletRequest request) {
        String patient = EncounterPatientContext.requireDemographicNo(request);
        PatientRecordAccess.require(securityInfoManager, user, patient, "_eChart", SecurityInfoManager.READ);
        PatientRecordAccess.require(securityInfoManager, user, patient, "_casemgmt.notes", SecurityInfoManager.READ);
        return patient;
    }

    /** The session decides, and the request only while the session says nothing. */
    private static boolean opensNewLayout(HttpSession session, ChartViewForm chosen) {
        String remembered = (String) session.getAttribute("newCaseManagement");
        return Boolean.parseBoolean(remembered == null ? chosen.newCaseManagement() : remembered);
    }

    private static String page(boolean newLayout, String part) {
        if (!newLayout) {
            return TABBED_CHART;
        }
        if (StringUtils.isEmpty(part) || "null".equals(part)) {
            return NEW_CHART;
        }
        if (NOTES_PART_REQUESTED.equals(part)) {
            return NOTES_PART;
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }

    private static void addPatient(Model model, Demographic patient) {
        model.addAttribute("casemgmt_demoName", patient == null ? ""
                : (StringUtils.defaultString(patient.getFirstName()) + " " + StringUtils.defaultString(patient.getLastName())).trim());
        model.addAttribute("casemgmt_demoAge", patient == null ? "" : patient.getAge());
        model.addAttribute("casemgmt_demoDOB", patient == null ? "" : patient.getFormattedDob());
    }

    private CaseManagementCPP clientHistory(String patient) {
        CaseManagementCPP stored = caseManagementMgr.getCPP(patient);
        if (stored != null) {
            return stored;
        }
        CaseManagementCPP none = new CaseManagementCPP();
        none.setDemographic_no(patient);
        return none;
    }

    private void addCurrentIssues(Model model, LoggedInInfo user, int patient, String program, boolean newLayout,
            ChartViewForm chosen) {
        String provider = user.getLoggedInProviderNo();
        List<CheckBoxBean> issues = new ArrayList<>();
        issueList.addLocalIssues(user, provider, issues, patient, !newLayout && chosen.hidesResolvedIssues(), Integer.valueOf(program));
        issues.sort(CaseManagementViewController::byCode);
        // The notes older than this date are shortened, and shown on one line if the provider has chosen that.
        model.addAttribute(UserProperty.STALE_NOTEDATE, caseManagementMgr.getUserProperty(provider, UserProperty.STALE_NOTEDATE));
        model.addAttribute(UserProperty.STALE_FORMAT, caseManagementMgr.getUserProperty(provider, UserProperty.STALE_FORMAT));
        addRoleChoices(model);
        if (newLayout) {
            model.addAttribute("cme_issues", issues);
            model.addAttribute("providers", new HashSet<>(caseManagementMgr.getAllEditors(String.valueOf(patient))));
            return;
        }
        model.addAttribute("Issues", issues);
        List<NoteDisplay> notes = progressNotes.load(user, patient, program, chosen, choosesNotesByRole());
        Collection<LabelValueBean> authors = new HashSet<>();
        for (NoteDisplay note : notes) {
            authors.add(new LabelValueBean(note.getProviderName(), note.getProviderName()));
        }
        model.addAttribute("providers", authors);
        model.addAttribute("Notes", notes);
    }

    private static int byCode(CheckBoxBean one, CheckBoxBean other) {
        return one.getIssueDisplay() != null && other.getIssueDisplay() != null && one.getIssueDisplay().code != null
                ? one.getIssueDisplay().code.compareTo(other.getIssueDisplay().code) : 0;
    }

    private void addPrescriptions(Model model, LoggedInInfo user, int patient, ChartViewForm chosen, HttpServletRequest request) {
        List<Drug> prescriptions = caseManagementMgr.getPrescriptions(user, patient, chosen.showsExpiredPrescriptions());
        model.addAttribute("Prescriptions", prescriptions);
        model.addAttribute("PrescriptionDateLabels", cdsTemporalReadService.medicationStartLabels(prescriptions));
        // The links of the tab need a prescription session of this patient. An open one stays as it is: it can hold
        // prescriptions that another window has not saved yet (#3875).
        RxSessionBeanResolver.ensure(request, patient, user.getLoggedInProviderNo());
    }

    private void addTicklers(Model model, LoggedInInfo user, String patient) {
        CustomFilter active = new CustomFilter();
        active.setDemographicNo(patient);
        active.setStatus("A");
        model.addAttribute("ticklers", ticklerManager.getTicklers(user, active, 0, TicklerDao.MAX_LIST_RETURN_SIZE,
                false, false, true, true));
    }

    private void addSearchChoices(Model model, LoggedInInfo user, HttpServletRequest request) {
        addRoleChoices(model);
        model.addAttribute("program_domain", CarlosProperties.getInstance().isProgramsEnabled()
                ? programMgr.getProgramDomain(ChartRequestProvider.of(request, user)) : List.of());
    }

    /**
     * Notes are chosen by role only while programs are on. Without programs the note editor saves
     * no role (role 0), so every choice of a role would hide the notes written since.
     */
    private static boolean choosesNotesByRole() {
        return CarlosProperties.getInstance().isProgramsEnabled();
    }

    /** The pages offer no choice of roles without them. */
    private void addRoleChoices(Model model) {
        if (choosesNotesByRole()) {
            model.addAttribute("roles", roleMgr.getRoles());
        }
    }

    /** The order of the notes that a search found, or null for the order in which they were read. */
    private static Comparator<CaseManagementNote> searchOrder(String chosen) {
        return switch (StringUtils.defaultString(chosen)) {
            case "providerName" -> CaseManagementNote.getProviderComparator();
            case "programName" -> CaseManagementNote.getProgramComparator();
            case "roleName" -> CaseManagementNote.getRoleComparator();
            case "observation_date_asc" -> CaseManagementNote.observationDateComparator(true);
            case "observation_date_desc" -> CaseManagementNote.noteObservationDateComparator;
            default -> null;
        };
    }

    /**
     * Whether this patient's chart should offer to restore the patient's unsaved draft: yes,
     * unless this patient's editor has just signalled that it is restoring the draft, in which case
     * the signal is consumed. The signal is kept for each patient, so another chart's restore neither
     * withholds this chart's prompt nor is consumed by it (issue #4673).
     */
    static boolean offersDraftRestore(HttpSession session, String patient) {
        String restoring = ChartSessionKeys.draftRestoring(patient);
        if (session.getAttribute(restoring) == null) {
            return true;
        }
        session.removeAttribute(restoring);
        return false;
    }
}
