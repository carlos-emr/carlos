/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.dao.WaitingListDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListNameDao;
import io.github.carlos_emr.carlos.commn.model.Admission;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.LookupList;
import io.github.carlos_emr.carlos.commn.model.LookupListItem;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.demographic.data.ProvinceNames;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.PatientConsentManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.waitinglist.WaitingListAvailabilityService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;

/**
 * The master record of a patient. What its parts below {@code /WEB-INF/jsp/demographic/} show is read here.
 *
 * @since 2026-04-04
 */
@Controller
public class DemographicEditController {

    private static final String EDIT_VERSION = "demographicEditVersion";

    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;
    private final MasterRecordViewModelAssembler pages;
    private final FirstNationsModuleViewModelAssembler firstNations;
    private final ManageHealthCareTeamViewModelAssembler teamEditor;
    private final DemographicEditPageViewModelAssembler editPageAssembler;
    private final MasterRecordReadViewModelAssembler readViewAssembler;
    private final FirstNationsDisplayViewModelAssembler firstNationsDisplayAssembler;
    private final HealthCareTeamDisplayViewModelAssembler teamDisplayAssembler;
    private final DemographicDao demographicDao;
    private final DemographicExtDao demographicExtDao;
    private final DemographicCustDao demographicCustDao;
    private final DemographicArchiveDao demographicArchiveDao;
    private final DemographicExtArchiveDao demographicExtArchiveDao;
    private final AdmissionManager admissionManager;
    private final ProviderDao providerDao;
    private final MasterRecordCountries masterRecordCountries;
    private final CaseManagementManager caseManagementManager;
    private final ProgramManager2 programManager2;
    private final PatientConsentManager patientConsentManager;
    private final LookupListManager lookupListManager;
    private final OscarAppointmentDao appointments;
    private final ScheduleTemplateCodeDao scheduleTemplateCodeDao;
    private final WaitingListDao waitingListDao;
    private final WaitingListNameDao waitingListNameDao;
    private final UserPropertyDAO userPropertyDAO;
    private final DemographicManager demographicManager;
    private final ProgramManager programManager;
    private final ProgramDao programDao;
    private final WaitingListAvailabilityService waitingListAvailabilityService;

    public DemographicEditController(SecurityInfoManager securityInfoManager, MasterRecordViewModelAssembler pages,
            DemographicDao demographicDao, DemographicExtDao demographicExtDao, DemographicCustDao demographicCustDao,
            DemographicArchiveDao demographicArchiveDao, DemographicExtArchiveDao demographicExtArchiveDao,
            AdmissionManager admissionManager, ProviderDao providerDao, MasterRecordCountries masterRecordCountries,
            CaseManagementManager caseManagementManager, ProgramManager2 programManager2,
            PatientConsentManager patientConsentManager, LookupListManager lookupListManager,
            OscarAppointmentDao appointments, ScheduleTemplateCodeDao scheduleTemplateCodeDao, WaitingListDao waitingListDao,
            WaitingListNameDao waitingListNameDao, UserPropertyDAO userPropertyDAO,
            DemographicManager demographicManager, ProgramManager programManager, ProgramDao programDao,
            WaitingListAvailabilityService waitingListAvailabilityService,
            FirstNationsModuleViewModelAssembler firstNations,
            ManageHealthCareTeamViewModelAssembler teamEditor,
            DemographicEditPageViewModelAssembler editPageAssembler,
            MasterRecordReadViewModelAssembler readViewAssembler,
            FirstNationsDisplayViewModelAssembler firstNationsDisplayAssembler,
            HealthCareTeamDisplayViewModelAssembler teamDisplayAssembler) {
        this.securityInfoManager = securityInfoManager;
        this.pages = pages;
        this.firstNations = firstNations;
        this.teamEditor = teamEditor;
        this.editPageAssembler = editPageAssembler;
        this.readViewAssembler = readViewAssembler;
        this.firstNationsDisplayAssembler = firstNationsDisplayAssembler;
        this.teamDisplayAssembler = teamDisplayAssembler;
        this.demographicDao = demographicDao;
        this.demographicExtDao = demographicExtDao;
        this.demographicCustDao = demographicCustDao;
        this.demographicArchiveDao = demographicArchiveDao;
        this.demographicExtArchiveDao = demographicExtArchiveDao;
        this.admissionManager = admissionManager;
        this.providerDao = providerDao;
        this.masterRecordCountries = masterRecordCountries;
        this.caseManagementManager = caseManagementManager;
        this.programManager2 = programManager2;
        this.patientConsentManager = patientConsentManager;
        this.lookupListManager = lookupListManager;
        this.appointments = appointments;
        this.scheduleTemplateCodeDao = scheduleTemplateCodeDao;
        this.waitingListDao = waitingListDao;
        this.waitingListNameDao = waitingListNameDao;
        this.userPropertyDAO = userPropertyDAO;
        this.demographicManager = demographicManager;
        this.programManager = programManager;
        this.programDao = programDao;
        this.waitingListAvailabilityService = waitingListAvailabilityService;
    }

    /**
     * Audits a refused attempt to open this patient's Master Record: the role may read
     * demographics, but this patient's record is closed to this user (a patient-level lock or
     * restriction). The refusal of access to a patient's record is the event a privacy officer
     * looks for, so it is filed under the patient with the refused user's provider, security id
     * and client address. It is written as {@code no right}, never as a read, names only the
     * right refused, and carries nothing of the record.
     *
     * <p>The row is queued on the audit executor, outside any transaction of this request, so it
     * survives the {@link SecurityException} that follows. An audit failure must not turn the
     * refusal into another outcome: it is logged and the refusal proceeds.</p>
     */
    private static void auditRefusedOpen(LoggedInInfo loggedInInfo, String demographicNo) {
        try {
            LogAction.addLog(loggedInInfo, LogConst.NORIGHT, LogConst.CON_DEMOGRAPHIC, demographicNo, demographicNo,
                    LogConst.READ);
        } catch (RuntimeException e) {
            logger.error("Unable to audit a refused attempt to open a patient record: {}", LogSafe.exceptionTrace(e));
        }
    }

    /**
     * Ends a request that this page cannot serve. The message names no patient data. If the user has closed the window in the
     * meantime, there is nobody left to tell.
     */
    private static String refuse(HttpServletResponse response, int status, String message) {
        if (!response.isCommitted()) {
            try {
                response.sendError(status, message);
            } catch (IOException gone) {
                logger.warn("DemographicEditController: unable to send HTTP {}: {}", status, LogSafe.exceptionTrace(gone));
            }
        }
        return null;
    }

    /** A stale schedule link should still open the chart, without a visit. */
    private String appointmentForChart(HttpServletRequest request, String demographicNo) {
        String[] values = request.getParameterValues("appointment");
        // IncomingEncounter accepts at most nine digits.
        if (values == null || values.length != 1 || !values[0].matches("[1-9][0-9]{0,8}")) {
            return "";
        }
        return EncounterPatientContext.isAvailableVisit(appointments.find(Integer.valueOf(values[0])), demographicNo)
                ? values[0] : "";
    }

    /** Opens the master record. A refused form comes back here with the reasons and is filled in again. */
    @GetOrPostMapping("/demographic/DemographicEdit")
    @RequiresPrivilege("_demographic")
    public String show(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Model model) {
        String number = PatientRecordAccess.canonicalizePositiveDemographicNo(request.getParameter("demographic_no"));
        if (number == null) {
            logger.warn("DemographicEditController: demographic_no is missing or no number");
            return refuse(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid demographic_no: must be a canonical positive integer");
        }
        int patient = Integer.parseInt(number);
        if (!securityInfoManager.hasPrivilege(user, "_demographic", "r", number)
                || !securityInfoManager.isAllowedAccessToPatientRecord(user, patient)) {
            auditRefusedOpen(user, number);
            throw new SecurityException("missing required sec object (_demographic)");
        }
        Demographic demographic = demographicDao.getDemographic(number);
        if (demographic == null) {
            logger.warn("DemographicEditController: patient record not found");
            return refuse(response, HttpServletResponse.SC_NOT_FOUND, "Patient record not found");
        }
        LogAction.addLog(user.getLoggedInProviderNo(), LogConst.READ, LogConst.CON_DEMOGRAPHIC, number,
                request.getRemoteAddr(), number);

        CarlosProperties settings = CarlosProperties.getInstance();
        boolean privateConsentEnabled = "true".equals(settings.getProperty("privateConsentEnabled"));
        model.addAttribute("privateConsentEnabled", privateConsentEnabled);
        String birthDate = addBirthDate(model, demographic);
        try {
            model.addAttribute("masterRecord", pages.assemble(user, demographic, request.getLocale(), birthDate,
                    privateConsentEnabled, settings.getProperty("privateConsentPrograms", "")));
        } catch (MasterRecordViewModelAssembler.UnresolvedChartException _) {
            return refuse(response, HttpServletResponse.SC_CONFLICT, "Patient record unavailable. The linked charts require review.");
        }

        model.addAttribute("demographic_no", number);
        model.addAttribute("demographic", demographic);
        model.addAttribute("apptProvider", request.getParameter("apptProvider"));
        model.addAttribute("appointment", appointmentForChart(request, number));
        Map<String, String> extensions = demographicExtDao.getAllValuesForDemo(patient);
        DemographicCust custom = demographicCustDao.find(patient);
        addStoredRows(model, demographic, extensions, custom);
        addCareTeam(model, demographic, custom);
        addSettings(model, settings, user.getLoggedInProviderNo());
        addUser(model, request, user);
        addConsents(model, settings, user, patient, extensions);
        addLookupLists(model, user, extensions);
        addWaitingLists(model, request.getSession());
        addCollaborators(model);
        if ("true".equals(settings.getProperty("DEMOGRAPHIC_PATIENT_HEALTH_CARE_TEAM"))) {
            model.addAttribute("teamEditor", teamEditor.assemble(number));
            model.addAttribute("teamDisplay", teamDisplayAssembler.assemble(number));
        }
        String fnCommunity = (String) model.getAttribute("fncommunity");
        if ("true".equals(settings.getProperty("FIRST_NATIONS_MODULE", "false"))) {
            model.addAttribute("firstNationsDisplay", firstNationsDisplayAssembler.assemble(extensions, fnCommunity));
        }
        MasterRecordCountries.Option selectedCountry =
                model.getAttribute("selectedCountry") instanceof MasterRecordCountries.Option opt ? opt : null;
        @SuppressWarnings("unchecked")
        List<Admission> serviceAdmissions = model.getAttribute("serviceAdmissions") instanceof List<?> list
                ? (List<Admission>) list : List.of();
        model.addAttribute("readView", readViewAssembler.assemble(new MasterRecordReadViewModelAssembler.Context(
                user,
                request.getLocale(),
                request.getContextPath(),
                number,
                demographic,
                extensions,
                serviceAdmissions,
                selectedCountry == null ? "" : selectedCountry.countryName(),
                (String) model.getAttribute("birthYear"),
                (String) model.getAttribute("birthMonth"),
                (String) model.getAttribute("birthDate"),
                (String) model.getAttribute("dateString"),
                StringUtils.defaultString((String) model.getAttribute("userfirstname")),
                StringUtils.defaultString((String) model.getAttribute("userlastname")),
                (String) model.getAttribute("rd"),
                (String) model.getAttribute("rdohip"),
                (String) model.getAttribute("resident"),
                (String) model.getAttribute("nurse"),
                (String) model.getAttribute("midwife"),
                (String) model.getAttribute("notes"),
                (String) model.getAttribute("privacyConsent"),
                (String) model.getAttribute("informedConsent"),
                (String) model.getAttribute("usSigned"),
                privateConsentEnabled,
                (String) model.getAttribute("phuName"),
                fnCommunity)));
        model.addAttribute("editPage", editPageAssembler.assemble(
                request.getContextPath(),
                request.getLocale(),
                user,
                settings,
                demographic,
                extensions,
                (String) model.getAttribute("birthYear"),
                (String) model.getAttribute("birthMonth"),
                (String) model.getAttribute("birthDate"),
                (String) model.getAttribute("rd"),
                (String) model.getAttribute("rdohip"),
                (String) model.getAttribute("alert"),
                (String) model.getAttribute("notes"),
                (String) model.getAttribute("usSigned"),
                (String) model.getAttribute("privacyConsent"),
                (String) model.getAttribute("informedConsent"),
                (LookupList) model.getAttribute("phuLookupList"),
                selectableWaitingLists(model),
                (String) model.getAttribute("prov"),
                (String) model.getAttribute("curProvider_no"),
                model.getAttribute("userfirstname"),
                model.getAttribute("userlastname"),
                (String) model.getAttribute("apptProvider"),
                (String) model.getAttribute("appointment"),
                (String) model.getAttribute("dateString"),
                (String) model.getAttribute("noteReason"),
                Boolean.TRUE.equals(model.getAttribute("isMobileOptimized"))));

        if (request.getAttribute("phoneMessagesByInput") == null) {
            return "demographic/edit";
        }
        model.addAttribute("patientPhoneEdit", true);
        String opened = DemographicEditVersion.submitted(request.getParameter(DemographicEditVersion.PARAMETER));
        if (opened != null) {
            // A concurrent change after the initial refusal still requires a stale-edit decision.
            model.addAttribute(EDIT_VERSION, opened);
        }
        return "demographic/phonePostback";
    }

    /** @return the date of birth as year, month and day with zeros for what is not known */
    private static String addBirthDate(Model model, Demographic demographic) {
        String year = StringUtils.defaultIfBlank(demographic.getYearOfBirth(), "0000").trim();
        String month = StringUtils.defaultIfBlank(demographic.getMonthOfBirth(), "00").trim();
        String day = StringUtils.defaultIfBlank(demographic.getDateOfBirth(), "00").trim();
        model.addAttribute("birthYear", year);
        model.addAttribute("birthMonth", month);
        model.addAttribute("birthDate", day);
        return String.join("-", year, month, day);
    }

    private void addStoredRows(Model model, Demographic demographic, Map<String, String> extensions, DemographicCust custom) {
        int patient = demographic.getDemographicNo();
        model.addAttribute("demoExt", extensions);
        model.addAttribute("demographicCust", custom);
        // The version that the form is opened from (issue #4225): a save from this form is refused once another save has
        // changed the patient.
        model.addAttribute(EDIT_VERSION, DemographicEditVersion.of(demographic, extensions, custom));
        model.addAttribute("archives", demographicArchiveDao.findByDemographicNo(patient));
        model.addAttribute("extArchives", demographicExtArchiveDao.getDemographicExtArchiveByDemoAndKey(patient, "demo_cell"));
        model.addAttribute("communityAdmission", admissionManager.getCurrentCommunityProgramAdmission(patient));
        List<Admission> services = admissionManager.getCurrentServiceProgramAdmission(patient);
        model.addAttribute("serviceAdmissions", services == null ? List.of() : services);
        List<CaseManagementNoteLink> imported =
                caseManagementManager.getLinkByTableId(CaseManagementNoteLink.DEMOGRAPHIC, (long) patient);
        model.addAttribute("hasImportExtra", imported != null && !imported.isEmpty());
        List<MasterRecordCountries.Option> countries = masterRecordCountries.options();
        model.addAttribute("countryList", countries);
        model.addAttribute("selectedCountry", MasterRecordCountries.selected(countries, demographic.getCountryOfOrigin()));
        String doctors = StringUtils.trimToEmpty(demographic.getFamilyDoctor());
        model.addAttribute("rd", doctorElement(doctors, "rd"));
        model.addAttribute("rdohip", doctorElement(doctors, "rdohip"));
        model.addAttribute("family_doc", StringUtils.defaultString(SxmlMisc.getXmlContent(doctors, "family_doc")));
    }

    /** The word "null" stands for nothing: older forms stored it for a field that they did not have. */
    private static String doctorElement(String stored, String name) {
        String value = SxmlMisc.getXmlContent(stored, name);
        return value == null || "null".equals(value) ? "" : value;
    }

    /**
     * The lists of the care team offer active providers only. Each one also has the provider who is assigned to the patient
     * now, so that saving the form cannot clear an assignment (#7003).
     */
    private void addCareTeam(Model model, Demographic demographic, DemographicCust custom) {
        String resident = custom == null ? "" : StringUtils.defaultString(custom.getResident());
        String nurse = custom == null ? "" : StringUtils.defaultString(custom.getNurse());
        String midwife = custom == null ? "" : StringUtils.defaultString(custom.getMidwife());
        model.addAttribute("resident", resident);
        model.addAttribute("nurse", nurse);
        model.addAttribute("midwife", midwife);
        model.addAttribute("alert", custom == null ? "" : StringUtils.defaultString(custom.getAlert()));
        model.addAttribute("notes",
                custom == null ? "" : StringUtils.defaultString(DemographicCust.patientNotesText(custom.getNotes())));
        List<Provider> doctors = providerDao.getActiveProvidersByRole("doctor");
        List<Provider> nurses = providerDao.getActiveProvidersByRole("nurse");
        List<Provider> midwives = providerDao.getActiveProvidersByRole("midwife");
        model.addAttribute("providers", providerDao.getActiveProviders());
        model.addAttribute("doctors", doctors);
        model.addAttribute("nurses", nurses);
        model.addAttribute("midwifes", midwives);
        model.addAttribute("mrpOptions",
                CareTeamProviderOptions.of(doctors, demographic.getProviderNo(), providerDao::getProvider));
        model.addAttribute("nurseOptions", CareTeamProviderOptions.of(nurses, nurse, providerDao::getProvider));
        model.addAttribute("midwifeOptions", CareTeamProviderOptions.of(midwives, midwife, providerDao::getProvider));
        model.addAttribute("residentOptions", CareTeamProviderOptions.of(doctors, resident, providerDao::getProvider));
        model.addAttribute("enrolledToOptions",
                CareTeamProviderOptions.of(doctors, demographic.getRosterEnrolledTo(), providerDao::getProvider));
    }

    // FindSecBugs IMPROPER_UNICODE: compares settings of the clinic and of the user; decides about no right.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "compares settings of the clinic and of the user; decides about no right")
    private void addSettings(Model model, CarlosProperties settings, String provider) {
        model.addAttribute("oscarProps", settings);
        model.addAttribute("prov", StringUtils.trimToEmpty(settings.getProperty("billregion", "")).toUpperCase(Locale.ROOT));
        model.addAttribute("pNames", ProvinceNames.getInstance());
        model.addAttribute("dateString", LocalDate.now().toString());
        UserProperty tab = null;
        try {
            tab = userPropertyDAO.getProp(provider, UserProperty.ENCOUNTER_OPEN_IN_TAB);
        } catch (DataAccessException unavailable) {
            logger.warn("Encounter tab preference unavailable. Using the default window: {}", LogSafe.exceptionTrace(unavailable));
        }
        model.addAttribute("recordScripts", MasterRecordScriptOptions.from(settings,
                tab != null && "yes".equalsIgnoreCase(tab.getValue())));
    }

    private void addUser(Model model, HttpServletRequest request, LoggedInInfo user) {
        HttpSession session = request.getSession(false);
        model.addAttribute("curProvider_no", user.getLoggedInProviderNo());
        model.addAttribute("userfirstname", session == null ? null : session.getAttribute("userfirstname"));
        model.addAttribute("userlastname", session == null ? null : session.getAttribute("userlastname"));
        model.addAttribute("isMobileOptimized", session != null && session.getAttribute("mobileOptimized") != null);
        model.addAttribute("currentProgram",
                nameOfProgram(user, session == null ? null : (String) session.getAttribute(SessionConstants.CURRENT_PROGRAM_ID)));
        boolean hasNoReason = "yes".equals(CarlosProperties.getInstance().getProperty("disableTelProgressNoteTitleInEncouterNotes"));
        model.addAttribute("noteReason", hasNoReason ? ""
                : ResourceBundle.getBundle("oscarResources", request.getLocale()).getString("encounter.noteReason.TelProgress"));
    }

    private String nameOfProgram(LoggedInInfo user, String number) {
        if (StringUtils.isEmpty(number)) {
            return "";
        }
        int program = NumberUtils.toInt(number, 0);
        if (program == 0) {
            logger.warn("DemographicEditController: the program of the session is no number");
            return "";
        }
        Program current = programManager2.getProgram(user, program);
        return current == null ? "" : current.getName();
    }

    private void addConsents(Model model, CarlosProperties settings, LoggedInInfo user, int patient,
            Map<String, String> extensions) {
        for (String name : List.of("usSigned", "privacyConsent", "informedConsent")) {
            model.addAttribute(name, StringUtils.defaultString(extensions.get(name)));
        }
        if (settings.getBooleanProperty("USE_NEW_PATIENT_CONSENT_MODULE", "true")) {
            model.addAttribute("consentTypes", patientConsentManager.getActiveConsentTypes());
            model.addAttribute("patientConsents", patientConsentManager.getAllConsentsByDemographic(user, patient));
        }
    }

    private void addLookupLists(Model model, LoggedInInfo user, Map<String, String> extensions) {
        LookupList communities = lookupListManager.findLookupListByName(user, "firstNationCommunity");
        LookupListItem community = itemOf(user, communities, extensions.get("fNationCom"));
        if (community != null) {
            model.addAttribute("fncommunity", community.getLabel());
        }
        LookupList healthUnits = lookupListManager.findLookupListByName(user, "phu");
        LookupListItem healthUnit = itemOf(user, healthUnits, extensions.get("PHU"));
        if (healthUnit != null && healthUnit.isActive()) {
            model.addAttribute("phuName", healthUnit.getLabel());
        }
        model.addAttribute("firstNationCommunities", communities);
        model.addAttribute("firstNations", firstNations.assemble(extensions, communities));
        model.addAttribute("phuLookupList", healthUnits);
        model.addAttribute("lookupListManager", lookupListManager);
    }

    private LookupListItem itemOf(LoggedInInfo user, LookupList list, String value) {
        return list == null ? null : lookupListManager.findLookupListItemByLookupListIdAndValue(user, list.getId(), value);
    }

    /** What the page shows of the waiting lists is decided by the service that a save asks again. */
    private void addWaitingLists(Model model, HttpSession session) {
        model.addAttribute("waitingListLinkVisible", waitingListAvailabilityService.hasCurrentLists());
        model.addAttribute("selectableWaitingLists", waitingListAvailabilityService.findSelectableLists(
                (ProviderPreference) session.getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE)));
    }

    /** The parts of the page read some rows themselves. */
    private void addCollaborators(Model model) {
        model.addAttribute("scheduleTemplateCodeDao", scheduleTemplateCodeDao);
        model.addAttribute("waitingListDao", waitingListDao);
        model.addAttribute("waitingListNameDao", waitingListNameDao);
        model.addAttribute("demographicDao", demographicDao);
        model.addAttribute("demographicExtDao", demographicExtDao);
        model.addAttribute("demographicCustDao", demographicCustDao);
        model.addAttribute("demographicArchiveDao", demographicArchiveDao);
        model.addAttribute("demographicExtArchiveDao", demographicExtArchiveDao);
        model.addAttribute("demographicManager", demographicManager);
        model.addAttribute("programManager", programManager);
        model.addAttribute("programDao", programDao);
        model.addAttribute("admissionManager", admissionManager);
        model.addAttribute("providerDao", providerDao);
    }

    @SuppressWarnings("unchecked")
    private static List<io.github.carlos_emr.carlos.commn.model.WaitingListName> selectableWaitingLists(Model model) {
        Object value = model.getAttribute("selectableWaitingLists");
        return value instanceof List<?> list
                ? (List<io.github.carlos_emr.carlos.commn.model.WaitingListName>) list
                : List.of();
    }
}
