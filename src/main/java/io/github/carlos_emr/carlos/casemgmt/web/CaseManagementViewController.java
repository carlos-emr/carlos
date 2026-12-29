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

import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService;

import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;

import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.casemgmt.model.*;
import io.github.carlos_emr.carlos.casemgmt.service.*;
import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.commn.model.*;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.model.security.Secrole;
import io.github.carlos_emr.carlos.services.security.RolesManager;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.commons.lang3.StringUtils;
import org.owasp.encoder.Encode;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.casemgmt.common.ChartSessionKeys;
import io.github.carlos_emr.carlos.casemgmt.common.Colour;
import io.github.carlos_emr.carlos.casemgmt.common.NoteMarkdown;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementViewFormBean;
import io.github.carlos_emr.carlos.commn.dao.TicklerDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.RequestNegotiation;
import io.github.carlos_emr.carlos.utility.CppUtils;
import io.github.carlos_emr.carlos.utility.JsDateSerializer;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.casemgmt.web.CaseManagementViewAction.IssueDisplay;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.encounter.data.EctFormData.PatientForm;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.LabelValueBean;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.*;
import java.util.regex.Pattern;
import io.github.carlos_emr.carlos.utility.LogSafe;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@PageController
public class CaseManagementViewController extends PageSupport {

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private static final Integer MAX_INVOICES = 20;
    private static Logger logger = MiscUtils.getLogger();

    /** Valid tab names for whitelist validation (CWE-501). */
    private static final Set<String> VALID_TABS = Set.of(CaseManagementViewFormBean.tabs);

    /** Expected format for check_issue parameters: two numeric parts separated by a dot, each up to 10 digits. */
    private static final Pattern CHECK_ISSUE_PATTERN = Pattern.compile("\\d{1,10}\\.\\d{1,10}");

    private transient IssueDAO issueDao;
    private transient CaseManagementNoteDAO caseManagementNoteDao;
    private transient SecUserRoleDao secUserRoleDao;
    private transient GroupNoteDao groupNoteDao;
    private transient DemographicDao demographicDao;
    private transient BillingONCHeader1Dao billingONCHeader1Dao;
    private transient NoteService noteService;
    private transient TicklerManager ticklerManager;
    protected transient CaseManagementManager caseManagementMgr;
    protected transient ClientImageManager clientImageMgr;
    protected transient ProgramManager programMgr;
    protected transient RolesManager roleMgr;
    protected transient SecurityInfoManager securityInfoManager;

    /**
     * Constructs a {@code CaseManagementViewController} resolving collaborators via {@link SpringUtils}.
     */
    public CaseManagementViewController() {
        this(SpringUtils.getBean(IssueDAO.class),
                SpringUtils.getBean(CaseManagementNoteDAO.class),
                SpringUtils.getBean(SecUserRoleDao.class),
                SpringUtils.getBean(GroupNoteDao.class),
                SpringUtils.getBean(DemographicDao.class),
                SpringUtils.getBean(BillingONCHeader1Dao.class),
                SpringUtils.getBean(NoteService.class),
                SpringUtils.getBean(TicklerManager.class),
                SpringUtils.getBean(CaseManagementManager.class),
                SpringUtils.getBean(ClientImageManager.class),
                SpringUtils.getBean(ProgramManager.class),
                SpringUtils.getBean(RolesManager.class),
                SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * @deprecated Retained for callers compiled before the note issue links were loaded with the chart.
     * Use the constructor without the separate issue-note DAO.
     */
    @Deprecated(since = "2026.08", forRemoval = false)
    @SuppressWarnings("java:S107")
    public CaseManagementViewController(IssueDAO issueDao,
            CaseManagementNoteDAO caseManagementNoteDao,
            SecUserRoleDao secUserRoleDao,
            GroupNoteDao groupNoteDao,
            DemographicDao demographicDao,
            CaseManagementIssueNotesDao cmeIssueNotesDao,
            BillingONCHeader1Dao billingONCHeader1Dao,
            NoteService noteService,
            TicklerManager ticklerManager,
            CaseManagementManager caseManagementMgr,
            ClientImageManager clientImageMgr,
            ProgramManager programMgr,
            RolesManager roleMgr,
            SecurityInfoManager securityInfoManager) {
        this(issueDao, caseManagementNoteDao, secUserRoleDao, groupNoteDao, demographicDao,
                billingONCHeader1Dao, noteService, ticklerManager, caseManagementMgr, clientImageMgr,
                programMgr, roleMgr, securityInfoManager);
    }

    /**
     * Constructs a {@code CaseManagementViewController} with explicit collaborator dependencies.
     *
     * @param issueDao IssueDAO for clinical issue lookups
     * @param caseManagementNoteDao CaseManagementNoteDAO for clinical note queries
     * @param secUserRoleDao SecUserRoleDao for security role lookups
     * @param groupNoteDao GroupNoteDao for group note persistence
     * @param demographicDao DemographicDao for patient demographic lookups
     * @param billingONCHeader1Dao BillingONCHeader1Dao for Ontario billing lookups
     * @param noteService NoteService for note operations
     * @param ticklerManager TicklerManager for tickler operations
     * @param caseManagementMgr CaseManagementManager for case management operations
     * @param clientImageMgr ClientImageManager for patient photo lookups
     * @param programMgr ProgramManager for the program search options
     * @param roleMgr RolesManager for role management
     * @param securityInfoManager SecurityInfoManager for authorization checks
     */
    @SuppressWarnings("java:S107")
    public CaseManagementViewController(IssueDAO issueDao,
            CaseManagementNoteDAO caseManagementNoteDao,
            SecUserRoleDao secUserRoleDao,
            GroupNoteDao groupNoteDao,
            DemographicDao demographicDao,
            BillingONCHeader1Dao billingONCHeader1Dao,
            NoteService noteService,
            TicklerManager ticklerManager,
            CaseManagementManager caseManagementMgr,
            ClientImageManager clientImageMgr,
            ProgramManager programMgr,
            RolesManager roleMgr,
            SecurityInfoManager securityInfoManager) {
        this.issueDao = issueDao;
        this.caseManagementNoteDao = caseManagementNoteDao;
        this.secUserRoleDao = secUserRoleDao;
        this.groupNoteDao = groupNoteDao;
        this.demographicDao = demographicDao;
        this.billingONCHeader1Dao = billingONCHeader1Dao;
        this.noteService = noteService;
        this.ticklerManager = ticklerManager;
        this.caseManagementMgr = caseManagementMgr;
        this.clientImageMgr = clientImageMgr;
        this.programMgr = programMgr;
        this.roleMgr = roleMgr;
        this.securityInfoManager = securityInfoManager;
    }

    /** A container service is not action state; reacquire it if the action was deserialized. */
    private SecurityInfoManager securityInfoManager() {
        if (securityInfoManager == null) {
            securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
        }
        return securityInfoManager;
    }

    static {
        // Initialize CPP 
        try {
            CppUtils.addCppCode("CurrentHistory");
            CppUtils.addCppCode("DiagnosticNotes");
            CppUtils.addCppCode("PastOcularHistory");
        } catch (Exception e) {
            System.err.println("Failed to init CPP codes in CaseManagementViewController: " + e.getMessage());
        }
    }

    private static final ObjectMapper objectMapper = new ObjectMapper();

    static {
        SimpleModule module = new SimpleModule();
        module.addSerializer(java.sql.Date.class, new JsDateSerializer());
        objectMapper.registerModule(module);
    }
    
    @RequestMapping(path = "/CaseManagementView", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "ajaxView", view = "/WEB-INF/jsp/casemgmt/ChartNotes.jsp")
    @Outcome(name = "ajaxDisplayNotes", view = "/WEB-INF/jsp/casemgmt/ChartNotesAjax.jsp")
    @Outcome(name = "page.casemgmt.view", view = "/WEB-INF/jsp/casemgmt/encounterLayout.jsp")
    @Outcome(name = "page.newcasemgmt.view", view = "/WEB-INF/jsp/casemgmt/newEncounterLayout.jsp")
    @Outcome(name = "domain-error", view = "/WEB-INF/jsp/casemgmt/domain-error.jsp")
    @Outcome(name = "expired", view = "/WEB-INF/jsp/casemgmt/expired.jsp")
    @Outcome(name = "listNotes", view = "/WEB-INF/jsp/casemgmt/viewNotes.jsp")
    @Outcome(name = "displayNote", view = "/WEB-INF/jsp/casemgmt/displayNote.jsp")
    @Outcome(name = "clientHistoryPrintPreview", view = "/WEB-INF/jsp/casemgmt/client_history_printPreview.jsp")
    public String execute() throws Exception {
        this.setFilter_provider("");
        request.setAttribute("patientCppPrintPreview", "false");

        // prevent a null pointer error: the legacy navigation.jsp lists the form registry from this
        // attribute. It holds no patient data. (The patient's message list is no longer kept in the
        // session: navigation.jsp loads it for the patient its own request names, issue #4673.)
        // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
        request.getSession().setAttribute("casemgmt_newFormBeans", new ArrayList<Object>()); // NOSONAR javabugs:S2259 - getSession() never returns null

        String method = request.getParameter("method") != null ? request.getParameter("method") : (String) request.getAttribute("method");

        if ("setViewType".equals(method)) {
            return setViewType();
        } else if ("setPrescriptViewType".equals(method)) {
            return setPrescriptViewType();
        } else if ("setHideActiveIssues".equals(method)) {
            return setHideActiveIssues();
        } else if ("saveAndExit".equals(method)) {
            return saveAndExit();
        } else if ("save".equals(method)) {
            return save();
        } else if ("patientCPPSave".equals(method)) {
            return patientCPPSave();
        } else if ("patientCppPrintPreview".equals(method)) {
            return patientCppPrintPreview();
        } else if ("viewNotes".equals(method)) {
            return viewNotes();
        } else if ("viewNote".equals(method)) {
            return viewNote();
        } else if ("listNotes".equals(method)) {
            return listNotes();
        } else if ("listNotesBatch".equals(method)) {
            return listNotesBatch();
        } else if ("search".equals(method)) {
            return search();
        } else if ("addToDx".equals(method)) {
            return addToDx();
        } else if ("viewNotesOpt".equals(method)) {
            return viewNotesOpt();
        } 

        // Default method
        return view();
    }

    public String setViewType() throws Exception {
        return view();
    }

    public String setPrescriptViewType() throws Exception {
        return view();
    }

    public String setHideActiveIssues() throws Exception {
        return view();
    }

    public String saveAndExit() throws Exception {
        return save();
    }

    public String save() throws Exception {
        if (!prepareCppWrite()) return NONE;
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        HttpSession session = request.getSession();

        if (session.getAttribute("userrole") != null) {
            CaseManagementCPP cpp = this.getCpp();
            cpp.setUpdate_date(new Date());

            caseManagementMgr.saveCPP(cpp, providerNo);
        } else response.sendError(HttpServletResponse.SC_FORBIDDEN);

        return null;
    }

    /* save CPP for patient */
    public String patientCPPSave() throws Exception {
        if (!prepareCppWrite()) return NONE;
        logger.debug("patientCPPSave");

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        CaseManagementCPP cpp = this.getCpp();
        cpp.setUpdate_date(new Date());

        caseManagementMgr.saveCPP(cpp, providerNo);
        addActionMessage(getText("cpp.saved"));

        return view();
    }

    /** Authorizes the named chart and binds CPP identity from storage, never from form fields. */
    private boolean prepareCppWrite() throws IOException {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return false;
        }
        String patient = requestPatientOrBadRequest();
        if (patient == null) return false;
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        PatientRecordAccess.require(securityInfoManager(), login, patient, "_eChart", "w");
        PatientRecordAccess.require(securityInfoManager(), login, patient, "_casemgmt.notes", "w");
        CaseManagementCPP existing = caseManagementMgr.getCPP(patient);
        CaseManagementCPP submitted = getCpp();
        submitted.setId(existing == null ? null : existing.getId());
        submitted.setDemographic_no(patient);
        return true;
    }

    public String patientCppPrintPreview() throws Exception {
        logger.debug("patientCPPSave");

        request.setAttribute("patientCppPrintPreview", "true");
        return view();
    }

    public String viewNotes() throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        logger.debug("Starting VIEW");
        // Whitelist tab against known tab identifiers to prevent trust boundary violation (CWE-501)
        String tab = getValidatedTab(request.getParameter("tab"));
        HttpSession se = request.getSession();
        if (se.getAttribute("userrole") == null) return "expired";

        String demoNo = requestPatientOrBadRequest();
        if (demoNo == null) return NONE;
        PatientRecordAccess.require(securityInfoManager(), loggedInInfo, demoNo, "_eChart", "r");
        PatientRecordAccess.require(securityInfoManager(), loggedInInfo, demoNo, "_casemgmt.notes", "r");
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        logger.debug("is client in program");
        // need to check to see if the client is in our program domain
        // if not...don't show this screen!
        if (!caseManagementMgr.isClientInProgramDomain(providerNo, demoNo)) {
            return "domain-error";
        }
        String programId = ChartProgramContext.resolve(request);

        viewCurrentIssuesTab_newCmeNotes(demoNo, programId);

        return "ajaxDisplayNotes";
    }

    /* show case management view */
    /*
     * Session variables : case_program_id casemgmt_VlCountry, and per patient the draft-restore
     * signal (ChartSessionKeys). The patient comes from this request alone: the session no longer
     * carries a "current patient" (casemgmt_DemoNo), a patient's message list or its read-only
     * right, all of which another chart window replaced (issue #4673). The read-only right is a
     * request attribute.
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String view() throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        long start = System.currentTimeMillis();
        long beginning = start;
        long current = 0;
        boolean useNewCaseMgmt = false;
        // Read newCaseManagement from session (trusted) first; fall back to request parameter.
        // Keep the two sources separate to avoid trust boundary contamination (CWE-501).
        // Boolean.parseBoolean() is inherently safe: returns false for any non-"true" value.
        String useNewCaseMgmtString = (String) request.getSession().getAttribute("newCaseManagement");
        if (useNewCaseMgmtString != null) {
            useNewCaseMgmt = Boolean.parseBoolean(useNewCaseMgmtString);
        } else {
            useNewCaseMgmt = "true".equalsIgnoreCase(request.getParameter("newCaseManagement"));
        }

        logger.debug("Starting VIEW");
        // Whitelist tab against known tab identifiers to prevent trust boundary violation (CWE-501)
        String tab = getValidatedTab(request.getParameter("tab"));
        HttpSession se = request.getSession();
        if (se.getAttribute("userrole") == null) return "expired";

        String demoNo = requestPatientOrBadRequest();
        if (demoNo == null) return NONE;
        PatientRecordAccess.require(securityInfoManager(), loggedInInfo, demoNo, "_eChart", "r");
        PatientRecordAccess.require(securityInfoManager(), loggedInInfo, demoNo, "_casemgmt.notes", "r");

        logger.debug("is client in program");
        // need to check to see if the client is in our program domain
        // if not...don't show this screen!
        if (!caseManagementMgr.isClientInProgramDomain(loggedInInfo.getLoggedInProviderNo(), demoNo)) {
            return "domain-error";
        }

        current = System.currentTimeMillis();
        logger.debug("client in program {}", current - start);
        start = current;

        if (demographicDao != null) {
            Demographic demo = demographicDao.getClientByDemographicNo(Integer.valueOf(demoNo));
            String demoName = demo == null ? ""
                    : (StringUtils.defaultString(demo.getFirstName()) + " " + StringUtils.defaultString(demo.getLastName())).trim();
            String demoAge = demo == null ? "" : demo.getAge();
            String demoDob = demo == null ? "" : demo.getFormattedDob();
            request.setAttribute("casemgmt_demoName", demoName);
            request.setAttribute("casemgmt_demoAge", demoAge);
            request.setAttribute("casemgmt_demoDOB", demoDob);
        } else {
            request.setAttribute("casemgmt_demoName", getDemoName(demoNo));
            request.setAttribute("casemgmt_demoAge", getDemoAge(demoNo));
            request.setAttribute("casemgmt_demoDOB", getDemoDOB(demoNo));
        }
        request.setAttribute("demographicNo", demoNo);

        logger.debug("client Image?");
        // get client image
        ClientImage img = clientImageMgr.getClientImage(Integer.parseInt(demoNo));
        if (img != null) {
            request.setAttribute("image_exists", "true");
        }

        current = System.currentTimeMillis();
        logger.debug("client image {}", current - start);
        start = current;

        String programId = ChartProgramContext.resolve(request);

        if (programId == null || programId.length() == 0) {
            programId = "0";
        }

        logger.debug("is there a tmp note?");
        // check to see if there is an unsaved note
        // if there is see if casemanagemententry has already handled it
        // if it has, disregard unsaved note; if it has not then set attribute
        CaseManagementTmpSave tmpsavenote = this.caseManagementMgr.getTmpSave(loggedInInfo.getLoggedInProviderNo(), demoNo, programId);
        if (tmpsavenote != null && offersDraftRestore(se, demoNo)) {
            request.setAttribute("can_restore", Boolean.valueOf(true));
        }

        current = System.currentTimeMillis();
        logger.debug("tmp note {}", current - start);
        start = current;

        request.setAttribute("readonly", Boolean.valueOf(this.caseManagementMgr.hasAccessRight(
                "note-read-only", "access", loggedInInfo.getLoggedInProviderNo(), demoNo,
                ChartProgramContext.resolve(request))));

        /* Dx */
        List<Dxresearch> dxList = this.caseManagementMgr.getDxByDemographicNo(demoNo);
        Map<String, Dxresearch> dxMap = new HashMap<String, Dxresearch>();
        for (Dxresearch dx : dxList) {
            dxMap.put(dx.getDxresearchCode(), dx);
        }
        request.setAttribute("dxMap", dxMap);

        // UCF
        /* ISSUES */
        if (tab.equals("Current Issues")) {
            // view() has already refused a missing login (PatientRecordAccess.require), so hand on that login
            // rather than reading the session again.
            if (useNewCaseMgmt) viewCurrentIssuesTab_newCme(loggedInInfo, demoNo, programId);
            else viewCurrentIssuesTab_oldCme(loggedInInfo, demoNo, programId);
        } // end Current Issues Tab

        logger.debug("Get CPP");
        current = System.currentTimeMillis();
        CaseManagementCPP cpp = this.caseManagementMgr.getCPP(demoNo);
        if (cpp == null) {
            cpp = new CaseManagementCPP();
            cpp.setDemographic_no(demoNo);
        }
        request.setAttribute("cpp", cpp);
        this.setCpp(cpp);
        current = System.currentTimeMillis();
        logger.debug("Get CPP {}", current - start);
        start = current;

        /* get allergies */
        logger.debug("Get Allergies");
        List<Allergy> allergies = this.caseManagementMgr.getAllergies(demoNo);
        request.setAttribute("Allergies", allergies);
        request.setAttribute("AllergyRecordedLabels", SpringUtils.getBean(CdsTemporalReadService.class)
                .allergyRecordedLabels(allergies));
        current = System.currentTimeMillis();
        logger.debug("Get Allergies {}", current - start);
        start = current;

        /* get prescriptions */
        if (tab.equals("Prescriptions")) {
            List<Drug> prescriptions = null;
            boolean viewAll = this.getPrescipt_view().equals("all");
            prescriptions = caseManagementMgr.getPrescriptions(loggedInInfo, Integer.parseInt(demoNo), viewAll);

            request.setAttribute("Prescriptions", prescriptions);
            request.setAttribute("PrescriptionDateLabels", SpringUtils.getBean(
                    CdsTemporalReadService.class)
                    .medicationStartLabels(prescriptions));

            // Setup RX bean start
            // Make sure this patient has an Rx bean without replacing it (#3875): rendering the
            // eChart tab used to overwrite the one shared bean, wiping a stash staged in another
            // window and repointing that window at this patient.
            RxSessionBeanResolver.ensure(request, Integer.parseInt(demoNo), loggedInInfo.getLoggedInProviderNo());
            // Setup RX end
        }

        /* tickler */
        if (tab != null && tab.equalsIgnoreCase("Ticklers")) {
            CustomFilter cf = new CustomFilter();
            cf.setDemographicNo(demoNo);
            cf.setStatus("A");
            request.setAttribute("ticklers", ticklerManager.getTicklers(loggedInInfo, cf, 0,
                    TicklerDao.MAX_LIST_RETURN_SIZE, false, false, true, true));
        }

        if (tab != null && tab.equalsIgnoreCase("Search")) {
            publishRoleChoices();
            request.setAttribute("program_domain", CarlosProperties.getInstance().isProgramsEnabled()
                    ? programMgr.getProgramDomain(getProviderNo(request)) : List.of());
        }

        /* set form value for e-chart */

        Locale vLocale = request.getLocale();
        this.setVlCountry(vLocale.getCountry());
        this.setDemographicNo(demoNo);

        this.setRootCompURL((String) se.getAttribute("casemgmt_oscar_baseurl"));
        se.setAttribute("casemgmt_VlCountry", vLocale.getCountry());

        // if we have just saved a note, remove saveNote flag
        // demoNo validated as numeric above; varName is a safe session key
        String varName = "saveNote" + demoNo;
        Boolean saved = (Boolean) se.getAttribute(varName); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
        if (saved != null && saved == true) {
            request.setAttribute("saveNote", saved);
            se.removeAttribute(varName);
        }
        current = System.currentTimeMillis();

        //load up custom JavaScript
        //1. try from Properties
        String customCmeJs = CarlosProperties.getInstance().getProperty("cme_js");
        if (customCmeJs == null || customCmeJs.length() == 0) {
            request.setAttribute("cme_js", "default");
        } else {
            request.setAttribute("cme_js", customCmeJs);
        }

        //2. Override from provider preferences?

        //3. Override based on appointment type?
        logger.debug("VIEW Exiting {}", current - beginning);

        String printPreview = (String) request.getAttribute("patientCppPrintPreview");
        if ("true".equals(printPreview)) {
            request.setAttribute("patientCppPrintPreview", "false");
            return "clientHistoryPrintPreview";
        } else {
            return useNewCaseMgmt ? chartPart(request.getParameter("ajaxview")) : "page.casemgmt.view";
        }
    }

    /** The whole chart, or only its notes when the open chart asks for them again. */
    private String chartPart(String requested) throws IOException {
        if (requested == null || requested.isEmpty() || "null".equals(requested)) {
            return "page.newcasemgmt.view";
        }
        if ("ajaxView".equals(requested)) {
            return "ajaxView";
        }
        response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Unknown part of the chart");
        return NONE;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    // Package-private so a unit test can confirm view() hands it the login view() authorized.
    void viewCurrentIssuesTab_oldCme(LoggedInInfo loggedInInfo, String demoNo, String programId) throws Exception {
        long startTime = System.currentTimeMillis();

        String providerNo = loggedInInfo.getLoggedInProviderNo();

        int demographicNo = Integer.parseInt(demoNo);
        boolean hideInactiveIssues = Boolean.parseBoolean(this.getHideActiveIssue());

        ArrayList<CheckBoxBean> checkBoxBeanList = new ArrayList<CheckBoxBean>();
        addLocalIssues(providerNo, checkBoxBeanList, demographicNo, hideInactiveIssues, Integer.valueOf(programId));

        sortIssues(checkBoxBeanList);
        request.setAttribute("Issues", checkBoxBeanList);
        logger.debug("Get issues time : {}", System.currentTimeMillis() - startTime);

        logger.debug("Get stale note date");
        startTime = System.currentTimeMillis();
        // filter the notes by the checked issues and date if set
        UserProperty userProp = caseManagementMgr.getUserProperty(providerNo, UserProperty.STALE_NOTEDATE);
        request.setAttribute(UserProperty.STALE_NOTEDATE, userProp);
        UserProperty userProp2 = caseManagementMgr.getUserProperty(providerNo, UserProperty.STALE_FORMAT);
        request.setAttribute(UserProperty.STALE_FORMAT, userProp2);
        logger.debug("Get stale note date {}", System.currentTimeMillis() - startTime);

        /* PROGRESS NOTES */
        startTime = System.currentTimeMillis();
        // Validate check_issue values: only accept the expected "numericId.numericCode" format
        // to prevent trust boundary violation (CWE-501). Values not matching this format are discarded.
        String[] rawCheckedIssues = request.getParameterValues("check_issue");
        String[] checkedIssues = null;
        if (rawCheckedIssues != null) {
            checkedIssues = Arrays.stream(rawCheckedIssues)
                    .filter(s -> CHECK_ISSUE_PATTERN.matcher(s).matches())
                    .toArray(String[]::new);
            // Normalize empty result to null so existing downstream null-checks remain correct
            if (checkedIssues.length == 0) checkedIssues = null;
        }

        // extract just the codes for local usage
        ArrayList<String> checkedCodeList = new ArrayList<String>();
        if (checkedIssues != null) {
            for (String s : checkedIssues) {
                String[] temp = s.split("\\.");
                if (temp.length == 2) checkedCodeList.add(temp[1]);
                else logger.warn("Unexpected parameter, wrong format : {}", LogSafe.sanitize(s));
            }
        }

        ArrayList<NoteDisplay> notesToDisplay = new ArrayList<NoteDisplay>();

        // deal with local notes
        startTime = System.currentTimeMillis();
        Collection<CaseManagementNote> localNotes = caseManagementNoteDao.findNotesByDemographicAndIssueCode(demographicNo, checkedCodeList.toArray(new String[0]));
        // Password/unlock flows have been removed, so legacy locked notes remain visible.

        localNotes = caseManagementMgr.filterNotes(loggedInInfo, loggedInInfo.getLoggedInProviderNo(), localNotes, programId);

        caseManagementMgr.getEditors(localNotes);

        Map<Long, List<CaseManagementIssue>> issuesByNoteId = loadTimelineIssues(localNotes);
        for (CaseManagementNote noteTemp : localNotes)
            notesToDisplay.add(new NoteDisplayLocal(loggedInInfo, noteTemp,
                    issuesByNoteId.getOrDefault(noteTemp.getId(), Collections.emptyList())));
        logger.debug("FETCHED {} NOTES in time : {}", localNotes.size(), System.currentTimeMillis() - startTime);

        // deal with group notes
        startTime = System.currentTimeMillis();
        addGroupNotes(loggedInInfo, notesToDisplay, Integer.parseInt(demoNo), null);
        logger.debug("Get group notes. time={}", System.currentTimeMillis() - startTime);

        // not sure what everything else is after this
        String resetFilter = request.getParameter("resetFilter");
        logger.debug("RESET FILTER {}", LogSafe.sanitize(resetFilter));
        if (resetFilter != null && resetFilter.equals("true")) {
            logger.debug("CASEMGMTVIEW RESET FILTER");
            this.setFilter_providers(null);
            this.setFilter_roles(null);
            this.setNote_sort(null);
        }

        // apply if we are filtering on role
        logger.debug("Filter on Role");
        startTime = System.currentTimeMillis();
        publishRoleChoices();
        notesToDisplay = applyRoleFilter(notesToDisplay, chosenRoles());
        logger.debug("Filter on Role {}", System.currentTimeMillis() - startTime);

        // filter providers
        notesToDisplay = applyProviderFilter(notesToDisplay, this.getFilter_providers());

        // set providers to display
        HashSet<LabelValueBean> providers = new HashSet<LabelValueBean>();
        for (NoteDisplay tempNote : notesToDisplay) {
            String tempProvider = tempNote.getProviderName();
            providers.add(new LabelValueBean(tempProvider, tempProvider));
        }
        request.setAttribute("providers", providers);

        /*
         * people are changing the default sorting of notes so it's safer to explicity set it here, some one already changed it once and it reversed our sorting.
         */
        logger.debug("Apply sorting to notes");
        startTime = System.currentTimeMillis();
        String noteSort = this.getNote_sort();
        if (noteSort != null && noteSort.length() > 0) {
            notesToDisplay = sortNotes(notesToDisplay, noteSort);
        } else {
            CarlosProperties p = CarlosProperties.getInstance();
            noteSort = p.getProperty("CMESort", "");
            if (noteSort.trim().equalsIgnoreCase("UP"))
                notesToDisplay = sortNotes(notesToDisplay, "observation_date_asc");
            else notesToDisplay = sortNotes(notesToDisplay, "observation_date_desc");
        }

        request.setAttribute("Notes", notesToDisplay);
        logger.debug("Apply sorting to notes {}", System.currentTimeMillis() - startTime);
    }

    private void sortIssues(ArrayList<CheckBoxBean> checkBoxBeanList) {
        Comparator<CheckBoxBean> cbbComparator = new Comparator<CheckBoxBean>() {
            public int compare(CheckBoxBean o1, CheckBoxBean o2) {
                if (o1.getIssueDisplay() != null && o2.getIssueDisplay() != null && o1.getIssueDisplay().code != null) {
                    return (o1.getIssueDisplay().code.compareTo(o2.getIssueDisplay().code));
                } else return (0);
            }
        };

        Collections.sort(checkBoxBeanList, cbbComparator);
    }

    public void sortIssuesByOrderId(ArrayList<CheckBoxBean> checkBoxBeanList) {
        Comparator<CheckBoxBean> cbbComparator = new Comparator<CheckBoxBean>() {
            public int compare(CheckBoxBean o1, CheckBoxBean o2) {
                if (o1.getIssueDisplay() != null && o2.getIssueDisplay() != null && o1.getIssueDisplay().sortOrderId != null && o2.getIssueDisplay().sortOrderId != null) {
                    return (o1.getIssueDisplay().sortOrderId.compareTo(o2.getIssueDisplay().sortOrderId));
                } else return (0);
            }
        };

        Collections.sort(checkBoxBeanList, cbbComparator);
    }

    /**
     * New CME
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private void viewCurrentIssuesTab_newCmeNotes(String demoNo, String programId) throws Exception {
        int demographicId = Integer.parseInt(demoNo);
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        long startTime;
        startTime = System.currentTimeMillis();

        /* PROGRESS NOTES */
        List<CaseManagementNote> notes = null;
        // here we might have a checked/unchecked issue that has no issue_id (they're all zero).
        String[] checkedIssues = request.getParameterValues("check_issue");

        if (request.getParameter("offset") != null && request.getParameter("numToReturn") != null) {
            Integer offset = Integer.parseInt(request.getParameter("offset"));
            Integer numToReturn = Integer.parseInt(request.getParameter("numToReturn"));
            if (offset > 0) request.setAttribute("moreNotes", true);
            notes = caseManagementMgr.getNotesWithLimit(demoNo, offset, numToReturn);
        } else {
            notes = caseManagementMgr.getNotes(demoNo);
        }

        // only a collection size is logged; it cannot contain control characters.
        // nosemgrep: carlos.crlf-injection-logs
        logger.debug("FETCHED {} NOTES", notes.size());

        startTime = System.currentTimeMillis();
        String resetFilter = request.getParameter("resetFilter");
        logger.debug("RESET FILTER {}", LogSafe.sanitize(resetFilter));
        if (resetFilter != null && resetFilter.equals("true")) {
            logger.debug("CASEMGMTVIEW RESET FILTER");
            this.setFilter_providers(null);
            this.setFilter_roles(null);
            this.setNote_sort(null);
            this.setIssues(null);
        }

        logger.debug("Filter Notes");

        // filter notes based on role and program/providers mappings
        notes = caseManagementMgr.filterNotes(loggedInInfo, loggedInInfo.getLoggedInProviderNo(), notes, programId);
        logger.debug("FILTER NOTES {}", System.currentTimeMillis() - startTime);

        // apply providers filter
        logger.debug("Filter Notes Provider");
        startTime = System.currentTimeMillis();
        notes = applyProviderFilters(notes, this.getFilter_providers());
        logger.debug("FILTER NOTES PROVIDER {}", System.currentTimeMillis() - startTime);

        // apply if we are filtering on role
        logger.debug("Filter on Role");
        startTime = System.currentTimeMillis();
        String[] roleId = chosenRoles();
        if (roleId != null && roleId.length > 0) notes = applyRoleFilter(notes, roleId);
        logger.debug("Filter on Role {}", System.currentTimeMillis() - startTime);

        // apply if we are filtering on issues
        logger.debug("Filter on issues");
        startTime = System.currentTimeMillis();

        // Filter and render the same issue snapshot, keyed by full-width note IDs.
        Map<Long, List<CaseManagementIssue>> issuesByNoteId = loadTimelineIssues(notes);
        if (checkedIssues != null && checkedIssues.length > 0) {
            notes = applyIssueFilter(notes, checkedIssues, issuesByNoteId);
        }
        logger.debug("Filter on issue {}", System.currentTimeMillis() - startTime);

        // apply issue filter
        logger.debug("Pop notes with editors");
        startTime = System.currentTimeMillis();
        this.caseManagementMgr.getEditors(notes);
        logger.debug("Pop notes with editors {}", System.currentTimeMillis() - startTime);

        ArrayList<NoteDisplay> notesToDisplay = new ArrayList<NoteDisplay>();
        for (CaseManagementNote noteTemp : notes) {
            notesToDisplay.add(new NoteDisplayLocal(loggedInInfo, noteTemp,
                    issuesByNoteId.getOrDefault(noteTemp.getId(), Collections.emptyList())));
        }

        if (request.getParameter("offset") == null || request.getParameter("offset").equalsIgnoreCase("0")) {
            addGroupNotes(loggedInInfo, notesToDisplay, demographicId, null);

            // add eforms to notes list as single line items
            ArrayList<HashMap<String, ? extends Object>> eForms = EFormUtil.listPatientEForms(
                    loggedInInfo, EFormUtil.DATE, EFormUtil.CURRENT, demoNo, null);

            // add forms to notes list as single line items
            ArrayList<PatientForm> allPatientForms = EctFormData.getGroupedPatientFormsFromAllTables(loggedInInfo, demographicId);

            for (HashMap<String, ? extends Object> eform : eForms) {
                notesToDisplay.add(new NoteDisplayNonNote(eform));
            }

            // add forms to notes list as single line items
            for (PatientForm patientForm : allPatientForms) {
                notesToDisplay.add(new NoteDisplayNonNote(patientForm));
            }

            if (CarlosProperties.getInstance().getProperty("billregion", "").equalsIgnoreCase("ON")) {
                fetchInvoices(notesToDisplay, demoNo);
            }
        }

        // sort the notes
        String noteSort = CarlosProperties.getInstance().getProperty("CMESort", "");
        if (noteSort.trim().equalsIgnoreCase("UP")) notesToDisplay = sortNotes(notesToDisplay, "observation_date_asc");
        else notesToDisplay = sortNotes(notesToDisplay, "observation_date_desc");

        request.setAttribute("notesToDisplay", notesToDisplay);
    }

    /**
     * New CME
     */
    // Package-private so a unit test can confirm view() hands it the login view() authorized.
    void viewCurrentIssuesTab_newCme(LoggedInInfo loggedInInfo, String demoNo, String programId) throws Exception {
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        int demographicId = Integer.parseInt(demoNo);

        long startTime;
        startTime = System.currentTimeMillis();

        logger.debug("Get stale note date");
        // filter the notes by the checked issues and date if set
        UserProperty userProp = caseManagementMgr.getUserProperty(providerNo, UserProperty.STALE_NOTEDATE);
        request.setAttribute(UserProperty.STALE_NOTEDATE, userProp);
        UserProperty userProp2 = caseManagementMgr.getUserProperty(providerNo, UserProperty.STALE_FORMAT);
        request.setAttribute(UserProperty.STALE_FORMAT, userProp2);
        logger.debug("Get stale note date {}", System.currentTimeMillis() - startTime);

        ArrayList<CheckBoxBean> checkBoxBeanList = new ArrayList<CheckBoxBean>();
        addLocalIssues(providerNo, checkBoxBeanList, demographicId, false, Integer.valueOf(programId));
        sortIssues(checkBoxBeanList);
        request.setAttribute("cme_issues", checkBoxBeanList);

        Set<Provider> providers = new HashSet<Provider>(caseManagementMgr.getAllEditors(demoNo));
        request.setAttribute("providers", providers);

        publishRoleChoices();
    }

    /**
     * Notes are filtered by role only while programs are on. Without programs the note editor saves
     * no role (role 0), so every choice of a role would hide the notes written since.
     */
    private static boolean filtersNotesByRole() {
        return CarlosProperties.getInstance().isProgramsEnabled();
    }

    /** Hands the pages the roles to choose from; they offer no role filter without them. */
    private void publishRoleChoices() {
        if (filtersNotesByRole()) {
            request.setAttribute("roles", roleMgr.getRoles());
        }
    }

    private String[] chosenRoles() {
        return filtersNotesByRole() ? this.getFilter_roles() : null;
    }

    private void fetchInvoices(ArrayList<NoteDisplay> notes, String demographicNo) {
        List<BillingONCHeader1> bills = billingONCHeader1Dao.getInvoices(Integer.parseInt(demographicNo), MAX_INVOICES);

        for (BillingONCHeader1 h1 : bills) {
            notes.add(new NoteDisplayNonNote(h1));
        }
    }

    private Map<Long, List<CaseManagementIssue>> loadTimelineIssues(Collection<CaseManagementNote> notes) {
        if (notes == null || notes.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Long> noteIds = new ArrayList<>(notes.size());
        for (CaseManagementNote note : notes) {
            if (note != null && note.getId() != null) {
                noteIds.add(note.getId());
            }
        }
        if (noteIds.isEmpty()) {
            return Collections.emptyMap();
        }
        if (caseManagementNoteDao == null) {
            caseManagementNoteDao = SpringUtils.getBean(CaseManagementNoteDAO.class);
        }
        return caseManagementNoteDao.getTimelineIssues(noteIds);
    }

    private List<CaseManagementNote> applyRoleFilter(List<CaseManagementNote> notes, String[] roleId) {

        // if no filter return everything
        if (Arrays.binarySearch(roleId, "a") >= 0) return notes;

        List<CaseManagementNote> filteredNotes = new ArrayList<CaseManagementNote>();

        for (Iterator<CaseManagementNote> iter = notes.listIterator(); iter.hasNext(); ) {
            CaseManagementNote note = iter.next();

            if (Arrays.binarySearch(roleId, note.getReporter_caisi_role()) >= 0) filteredNotes.add(note);
        }

        return filteredNotes;
    }

    private List<CaseManagementNote> applyIssueFilter(List<CaseManagementNote> notes, String[] issueIds,
                                                       Map<Long, List<CaseManagementIssue>> issuesByNoteId) {
        // Checkbox values arrive in form order, which need not be sorted by issue ID.
        Set<String> selected = new HashSet<>(Arrays.asList(issueIds));
        if (selected.contains("a")) return notes;

        List<CaseManagementNote> filteredNotes = new ArrayList<>();
        for (CaseManagementNote note : notes) {
            List<CaseManagementIssue> linked = issuesByNoteId.getOrDefault(note.getId(), Collections.emptyList());
            if (linked.isEmpty() ? selected.contains("n")
                    : linked.stream().anyMatch(issue -> selected.contains(String.valueOf(issue.getId())))) {
                filteredNotes.add(note);
            }
        }
        return filteredNotes;
    }

    private List<CaseManagementNote> applyProviderFilters(List<CaseManagementNote> notes, String[] providerNo) {
        boolean filter = false;
        List<CaseManagementNote> filteredNotes = new ArrayList<CaseManagementNote>();

        if (providerNo != null && Arrays.binarySearch(providerNo, "a") < 0) {
            filter = true;
        }

        for (Iterator<CaseManagementNote> iter = notes.iterator(); iter.hasNext(); ) {
            CaseManagementNote note = iter.next();
            if (!filter) {
                // no filter, add all
                filteredNotes.add(note);

            } else {
                if (Arrays.binarySearch(providerNo, note.getProviderNo()) >= 0)
                    // correct providers
                    filteredNotes.add(note);
            }
        }

        return filteredNotes;
    }

    private static boolean hasRole(List<SecUserRole> roles, String role) {
        if (roles == null) return (false);

        logger.debug("Note Role : {}", LogSafe.sanitize(role));

        for (SecUserRole roleTmp : roles) {
            logger.debug("Provider Roles : {}", LogSafe.sanitize(roleTmp.getRoleName()));
            if (roleTmp.getActive() && roleTmp.getRoleName().equals(role)) return (true);
        }

        return (false);
    }

    /** Resolves a numeric owner link without hydrating a demographic or logging malformed data. */
    private static String groupNoteOwnerLocation(String owner) {
        try {
            int patient = Integer.parseInt(owner);
            return patient > 0 ? Integer.toString(patient) : null;
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    private void addGroupNotes(LoggedInInfo loggedInInfo, ArrayList<NoteDisplay> notesToDisplay, int demographicNo, ArrayList<String> issueCodesToDisplay) {

        List<SecUserRole> roles = secUserRoleDao.getUserRoles(loggedInInfo.getLoggedInProviderNo());

        if (!isGroupNotesEnabled()) return;

        List<GroupNoteLink> noteLinks = groupNoteDao.findLinksByDemographic(demographicNo);
        Set<Long> superseded = caseManagementNoteDao.getSupersededNoteIds(
                noteLinks.stream().map(link -> Long.valueOf(link.getNoteId())).toList());
        for (GroupNoteLink noteLink : noteLinks) {
            try {

                int orginalNoteId = noteLink.getNoteId();
                CaseManagementNote note = this.caseManagementNoteDao.getNote(Long.valueOf(orginalNoteId));

                // filter on issues to display
                // filter on role based access
                if (mayReadGroupNote(roles, note)) {
                    String originaldemo = groupNoteOwnerLocation(note.getDemographic_no());
                    if (originaldemo == null) continue;

                    // Group display uses the recipient context without changing the managed note.
                    CaseManagementNote displayNote = note.copyForRevision();
                    displayNote.setId(note.getId());
                    displayNote.setDemographic_no(String.valueOf(demographicNo));
                    NoteDisplayLocal disp = new NoteDisplayLocal(loggedInInfo, displayNote);
                    disp.setReadOnly(true);
                    disp.setGroupNote(true);
                    disp.setNewerRevision(superseded.contains(note.getId()));
                    // The owner ID is already known; hydration can normalize legacy nullable fields.
                    disp.setLocation(originaldemo);
                    notesToDisplay.add(disp);
                }
            } catch (Exception e) {
                logger.error("Unexpected error.", e);
            }
        }

    }


    protected void addLocalIssues(String providerNo, ArrayList<CheckBoxBean> checkBoxBeanList, Integer demographicNo, boolean hideInactiveIssues, Integer programId) {
        List<CaseManagementIssue> localIssues = caseManagementMgr.getIssues(demographicNo, hideInactiveIssues ? false : null);

        for (CaseManagementIssue cmi : localIssues) {
            CheckBoxBean checkBoxBean = new CheckBoxBean();

            checkBoxBean.setIssue(cmi);

            IssueDisplay issueDisplay = getIssueDisplay(providerNo, programId, cmi);
            checkBoxBean.setIssueDisplay(issueDisplay);

            checkBoxBean.setUsed(caseManagementNoteDao.haveIssue(cmi.getIssue().getCode(), demographicNo));

            checkBoxBeanList.add(checkBoxBean);
        }
    }

    protected IssueDisplay getIssueDisplay(String providerNo, Integer programId, CaseManagementIssue cmi) {
        IssueDisplay issueDisplay = new IssueDisplay();

        var actor = request == null ? null : LoggedInInfo.getLoggedInInfoFromSession(request);
        issueDisplay.writeAccess = actor != null && providerNo.equals(actor.getLoggedInProviderNo())
                && caseManagementMgr.canWriteIssue(actor, cmi, programId);

        issueDisplay.acute = cmi.isAcute() ? "acute" : "chronic";
        issueDisplay.certain = cmi.isCertain() ? "certain" : "uncertain";

        long issueId = cmi.getIssue_id();
        Issue issue = issueDao.getIssue(issueId);

        issueDisplay.code = issue.getCode();
        issueDisplay.codeType = CarlosProperties.getInstance().getProperty("COMMUNITY_ISSUE_CODETYPE").toUpperCase(Locale.ROOT);
        issueDisplay.description = issue.getDescription();
        issueDisplay.location = "local";
        issueDisplay.major = cmi.isMajor() ? "major" : "not major";
        issueDisplay.priority = issue.getPriority();
        issueDisplay.resolved = cmi.isResolved() ? "resolved" : "unresolved";
        issueDisplay.role = issue.getRole();
        issueDisplay.sortOrderId = issue.getSortOrderId();

        return issueDisplay;
    }

    /**
     * Loads a shortened note for display or editing under the originating chart's read policy.
     * Owned notes use the program's reporter-role filter. A recipient may expand an
     * explicitly shared group note only through its existing read-only display policy.
     *
     * @return String displayNote only for a readable note, or NONE after a 400/404 response
     * @throws SecurityException if patient, record or chart-program access is refused
     * @throws IOException if an invalid or missing note response cannot be written
     */
    // FindSecBugs XSS_SERVLET: JSON response sets application/json, UTF-8, and Cache-Control: no-store and serializes via Jackson ObjectNode; not an HTML XSS sink. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "JSON response sets application/json, UTF-8, and Cache-Control: no-store and serializes via Jackson ObjectNode; not an HTML XSS sink")
    public String viewNote() throws IOException {
        String patient = requestPatientOrBadRequest();
        if (patient == null) return NONE;
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        PatientRecordAccess.require(securityInfoManager(), loggedInInfo, patient, "_eChart", "r");
        PatientRecordAccess.require(securityInfoManager(), loggedInInfo, patient, "_casemgmt.notes", "r");
        String programId = ChartProgramContext.resolve(request);

        String nId = null;
        try {
            String[] ids = request.getParameterValues("noteId");
            if (ids == null || ids.length == 0) throw new IllegalArgumentException("Missing note ID");
            for (String id : ids) {
                if (id == null || !id.matches("[0-9]{1,19}") || Long.parseLong(id) <= 0) {
                    throw new IllegalArgumentException("Invalid note ID");
                }
                String canonical = Long.toString(Long.parseLong(id));
                if (nId != null && !nId.equals(canonical)) {
                    throw new IllegalArgumentException("Conflicting note IDs");
                }
                nId = canonical;
            }
        } catch (IllegalArgumentException invalidNote) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        if (!caseManagementMgr.isClientInProgramDomain(providerNo, patient)) {
            throw new SecurityException("Patient program domain access denied");
        }
        CaseManagementNote note = this.caseManagementMgr.getNote(nId);
        if (note == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        if (!patient.equals(note.getDemographic_no())) {
            if (!canExpandGroupNote(loggedInInfo, Integer.parseInt(patient), note)) {
                throw new SecurityException("Note patient context mismatch");
            }
        } else if (caseManagementMgr.filterNotes(loggedInInfo, providerNo,
                List.of(note), programId).isEmpty()) {
            throw new SecurityException("Note access denied");
        }
        boolean raw = Boolean.parseBoolean(request.getParameter("raw"));
        if (raw && "json".equals(request.getParameter("format"))) {
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            response.setHeader("Cache-Control", "no-store");
            ObjectNode editorNote = objectMapper.createObjectNode();
            editorNote.put("noteId", note.getId().toString());
            editorNote.put("patient", patient);
            editorNote.put("text", Objects.toString(note.getNote(), ""));
            response.getWriter().write(editorNote.toString());
            return NONE;
        }
        request.setAttribute("noteStr", note.getNote());
        request.setAttribute("raw", raw);
        request.setAttribute("formattedNote", !raw && isNoteFormattingShown(loggedInInfo, note));
        return "displayNote";
    }

    /**
     * Whether the expanded note shows formatted (NoteMarkdown, #4349): OSCAR 19's opt-in, the clinic
     * property and then the viewing provider's own setting, and only for a note typed in the
     * encounter. Otherwise it shows as typed, line breaks kept, as on release/2026.08 before.
     */
    private boolean isNoteFormattingShown(LoggedInInfo loggedInInfo, CaseManagementNote note) {
        // The clinic property first: it is off by default, and then no bean or issue is read.
        return NoteMarkdown.isClinicEnabled()
                && SpringUtils.getBean(EchartDisplayPreferenceResolver.class)
                        .isNoteFormattingShown(loggedInInfo.getLoggedInProviderNo())
                && new NoteDisplayLocal(loggedInInfo, note).isTypedEncounterNote();
    }

    private boolean isGroupNotesEnabled() {
        try {
            io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao prefs =
                    SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao.class);
            return prefs != null && prefs.isReadBooleanPreference(
                    io.github.carlos_emr.carlos.commn.model.SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Matches addGroupNotes eligibility without granting the raw editor path or changing the owner. */
    private boolean canExpandGroupNote(LoggedInInfo login, int recipient, CaseManagementNote note) {
        String[] rawValues = request.getParameterValues("raw");
        if (rawValues == null || rawValues.length == 0) return false;
        for (String raw : rawValues) if (!"false".equals(raw)) return false;
        if (!isGroupNotesEnabled()
                || groupNoteOwnerLocation(note.getDemographic_no()) == null
                || note.getId() == null || note.getId() <= 0 || note.getId() > Integer.MAX_VALUE) return false;

        boolean linked = false;
        for (GroupNoteLink link : groupNoteDao.findLinksByDemographic(recipient)) {
            if (link.isActive() && Integer.valueOf(recipient).equals(link.getDemographicNo())
                    && Integer.valueOf(note.getId().intValue()).equals(link.getNoteId())) {
                linked = true;
                break;
            }
        }
        if (!linked) return false;
        return mayReadGroupNote(secUserRoleDao.getUserRoles(login.getLoggedInProviderNo()), note);
    }

    /**
     * With programs on, the reader needs an active assignment of the reporter's role. While programs are off a
     * note carries no reporter role, so whoever may open the chart reads its group notes, as DefaultNoteService does.
     */
    private boolean mayReadGroupNote(List<SecUserRole> heldRoles, CaseManagementNote note) {
        if (!CarlosProperties.getInstance().isProgramsEnabled()) return true;
        String reporterRole = note.getReporter_caisi_role();
        // 0 means that no role was recorded, and the lookup throws for it.
        if (reporterRole == null || !reporterRole.matches("[1-9][0-9]{0,8}")) return false;
        Secrole reporter = roleMgr.getRole(reporterRole);
        return reporter != null && reporter.getRoleName() != null && hasRole(heldRoles, reporter.getRoleName());
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String listNotes() throws Exception {
        logger.debug("List Notes start");

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        String providerNo = getProviderNo(request);
        String demoNo = requestPatientOrBadRequest();
        if (demoNo == null) {
            return NONE;
        }
        PatientRecordAccess.require(securityInfoManager(), loggedInInfo, demoNo, "_eChart", "r");
        PatientRecordAccess.require(securityInfoManager(), loggedInInfo, demoNo, "_casemgmt.notes", "r");
        Collection<CaseManagementNote> notes = null;

        String appointmentNo = request.getParameter("appointment_no");

        String[] codes = request.getParameterValues("issue_code");
        if (codes == null || codes.length == 0) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        Set<String> checkedCodes = new HashSet<>();
        for (String code : codes) {
            if (StringUtils.isBlank(code)) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            if (checkedCodes.add(code) && !canReadIssueCode(loggedInInfo, demoNo, code)) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return NONE;
            }
        }

        if (!caseManagementMgr.isClientInProgramDomain(providerNo, demoNo)) {
            throw new SecurityException("Patient program domain access denied");
        }
        // set save url to be used by ajax editor
        String identUrl = request.getQueryString();
        request.setAttribute("identUrl", identUrl);

        // filter the notes by the checked issues
        List<Issue> issues = caseManagementMgr.getIssueInfoByCode(providerNo, codes);
        StringBuilder checked_issues = new StringBuilder();
        StringBuilder cppIssues = new StringBuilder();
        String[] issueIds = new String[issues.size()];
        int idx = 0;
        for (Issue issue : issues) {
            // The issue lookup uses the database collation. Authorize the stored code as well
            // when its spelling differs from the request before using its ID to read any notes.
            String code = issue.getCode();
            if (checkedCodes.add(code) && !canReadIssueCode(loggedInInfo, demoNo, code)) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return NONE;
            }
            checked_issues.append("&issue_id=" + String.valueOf(issue.getId()));
            if (idx > 0) {
                cppIssues.append(";");
            }
            cppIssues.append(issue.getId()).append(";")
                    .append(io.github.carlos_emr.carlos.utility.SafeEncode.forUriComponent(issue.getCode())).append(";")
                    .append(io.github.carlos_emr.carlos.utility.SafeEncode.forUriComponent(issue.getDescription()));
            issueIds[idx] = String.valueOf(issue.getId());
            idx++;
        }

        // set save Url
        String chartToken = ChartProgramContext.token(request);
        String addUrl = request.getContextPath() + "/CaseManagementEntry?method=issueNoteSave"
                + (chartToken == null ? "" : "&chartContext=" + chartToken) + "&providerNo=" + providerNo + "&demographicNo=" + demoNo + "&appointmentNo=" + appointmentNo + "&noteId=";
        request.setAttribute("addUrl", addUrl);
        request.setAttribute("cppIssue", cppIssues.toString());

        // set issueIds for retrieving history
        request.setAttribute("issueIds", StringUtils.join(issueIds, ","));

        // need to apply issue filter
        notes = caseManagementMgr.getActiveNotes(demoNo, issueIds);
        // Password/unlock flows have been removed, so legacy locked notes remain visible.

        logger.debug("FETCHED {} NOTES filtered by {}", notes.size(), LogSafe.sanitize(StringUtils.join(issueIds, ",")));
        logger.debug("REFERER {}", LogSafe.sanitize(request.getRequestURL().toString()));

        String programId = ChartProgramContext.resolve(request);

        if (programId == null || programId.length() == 0) {
            programId = "0";
        }

        notes = caseManagementMgr.filterNotes(loggedInInfo, providerNo, notes, programId);
        this.caseManagementMgr.getEditors(notes);

        request.setAttribute("NoteExts", noteExtensions(notes));
        request.setAttribute("Notes", notes);

        boolean isJsonRequest = request.getParameter("json") != null && request.getParameter("json").equalsIgnoreCase("true");
        if (isJsonRequest) {
            HashMap<String, Object> hashMap = new HashMap<String, Object>();

            List<HashMap<String, Object>> notesList = new ArrayList<HashMap<String, Object>>();
            for (Object cmn : notes)
                notesList.add((HashMap<String, Object>) ((CaseManagementNote) cmn).getMap());

            hashMap.put("Items", notesList);
            hashMap.put("RightURL", addUrl);
            hashMap.put("Issues", issues);

            ObjectNode json = objectMapper.valueToTree(hashMap);
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            response.getOutputStream().write(json.toString().getBytes());
            return null;
        }

        // Use include() for XHR requests to prevent Tomcat 11 from closing the output
        // stream at the 8KB buffer boundary when Struts performs a forward() dispatch.
        // Includes the underlying JSP directly rather than the action gate because web.xml
        // only maps the Struts filter for REQUEST+FORWARD (not INCLUDE), so an action target
        // on RequestDispatcher.include() would not route through Struts.
        // The viewNotes.jsp render just outputs the notes this method already filtered —
        // listNotes() checks each requested and resolved issue code before reading notes, so the
        // include does not widen authorization.
        // RequestNegotiation.isAjax, not an exact header match: CSRFGuard's client script
        // appends its own marker to X-Requested-With, so a jQuery $.ajax call arrives as
        // "XMLHttpRequest, OWASP CSRFGuard Project" and an equals check would fall through
        // to the named result, reinstating the truncation this branch exists to avoid.
        if (RequestNegotiation.isAjax(request)) {
            request.getRequestDispatcher("/WEB-INF/jsp/casemgmt/viewNotes.jsp").include(request, response);
            return NONE;
        }

        return "listNotes";
    }

    /**
     * Loads and renders multiple CPP note panels in a single HTTP POST request while preserving
     * per-quadrant authorization, collation checks, request-attribute isolation, and failure
     * boundaries.
     *
     * <p>Each panel is authorized independently via {@link #canReadIssueCode(LoggedInInfo, String, String)}
     * and rendered through {@code /WEB-INF/jsp/casemgmt/viewNotes.jsp} inside a scoped parameter
     * overlay and buffered response wrapper so a single forbidden or failing quadrant never causes
     * sibling quadrants to fail or receive another panel's attributes.
     *
     * @return String {@link #NONE} after writing a JSON payload with per-panel status and HTML
     * @throws Exception if an unrecoverable servlet I/O error occurs while writing the response
     * @since 2026-12-25
     */
    public String listNotesBatch() throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        String demoNo = requestPatientOrBadRequest();
        if (demoNo == null) {
            return NONE;
        }
        PatientRecordAccess.require(securityInfoManager(), loggedInInfo, demoNo, "_eChart", "r");
        PatientRecordAccess.require(securityInfoManager(), loggedInInfo, demoNo, "_casemgmt.notes", "r");

        String providerNo;
        try {
            providerNo = getProviderNo(request);
        } catch (IllegalArgumentException invalidProvider) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        String[] panelIds = request.getParameterValues("panelId");
        String[] panelIssueCodes = request.getParameterValues("panelIssueCode");
        String[] panelTitles = request.getParameterValues("panelTitle");
        String[] panelHcs = request.getParameterValues("panelHc");

        if (panelIds == null || panelIds.length == 0
                || panelIds.length > CppBatchPanelSupport.MAX_BATCH_PANELS
                || panelIssueCodes == null || panelIssueCodes.length != panelIds.length
                || panelTitles == null || panelTitles.length != panelIds.length
                || panelHcs == null || panelHcs.length != panelIds.length) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        for (int i = 0; i < panelIds.length; i++) {
            if (!CppBatchPanelSupport.isValidPanelId(panelIds[i])
                    || StringUtils.isBlank(panelIssueCodes[i])
                    || !CppBatchPanelSupport.isValidPanelTitle(panelTitles[i])
                    || !CppBatchPanelSupport.isValidPanelHc(panelHcs[i])) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
        }

        if (!caseManagementMgr.isClientInProgramDomain(providerNo, demoNo)) {
            throw new SecurityException("Patient program domain access denied");
        }

        String appointmentNo = request.getParameter("appointment_no");
        String chartToken = ChartProgramContext.token(request);
        String addUrl = request.getContextPath() + "/CaseManagementEntry?method=issueNoteSave"
                + (chartToken == null ? "" : "&chartContext=" + chartToken)
                + "&providerNo=" + providerNo + "&demographicNo=" + demoNo
                + "&appointmentNo=" + appointmentNo + "&noteId=";
        String programId = ChartProgramContext.resolve(request);
        if (programId == null || programId.isEmpty()) {
            programId = "0";
        }

        String[] scopedAttributes = {"identUrl", "addUrl", "cppIssue", "issueIds", "NoteExts", "Notes", "ctx"};
        Map<String, Object> priorAttributes = new HashMap<>();
        for (String attr : scopedAttributes) {
            priorAttributes.put(attr, request.getAttribute(attr));
        }

        ObjectNode payload = objectMapper.createObjectNode();
        ArrayNode panelsArray = payload.putArray("panels");

        try {
            for (int i = 0; i < panelIds.length; i++) {
                String panelId = panelIds[i];
                String issueCode = panelIssueCodes[i];
                String title = panelTitles[i];
                String hc = panelHcs[i];
                ObjectNode panelNode = panelsArray.addObject();
                panelNode.put("id", panelId);

                try {
                    clearBatchPanelAttributes();
                    if (!canReadIssueCode(loggedInInfo, demoNo, issueCode)) {
                        panelNode.put("status", HttpServletResponse.SC_FORBIDDEN);
                        continue;
                    }

                    Set<String> checkedCodes = new HashSet<>();
                    checkedCodes.add(issueCode);
                    List<Issue> issues = caseManagementMgr.getIssueInfoByCode(providerNo, new String[]{issueCode});
                    StringBuilder cppIssues = new StringBuilder();
                    String[] issueIds = new String[issues.size()];
                    boolean forbidden = false;
                    int idx = 0;
                    for (Issue issue : issues) {
                        String resolvedCode = issue.getCode();
                        if (checkedCodes.add(resolvedCode) && !canReadIssueCode(loggedInInfo, demoNo, resolvedCode)) {
                            forbidden = true;
                            break;
                        }
                        if (idx > 0) {
                            cppIssues.append(";");
                        }
                        cppIssues.append(issue.getId()).append(";")
                                .append(io.github.carlos_emr.carlos.utility.SafeEncode.forUriComponent(resolvedCode)).append(";")
                                .append(io.github.carlos_emr.carlos.utility.SafeEncode.forUriComponent(issue.getDescription()));
                        issueIds[idx] = String.valueOf(issue.getId());
                        idx++;
                    }
                    if (forbidden) {
                        panelNode.put("status", HttpServletResponse.SC_FORBIDDEN);
                        continue;
                    }

                    Collection<CaseManagementNote> notes = caseManagementMgr.getActiveNotes(demoNo, issueIds);
                    notes = caseManagementMgr.filterNotes(loggedInInfo, providerNo, notes, programId);
                    this.caseManagementMgr.getEditors(notes);

                    String identUrl = CppBatchPanelSupport.buildIdentUrl(
                            hc, chartToken, providerNo, demoNo, issueCode, title, panelId, appointmentNo);
                    request.setAttribute("identUrl", identUrl);
                    request.setAttribute("addUrl", addUrl);
                    request.setAttribute("cppIssue", cppIssues.toString());
                    request.setAttribute("issueIds", StringUtils.join(issueIds, ","));
                    request.setAttribute("NoteExts", noteExtensions(notes));
                    request.setAttribute("Notes", notes);

                    Map<String, String> overrides = new LinkedHashMap<>();
                    overrides.put("hc", hc);
                    overrides.put("cmd", panelId);
                    overrides.put("title", title);
                    overrides.put("issue_code", issueCode);
                    overrides.put("demographicNo", demoNo);
                    if (appointmentNo != null) {
                        overrides.put("appointment_no", appointmentNo);
                    }

                    RequestDispatcher dispatcher = request.getRequestDispatcher("/WEB-INF/jsp/casemgmt/viewNotes.jsp");
                    if (dispatcher == null) {
                        panelNode.put("status", HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                        continue;
                    }

                    CppBatchPanelSupport.ScopedPanelRequestWrapper panelRequest =
                            new CppBatchPanelSupport.ScopedPanelRequestWrapper(request, overrides, identUrl);
                    CppBatchPanelSupport.BufferingPanelResponseWrapper panelResponse =
                            new CppBatchPanelSupport.BufferingPanelResponseWrapper(response);
                    dispatcher.include(panelRequest, panelResponse);

                    if (panelResponse.isRedirected()
                            || panelResponse.getCapturedStatus() == HttpServletResponse.SC_FORBIDDEN) {
                        panelNode.put("status", HttpServletResponse.SC_FORBIDDEN);
                    } else if (panelResponse.getCapturedStatus() >= HttpServletResponse.SC_BAD_REQUEST) {
                        panelNode.put("status", panelResponse.getCapturedStatus());
                    } else {
                        panelNode.put("status", HttpServletResponse.SC_OK);
                        panelNode.put("html", panelResponse.getCapturedContent());
                    }
                } catch (RuntimeException | ServletException | IOException e) {
                    logger.error("Failed to render batched CPP panel {}", LogSafe.sanitize(panelId), e);
                    panelNode.put("status", HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                } finally {
                    clearBatchPanelAttributes();
                }
            }
        } finally {
            for (String attr : scopedAttributes) {
                Object previous = priorAttributes.get(attr);
                if (previous == null) {
                    request.removeAttribute(attr);
                } else {
                    request.setAttribute(attr, previous);
                }
            }
        }

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Cache-Control", "no-store");
        objectMapper.writer().without(com.fasterxml.jackson.core.JsonGenerator.Feature.AUTO_CLOSE_TARGET)
                .writeValue(response.getWriter(), payload);
        return NONE;
    }

    /**
     * Reads the extensions fetched with the notes, for the single and the batched CPP panels alike.
     * One {@code getExtByNote} call per note would bring back a query for every note in the panel.
     */
    private static List<CaseManagementNoteExt> noteExtensions(Collection<CaseManagementNote> notes) {
        // Keep visible note order and the newest-first order of getExtByNote within each set.
        List<CaseManagementNoteExt> extensions = new ArrayList<>();
        Comparator<CaseManagementNoteExt> newestFirst = Comparator.comparing(CaseManagementNoteExt::getId).reversed();
        for (CaseManagementNote note : notes) {
            if (note != null && note.getId() != null && note.getExtend() != null) {
                note.getExtend().stream().sorted(newestFirst).forEachOrdered(extensions::add);
            }
        }
        return extensions;
    }

    private void clearBatchPanelAttributes() {
        request.removeAttribute("identUrl");
        request.removeAttribute("addUrl");
        request.removeAttribute("cppIssue");
        request.removeAttribute("issueIds");
        request.removeAttribute("NoteExts");
        request.removeAttribute("Notes");
    }

    private boolean canReadIssueCode(LoggedInInfo loggedInInfo, String demoNo, String code) {
        return canReadIssueCode(securityInfoManager(), loggedInInfo, demoNo, code);
    }

    /**
     * Whether a login may read the notes of one CPP issue code for a patient: {@code _casemgmt.notes}
     * read with the optional {@code "_" + code} override, and for the four sections that have one,
     * the section's {@code _newCasemgmt.*} read. ChartSpace's history boxes (#4349) make the same
     * check, so a box is closed there exactly when its notes are refused here.
     *
     * @param securityInfoManager SecurityInfoManager resolving live active roles and privileges
     * @param loggedInInfo        LoggedInInfo the signed-in user
     * @param demoNo              String the patient
     * @param code                String the CPP issue code, such as {@code RiskFactors}
     * @return boolean {@code true} when the issue's notes may be read
     */
    public static boolean canReadIssueCode(SecurityInfoManager securityInfoManager, LoggedInInfo loggedInInfo,
                                           String demoNo, String code) {
        return io.github.carlos_emr.carlos.casemgmt.service.ChartIssueAccess.canReadIssueCode(
                securityInfoManager, loggedInInfo, demoNo, code);
    }

    private String resolveLiveRoleCsv(LoggedInInfo loggedInInfo) {
        return resolveLiveRoleCsv(securityInfoManager(), loggedInInfo);
    }

    /**
     * The login's live active role names, trimmed and joined by commas, set on the note list's
     * criteria as the legacy list sets them ({@code NoteSelectionCriteria.setUserRole}). No note
     * selection reads them: notes are chosen by program and by the role each note was written under.
     * ChartSpace's note search (#4349) passes the same names, which there only separate its cache
     * entries.
     *
     * @param securityInfoManager SecurityInfoManager resolving live active roles
     * @param loggedInInfo        LoggedInInfo the signed-in user
     * @return String the role names, comma-separated; empty when the login has none
     */
    public static String resolveLiveRoleCsv(SecurityInfoManager securityInfoManager, LoggedInInfo loggedInInfo) {
        StringJoiner joiner = new StringJoiner(",");
        for (io.github.carlos_emr.carlos.model.security.Secuserrole role : securityInfoManager.getRoles(loggedInInfo)) {
            if (StringUtils.isNotBlank(role.getRoleName())) {
                joiner.add(role.getRoleName().trim());
            }
        }
        return joiner.toString();
    }

    public String search() throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) throw new SecurityException("missing session");
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        String programId = ChartProgramContext.resolve(request);

        String demoNo = requestPatientOrBadRequest();
        if (demoNo == null) {
            return NONE;
        }
        PatientRecordAccess.require(securityInfoManager(), loggedInInfo, demoNo, "_eChart", "r");
        PatientRecordAccess.require(securityInfoManager(), loggedInInfo, demoNo, "_casemgmt.notes", "r");
        if (!caseManagementMgr.isClientInProgramDomain(providerNo, demoNo)) {
            throw new SecurityException("Patient program domain access denied");
        }
        CaseManagementSearchBean searchBean = new CaseManagementSearchBean(demoNo);
        searchBean.setSearchEncounterType(this.getSearchEncounterType());
        searchBean.setSearchEndDate(this.getSearchEndDate());
        searchBean.setSearchProgramId(this.getSearchProgramId());
        searchBean.setSearchProviderNo(this.getSearchProviderNo());
        if (filtersNotesByRole()) {
            searchBean.setSearchRoleId(this.getSearchRoleId());
        }
        searchBean.setSearchStartDate(this.getSearchStartDate());
        searchBean.setSearchText(this.getSearchText());
        List<CaseManagementNote> results = caseManagementMgr.search(searchBean);
        // Password/unlock flows have been removed, so legacy locked notes remain visible.
        Collection<CaseManagementNote> filtered1 = results;
        
        List<CaseManagementNote> filteredResults =
                caseManagementMgr.filterNotes(loggedInInfo, providerNo, filtered1, programId);

        List<CaseManagementNote> sortedResults = sortNotes_old(filteredResults, this.getNote_sort());
        request.setAttribute("search_results", sortedResults);
        return view();
    }

    private List<CaseManagementNote> sortNotes_old(Collection<CaseManagementNote> notes, String field) {
        logger.debug("Sorting notes by field: {}", LogSafe.sanitize(field));

        ArrayList<CaseManagementNote> resultsSorted = new ArrayList<CaseManagementNote>(notes);

        if (field == null || field.equals("") || field.equals("update_date")) {
            return resultsSorted;
        }

        if (field.equals("providerName")) {
            Collections.sort(resultsSorted, CaseManagementNote.getProviderComparator());
        }
        if (field.equals("programName")) {
            Collections.sort(resultsSorted, CaseManagementNote.getProgramComparator());
        }
        if (field.equals("roleName")) {
            Collections.sort(resultsSorted, CaseManagementNote.getRoleComparator());
        }
        if (field.equals("observation_date_asc")) {
            Collections.sort(resultsSorted, CaseManagementNote.observationDateComparator(true));
        }
        if (field.equals("observation_date_desc")) {
            Collections.sort(resultsSorted, CaseManagementNote.noteObservationDateComparator);
        }

        return resultsSorted;
    }

    private ArrayList<NoteDisplay> sortNotes(ArrayList<NoteDisplay> notes, String field) {
        logger.debug("Sorting notes by field: {}", LogSafe.sanitize(field));

        if (field == null || field.equals("") || field.equals("update_date")) {
            return notes;
        }

        if (field.equals("providerName")) {
            Collections.sort(notes, NoteDisplay.noteProviderComparator);
        }
        if (field.equals("programName")) {
            Collections.sort(notes, NoteDisplay.noteRoleComparator);
        }
        if (field.equals("observation_date_asc")) {
            Collections.sort(notes, NoteDisplay.observationDateComparator(true));
        }
        if (field.equals("observation_date_desc")) {
            Collections.sort(notes, NoteDisplay.noteObservationDateComparator);
        }

        return notes;
    }

    private ArrayList<NoteDisplay> applyRoleFilter(ArrayList<NoteDisplay> notes, String[] roleId) {

        if (roleId == null || hasRole(roleId, "a")) return (notes);

        ArrayList<NoteDisplay> filteredNotes = new ArrayList<NoteDisplay>();

        for (NoteDisplay note : notes) {
            if (hasRole(roleId, note.getRoleName())) filteredNotes.add(note);
        }

        return filteredNotes;
    }

    private static boolean hasRole(String[] roleId, String role) {
        for (String s : roleId) {
            if (s.equals(role)) return (true);
        }

        return (false);
    }

    private ArrayList<NoteDisplay> applyProviderFilter(ArrayList<NoteDisplay> notes, String[] providerName) {
        ArrayList<NoteDisplay> filteredNotes = new ArrayList<NoteDisplay>();

        // no list, or empty list, or list of no providers
        if (providerName == null || providerName.length == 0 || providerName[0].length() == 0) return (notes);

        for (NoteDisplay note : notes) {
            String tempName = note.getProviderName();

            for (String temp : providerName) {
                if (tempName.equals(temp)) filteredNotes.add(note);
            }
        }

        return filteredNotes;
    }

    /*
     * Retrieve CPP issuesIf not in session, load them
     */
    protected Map<String, Issue> getCPPIssues(HttpServletRequest request, String providerNo) {
        @SuppressWarnings("unchecked")
        Map<String, Issue> issues = (HashMap<String, Issue>) request.getSession().getAttribute("CPPIssues");
        if (issues == null) {
            String[] issueCodes = {"SocHistory", "MedHistory", "Concerns", "Reminders", "FamHistory", "RiskFactors"};
            issues = new HashMap<String, Issue>();
            for (String issue : issueCodes) {
                List<Issue> i = caseManagementMgr.getIssueInfoByCode(providerNo, issue);
                issues.put(issue, i.get(0));
            }

            request.getSession().setAttribute("CPPIssues", issues); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
        }
        return issues;
    }

    public String addToDx() throws Exception {
        // This writes a Disease Registry code, so it takes a POST from someone who may write the
        // patient's registry and open the patient's record. No page calls it any more; it answered
        // a GET, with no privilege check at all.
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        // Resolved before anything is written: this adds a Disease Registry code to the patient.
        String demoNo = requestPatientOrBadRequest();
        if (demoNo == null) {
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager().hasPrivilege(loggedInInfo, "_dxresearch", SecurityInfoManager.WRITE, demoNo)
                || !securityInfoManager().isAllowedAccessToPatientRecord(loggedInInfo, Integer.valueOf(demoNo))) {
            throw new SecurityException("missing required sec object (_dxresearch)");
        }
        String codingSystem = null;
        Properties dxProps = new Properties();
        try {
            InputStream is = getClass().getResourceAsStream("/caisi_issues_dx.properties");
            dxProps.load(is);
            codingSystem = dxProps.getProperty("coding_system");
        } catch (IOException e) {
            logger.warn("Unable to load Dx properties file");
        }

        this.caseManagementMgr.saveToDx(loggedInInfo, demoNo, request.getParameter("issue_code"), codingSystem, false);

        return view();
    }

    public boolean hasPrivilege(String objectName, String roleName) {
        Vector<Object> v = OscarRoleObjectPrivilege.getPrivilegeProp(objectName);
        return OscarRoleObjectPrivilege.checkPrivilege(roleName, v, SecurityInfoManager.READ);
    }

    public static String getNoteColour(NoteDisplay noteDisplay) {
        // set all colors
        String blackColour = "FFFFFF";
        String documentColour = "color:#" + blackColour + ";background-color:#" + Colour.getInstance().documents + ";";
        String eFormsColour = "color:#" + blackColour + ";background-color:#" + Colour.getInstance().eForms + ";";
        String formsColour = "color:#" + blackColour + ";background-color:#" + Colour.getInstance().forms + ";";
        String rxColour = "color:#" + blackColour + ";background-color:#" + Colour.getInstance().rx + ";";
        String invoiceColour = "color:#" + blackColour + ";background-color:#" + Colour.getInstance().invoices + ";";
        String ticklerNoteColour = "color:#" + blackColour + ";background-color:#" + Colour.getInstance().ticklerNotes + ";";
        String externalNoteColour = "color:#" + blackColour + ";background-color:#" + Colour.getInstance().externalNotes + ";";
        String emailNoteColour = "color:#" + blackColour + ";background-color:#" + Colour.getInstance().emailNotes + ";";
        String bgColour = "color:#000000;background-color:#CCCCFF;";

        if (noteDisplay.isCpp()) {
            bgColour = "color:#FFFFFF;background-color:#" + getCppColour(noteDisplay) + ";";
            if (noteDisplay.isTicklerNote()) {
                bgColour = ticklerNoteColour;
            } else if (noteDisplay.isExternalNote()) {
                bgColour = externalNoteColour;
            }
        } else if (noteDisplay.isDocument()) {
            bgColour = documentColour;
        } else if (noteDisplay.isRxAnnotation()) {
            bgColour = rxColour;
        } else if (noteDisplay.isEformData()) {
            bgColour = eFormsColour;
        } else if (noteDisplay.isEncounterForm()) {
            bgColour = formsColour;
        } else if (noteDisplay.isInvoice()) {
            bgColour = invoiceColour;
        } else if (noteDisplay.isEmailNote()) {
            bgColour = emailNoteColour;
        }

        return (bgColour);
    }

    private static String getCppColour(NoteDisplay noteDisplay) {
        Colour colour = Colour.getInstance();

        if (noteDisplay.containsIssue("OMeds")) return (colour.omed);
        else if (noteDisplay.containsIssue("FamHistory")) return (colour.familyHistory);
        else if (noteDisplay.containsIssue("RiskFactors")) return (colour.riskFactors);
        else if (noteDisplay.containsIssue("SocHistory")) return (colour.socialHistory);
        else if (noteDisplay.containsIssue("MedHistory")) return (colour.medicalHistory);
        else if (noteDisplay.containsIssue("Concerns")) return (colour.ongoingConcerns);
        else if (noteDisplay.containsIssue("Reminders")) return (colour.reminders);
        else return colour.prevention;
    }

    public static CaseManagementNote getLatestCppNote(String demographicNo, long issueId, int appointmentNo, boolean filterByAppointment) {
        CaseManagementManager caseManagementMgr = (CaseManagementManager) SpringUtils.getBean(CaseManagementManager.class);
        Collection<CaseManagementNote> notes = caseManagementMgr.getActiveNotes(demographicNo, new String[]{String.valueOf(issueId)});
        List<CaseManagementNote> filteredNotes = new ArrayList<CaseManagementNote>();

        if (notes.size() == 0) {
            return null;
        }
        if (filterByAppointment) {
            for (CaseManagementNote note : notes) {
                if (note.getAppointmentNo() == appointmentNo) {
                    filteredNotes.add(note);
                }
            }
            if (filteredNotes.size() == 0) {
                return null;
            }
        } else {
            filteredNotes.addAll(notes);
        }
        return filteredNotes.iterator().next();
    }

    public static String getCppAdditionalData(Long noteId, String issueCode, List<CaseManagementNoteExt> noteExts, CppPreferencesUIBean prefsBean) {
        if (prefsBean.getEnable() == null || !prefsBean.getEnable().equals("on")) {
            return new String();
        }
        String issueCodeArr[] = issueCode.split(";");
        StringBuilder sb = new StringBuilder();
        if (issueCodeArr[1].equals("SocHistory")) {
            if (prefsBean.getSocialHxStartDate().equals("on")) {
                sb.append("Start Date:" + getNoteExt(noteId, "Start Date", noteExts));
            }
            if (prefsBean.getSocialHxResDate().equals("on")) {
                if (sb.length() > 0) {
                    sb.append(" ");
                }
                sb.append("Resolution Date:" + getNoteExt(noteId, "Resolution Date", noteExts));
            }
        }
        if (issueCodeArr[1].equals("Reminders")) {
            if (prefsBean.getRemindersStartDate().equals("on")) {
                sb.append("Start Date:" + getNoteExt(noteId, "Start Date", noteExts));
            }
            if (prefsBean.getRemindersResDate().equals("on")) {
                if (sb.length() > 0) {
                    sb.append(" ");
                }
                sb.append("Resolution Date:" + getNoteExt(noteId, "Resolution Date", noteExts));
            }
        }
        if (issueCodeArr[1].equals("Concerns")) {
            if (prefsBean.getOngoingConcernsStartDate().equals("on")) {
                sb.append("Start Date:" + getNoteExt(noteId, "Start Date", noteExts));
            }
            if (prefsBean.getOngoingConcernsResDate().equals("on")) {
                if (sb.length() > 0) {
                    sb.append(" ");
                }
                sb.append("Resolution Date:" + getNoteExt(noteId, "Resolution Date", noteExts));
            }
            if (prefsBean.getOngoingConcernsProblemStatus().equals("on")) {
                if (sb.length() > 0) {
                    sb.append(" ");
                }
                sb.append("Status:" + getNoteExt(noteId, "Problem Status", noteExts));
            }
        }
        if (issueCodeArr[1].equals("MedHistory")) {
            if (prefsBean.getMedHxStartDate().equals("on")) {
                sb.append("Start Date:" + getNoteExt(noteId, "Start Date", noteExts));
            }
            if (prefsBean.getMedHxResDate().equals("on")) {
                if (sb.length() > 0) {
                    sb.append(" ");
                }
                sb.append("Resolution Date:" + getNoteExt(noteId, "Resolution Date", noteExts));
            }
            if (prefsBean.getMedHxProcedureDate().equals("on")) {
                if (sb.length() > 0) {
                    sb.append(" ");
                }
                sb.append("Procedure Date:" + getNoteExt(noteId, "Procedure Date", noteExts));
            }
            if (prefsBean.getMedHxTreatment().equals("on")) {
                if (sb.length() > 0) {
                    sb.append(" ");
                }
                sb.append("Treatment:" + getNoteExt(noteId, "Treatment", noteExts));
            }
        }
        if (issueCodeArr[1].equals("RiskFactors")) {
            if (prefsBean.getRiskFactorsStartDate().equals("on")) {
                sb.append("Start Date:" + getNoteExt(noteId, "Start Date", noteExts));
            }
            if (prefsBean.getRiskFactorsResDate().equals("on")) {
                if (sb.length() > 0) {
                    sb.append(" ");
                }
                sb.append("Resolution Date:" + getNoteExt(noteId, "Resolution Date", noteExts));
            }
        }
        if (issueCodeArr[1].equals("OMeds")) {
            if (prefsBean.getOtherMedsStartDate().equals("on")) {
                sb.append("Start Date:" + getNoteExt(noteId, "Start Date", noteExts));
            }
            if (prefsBean.getOtherMedsResDate().equals("on")) {
                if (sb.length() > 0) {
                    sb.append(" ");
                }
                sb.append("Resolution Date:" + getNoteExt(noteId, "Resolution Date", noteExts));
            }
        }
        if (issueCodeArr[1].equals("FamHistory")) {
            if (prefsBean.getFamilyHistoryStartDate().equals("on")) {
                sb.append("Start Date:" + getNoteExt(noteId, "Start Date", noteExts));
            }
            if (prefsBean.getFamilyHistoryResDate().equals("on")) {
                if (sb.length() > 0) {
                    sb.append(" ");
                }
                sb.append("Resolution Date:" + getNoteExt(noteId, "Resolution Date", noteExts));
            }
            if (prefsBean.getFamilyHistoryTreatment().equals("on")) {
                if (sb.length() > 0) {
                    sb.append(" ");
                }
                sb.append("Treatment:" + getNoteExt(noteId, "Treatment", noteExts));
            }
            if (prefsBean.getFamilyHistoryRelationship().equals("on")) {
                if (sb.length() > 0) {
                    sb.append(" ");
                }
                sb.append("Relationship:" + getNoteExt(noteId, "Relationship", noteExts));
            }
        }
        if (sb.length() > 0) {
            sb.insert(0, " (");
            sb.append(")");
        }
        return sb.toString();
    }

    static String getNoteExt(Long noteId, String key, List<CaseManagementNoteExt> lcme) {
        for (CaseManagementNoteExt cme : lcme) {
            if (cme.getNoteId().equals(noteId) && cme.getKeyVal().equals(key)) {
                String val = null;

                if (key.contains(" Date")) {
                    val = UtilDateUtilities.DateToString(cme.getDateValue(), "yyyy-MM-dd");
                } else {
                    val = Encode.forJavaScript(cme.getValue());
                }
                return val;
            }
        }
        return "";
    }

    public String viewNotesOpt() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        HttpSession se = request.getSession();
        if (se.getAttribute("userrole") == null) {
            return "expired";
        }

        String demoNo = requestPatientOrBadRequest();
        if (demoNo == null) {
            return NONE;
        }
        PatientRecordAccess.require(securityInfoManager(), loggedInInfo, demoNo, "_eChart", "r");
        PatientRecordAccess.require(securityInfoManager(), loggedInInfo, demoNo, "_casemgmt.notes", "r");

        logger.debug("is client in program");
        // need to check to see if the client is in our program domain
        // if not...don't show this screen!
        if (!caseManagementMgr.isClientInProgramDomain(loggedInInfo.getLoggedInProviderNo(), demoNo)) {
            return "domain-error";
        }
        String programId = ChartProgramContext.resolve(request);

        NoteSelectionCriteria criteria = new NoteSelectionCriteria();
        if (request.getParameter("numToReturn") != null && request.getParameter("numToReturn").length() > 0) {
            criteria.setMaxResults(ConversionUtils.fromIntString(request.getParameter("numToReturn")));
        }

        String offset = request.getParameter("offset");
        if (offset != null && !offset.trim().equals("0")) {
            // in case offset is configured, make sure it's set on the criteria...
            criteria.setFirstResult(ConversionUtils.fromIntString(offset));
        }
        criteria.setDemographicId(ConversionUtils.fromIntString(demoNo));
        criteria.setUserRole(resolveLiveRoleCsv(loggedInInfo));
        criteria.setUserName(loggedInInfo.getLoggedInProviderNo());

        // The editor's handoff is this patient's own: unkeyed, another chart's note list consumed
        // it (issue #4673). The filters applied here used to be copied into login-wide session
        // attributes too, for chart-print helpers that nothing called; that copy is gone.
        getParamOrSession("note_sort", demoNo)
            .ifPresent(criteria::setNoteSort);

        getParamsOrSession("filter_roles", demoNo).ifPresent(criteria.getRoles()::addAll);
        Optional<List<String>> providers = getParamsOrSession("filter_providers", demoNo);
        Optional<List<String>> legacyProviders = getParamsOrSession("filter_provider", demoNo);
        if (providers.isEmpty()) providers = legacyProviders;
        providers.ifPresent(criteria.getProviders()::addAll);
        getParamsOrSession("issues", demoNo).ifPresent(criteria.getIssues()::addAll);

        // Only set programId if it's valid (not null, not empty, not "0")
        if (programId != null && !programId.trim().isEmpty() && !programId.equals("0")) {
            criteria.setProgramId(programId);
        }

        if (logger.isDebugEnabled()) {
            logger.debug("SEARCHING FOR NOTES WITH CRITERIA: {}", LogSafe.sanitize(String.valueOf(criteria)));
        }

        NoteSelectionResult result = noteService.findNotes(loggedInInfo, criteria);

        if (logger.isDebugEnabled()) {
            logger.debug("FOUND: {}", LogSafe.sanitize(String.valueOf(result)));
            for (NoteDisplay nd : result.getNotes()) {
                // the note ID is LogSafe-sanitized; the other value is a Java class name.
                // nosemgrep: carlos.crlf-injection-logs
                logger.debug("   {} noteId={}", nd.getClass().getSimpleName(), LogSafe.sanitize(String.valueOf(nd.getNoteId())));
            }
        }

        if (result.isMoreNotes()) {
            request.setAttribute("moreNotes", true);
        }
        request.setAttribute("notesToDisplay", result.getNotes());
        // ChartNotesAjax.jsp shortens notes older than the provider's stale date and, with the single-line
        // format preference, folds them onto one line with their date. It reads both preferences from the
        // request, as the viewCurrentIssuesTab paths set them; without them it applied a one-year stale date
        // to everyone and never used the single-line format.
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        request.setAttribute(UserProperty.STALE_NOTEDATE, caseManagementMgr.getUserProperty(providerNo, UserProperty.STALE_NOTEDATE));
        request.setAttribute(UserProperty.STALE_FORMAT, caseManagementMgr.getUserProperty(providerNo, UserProperty.STALE_FORMAT));
        return "ajaxDisplayNotes";
    }

    /**
     * Returns the requested tab if it is a known tab identifier, or the default tab otherwise.
     * This whitelist check prevents trust boundary violations (CWE-501) by ensuring that only
     * server-defined tab names are accepted from untrusted HTTP request parameters.
     *
     * @param tabParam the raw tab parameter value from the HTTP request (may be null)
     * @return a validated tab name; never null
     */
    private String getValidatedTab(String tabParam) {
        return tabParam != null && VALID_TABS.contains(tabParam) ? tabParam : CaseManagementViewFormBean.tabs[0];
    }

    // Gets the parameters or attributes that are connected to the inputted name
    // Works for string outputs
    private Optional<String> getParamOrSession(String name, String demoNo) {
        HttpSession session = request.getSession();
        String handoff = ChartSessionKeys.noteFilterHandoff(name, demoNo);
        String val = request.getParameter(name);
        if (val == null) {
            val = (String) session.getAttribute(handoff);
        }
        // This is a one-use handoff from this patient's editor, even when the request overrides it.
        session.removeAttribute(handoff);
        return Optional.ofNullable(val).filter(s -> !s.isEmpty());
    }

    // Gets the parameters, or this patient's editor handoff, connected to the inputted name.
    // Works for Array and List string outputs
    private Optional<List<String>> getParamsOrSession(String name, String demoNo) {
        HttpSession session = request.getSession();
        String handoff = ChartSessionKeys.noteFilterHandoff(name, demoNo);
        String[] vals = request.getParameterValues(name);
        if (vals == null) {
            Object o = session.getAttribute(handoff);
            if      (o instanceof String[]) vals = (String[]) o;
            else if (o instanceof String)   vals = new String[]{(String) o};
        }
        // Do not let an overridden filter reappear when a later request clears it.
        session.removeAttribute(handoff);
        return Optional.ofNullable(vals).map(Arrays::asList);
    }

    @FormField
    private String demographicNo;
    @FormField
    private String providerNo;
    @FormField
    private String issues[];
    @FormField
    private String note_view = "summary";
    @FormField
    private String prescipt_view = "current";
    @FormField
    private String tab;
    @FormField
    private String vlCountry = "";
    @FormField
    private String rootCompURL = "";
    @FormField
    private String hideActiveIssue = "true";

    @FormField
    private CaseManagementCPP cpp = new CaseManagementCPP();
    @FormField
    private EncounterWindow ectWin = new EncounterWindow();
    public static final String[] tabs = {"Current Issues", "Client History", "Allergies", "Prescriptions", "Reminders", "Ticklers", "Search"};
    private File imageFile;

    @FormField
    private String searchStartDate;
    @FormField
    private String searchEndDate;
    @FormField
    private int searchRoleId;
    @FormField
    private String searchProviderNo;
    @FormField
    private int searchProgramId;
    @FormField
    private String searchText;
    @FormField
    private String searchEncounterType;
    @FormField
    private String note_sort = null;
    @FormField
    private String filter_provider = "";
    @FormField
    private String filter_providers[];
    @FormField
    private String filter_roles[];
    @FormField
    private long formId;
    @FormField
    private int noteId;

    public EncounterWindow getEctWin() {
        return this.ectWin;
    }

    public void setEctWin(EncounterWindow ectWin) {
        this.ectWin = ectWin;
    }

    public String getNote_sort() {
        return note_sort;
    }

    public void setNote_sort(String note_sort) {
        this.note_sort = note_sort;
    }

    public File getImageFile() {
        return imageFile;
    }

    // Not a @StrutsParameter: Struts 7 never binds an uploaded file from request parameters, so the
    // annotation bound nothing, and a request value must never name a server-side file (#2212).
    public void setImageFile(File imageFile) {
        this.imageFile = imageFile;
    }

    public CaseManagementCPP getCpp() {
        return this.cpp;
    }

    public void setCpp(CaseManagementCPP cpp) {
        this.cpp = cpp;
    }

    public String getVlCountry() {
        return vlCountry;
    }

    public void setVlCountry(String vlCountry) {
        this.vlCountry = vlCountry;
    }

    public String getRootCompURL() {
        return rootCompURL;
    }

    public void setRootCompURL(String rootCompURL) {
        this.rootCompURL = rootCompURL;
    }

    public String getDemographicNo() {
        return demographicNo;
    }

    public void setDemographicNo(String demographicNo) {
        this.demographicNo = demographicNo;
    }

    public String[] getIssues() {
        return issues;
    }

    public void setIssues(String[] issues) {
        this.issues = issues;
    }

    public String getNote_view() {
        return note_view;
    }

    public void setNote_view(String note_view) {
        this.note_view = note_view;
    }

    public String getTab() {
        return tab;
    }

    public void setTab(String tab) {
        this.tab = tab;
    }

    public String getHideActiveIssue() {
        return hideActiveIssue;
    }

    public void setHideActiveIssue(String hideActiveIssue) {
        this.hideActiveIssue = hideActiveIssue;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public String getPrescipt_view() {
        return prescipt_view;
    }

    public void setPrescipt_view(String prescipt_view) {
        this.prescipt_view = prescipt_view;
    }

    public String getSearchEncounterType() {
        return searchEncounterType;
    }

    public String getSearchEndDate() {
        return searchEndDate;
    }

    public int getSearchProgramId() {
        return searchProgramId;
    }

    public String getSearchProviderNo() {
        return searchProviderNo;
    }

    public int getSearchRoleId() {
        return searchRoleId;
    }

    public String getSearchStartDate() {
        return searchStartDate;
    }

    public String getSearchText() {
        return searchText;
    }

    public void setSearchEncounterType(String searchEncounterType) {
        this.searchEncounterType = searchEncounterType;
    }

    public void setSearchEndDate(String searchEndDate) {
        this.searchEndDate = searchEndDate;
    }

    public void setSearchProgramId(int searchProgramId) {
        this.searchProgramId = searchProgramId;
    }

    public void setSearchProviderNo(String searchProviderNo) {
        this.searchProviderNo = searchProviderNo;
    }

    public void setSearchRoleId(int searchRoleId) {
        this.searchRoleId = searchRoleId;
    }

    public void setSearchStartDate(String searchStartDate) {
        this.searchStartDate = searchStartDate;
    }

    public void setSearchText(String searchText) {
        this.searchText = searchText;
    }

    public int getNoteId() {
        return noteId;
    }

    public void setNoteId(int noteId) {
        this.noteId = noteId;
    }

    public String[] getFilter_providers() {
        return this.filter_providers;
    }

    public void setFilter_providers(String[] provs) {
        this.filter_providers = provs;
    }

    public String getFilter_provider() {
        return filter_provider;
    }

    public void setFilter_provider(String filter_provider) {
        this.filter_provider = filter_provider;
    }

    public String[] getFilter_roles() {
        return filter_roles;
    }

    public void setFilter_roles(String[] filter_roles) {
        this.filter_roles = filter_roles;
    }

    public long getFormId() {
        return formId;
    }

    public void setFormId(long formId) {
        this.formId = formId;
    }
    public String getDemoName(String demoNo) {
        if (demoNo == null) return "";
        return caseManagementMgr.getDemoName(demoNo);
    }

    public String getDemoAge(String demoNo) {
        if (demoNo == null) return "";
        return caseManagementMgr.getDemoAge(demoNo);
    }

    public String getDemoDOB(String demoNo) {
        if (demoNo == null) return "";
        return caseManagementMgr.getDemoDOB(demoNo);
    }
    /**
     * Whether this patient's chart view should offer to restore the patient's unsaved draft: yes,
     * unless this patient's editor has just signalled that it is restoring the draft, in which case
     * the signal is consumed. The signal is keyed by patient, so another chart's restore neither
     * withholds this chart's prompt nor is consumed by it (issue #4673).
     *
     * @param session the login's session
     * @param demoNo the patient whose chart is being viewed
     * @return true if the view should offer the restore
     */
    static boolean offersDraftRestore(HttpSession session, String demoNo) {
        String restoringKey = ChartSessionKeys.draftRestoring(demoNo);
        if (session.getAttribute(restoringKey) == null) {
            return true;
        }
        session.removeAttribute(restoringKey);
        return false;
    }

    /**
     * The patient this request names ({@code demographicNo}, or its alias {@code demographic_no}).
     *
     * <p>This used to fall back to a session attribute holding the chart opened last in any window
     * of the login whenever the request named no patient or an invalid one, so a note list, note
     * search or Disease Registry add from one window read or wrote the other window's patient
     * (issue #4673). The session is no longer a source of patient identity.</p>
     *
     * @param request the request that must name its patient
     * @return the canonical patient number
     * @throws IllegalArgumentException if the request names no patient, an invalid one, or two
     *                                  different ones
     */
    public String getDemographicNo(HttpServletRequest request) {
        return EncounterPatientContext.requireDemographicNo(request);
    }

    /**
     * This request's patient, or null after answering 400 Bad Request when the request does not
     * name exactly one valid patient. Callers return {@code NONE} on null.
     */
    private String requestPatientOrBadRequest() {
        try {
            return getDemographicNo(request);
        } catch (IllegalArgumentException invalidPatient) {
            try {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            } catch (IOException | IllegalStateException unanswerable) {
                // The client is gone or the response is committed; nothing was read or written.
                logger.debug("Could not answer a chart request without a valid patient: {}", unanswerable.getClass().getSimpleName());
            }
            return null;
        }
    }

    public String getProviderNo(HttpServletRequest request) {
        String providerNo = request.getParameter("providerNo");
        if (providerNo != null && !providerNo.matches("[a-zA-Z0-9]{1,6}")) {
            throw new IllegalArgumentException("Invalid providerNo");
        }
        if (providerNo == null) {
            LoggedInInfo li = LoggedInInfo.getLoggedInInfoFromSession(request);
            providerNo = (li != null) ? li.getLoggedInProviderNo() : null;
        }
        return providerNo;
    }
}
