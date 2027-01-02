/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.carlosrx.RxPageResolver;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementCPP;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroupStyle;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.encounter.immunization.data.EctImmImmunizationData;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.MeasurementHelper;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctSessionBean;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.dxresearch.bean.dxResearchBeanHandler;
import io.github.carlos_emr.carlos.form.gate.FormViewRoutes;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SelectedRoleAccess;
import io.github.carlos_emr.carlos.model.security.Secrole;
import io.github.carlos_emr.carlos.prevention.Prevention;
import io.github.carlos_emr.carlos.prevention.PreventionDS;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.util.LabelValueBean;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Vector;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

/**
 * Assembles {@link ClassicChartViewModel} for the classic tabbed chart ({@code encounterLayout.jsp},
 * {@code CaseManagementView.jsp}, {@code navigation.jsp}, and tab fragments).
 *
 * <p>Replaces scriptlets, {@code security:oscarSec}, {@code caisirole:SecurityAccess}, and
 * {@code oscar:preventionWarnings} tags in the classic chart JSPs with a single immutable server-prepared model.</p>
 *
 * @since 2027-01-01
 */
@Service
public class ClassicChartViewModelAssembler {

    private static final Logger LOG = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;
    private final SelectedRoleAccess selectedRoles;
    private final DemographicManager demographicManager;
    private final CaseManagementManager caseManagementManager;
    private final MeasurementGroupStyleDao measurementGroupStyleDao;
    private final PreventionDS preventionDS;

    /**
     * Creates the classic chart assembler with its required services.
     *
     * @param securityInfoManager      SecurityInfoManager for role privilege checks
     * @param selectedRoles            SelectedRoleAccess for session-selected role checks
     * @param demographicManager       DemographicManager for patient isolation reads in navigation
     * @param caseManagementManager    CaseManagementManager for CAISI access rights and messages
     * @param measurementGroupStyleDao MeasurementGroupStyleDao for measurement groups
     * @param preventionDS             PreventionDS for prevention warning checks
     */
    public ClassicChartViewModelAssembler(SecurityInfoManager securityInfoManager,
            SelectedRoleAccess selectedRoles,
            DemographicManager demographicManager,
            CaseManagementManager caseManagementManager,
            MeasurementGroupStyleDao measurementGroupStyleDao,
            PreventionDS preventionDS) {
        this.securityInfoManager = securityInfoManager;
        this.selectedRoles = selectedRoles;
        this.demographicManager = demographicManager;
        this.caseManagementManager = caseManagementManager;
        this.measurementGroupStyleDao = measurementGroupStyleDao;
        this.preventionDS = preventionDS;
    }

    /**
     * Builds the immutable classic chart model from already-loaded chart state.
     *
     * @param request                   HttpServletRequest carrying parameters and session
     * @param user                      LoggedInInfo authenticated clinician
     * @param patientNo                 String canonical positive patient number
     * @param programId                 String resolved chart program id (never null)
     * @param selectedTab               String allowlisted tab name
     * @param cpp                       CaseManagementCPP client history record
     * @param allergies                 List<Allergy> patient allergies
     * @param allergyRecordedLabels     Map<Integer, String> preformatted allergy dates
     * @param dxMap                     Map<String, Dxresearch> disease registry lookup
     * @param issues                    List<CheckBoxBean> issues for Current Issues tab
     * @param noteProviders             Collection<LabelValueBean> providers filter choices
     * @param notes                     List<NoteDisplay> notes for Current Issues tab
     * @param prescriptions             List<Drug> prescriptions for Prescriptions tab
     * @param prescriptionDateLabels    Map<Integer, String> preformatted prescription start dates
     * @param ticklers                  List<Tickler> active ticklers for Ticklers tab
     * @param searchPrograms            List<Program> program domain choices
     * @param searchRoles               List<Secrole> role choices
     * @param searchResults             List<CaseManagementNote> note search results
     * @param imageExists               boolean whether client image exists
     * @param readOnly                  boolean whether notes are read-only
     * @param canRestore                boolean whether unsaved draft restore is offered
     * @param resolvedIssuesHidden      boolean whether resolved issues are hidden
     * @param expiredPrescriptionsShown boolean whether expired prescriptions are shown
     * @param patientName               String display name
     * @param patientAge                String formatted age
     * @param patientDob                String formatted DOB
     * @return ClassicChartViewModel immutable page model
     */
    @SuppressWarnings("java:S107")
    public ClassicChartViewModel assemble(HttpServletRequest request,
            LoggedInInfo user,
            String patientNo,
            String programId,
            String selectedTab,
            CaseManagementCPP cpp,
            List<Allergy> allergies,
            Map<Integer, String> allergyRecordedLabels,
            Map<String, Dxresearch> dxMap,
            List<CheckBoxBean> issues,
            Collection<LabelValueBean> noteProviders,
            List<NoteDisplay> notes,
            List<Drug> prescriptions,
            Map<Integer, String> prescriptionDateLabels,
            List<Tickler> ticklers,
            List<Program> searchPrograms,
            List<Secrole> searchRoles,
            List<CaseManagementNote> searchResults,
            boolean imageExists,
            boolean readOnly,
            boolean canRestore,
            boolean resolvedIssuesHidden,
            boolean expiredPrescriptionsShown,
            String patientName,
            String patientAge,
            String patientDob) {
        HttpSession session = request.getSession();
        String roleName = (String) session.getAttribute("userrole");
        String userNo = (String) session.getAttribute("user");
        String viewerNo = user.getLoggedInProviderNo();
        String ctx = request.getContextPath();
        String chartContext = ChartProgramContext.token(request);
        String effectiveProgram = StringUtils.defaultIfEmpty(programId, "0");
        Locale locale = LocaleUtils.resolveBundleLocale(request);

        boolean canReadNotes = selectedRoles.allows(user, roleName, userNo, "_casemgmt.notes", SecurityInfoManager.READ);
        boolean canWriteNotes = selectedRoles.allows(user, roleName, userNo, "_casemgmt.notes", SecurityInfoManager.WRITE);
        boolean canUpdateNotes = selectedRoles.allows(user, roleName, userNo, "_casemgmt.notes", SecurityInfoManager.UPDATE);
        boolean canReadAllergies = selectedRoles.allows(user, roleName, userNo, "_allergy", SecurityInfoManager.READ);
        boolean canReadChart = selectedRoles.allows(user, roleName, userNo, "_eChart", SecurityInfoManager.READ);
        boolean canReadIssues = selectedRoles.allows(user, roleName, userNo, "_casemgmt.issues", SecurityInfoManager.READ);
        boolean canReadRx = selectedRoles.allows(user, roleName, userNo, "_rx", SecurityInfoManager.READ);
        boolean canReadTicklers = selectedRoles.allows(user, roleName, userNo, "_tickler", SecurityInfoManager.READ);
        boolean canReadRxAccess = hasAccessRight("prescription Read", "access", viewerNo, patientNo, effectiveProgram);

        boolean hasAllergies = allergies != null && !allergies.isEmpty();
        boolean hasReminders = cpp != null && cpp.getReminders() != null && !cpp.getReminders().isEmpty();
        List<ClassicChartViewModel.TabItem> tabs = buildTabs(selectedTab, hasAllergies, hasReminders, canReadRxAccess);

        String refreshProp = CarlosProperties.getInstance().getProperty("refresh.encounterLayout.jsp", "-1");
        String refreshSeconds = "-1".equals(refreshProp) ? null : refreshProp;

        String rawNoteView = StringUtils.defaultString(request.getParameter("note_view"));
        boolean detailedNoteView = "detailed".equals(rawNoteView);
        String noteView = detailedNoteView ? "detailed" : "summary";
        String filterProvider = StringUtils.defaultString(request.getParameter("filter_provider"));

        List<ClassicChartViewModel.OptionItem> providerOptions = new ArrayList<>();
        if (noteProviders != null) {
            for (LabelValueBean item : noteProviders) {
                providerOptions.add(new ClassicChartViewModel.OptionItem(item.getValue(), item.getLabel()));
            }
        }

        SimpleDateFormat noteDateFmt = new SimpleDateFormat("yyyy-MM-dd hh:mm a", locale);
        SimpleDateFormat ticklerDateFmt = new SimpleDateFormat("MM/dd/yy : hh:mm a", locale);

        List<ClassicChartViewModel.ClassicNoteRow> noteRows = buildNoteRows(notes, noteDateFmt, readOnly);
        List<ClassicChartViewModel.AllergyRow> allergyRows = buildAllergyRows(allergies, allergyRecordedLabels);
        ClassicChartViewModel.ClientHistoryData historyData = buildHistoryData(cpp);
        List<ClassicChartViewModel.IssueRow> issueRows = buildIssueRows(
                issues, dxMap, request.getParameterValues("check_issue"));
        List<ClassicChartViewModel.PrescriptionRow> rxRows = buildPrescriptionRows(
                prescriptions, prescriptionDateLabels, ctx, user, session, viewerNo, patientNo, chartContext);
        List<ClassicChartViewModel.TicklerRow> ticklerRows = buildTicklerRows(ticklers, ticklerDateFmt);
        List<ClassicChartViewModel.OptionItem> programOptions = buildProgramOptions(searchPrograms);
        List<ClassicChartViewModel.OptionItem> roleOptions = buildRoleOptions(searchRoles);
        List<ClassicChartViewModel.SearchResultRow> searchRows = buildSearchRows(
                searchResults, noteDateFmt, readOnly, viewerNo);
        ClassicChartViewModel.NavigationData navigationData = buildNavigation(
                request, session, user, patientNo, effectiveProgram, chartContext);

        return new ClassicChartViewModel(
                ctx,
                patientNo,
                StringUtils.defaultString(userNo),
                chartContext,
                refreshSeconds,
                selectedTab,
                tabs,
                StringUtils.defaultString(patientName),
                StringUtils.defaultString(patientAge),
                StringUtils.defaultString(patientDob),
                historyData.primaryPhysician(),
                historyData.primaryCounsellor(),
                imageExists,
                canReadNotes,
                canWriteNotes,
                canUpdateNotes,
                readOnly,
                canRestore,
                canReadAllergies,
                canReadChart,
                canReadIssues,
                canReadRx,
                canReadTicklers,
                detailedNoteView,
                noteView,
                rawNoteView,
                filterProvider,
                resolvedIssuesHidden,
                expiredPrescriptionsShown,
                providerOptions,
                noteRows,
                allergyRows,
                historyData,
                readMessages(request),
                issueRows,
                rxRows,
                ticklerRows,
                programOptions,
                roleOptions,
                searchRows,
                navigationData);
    }

    /**
     * Assembles the client history print preview model for {@code client_history_printPreview.jsp}.
     *
     * @param cpp CaseManagementCPP client history record
     * @return ClientHistoryData immutable history snapshot
     */
    public ClassicChartViewModel.ClientHistoryData buildHistoryData(CaseManagementCPP cpp) {
        if (cpp == null) {
            return new ClassicChartViewModel.ClientHistoryData("", "", "", "", "", "", "", "", "", "", "");
        }
        return new ClassicChartViewModel.ClientHistoryData(
                StringUtils.defaultString(cpp.getReminders()),
                StringUtils.defaultString(cpp.getOngoingConcerns()),
                StringUtils.defaultString(cpp.getPrimaryPhysician()),
                StringUtils.defaultString(cpp.getPrimaryCounsellor()),
                StringUtils.defaultString(cpp.getOtherFileNumber()),
                cpp.getUpdate_date() == null ? "" : String.valueOf(cpp.getUpdate_date()),
                StringUtils.defaultString(cpp.getSocialHistory()),
                StringUtils.defaultString(cpp.getFamilyHistory()),
                StringUtils.defaultString(cpp.getMedicalHistory()),
                StringUtils.defaultString(cpp.getPastMedications()),
                StringUtils.defaultString(cpp.getOtherSupportSystems()));
    }

    /**
     * Builds the navigation sidebar model for {@code navigation.jsp}, returning {@code null} when the request lacks
     * a valid readable patient.
     *
     * @param request      HttpServletRequest for the chart or standalone navigation
     * @param session      HttpSession holding the context base URL and form beans
     * @param user         LoggedInInfo authenticated clinician
     * @param patientNo    String canonical positive patient number
     * @param programId    String resolved chart program id
     * @param chartContext String optional signed chart context token
     * @return NavigationData model, or {@code null} if the patient record cannot be read
     */
    public ClassicChartViewModel.NavigationData buildNavigation(HttpServletRequest request,
            HttpSession session,
            LoggedInInfo user,
            String patientNo,
            String programId,
            String chartContext) {
        Demographic chartPatient = demographicManager.getDemographic(user, patientNo);
        if (chartPatient == null) {
            return null;
        }
        EctSessionBean bean = EncounterPatientContext.entryOrLoggedIn(request, user, patientNo);
        String firstName = StringUtils.defaultString(chartPatient.getFirstName());
        String lastName = StringUtils.defaultString(chartPatient.getLastName());
        bean.patientLastName = lastName;
        bean.patientFirstName = firstName;
        String[] birth = {chartPatient.getYearOfBirth(), chartPatient.getMonthOfBirth(), chartPatient.getDateOfBirth()};
        for (int i = 0; i < birth.length; i++) {
            if (birth[i] == null || birth[i].isEmpty() || "null".equals(birth[i])) {
                birth[i] = "0";
            }
        }
        bean.yearOfBirth = birth[0];
        bean.monthOfBirth = birth[1];
        bean.dateOfBirth = birth[2];
        if (bean.appointmentNo == null) {
            bean.appointmentNo = "0";
        }
        if (bean.status == null) {
            bean.status = "";
        }
        List<ClassicChartViewModel.OptionItem> groups = new ArrayList<>();
        for (MeasurementGroupStyle style : measurementGroupStyleDao.findAll()) {
            groups.add(new ClassicChartViewModel.OptionItem(style.getGroupName(), style.getGroupName()));
        }

        String baseUrl = StringUtils.defaultString((String) session.getAttribute("casemgmt_oscar_baseurl"));
        String pgId = StringUtils.defaultIfEmpty(programId, "0");
        CarlosProperties props = CarlosProperties.getInstance();
        String province = props.getProperty("billregion", "").trim().toUpperCase(Locale.ROOT);
        Calendar now = Calendar.getInstance();
        String hourMin = now.get(Calendar.HOUR_OF_DAY) + ":" + now.get(Calendar.MINUTE);

        String billingUrl = baseUrl + LocalAddress.of("/billing")
                .with("billRegion", province)
                .with("billForm", props.getProperty("default_view", ""))
                .with("hotclick", "")
                .with("appointment_no", bean.appointmentNo)
                .with("appointment_date", bean.appointmentDate)
                .with("start_time", hourMin)
                .with("demographic_no", bean.demographicNo)
                .with("providerview", bean.curProviderNo)
                .with("user_no", bean.providerNo)
                .with("apptProvider_no", bean.curProviderNo)
                .with("bNewForm", "1")
                .with("status", "t");
        String unbillUrl = baseUrl + LocalAddress.of("/billing/CA/" + province + "/BillingDeleteWithoutNo")
                .with("appointment_no", bean.appointmentNo);
        String prescribeUrl = baseUrl + LocalAddress.of(RxPageResolver.prescribe(user))
                .with("providerNo", bean.providerNo)
                .with("demographicNo", bean.demographicNo)
                .withOptional("chartContext", chartContext);
        String consultationsUrl = baseUrl + LocalAddress.of(
                "/encounter/oscarConsultationRequest/ViewDisplayDemographicConsultationRequests")
                .with("de", bean.demographicNo);
        String immunizationUrl = baseUrl + LocalAddress.of("/encounter/immunization/loadSchedule")
                .with("demographic_no", patientNo);
        String preventionUrl = baseUrl + LocalAddress.of("/prevention/ViewPreventionIndex")
                .with("demographic_no", bean.demographicNo);
        String diseaseRegistryUrl = baseUrl + LocalAddress.of("/oscarResearch/dxresearch/setupDxResearch")
                .with("demographicNo", bean.demographicNo)
                .with("providerNo", bean.providerNo)
                .with("quickList", "");
        String addTicklerUrl = baseUrl + LocalAddress.of("/tickler/ViewAddTickler")
                .with("demographic_no", bean.demographicNo)
                .with("name", lastName + "," + firstName);
        String oldFormsUrl = baseUrl + LocalAddress.of("/encounter/ViewFormlist")
                .with("demographic_no", bean.demographicNo);
        String newMessageUrl = baseUrl + LocalAddress.of("/messenger/SendDemoMessage")
                .with("orderby", "date")
                .with("boxType", "3")
                .with("demographic_no", bean.demographicNo)
                .with("providerNo", bean.providerNo)
                .with("userName", StringUtils.defaultString(bean.userName));
        String allMessagesUrl = baseUrl + LocalAddress.of("/messenger/DisplayDemographicMessages")
                .with("orderby", "date")
                .with("boxType", "3")
                .with("demographic_no", bean.demographicNo)
                .with("providerNo", bean.providerNo)
                .with("userName", StringUtils.defaultString(bean.userName));
        String oldMeasurementsUrl = baseUrl + LocalAddress.of("/encounter/oscarMeasurements/SetupHistoryIndex")
                .with("demographicNo", patientNo);
        String documentsUrl = baseUrl + LocalAddress.of("/documentManager/ViewDocumentReport")
                .with("function", "demographic")
                .with("doctype", "lab")
                .with("functionid", bean.demographicNo);
        String eformsUrl = baseUrl + LocalAddress.of("/eform/efmpatientformlist")
                .with("demographic_no", bean.demographicNo);
        String viewTicklersUrl = baseUrl + LocalAddress.of("/tickler/ViewTicklerMain")
                .with("demoview", bean.demographicNo);
        String calculatorsUrl = baseUrl + LocalAddress.of("/encounter/ViewCalculators")
                .with("demo", bean.demographicNo);

        boolean canImmunization = hasAccessRight("immunization", "access", bean.providerNo, bean.demographicNo, pgId)
                && "yes".equalsIgnoreCase(props.getProperty("IMMUNIZATION", "yes"));
        boolean hasImmunizations = canImmunization && EctImmImmunizationData.hasImmunizations(bean.demographicNo);

        boolean canPrevention = hasAccessRight("prevention", "access", bean.providerNo, bean.demographicNo, pgId)
                && "yes".equalsIgnoreCase(props.getProperty("PREVENTION", "false"));
        boolean preventionUnavailable = false;
        String preventionUnavailableMessage = "";
        boolean preventionHasWarnings = false;
        String preventionWarningTitle = "";
        if (canPrevention) {
            Prevention prevention = PreventionData.getPrevention(user, Integer.valueOf(bean.demographicNo));
            try {
                preventionDS.getMessages(prevention);
            } catch (Exception e) {
                preventionUnavailable = true;
                preventionUnavailableMessage = PreventionDS.unavailableMessage(user);
                LOG.error("Prevention rules failed: {}", LogSafe.exceptionTrace(e));
            }
            List<String> warnings = prevention != null ? prevention.getWarnings() : null;
            if (warnings != null && !warnings.isEmpty()) {
                preventionHasWarnings = true;
                preventionWarningTitle = String.join("\n", warnings) + "\n";
            }
        }

        List<ClassicChartViewModel.OptionItem> messageOptions = new ArrayList<>();
        if (securityInfoManager.hasPrivilege(user, "_msg", SecurityInfoManager.READ, null)) {
            for (LabelValueBean msg : caseManagementManager.getMsgBeans(Integer.valueOf(patientNo))) {
                messageOptions.add(new ClassicChartViewModel.OptionItem(msg.getLabel(), msg.getValue()));
            }
        }

        boolean canMeasurements = hasAccessRight("measurements", "access", bean.providerNo, bean.demographicNo, pgId);
        List<ClassicChartViewModel.FlowsheetLink> universalFlowsheets = new ArrayList<>();
        List<ClassicChartViewModel.FlowsheetLink> dxFlowsheets = new ArrayList<>();
        if (canMeasurements) {
            dxResearchBeanHandler dxRes = new dxResearchBeanHandler(bean.demographicNo);
            Vector<?> dxCodes = dxRes.getActiveCodeListWithCodingSystem();
            MeasurementTemplateFlowSheetConfig config = MeasurementTemplateFlowSheetConfig.getInstance();
            List<String> universalNames = config.getUniveralFlowsheets();
            for (String flowsheet : universalNames) {
                MeasurementFlowSheet sheet = config.getFlowSheet(flowsheet);
                boolean needsWork = false;
                try {
                    needsWork = MeasurementHelper.flowSheetRequiresWork(bean.demographicNo, sheet);
                } catch (Exception e) {
                    LOG.error("Flowsheet work check failed: {}", LogSafe.exceptionTrace(e));
                }
                String url = baseUrl + LocalAddress.of("/encounter/oscarMeasurements/ViewTemplateFlowSheet")
                        .with("demographic_no", patientNo)
                        .with("template", flowsheet);
                universalFlowsheets.add(new ClassicChartViewModel.FlowsheetLink(
                        url, config.getDisplayName(flowsheet), needsWork));
            }
            List<String> triggeredNames = config.getFlowsheetsFromDxCodes(dxCodes);
            for (String flowsheet : triggeredNames) {
                String url = baseUrl + LocalAddress.of("/encounter/oscarMeasurements/ViewTemplateFlowSheet")
                        .with("demographic_no", patientNo)
                        .with("template", flowsheet);
                dxFlowsheets.add(new ClassicChartViewModel.FlowsheetLink(
                        url, config.getDisplayName(flowsheet), false));
            }
            List<String> offered = new ArrayList<>(triggeredNames);
            offered.addAll(universalNames);
            for (MeasurementFlowSheet scoped : config.getScopedFlowsheets(
                    user.getLoggedInProviderNo(), Integer.valueOf(patientNo), offered)) {
                if (scoped.isTriggeredBy(dxCodes)) {
                    String url = baseUrl + LocalAddress.of("/encounter/oscarMeasurements/ViewTemplateFlowSheet")
                            .with("demographic_no", patientNo)
                            .with("template", scoped.getName());
                    dxFlowsheets.add(new ClassicChartViewModel.FlowsheetLink(url, scoped.getDisplayName(), false));
                }
            }
        }

        List<ClassicChartViewModel.OptionItem> currentForms = new ArrayList<>();
        List<ClassicChartViewModel.OptionItem> newForms = new ArrayList<>();
        populateFormOptions(session, request.getContextPath(), baseUrl, bean, currentForms, newForms);

        return new ClassicChartViewModel.NavigationData(
                baseUrl,
                patientNo,
                firstName + " " + lastName,
                lastName + "," + firstName,
                hasAccessRight("master file", "access", bean.providerNo, bean.demographicNo, pgId),
                baseUrl + LocalAddress.of("/demographic/DemographicEdit").with("demographic_no", bean.demographicNo),
                hasAccessRight("billing", "access", bean.providerNo, bean.demographicNo, pgId),
                bean.status.indexOf('B') != -1,
                billingUrl,
                unbillUrl,
                hasAccessRight("prescription Write", "access", bean.providerNo, bean.demographicNo, pgId),
                prescribeUrl,
                consultationsUrl,
                canImmunization,
                hasImmunizations,
                immunizationUrl,
                canPrevention,
                preventionUrl,
                preventionUnavailable,
                preventionUnavailableMessage,
                preventionHasWarnings,
                preventionWarningTitle,
                hasAccessRight("disease registry", "access", bean.providerNo, bean.demographicNo, pgId),
                diseaseRegistryUrl,
                hasAccessRight("Write Ticklers", "Action", bean.providerNo, bean.demographicNo, pgId),
                addTicklerUrl,
                hasAccessRight("medical form", "access", bean.providerNo, bean.demographicNo, pgId),
                currentForms,
                newForms,
                oldFormsUrl,
                messageOptions,
                newMessageUrl,
                allMessagesUrl,
                canMeasurements,
                universalFlowsheets,
                dxFlowsheets,
                groups,
                oldMeasurementsUrl,
                documentsUrl,
                hasAccessRight("eform", "access", bean.providerNo, bean.demographicNo, pgId),
                eformsUrl,
                hasAccessRight("read ticklers", "access", bean.providerNo, bean.demographicNo, pgId),
                viewTicklersUrl,
                calculatorsUrl,
                hasAccessRight("lab", "access", bean.providerNo, bean.demographicNo, pgId));
    }

    @SuppressWarnings("unchecked")
    private static void populateFormOptions(HttpSession session,
            String contextPath,
            String baseUrl,
            EctSessionBean bean,
            List<ClassicChartViewModel.OptionItem> currentForms,
            List<ClassicChartViewModel.OptionItem> newForms) {
        Object rawForms = session.getAttribute("casemgmt_newFormBeans");
        if (!(rawForms instanceof List<?> formList)) {
            return;
        }
        for (Object item : formList) {
            if (!(item instanceof EncounterForm form)) {
                continue;
            }
            if (form.isHidden()) {
                String legacyFormValue = form.getFormValue();
                String resolvedActionPath = FormViewRoutes.resolveActionPath(legacyFormValue);
                String retiredActionPath = resolvedActionPath == null
                        ? FormViewRoutes.resolveRetiredActionPath(legacyFormValue) : null;
                String base;
                if (resolvedActionPath != null) {
                    base = contextPath + resolvedActionPath;
                } else if (retiredActionPath != null) {
                    base = contextPath + retiredActionPath;
                } else if (isSafeRelativeFormUrl(legacyFormValue)) {
                    base = legacyFormValue.trim();
                } else {
                    continue;
                }
                String url = base
                        + SafeEncode.forUriComponent(StringUtils.defaultString(bean.demographicNo))
                        + "&formId=0&provNo="
                        + SafeEncode.forUriComponent(StringUtils.defaultString(bean.providerNo));
                newForms.add(new ClassicChartViewModel.OptionItem(url, form.getFormName()));
            }
        }
    }

    private static boolean isSafeRelativeFormUrl(String value) {
        if (StringUtils.isBlank(value)) {
            return false;
        }
        String trimmed = value.trim();
        if (trimmed.startsWith("//") || trimmed.indexOf('\\') >= 0) {
            return false;
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (ch <= 0x1F || ch == 0x7F) {
                return false;
            }
        }
        int colon = trimmed.indexOf(':');
        if (colon >= 0) {
            int firstDelim = trimmed.length();
            int slash = trimmed.indexOf('/');
            int query = trimmed.indexOf('?');
            int fragment = trimmed.indexOf('#');
            if (slash >= 0 && slash < firstDelim) {
                firstDelim = slash;
            }
            if (query >= 0 && query < firstDelim) {
                firstDelim = query;
            }
            if (fragment >= 0 && fragment < firstDelim) {
                firstDelim = fragment;
            }
            if (colon < firstDelim) {
                return false;
            }
        }
        return true;
    }

    private boolean hasAccessRight(String accessName, String accessType, String providerNo, String demoNo,
            String programId) {
        String effectiveProgram = "".equalsIgnoreCase(programId) || "null".equalsIgnoreCase(programId) ? "0" : programId;
        return caseManagementManager.hasAccessRight(accessName, accessType, providerNo, demoNo, effectiveProgram);
    }

    private List<ClassicChartViewModel.TabItem> buildTabs(String selectedTab,
            boolean hasAllergies,
            boolean hasReminders,
            boolean canReadRxAccess) {
        List<ClassicChartViewModel.TabItem> result = new ArrayList<>();
        for (String tab : ChartViewForm.TABS) {
            boolean restricted = "Allergies".equals(tab) || "Prescriptions".equals(tab);
            boolean visible = !restricted || canReadRxAccess;
            boolean highlighted = (hasAllergies && "Allergies".equals(tab))
                    || (hasReminders && "Reminders".equals(tab));
            result.add(new ClassicChartViewModel.TabItem(tab, tab.equals(selectedTab), highlighted, visible));
        }
        return result;
    }

    private static List<ClassicChartViewModel.ClassicNoteRow> buildNoteRows(List<NoteDisplay> notes,
            SimpleDateFormat dateFmt,
            boolean readOnly) {
        List<ClassicChartViewModel.ClassicNoteRow> rows = new ArrayList<>();
        if (notes == null) {
            return rows;
        }
        for (int i = 0; i < notes.size(); i++) {
            NoteDisplay note = notes.get(i);
            String dateLabel = note.getObservationDate() == null ? "" : dateFmt.format(note.getObservationDate());
            rows.add(new ClassicChartViewModel.ClassicNoteRow(
                    String.valueOf(note.getNoteId()),
                    dateLabel,
                    StringUtils.defaultString(note.getProviderName()),
                    StringUtils.defaultString(note.getStatus()),
                    StringUtils.defaultString(note.getProgramName()),
                    StringUtils.defaultString(note.getLocation()),
                    StringUtils.defaultString(note.getRoleName()),
                    note.isEditable() && !readOnly,
                    note.getHasHistory(),
                    note.isLocked(),
                    StringUtils.defaultString(note.getNote()),
                    i % 2 == 0));
        }
        return rows;
    }

    private static List<ClassicChartViewModel.AllergyRow> buildAllergyRows(List<Allergy> allergies,
            Map<Integer, String> recordedLabels) {
        List<ClassicChartViewModel.AllergyRow> rows = new ArrayList<>();
        if (allergies == null) {
            return rows;
        }
        for (Allergy allergy : allergies) {
            String label = recordedLabels == null ? "" : StringUtils.defaultString(recordedLabels.get(allergy.getId()));
            rows.add(new ClassicChartViewModel.AllergyRow(
                    label,
                    StringUtils.defaultString(allergy.getDescription()),
                    StringUtils.defaultString(allergy.getReaction())));
        }
        return rows;
    }

    private static List<ClassicChartViewModel.IssueRow> buildIssueRows(List<CheckBoxBean> issues,
            Map<String, Dxresearch> dxMap,
            String[] checkedValues) {
        List<ClassicChartViewModel.IssueRow> rows = new ArrayList<>();
        if (issues == null) {
            return rows;
        }
        Set<String> checkedSet = new HashSet<>();
        if (checkedValues != null) {
            for (String value : checkedValues) {
                checkedSet.add(value);
            }
        }
        for (int i = 0; i < issues.size(); i++) {
            IssueDisplay issue = issues.get(i).getIssueDisplay();
            if (issue == null) {
                continue;
            }
            String compositeId = issue.codeType + "." + issue.code;
            boolean inDx = dxMap != null && dxMap.get(issue.code) != null;
            rows.add(new ClassicChartViewModel.IssueRow(
                    compositeId,
                    StringUtils.defaultString(issue.code),
                    StringUtils.defaultString(issue.description),
                    StringUtils.defaultString(issue.location),
                    StringUtils.defaultString(issue.acute),
                    StringUtils.defaultString(issue.certain),
                    StringUtils.defaultString(issue.major),
                    StringUtils.defaultString(issue.resolved),
                    StringUtils.defaultString(issue.role),
                    "allergy".equals(issue.priority),
                    checkedSet.contains(compositeId),
                    "major".equals(issue.major),
                    inDx,
                    i % 2 == 0));
        }
        return rows;
    }

    private List<ClassicChartViewModel.PrescriptionRow> buildPrescriptionRows(List<Drug> prescriptions,
            Map<Integer, String> dateLabels,
            String ctx,
            LoggedInInfo user,
            HttpSession session,
            String viewerNo,
            String patientNo,
            String chartContext) {
        List<ClassicChartViewModel.PrescriptionRow> rows = new ArrayList<>();
        if (prescriptions == null) {
            return rows;
        }
        String rxModulePath = RxPageResolver.modulePath(user);
        String rxProgram = new EctProgram(session).prescriptionProgram(viewerNo);
        boolean canWriteRx = hasAccessRight("prescription Write", "access", viewerNo, patientNo, rxProgram);
        String rxChartQuery = chartContext == null ? "" : "&chartContext=" + SafeEncode.forUriComponent(chartContext);
        for (Drug rx : prescriptions) {
            String cssStyle = "";
            if (!rx.isExpired() && rx.isArchived()) {
                cssStyle = "color:red;text-decoration: line-through;";
            } else if (rx.isExpired() && rx.isArchived()) {
                cssStyle = "text-decoration: line-through;";
            } else if (!rx.isExpired()) {
                cssStyle = "color:red;";
            }
            String linkUrl = null;
            if (canWriteRx) {
                linkUrl = ctx + rxModulePath + "/ViewStaticScript2?demographicNo="
                        + SafeEncode.forUriComponent(String.valueOf(rx.getDemographicId()))
                        + "&regionalIdentifier=" + SafeEncode.forUriComponent(StringUtils.defaultString(rx.getRegionalIdentifier()))
                        + "&cn=" + SafeEncode.forUriComponent(StringUtils.defaultString(rx.getCustomName()))
                        + (patientNo.equals(String.valueOf(rx.getDemographicId())) ? rxChartQuery : "");
            }
            String dateLabel = dateLabels == null ? "" : StringUtils.defaultString(dateLabels.get(rx.getId()));
            rows.add(new ClassicChartViewModel.PrescriptionRow(
                    rx.isExpired(),
                    dateLabel,
                    StringUtils.defaultString(rx.getSpecial()),
                    linkUrl,
                    cssStyle));
        }
        return rows;
    }

    private static List<ClassicChartViewModel.TicklerRow> buildTicklerRows(List<Tickler> ticklers,
            SimpleDateFormat dateFmt) {
        List<ClassicChartViewModel.TicklerRow> rows = new ArrayList<>();
        if (ticklers == null) {
            return rows;
        }
        Date now = new Date();
        for (int i = 0; i < ticklers.size(); i++) {
            Tickler tickler = ticklers.get(i);
            if (tickler == null) {
                continue;
            }
            Provider provider = tickler.getProvider();
            Provider assignee = tickler.getAssignee();
            String providerName = provider == null ? "" : provider.getLastName() + "," + provider.getFirstName();
            String assigneeName = assignee == null ? "" : assignee.getLastName() + "," + assignee.getFirstName();
            String status = "Active";
            if (Tickler.STATUS.C.equals(tickler.getStatus())) {
                status = "Completed";
            } else if (Tickler.STATUS.D.equals(tickler.getStatus())) {
                status = "Deleted";
            }
            Date serviceDate = tickler.getServiceDate();
            boolean overdue = serviceDate != null && !now.before(serviceDate);
            rows.add(new ClassicChartViewModel.TicklerRow(
                    providerName,
                    serviceDate == null ? "" : dateFmt.format(serviceDate),
                    tickler.getPriority() == null ? "" : String.valueOf(tickler.getPriority()),
                    assigneeName,
                    status,
                    StringUtils.defaultString(tickler.getMessage()),
                    overdue,
                    i % 2 == 0));
        }
        return rows;
    }

    private static List<ClassicChartViewModel.OptionItem> buildProgramOptions(List<Program> programs) {
        List<ClassicChartViewModel.OptionItem> rows = new ArrayList<>();
        if (programs == null) {
            return rows;
        }
        for (Program program : programs) {
            rows.add(new ClassicChartViewModel.OptionItem(String.valueOf(program.getId()), program.getName()));
        }
        return rows;
    }

    private static List<ClassicChartViewModel.OptionItem> buildRoleOptions(List<Secrole> roles) {
        List<ClassicChartViewModel.OptionItem> rows = new ArrayList<>();
        if (roles == null) {
            return rows;
        }
        for (Secrole role : roles) {
            rows.add(new ClassicChartViewModel.OptionItem(String.valueOf(role.getId()), role.getName()));
        }
        return rows;
    }

    private static List<ClassicChartViewModel.SearchResultRow> buildSearchRows(List<CaseManagementNote> results,
            SimpleDateFormat dateFmt,
            boolean readOnly,
            String viewerNo) {
        List<ClassicChartViewModel.SearchResultRow> rows = new ArrayList<>();
        if (results == null) {
            return rows;
        }
        for (int i = 0; i < results.size(); i++) {
            CaseManagementNote note = results.get(i);
            String dateLabel = note.getUpdate_date() == null ? "" : dateFmt.format(note.getUpdate_date());
            String providerFormatted = note.getProvider() == null ? "" : StringUtils.defaultString(note.getProvider().getFormattedName());
            rows.add(new ClassicChartViewModel.SearchResultRow(
                    String.valueOf(note.getId()),
                    dateLabel,
                    StringUtils.defaultString(note.getProviderName()),
                    providerFormatted,
                    StringUtils.defaultString(note.getStatus()),
                    StringUtils.defaultString(note.getProgramName()),
                    StringUtils.defaultString(note.getRoleName()),
                    !note.isSigned() && !readOnly,
                    note.isSigned() && StringUtils.isNotEmpty(viewerNo) && viewerNo.equals(note.getProviderNo()),
                    note.getHasHistory(),
                    note.isLocked(),
                    StringUtils.defaultString(note.getNote()),
                    i % 2 == 0));
        }
        return rows;
    }

    private static List<String> readMessages(HttpServletRequest request) {
        Object attr = request.getAttribute("messages");
        if (attr instanceof Collection<?> collection) {
            List<String> list = new ArrayList<>(collection.size());
            for (Object item : collection) {
                list.add(item == null ? "" : String.valueOf(item));
            }
            return list;
        }
        return List.of();
    }
}
