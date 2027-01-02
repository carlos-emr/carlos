/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.encounter.display.EchartCalculator;
import io.github.carlos_emr.carlos.encounter.display.EchartCalculatorResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferences;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctSessionBean;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.model.security.Secrole;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import java.text.SimpleDateFormat;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Immutable fragment model for {@code casemgmt/ChartNotes.jsp}.
 *
 * @since 2027-01-01
 */
public record ChartNotesViewModel(
        Locale bundleLocale,
        String chartContext,
        String demographicNo,
        String providerNo,
        String programId,
        String strToday,
        String printDateIso,
        String noteIncrement,
        boolean requireIssue,
        boolean requireDate,
        String lockError,
        List<CalculatorOption> calculators,
        List<ProviderOption> providers,
        List<RoleOption> roles,
        List<IssueOption> issues,
        boolean showConsentBanner,
        boolean showStudentConsentCheck,
        boolean showInformedConsentCheck,
        String appointmentNo,
        String appointmentDate,
        String startTime,
        String billRegion,
        String apptProvider,
        String providerView,
        String changeDiagnosis,
        String changeDiagnosisIssueId,
        String encounterDraftId,
        String encounterDraftEditor,
        String submissionToken,
        boolean showTimer,
        boolean clinicGroupNotesEnabled,
        boolean showBillButton,
        ChartScriptPreferences scriptPrefs) {

    public ChartNotesViewModel {
        chartContext = Objects.toString(chartContext, "");
        demographicNo = Objects.toString(demographicNo, "");
        providerNo = Objects.toString(providerNo, "");
        programId = Objects.toString(programId, "");
        strToday = Objects.toString(strToday, "");
        printDateIso = Objects.toString(printDateIso, "");
        noteIncrement = Objects.toString(noteIncrement, "20");
        lockError = Objects.toString(lockError, "");
        calculators = calculators == null ? List.of() : List.copyOf(calculators);
        providers = providers == null ? List.of() : List.copyOf(providers);
        roles = roles == null ? List.of() : List.copyOf(roles);
        issues = issues == null ? List.of() : List.copyOf(issues);
        appointmentNo = Objects.toString(appointmentNo, "0");
        appointmentDate = Objects.toString(appointmentDate, "");
        startTime = Objects.toString(startTime, "00:00:00");
        billRegion = Objects.toString(billRegion, "");
        apptProvider = Objects.toString(apptProvider, "none");
        providerView = Objects.toString(providerView, "");
        changeDiagnosis = Objects.toString(changeDiagnosis, "");
        changeDiagnosisIssueId = Objects.toString(changeDiagnosisIssueId, "");
        encounterDraftId = Objects.toString(encounterDraftId, "");
        encounterDraftEditor = Objects.toString(encounterDraftEditor, "");
        submissionToken = Objects.toString(submissionToken, "");
    }

    /** One calculator entry in the notes toolbar menu. */
    public record CalculatorOption(
            String labelKey,
            String url,
            String windowName,
            int popupWidth,
            int popupHeight,
            boolean external) {
    }

    /** One provider filter checkbox option. */
    public record ProviderOption(String providerNo, String formattedName) {
    }

    /** One role filter checkbox option. */
    public record RoleOption(String id, String name) {
    }

    /** One issue filter checkbox option. */
    public record IssueOption(String id, boolean resolved, String description) {
    }

    /**
     * Assembles the clinical notes panel model for {@code casemgmt/ChartNotes.jsp}.
     *
     * @param request            HttpServletRequest current request
     * @param loggedInInfo       LoggedInInfo authenticated viewer
     * @param chartPatientNo     String canonical demographic number
     * @param notesPatient       ChartNotesPatient preloaded patient/consent bundle (or null to load)
     * @param demographicManager DemographicManager used when {@code notesPatient} is absent
     * @param programManager2    ProgramManager2 used for consent program lookup
     * @param calculatorResolver EchartCalculatorResolver switched-on calculators
     * @param preferenceResolver EchartDisplayPreferenceResolver viewer display settings
     * @param clinicPrefsDao     SystemPreferencesDao clinic settings
     * @return ChartNotesViewModel immutable fragment model
     */
    @SuppressWarnings({"java:S107", "unchecked"})
    public static ChartNotesViewModel assemble(
            HttpServletRequest request,
            LoggedInInfo loggedInInfo,
            String chartPatientNo,
            ChartNotesPatient notesPatient,
            DemographicManager demographicManager,
            ProgramManager2 programManager2,
            EchartCalculatorResolver calculatorResolver,
            EchartDisplayPreferenceResolver preferenceResolver,
            SystemPreferencesDao clinicPrefsDao) {
        int patientNo = Integer.parseInt(chartPatientNo);
        ChartNotesPatient effective = notesPatient;
        if (effective == null || effective.patientNo() != patientNo) {
            effective = ChartNotesPatient.load(demographicManager, loggedInInfo, patientNo);
        }
        Demographic demographic = effective.demographic();
        DemographicExt infoExt = effective.informedConsent();
        String patientSex = demographic == null ? null : demographic.getSex();
        String patientAge = demographic == null ? null : demographic.getAge();
        String ctx = Objects.toString(request.getContextPath(), "");

        List<CalculatorOption> calculators = new ArrayList<>();
        if (calculatorResolver != null) {
            List<EchartCalculator> enabled = calculatorResolver.enabledCalculators();
            if (enabled != null) {
                for (EchartCalculator calculator : enabled) {
                    calculators.add(new CalculatorOption(
                            calculator.getLabelKey(),
                            calculator.url(ctx, patientSex, patientAge),
                            calculator.getWindowName(),
                            calculator.getPopupWidth(),
                            calculator.getPopupHeight(),
                            calculator.isExternal()));
                }
            }
        }

        CarlosProperties props = CarlosProperties.getInstance();
        boolean privateConsentEnabled = "true".equals(props.getProperty("privateConsentEnabled"));
        boolean showPopup = infoExt == null || !"yes".equalsIgnoreCase(infoExt.getValue());
        boolean showConsentsThisTime = false;
        if (privateConsentEnabled && showPopup && programManager2 != null) {
            String[] privateConsentPrograms = props.getProperty("privateConsentPrograms", "").split(",");
            ProgramProvider pp = programManager2.getCurrentProgramInDomain(loggedInInfo, loggedInInfo.getLoggedInProviderNo());
            if (pp != null && pp.getProgramId() != null) {
                String currentProgram = pp.getProgramId().toString();
                for (String configured : privateConsentPrograms) {
                    if (configured.equals(currentProgram)) {
                        showConsentsThisTime = true;
                        break;
                    }
                }
            }
        }
        String studentConsentProp = props.getProperty("STUDENT_PARTICIPATION_CONSENT");
        boolean showStudentConsentCheck = "true".equalsIgnoreCase(studentConsentProp);
        boolean showInformedConsentCheck = "false".equalsIgnoreCase(studentConsentProp);

        boolean clinicGroupNotesEnabled = false;
        try {
            clinicGroupNotesEnabled = clinicPrefsDao != null && clinicPrefsDao.isReadBooleanPreference(
                    SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes);
        } catch (RuntimeException ignored) {
            clinicGroupNotesEnabled = false;
        }

        String programId = Objects.toString(ChartProgramContext.resolve(request), "");
        String chartContext = Objects.toString(ChartProgramContext.token(request), "");
        EctSessionBean bean = EncounterPatientContext.entryOrLoggedIn(request, loggedInInfo, chartPatientNo);
        String provNo = EncounterPatientContext.entryProvider(request, loggedInInfo, chartPatientNo);
        Date today = new Date();
        String strToday = new SimpleDateFormat("MMM dd, yyyy").format(today);
        String printDateIso = today.toInstant().atZone(ZoneId.systemDefault()).toLocalDate().toString();

        HttpSession session = request.getSession(false);
        CaseManagementEntryFormBean cform = null;
        if (session != null) {
            String frmName = ChartProgramContext.formKey(request, chartPatientNo);
            Object attr = session.getAttribute(frmName);
            if (attr instanceof CaseManagementEntryFormBean formBean) {
                cform = formBean;
            }
        }
        if (request.getParameter("caseManagementEntryForm") == null && cform != null) {
            request.setAttribute("caseManagementEntryForm", cform);
        }

        List<ProviderOption> providers = new ArrayList<>();
        Object providersAttr = request.getAttribute("providers");
        if (providersAttr instanceof Set<?> providerSet) {
            for (Object item : providerSet) {
                if (item instanceof Provider prov) {
                    providers.add(new ProviderOption(
                            Objects.toString(prov.getProviderNo(), ""),
                            Objects.toString(prov.getFormattedName(), "")));
                }
            }
        }
        List<RoleOption> roles = new ArrayList<>();
        Object rolesAttr = request.getAttribute("roles");
        if (rolesAttr instanceof List<?> roleList) {
            for (Object item : roleList) {
                if (item instanceof Secrole role) {
                    roles.add(new RoleOption(
                            Objects.toString(role.getId(), ""),
                            Objects.toString(role.getName(), "")));
                }
            }
        }
        List<IssueOption> issues = new ArrayList<>();
        Object issuesAttr = request.getAttribute("cme_issues");
        if (issuesAttr instanceof List<?> issueList) {
            for (Object item : issueList) {
                if (item instanceof CheckBoxBean issueBean && issueBean.getIssue() != null && issueBean.getIssueDisplay() != null) {
                    issues.add(new IssueOption(
                            Objects.toString(issueBean.getIssue().getId(), ""),
                            "resolved".equals(issueBean.getIssueDisplay().getResolved()),
                            Objects.toString(issueBean.getIssueDisplay().getDescription(), "")));
                }
            }
        }

        EchartDisplayPreferences prefs = preferenceResolver == null
                ? EchartDisplayPreferences.defaults() : preferenceResolver.resolve(loggedInInfo.getLoggedInProviderNo());
        ChartScriptPreferences scriptPrefs = ChartScriptPreferences.from(prefs);
        request.setAttribute(ChartScriptPreferences.ATTRIBUTE, scriptPrefs);

        String draftEditor = cform == null || cform.getPageId() == null
                ? UUID.randomUUID().toString() : cform.getPageId();
        String submissionToken = session == null ? ""
                : FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.CHART_NOTE_EXIT, chartPatientNo);

        return new ChartNotesViewModel(
                LocaleUtils.resolveBundleLocale(request),
                chartContext,
                chartPatientNo,
                provNo,
                programId,
                strToday,
                printDateIso,
                props.getProperty("num_loaded_notes", "20"),
                !"false".equals(props.getProperty("caisi.require_issue", "true")),
                !"false".equals(props.getProperty("caisi.require_observation_date", "true")),
                Objects.toString(request.getAttribute("NoteLockError"), ""),
                calculators,
                providers,
                roles,
                issues,
                privateConsentEnabled && showPopup && showConsentsThisTime,
                showStudentConsentCheck,
                showInformedConsentCheck,
                paramOrDefault(request, "appointmentNo", "0"),
                paramOrDefault(request, "appointmentDate", UtilDateUtilities.getToday("yyyy-MM-dd")),
                paramOrDefault(request, "start_time", "00:00:00"),
                props.getProperty("billregion", "").trim().toUpperCase(Locale.ROOT),
                paramOrDefault(request, "apptProvider", "none"),
                paramOrDefault(request, "providerview", provNo),
                Objects.toString(request.getAttribute("change_diagnosis"), ""),
                Objects.toString(request.getAttribute("changeDiagnosisIssueId"), ""),
                Objects.toString(request.getAttribute("encounterDraftId"), ""),
                draftEditor,
                submissionToken,
                prefs.showTimer(),
                clinicGroupNotesEnabled,
                bean == null || bean.source == null,
                scriptPrefs);
    }

    private static String paramOrDefault(HttpServletRequest request, String name, String fallback) {
        String value = request.getParameter(name);
        return value == null || value.isEmpty() || "null".equals(value) ? fallback : value;
    }
}
