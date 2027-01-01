/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * <p>
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/providerpreference.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.appointment.AppointmentCardContact;
import io.github.carlos_emr.carlos.billings.ca.on.dto.UniqueServiceTypeRow;
import io.github.carlos_emr.carlos.carlosrx.RxPageResolver;
import io.github.carlos_emr.carlos.casemgmt.common.NoteMarkdown;
import io.github.carlos_emr.carlos.chartspace.ChartSpaceLayoutService;
import io.github.carlos_emr.carlos.chartspace.ChartSpacePreset;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormGroupDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference.EformLink;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsHealthCardAuthority;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreference;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferences;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.web.ProviderPreferenceViewModel.Access;
import io.github.carlos_emr.carlos.provider.web.ProviderPreferenceViewModel.Choice;
import io.github.carlos_emr.carlos.provider.web.ProviderPreferenceViewModel.EchartToggle;
import io.github.carlos_emr.carlos.provider.web.ProviderPreferenceViewModel.Link;
import io.github.carlos_emr.carlos.provider.web.ProviderPreferenceViewModel.Options;
import io.github.carlos_emr.carlos.provider.web.ProviderPreferenceViewModel.Settings;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleViewRoute;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspacePreferenceResolver;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspacePreferenceResolver.ScheduleWorkspacePreferences;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Collects everything the Preferences page shows for the signed-in provider, including both the
 * {@code ProviderPreference} row and all {@code UserProperty} settings, dropdown options, and access flags.
 *
 * @since 2026-12-31
 */
@Service
public class ProviderPreferenceViewModelAssembler {

    // An older row may have no value in these columns.
    private static final int FIRST_HOUR = 8;
    private static final int LAST_HOUR = 18;

    private final ProviderPreferenceDao preferences;
    private final EncounterFormDao encounterForms;
    private final EFormDao eForms;
    private final UserPropertyDAO propertyDao;
    private final CtlBillingServiceDao ctlBillingServiceDao;
    private final ProviderDao providerDao;
    private final EFormGroupDao eFormGroupDao;
    private final EchartDisplayPreferenceResolver echartResolver;
    private final ChartSpaceLayoutService chartSpaceLayouts;
    private final ScheduleWorkspacePreferenceResolver scheduleWorkspaceResolver;
    private final SecurityInfoManager rights;

    /**
     * Creates the assembler.
     *
     * @param preferences               ProviderPreferenceDao for the provider's schedule/billing row
     * @param encounterForms            EncounterFormDao for appointment encounter form links
     * @param eForms                    EFormDao for appointment eForm links
     * @param propertyDao               UserPropertyDAO for personal preferences
     * @param ctlBillingServiceDao      CtlBillingServiceDao for billing form choices
     * @param providerDao               ProviderDao for active consultation teams
     * @param eFormGroupDao             EFormGroupDao for favourite eForm group choices
     * @param echartResolver            EchartDisplayPreferenceResolver for eChart display toggles
     * @param chartSpaceLayouts         ChartSpaceLayoutService for ChartSpace layout selection
     * @param scheduleWorkspaceResolver ScheduleWorkspacePreferenceResolver for workspace routing preferences
     * @param rights                    SecurityInfoManager for conditional UI gates
     */
    public ProviderPreferenceViewModelAssembler(
            ProviderPreferenceDao preferences,
            EncounterFormDao encounterForms,
            EFormDao eForms,
            UserPropertyDAO propertyDao,
            CtlBillingServiceDao ctlBillingServiceDao,
            ProviderDao providerDao,
            EFormGroupDao eFormGroupDao,
            EchartDisplayPreferenceResolver echartResolver,
            ChartSpaceLayoutService chartSpaceLayouts,
            ScheduleWorkspacePreferenceResolver scheduleWorkspaceResolver,
            SecurityInfoManager rights) {
        this.preferences = preferences;
        this.encounterForms = encounterForms;
        this.eForms = eForms;
        this.propertyDao = propertyDao;
        this.ctlBillingServiceDao = ctlBillingServiceDao;
        this.providerDao = providerDao;
        this.eFormGroupDao = eFormGroupDao;
        this.echartResolver = echartResolver;
        this.chartSpaceLayouts = chartSpaceLayouts;
        this.scheduleWorkspaceResolver = scheduleWorkspaceResolver;
        this.rights = rights;
    }

    /**
     * Builds the full Preferences view model for the signed-in provider.
     *
     * @param user  LoggedInInfo signed-in provider
     * @param shown ScheduleShownForm optional schedule overrides passed from the opener
     * @return ProviderPreferenceViewModel immutable view model
     */
    ProviderPreferenceViewModel assemble(LoggedInInfo user, ScheduleShownForm shown) {
        String providerNo = user != null ? user.getLoggedInProviderNo() : "";
        ProviderPreference stored = ProviderPreference.orDefaults(preferences.find(providerNo), providerNo);
        Map<String, String> rawProps = propertyDao.getProviderPropertiesAsMap(providerNo);
        Map<String, String> props = rawProps == null ? Map.of() : rawProps;

        Settings settings = buildSettings(user, providerNo, props);
        Options options = buildOptions(providerNo);
        Access access = buildAccess(user, providerNo);

        return new ProviderPreferenceViewModel(
                shown.startHourOr(Objects.requireNonNullElse(stored.getStartHour(), FIRST_HOUR)),
                shown.endHourOr(Objects.requireNonNullElse(stored.getEndHour(), LAST_HOUR)),
                shown.everyMinOr(ProviderPreference.slotMinutes(stored)),
                shown.groupNoOr(Objects.toString(stored.getMyGroupNo(), "")),
                stored.getDefaultServiceType(),
                Objects.toString(stored.getDefaultDxCode(), ""),
                stored.isPrintQrCodeOnPrescriptions(),
                stored.getAppointmentScreenLinkNameDisplayLength(),
                encounterForms(stored),
                eForms(stored),
                quickLinks(stored),
                Objects.toString(providerNo, ""),
                settings,
                options,
                access);
    }

    /**
     * Builds the view model for the standalone default diagnostic code window. Reads only the signed-in provider's
     * stored preference so a request parameter cannot disclose another provider's default code.
     *
     * @param signedInProviderNo   String provider number of the signed-in user
     * @param ticklerWarningWindow String optional {@code new_tickler_warning_window} parameter value
     * @return ProviderDefaultDxCodeViewModel immutable model for {@code provider/providerDefaultDxCode.jsp}
     * @since 2026-12-31
     */
    ProviderDefaultDxCodeViewModel assembleDefaultDxCode(String signedInProviderNo, String ticklerWarningWindow) {
        ProviderPreference stored = signedInProviderNo == null ? null : preferences.find(signedInProviderNo);
        String defaultDxCode = stored == null ? "" : Objects.toString(stored.getDefaultDxCode(), "");
        if ("null".equalsIgnoreCase(defaultDxCode)) {
            defaultDxCode = "";
        }
        return new ProviderDefaultDxCodeViewModel(
                Objects.toString(signedInProviderNo, ""),
                Objects.toString(ticklerWarningWindow, ""),
                defaultDxCode,
                ProviderPreference.DEFAULT_DX_CODE_MAX_LENGTH);
    }

    private Settings buildSettings(LoggedInInfo user, String providerNo, Map<String, String> props) {
        boolean weekendsEnabled = true;
        UserProperty showWeekendsProp = propertyDao.getProp(providerNo, UserProperty.SCHEDULE_WEEK_VIEW_WEEKENDS);
        if (showWeekendsProp != null) {
            weekendsEnabled = Boolean.parseBoolean(showWeekendsProp.getValue());
        }

        // Earlier versions stored the quantity under the second name. One cleared since is stored empty and stays so.
        String rxDefaultQty = props.getOrDefault(UserProperty.RX_DEFAULT_QUANTITY,
                props.getOrDefault("rxDefaultQuantityProperty", ""));

        // Without a stored value (or when blank), the chart shows the notes of one year in full.
        String staleNoteDate = props.get(UserProperty.STALE_NOTEDATE);
        if (staleNoteDate == null || staleNoteDate.isBlank()) {
            staleNoteDate = "-12";
        }

        boolean encOpenInTab = "yes".equalsIgnoreCase(props.getOrDefault(UserProperty.ENCOUNTER_OPEN_IN_TAB, "no"));
        String scheduleNavigationMode = UserProperty.resolveScheduleNavigationMode(
                props.get(UserProperty.SCHEDULE_NAVIGATION_MODE), encOpenInTab);
        if (!UserProperty.SCHEDULE_NAVIGATION_MODE_TAB.equals(scheduleNavigationMode)
                && !UserProperty.SCHEDULE_NAVIGATION_MODE_FOCUSED.equals(scheduleNavigationMode)) {
            scheduleNavigationMode = UserProperty.SCHEDULE_NAVIGATION_MODE_POPUP;
        }

        return new Settings(
                props.getOrDefault(UserProperty.PROVIDER_FOR_TICKLER_WARNING, ""),
                weekendsEnabled,
                RxPageResolver.enabled(user),
                props.getOrDefault(UserProperty.RX_PAGE_SIZE, ""),
                "yes".equalsIgnoreCase(props.getOrDefault(UserProperty.RX_SHOW_PATIENT_DOB, "no")),
                rxDefaultQty,
                props.getOrDefault("rxInteractionWarningLevel", "0"),
                props.getOrDefault(UserProperty.DEFAULT_SEX, ""),
                props.getOrDefault(UserProperty.HC_TYPE, ""),
                "yes".equalsIgnoreCase(props.getOrDefault(UserProperty.CPP_SINGLE_LINE, "no")),
                staleNoteDate,
                props.getOrDefault(UserProperty.STALE_FORMAT, "no"),
                props.getOrDefault(UserProperty.CONSULTATION_TIME_PERIOD_WARNING, ""),
                props.get(UserProperty.CONSULTATION_TEAM_WARNING),
                props.get(UserProperty.WORKLOAD_MANAGEMENT),
                props.getOrDefault(UserProperty.CONSULTATION_REQ_PASTE_FMT, ""),
                props.get(UserProperty.EFORM_FAVOURITE_GROUP),
                "yes".equalsIgnoreCase(props.getOrDefault(UserProperty.LAB_ACK_COMMENT, "no")),
                props.getOrDefault(UserProperty.PATIENT_NAME_LENGTH, ""),
                props.getOrDefault(UserProperty.DISPLAY_DOCUMENT_AS, ""),
                "yes".equalsIgnoreCase(props.getOrDefault(UserProperty.EDOC_BROWSER_IN_DOCUMENT_REPORT, "no")),
                "yes".equalsIgnoreCase(props.getOrDefault(UserProperty.EDOC_BROWSER_IN_MASTER_FILE, "no")),
                props.getOrDefault("encounterWindowWidth", ""),
                props.getOrDefault("encounterWindowHeight", ""),
                "yes".equalsIgnoreCase(props.getOrDefault("encounterWindowMaximize", "no")),
                scheduleNavigationMode,
                props.getOrDefault("quickChartSize", ""),
                props.getOrDefault("rxAddress", ""),
                props.getOrDefault("rxCity", ""),
                props.getOrDefault("rxProvince", ""),
                props.getOrDefault("rxPostal", ""),
                props.getOrDefault("rxPhone", ""),
                props.getOrDefault("faxnumber", ""),
                "yes".equalsIgnoreCase(props.getOrDefault(UserProperty.DASHBOARD_SHARE, "no")),
                AppointmentCardContact.shownValue(props, AppointmentCardContact.Field.NAME),
                AppointmentCardContact.shownValue(props, AppointmentCardContact.Field.PHONE),
                AppointmentCardContact.shownValue(props, AppointmentCardContact.Field.FAX),
                "true".equalsIgnoreCase(props.getOrDefault(UserProperty.PREVENTION_SSO_WARNING, "false")),
                "true".equalsIgnoreCase(props.getOrDefault(UserProperty.PREVENTION_ISPA_WARNING, "false")),
                "true".equalsIgnoreCase(props.getOrDefault(UserProperty.PREVENTION_NON_ISPA_WARNING, "false")));
    }

    private Options buildOptions(String providerNo) {
        List<String> teams = safeList(providerDao.getActiveTeams());
        List<UniqueServiceTypeRow> billingForms = safeList(ctlBillingServiceDao.getUniqueServiceTypes("A"));
        List<String> billingFormCodes = billingForms.stream().map(UniqueServiceTypeRow::serviceType).toList();
        List<String> eformGroups = loadEformGroups();

        String csLayoutChoice = chartSpaceLayouts.providerChoice(providerNo)
                .map(ChartSpacePreset::id).orElse("");
        String csClinicLayoutKey = chartSpaceLayouts.clinicDefault().preset().labelKey();

        ScheduleWorkspacePreferences workspacePrefs = scheduleWorkspaceResolver.resolve(providerNo);
        String scheduleWorkspaceChoice = !workspacePrefs.providerChose()
                ? ProviderPreferencesForm.CLINIC_DEFAULT
                : String.valueOf(workspacePrefs.openWorkspace());

        EchartDisplayPreferences echartPrefs = echartResolver.resolve(providerNo);

        return new Options(
                List.copyOf(CdsHealthCardAuthority.CANADIAN),
                List.copyOf(new TreeSet<>(CdsHealthCardAuthority.PINNED_US)),
                teams,
                billingForms,
                billingFormCodes,
                eformGroups,
                csLayoutChoice,
                List.of(ChartSpacePreset.values()),
                csClinicLayoutKey,
                buildEchartToggles(echartPrefs),
                scheduleWorkspaceChoice,
                scheduleWorkspaceResolver.clinicDefaultOpensWorkspace(),
                workspacePrefs.confirmRiskyDrag(),
                ProviderPreference.DEFAULT_DX_CODE_MAX_LENGTH,
                ProviderPreference.QuickLink.NAME_MAX_LENGTH,
                ProviderPreference.QuickLink.URL_MAX_LENGTH);
    }

    private Access buildAccess(LoggedInInfo user, String providerNo) {
        CarlosProperties properties = CarlosProperties.getInstance();
        String billRegion = properties.getProperty("billregion");
        boolean scheduleWorkspaceOffered = ScheduleViewRoute.mayOpenWorkspace(rights, user, "_day")
                || ScheduleViewRoute.mayOpenWorkspace(rights, user, "_month");
        boolean canEditProviderColour = rights.hasPrivilege(user, "_pref", "w", null);
        boolean canReadBilling = rights.hasPrivilege(user, "_billing", "r", null);
        boolean canManageOneId = "ON".equals(billRegion) && rights.hasPrivilege(user, "_oneid.use", "r", null);
        boolean bcBillingRegion = properties.isBritishColumbiaBillingRegion();
        boolean showBcBillingPrefsLink = "BC".equals(billRegion);
        boolean hasConsultSignature = hasConsultSignatureFile(properties, providerNo);

        return new Access(
                scheduleWorkspaceOffered,
                canEditProviderColour,
                canReadBilling,
                canManageOneId,
                bcBillingRegion,
                showBcBillingPrefsLink,
                hasConsultSignature);
    }

    private List<EchartToggle> buildEchartToggles(EchartDisplayPreferences current) {
        List<EchartToggle> toggles = new ArrayList<>();
        toggles.add(toggle(EchartDisplayPreference.SHOW_TIMER, current, null));
        toggles.add(toggle(EchartDisplayPreference.GROUP_DOCUMENTS_BY_TYPE, current, null));
        toggles.add(toggle(EchartDisplayPreference.SHOW_DOB, current, null));
        toggles.add(toggle(EchartDisplayPreference.SHOW_CELL, current, null));
        toggles.add(toggle(EchartDisplayPreference.PHONE_TEL_LINKS, current, null));
        toggles.add(toggle(EchartDisplayPreference.SHOW_HIN, current, null));
        toggles.add(toggle(EchartDisplayPreference.SHOW_EMAIL, current, null));
        toggles.add(toggle(EchartDisplayPreference.SHOW_FAMILY_DOCTOR, current, null));
        toggles.add(toggle(EchartDisplayPreference.SHOW_REFERRING_DOCTOR, current, null));
        toggles.add(toggle(EchartDisplayPreference.SHOW_OCEAN, current,
                "provider.providerpreference.echart.oceanHint"));
        if (NoteMarkdown.isClinicEnabled()) {
            toggles.add(toggle(EchartDisplayPreference.FORMAT_NOTES, current,
                    "provider.providerpreference.echart.markdownHint"));
        }
        toggles.add(toggle(EchartDisplayPreference.OPEN_IN_CHARTSPACE, current,
                "provider.providerpreference.echart.chartSpaceHint"));
        toggles.add(toggle(EchartDisplayPreference.CHARTSPACE_EXPAND_ON_HOVER, current,
                "provider.providerpreference.echart.chartSpaceExpandHint"));
        return toggles;
    }

    private static EchartToggle toggle(
            EchartDisplayPreference pref, EchartDisplayPreferences current, String hintKey) {
        return new EchartToggle(pref.propertyName(), pref.labelKey(), hintKey, current.isEnabled(pref));
    }

    private List<String> loadEformGroups() {
        try {
            List<EFormGroupDao.GroupCount> counts = eFormGroupDao.findActiveGroupCounts(null);
            if (counts == null || counts.isEmpty()) {
                return List.of();
            }
            return counts.stream()
                    .map(row -> row.name() == null ? "" : row.name())
                    .toList();
        } catch (RuntimeException e) {
            MiscUtils.getLogger().error("eForm group lookup failed (causeType={})", e.getClass().getName());
            return List.of();
        }
    }

    private static boolean hasConsultSignatureFile(CarlosProperties properties, String providerNo) {
        if (providerNo == null || providerNo.trim().isEmpty()) {
            return false;
        }
        String expectedSignatureName = UserProperty.CONSULT_SIGNATURE_PREFIX + providerNo + ".png";
        try {
            File imageFolder = new File(properties.getEformImageDirectory());
            File consultSigFile = PathValidationUtils.validatePath(expectedSignatureName, imageFolder);
            return consultSigFile.isFile();
        } catch (SecurityException e) {
            MiscUtils.getLogger().warn("Blocked suspicious consult signature path for provider {}", providerNo, e);
            return false;
        }
    }

    private List<Choice> encounterForms(ProviderPreference stored) {
        Set<String> ticked = new HashSet<>(stored.getAppointmentScreenForms());
        return encounterForms.findAll().stream().sorted(EncounterForm.FORM_NAME_COMPARATOR)
                .map(form -> new Choice(form.getFormName(), form.getFormName(), ticked.contains(form.getFormName())))
                .toList();
    }

    private List<Choice> eForms(ProviderPreference stored) {
        Set<Integer> ticked = stored.getAppointmentScreenEForms().stream().map(EformLink::getAppointmentScreenEForm)
                .collect(Collectors.toSet());
        return eForms.findAll(true).stream().sorted(EForm.FORM_NAME_COMPARATOR)
                .map(form -> new Choice(String.valueOf(form.getId()), form.getFormName(), ticked.contains(form.getId())))
                .toList();
    }

    private static List<Link> quickLinks(ProviderPreference stored) {
        return stored.getAppointmentScreenQuickLinks().stream()
                .map(link -> new Link(Objects.toString(link.getName(), ""), Objects.toString(link.getUrl(), "")))
                .toList();
    }

    private static <T> List<T> safeList(List<T> list) {
        return list == null ? List.of() : list;
    }
}
