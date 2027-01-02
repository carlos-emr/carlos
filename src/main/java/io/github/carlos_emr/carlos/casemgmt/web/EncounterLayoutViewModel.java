/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.common.Colour;
import io.github.carlos_emr.carlos.chartspace.ChartViewRoute;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.demographic.data.DemographicNameAgeString;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferences;
import io.github.carlos_emr.carlos.encounter.display.EchartHeaderViewModel;
import io.github.carlos_emr.carlos.encounter.display.EchartHeaderViewModelAssembler;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SelectedRoleAccess;
import io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable page model for {@code casemgmt/newEncounterLayout.jsp} and its included fragments
 * ({@code newEncounterHeader.jsp}, {@code newCaseManagementView.jsp}, and
 * {@code caseManagementScript.jspf}).
 *
 * @since 2027-01-01
 */
public record EncounterLayoutViewModel(
        Locale bundleLocale,
        String languageTag,
        String windowPatientTitle,
        String demographicNo,
        String providerNo,
        boolean resident,
        boolean notesOnly,
        String encounterMessage,
        String dateError,
        int appointmentNo,
        String maximize,
        String windowWidth,
        String windowHeight,
        boolean timeMandatory,
        String chartContext,
        String formOpening,
        boolean noteFormattingShown,
        boolean showOcean,
        boolean showOceanScript,
        String oceanHost,
        int oceanRandom,
        List<ChartParam> chartParams,
        ColoursView colours,
        CppPrefsView cppPreferences,
        boolean canPrintCpp,
        boolean canPrintRx,
        boolean canPrintLabs,
        boolean canPrintPreventions,
        boolean canPrintAllergies,
        HeaderView header,
        ChartScriptPreferences scriptPrefs) {

    private static final SecureRandom RANDOM = new SecureRandom();

    public EncounterLayoutViewModel {
        languageTag = Objects.toString(languageTag, "en");
        windowPatientTitle = Objects.toString(windowPatientTitle, "");
        demographicNo = Objects.toString(demographicNo, "");
        providerNo = Objects.toString(providerNo, "");
        encounterMessage = Objects.toString(encounterMessage, "");
        dateError = Objects.toString(dateError, "");
        maximize = Objects.toString(maximize, "");
        windowWidth = Objects.toString(windowWidth, "");
        windowHeight = Objects.toString(windowHeight, "");
        chartContext = Objects.toString(chartContext, "");
        formOpening = Objects.toString(formOpening, "");
        oceanHost = Objects.toString(oceanHost, "");
        chartParams = chartParams == null ? List.of() : List.copyOf(chartParams);
    }

    /** Forwarded request parameter carried into {@code <meta name="chart-param">}. */
    public record ChartParam(String key, String value) {
    }

    /** Optional configured chart header link ({@code ECHART_LINK}). */
    public record ExtraLink(String label, String url) {
    }

    /** Header bar model consumed by {@code newEncounterHeader.jsp}. */
    public record HeaderView(
            String languageTag,
            String demographicNo,
            String patientSex,
            String patientAge,
            EchartHeaderViewModel view,
            boolean showOntarioMd,
            ExtraLink extraLink) {
    }

    /** Chart sidebar colour palette from {@link Colour}. */
    public record ColoursView(
            String prevention,
            String tickler,
            String disease,
            String forms,
            String eForms,
            String documents,
            String labs,
            String messages,
            String measurements,
            String consultation,
            String hrmDocuments,
            String allergy,
            String rx,
            String omed,
            String riskFactors,
            String familyHistory,
            String unresolvedIssues,
            String resolvedIssues,
            String episode,
            String contacts) {
    }

    /** CPP display preferences from {@link CppPreferencesUIBean}. */
    public record CppPrefsView(
            String enable,
            String socialHxPosition,
            String medicalHxPosition,
            String ongoingConcernsPosition,
            String remindersPosition,
            String preventionsDisplay,
            String dxRegistryDisplay,
            String formsDisplay,
            String eformsDisplay,
            String documentsDisplay,
            String labsDisplay,
            String measurementsDisplay,
            String consultationsDisplay,
            String hrmDisplay,
            String allergiesDisplay,
            String medicationsDisplay,
            String otherMedsDisplay,
            String riskFactorsDisplay,
            String familyHxDisplay,
            String unresolvedIssuesDisplay,
            String resolvedIssuesDisplay,
            String episodesDisplay) {
    }

    /**
     * Assembles the full encounter layout model and publishes {@link ChartScriptPreferences#ATTRIBUTE}.
     *
     * @param request              HttpServletRequest current request
     * @param loggedInInfo         LoggedInInfo authenticated viewer
     * @param demographic          Demographic patient record for the header (may be null)
     * @param demographicNo        String canonical demographic number
     * @param demographicManager   DemographicManager fallback lookup when {@code demographic} is null
     * @param userPropertyDao      UserPropertyDAO window size/maximize preferences
     * @param preferenceResolver   EchartDisplayPreferenceResolver viewer display settings
     * @param headerAssembler      EchartHeaderViewModelAssembler header model builder
     * @param selectedRoles        SelectedRoleAccess session-selected role print checks
     * @return EncounterLayoutViewModel immutable page model
     */
    @SuppressWarnings("java:S107")
    public static EncounterLayoutViewModel assemble(
            HttpServletRequest request,
            LoggedInInfo loggedInInfo,
            Demographic demographic,
            String demographicNo,
            DemographicManager demographicManager,
            UserPropertyDAO userPropertyDao,
            EchartDisplayPreferenceResolver preferenceResolver,
            EchartHeaderViewModelAssembler headerAssembler,
            SelectedRoleAccess selectedRoles) {
        Locale bundleLocale = LocaleUtils.resolveBundleLocale(request);
        String languageTag = bundleLocale.toLanguageTag();
        String viewerProviderNo = loggedInInfo == null ? "" : Objects.toString(loggedInInfo.getLoggedInProviderNo(), "");

        int patientNo = ConversionUtils.fromIntString(demographicNo);
        Demographic patient = demographic;
        if (patient != null && patientNo > 0 && !Integer.valueOf(patientNo).equals(patient.getDemographicNo())) {
            patient = null;
        }
        if (patient == null && patientNo > 0 && demographicManager != null && loggedInInfo != null) {
            patient = demographicManager.getDemographicWithExt(loggedInInfo, patientNo);
        }
        String windowPatientTitle = "";
        if (patient != null) {
            Locale ageLocale = loggedInInfo != null && loggedInInfo.getLocale() != null
                    ? loggedInInfo.getLocale() : Locale.getDefault();
            String age = UtilDateUtilities.calcAge(
                    UtilDateUtilities.calcDate(patient.getYearOfBirth(), patient.getMonthOfBirth(), patient.getDateOfBirth()),
                    ageLocale);
            windowPatientTitle = patient.getLastName() + ", " + patient.getFirstName()
                    + " " + patient.getSex() + " " + (age == null ? "" : age);
        } else if (patientNo > 0 && loggedInInfo != null) {
            windowPatientTitle = Objects.toString(
                    DemographicNameAgeString.getInstance().getNameAgeString(loggedInInfo, patientNo), "");
        }

        EchartDisplayPreferences prefs = preferenceResolver == null
                ? EchartDisplayPreferences.defaults() : preferenceResolver.resolve(viewerProviderNo);
        boolean noteFormattingShown = preferenceResolver != null
                && preferenceResolver.isNoteFormattingShown(viewerProviderNo);
        boolean showOcean = preferenceResolver != null && preferenceResolver.isOceanShown(prefs);
        ChartScriptPreferences scriptPrefs = ChartScriptPreferences.from(prefs);
        request.setAttribute(ChartScriptPreferences.ATTRIBUTE, scriptPrefs);

        EchartHeaderViewModel headerView = headerAssembler != null && patient != null
                ? headerAssembler.assemble(viewerProviderNo, patient, prefs, bundleLocale) : null;
        CarlosProperties props = CarlosProperties.getInstance();
        HeaderView header = new HeaderView(
                languageTag,
                Objects.toString(demographicNo, ""),
                patient == null ? "" : Objects.toString(patient.getSex(), ""),
                patient == null ? "" : String.valueOf(patient.getAge()),
                headerView,
                props.hasProperty("ONTARIO_MD_INCOMINGREQUESTOR"),
                parseExtraLink(props.getProperty("ECHART_LINK")));

        boolean notesOnly = ChartViewRoute.notesOnlyRequested(request);
        boolean showOceanScript = !notesOnly && "ocean".equals(props.get("cme_js"));
        String oceanHost = Objects.toString(props.getProperty("ocean_host"), "");

        int appointmentNo = 0;
        String apptParam = request.getParameter("appointmentNo");
        if (apptParam != null && !apptParam.isEmpty()) {
            try {
                appointmentNo = Integer.parseInt(apptParam);
            } catch (NumberFormatException ignored) {
                appointmentNo = 0;
            }
        }

        UserProperty widthP = userPropertyDao == null ? null : userPropertyDao.getProp(viewerProviderNo, "encounterWindowWidth");
        UserProperty heightP = userPropertyDao == null ? null : userPropertyDao.getProp(viewerProviderNo, "encounterWindowHeight");
        UserProperty maximizeP = userPropertyDao == null ? null : userPropertyDao.getProp(viewerProviderNo, "encounterWindowMaximize");

        CppPreferencesUIBean cppBean = new CppPreferencesUIBean(viewerProviderNo);
        cppBean.loadValues();
        CppPrefsView cppPrefs = new CppPrefsView(
                cppBean.getEnable(),
                cppBean.getSocialHxPosition(),
                cppBean.getMedicalHxPosition(),
                cppBean.getOngoingConcernsPosition(),
                cppBean.getRemindersPosition(),
                cppBean.getPreventionsDisplay(),
                cppBean.getDxRegistryDisplay(),
                cppBean.getFormsDisplay(),
                cppBean.getEformsDisplay(),
                cppBean.getDocumentsDisplay(),
                cppBean.getLabsDisplay(),
                cppBean.getMeasurementsDisplay(),
                cppBean.getConsultationsDisplay(),
                cppBean.getHrmDisplay(),
                cppBean.getAllergiesDisplay(),
                cppBean.getMedicationsDisplay(),
                cppBean.getOtherMedsDisplay(),
                cppBean.getRiskFactorsDisplay(),
                cppBean.getFamilyHxDisplay(),
                cppBean.getUnresolvedIssuesDisplay(),
                cppBean.getResolvedIssuesDisplay(),
                cppBean.getEpisodesDisplay());

        Colour c = Colour.getInstance();
        ColoursView colours = new ColoursView(
                Objects.toString(c.prevention, ""),
                Objects.toString(c.tickler, ""),
                Objects.toString(c.disease, ""),
                Objects.toString(c.forms, ""),
                Objects.toString(c.eForms, ""),
                Objects.toString(c.documents, ""),
                Objects.toString(c.labs, ""),
                Objects.toString(c.messages, ""),
                Objects.toString(c.measurements, ""),
                Objects.toString(c.consultation, ""),
                Objects.toString(c.hrmDocuments, ""),
                Objects.toString(c.allergy, ""),
                Objects.toString(c.rx, ""),
                Objects.toString(c.omed, ""),
                Objects.toString(c.riskFactors, ""),
                Objects.toString(c.familyHistory, ""),
                Objects.toString(c.unresolvedIssues, ""),
                Objects.toString(c.resolvedIssues, ""),
                Objects.toString(c.episode, ""),
                Objects.toString(c.contacts, ""));

        List<ChartParam> chartParams = new ArrayList<>();
        for (Map.Entry<String, String[]> entry : request.getParameterMap().entrySet()) {
            if (!"fullChart".equals(entry.getKey())) {
                String[] vals = entry.getValue();
                chartParams.add(new ChartParam(entry.getKey(), vals != null && vals.length > 0 ? vals[0] : ""));
            }
        }

        HttpSession session = request.getSession(false);
        String userRole = session == null ? null : (String) session.getAttribute("userrole");
        String user = session == null ? null : (String) session.getAttribute("user");
        boolean canPrintCpp = selectedRoles != null && selectedRoles.allows(loggedInInfo, userRole, user, "_newCasemgmt.cpp", SecurityInfoManager.READ);
        boolean canPrintRx = selectedRoles != null && selectedRoles.allows(loggedInInfo, userRole, user, "_rx", SecurityInfoManager.READ);
        boolean canPrintLabs = selectedRoles != null && selectedRoles.allows(loggedInInfo, userRole, user, "_lab", SecurityInfoManager.READ);
        boolean canPrintPreventions = selectedRoles != null && selectedRoles.allows(loggedInInfo, userRole, user, "_prevention", SecurityInfoManager.READ);
        boolean canPrintAllergies = selectedRoles != null && selectedRoles.allows(loggedInInfo, userRole, user, "_allergy", SecurityInfoManager.READ);

        boolean resident = loggedInInfo != null && loggedInInfo.getLoggedInProvider() != null
                && "resident".equals(loggedInInfo.getLoggedInProvider().getProviderType());

        return new EncounterLayoutViewModel(
                bundleLocale,
                languageTag,
                windowPatientTitle,
                Objects.toString(demographicNo, ""),
                Objects.toString(request.getParameter("providerNo"), ""),
                resident,
                notesOnly,
                Objects.toString(request.getAttribute("encounterMessage"), ""),
                Objects.toString(request.getAttribute("DateError"), ""),
                appointmentNo,
                maximizeP == null ? "" : Objects.toString(maximizeP.getValue(), ""),
                widthP == null ? "" : Objects.toString(widthP.getValue(), ""),
                heightP == null ? "" : Objects.toString(heightP.getValue(), ""),
                Boolean.parseBoolean(props.getProperty("ENCOUNTER_TIME_MANDATORY", "false")),
                Objects.toString(ChartProgramContext.token(request), ""),
                UUID.randomUUID().toString(),
                noteFormattingShown,
                showOcean,
                showOceanScript,
                oceanHost,
                RANDOM.nextInt(),
                chartParams,
                colours,
                cppPrefs,
                canPrintCpp,
                canPrintRx,
                canPrintLabs,
                canPrintPreventions,
                canPrintAllergies,
                header,
                scriptPrefs);
    }

    private static ExtraLink parseExtraLink(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String[] parts = raw.split("\\|", 2);
        if (parts.length < 2) {
            MiscUtils.getLogger().error("ECHART_LINK is not in the correct format. title|url : {}",
                    LogSafe.sanitize(raw));
            return null;
        }
        String url = parts[1].trim();
        if (!(url.startsWith("https://") || url.startsWith("http://") || url.startsWith("/"))) {
            MiscUtils.getLogger().error("ECHART_LINK uses an unsupported URL scheme");
            return null;
        }
        return new ExtraLink(parts[0], url);
    }
}
