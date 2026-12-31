/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
/*
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
/*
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
package io.github.carlos_emr.carlos.provider.web;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.AssertTrue;

import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.BindParam;

import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreference;
import io.github.carlos_emr.carlos.utility.ConsultationWarningPeriod;

/**
 * What the Preferences page sends. The schedule sends a few of these fields when another group, clinic or provider is
 * chosen there.
 *
 * <p>A box without a tick and a list without an entry are not sent. They mean "off" and "none" only in the form of the
 * whole page, see {@link #whole()}. In all others only what was sent is stored (issue #6911).</p>
 *
 * @since 2026-12-31
 */
public record ProviderPreferencesForm(
        String fullPreferenceForm,
        // The schedule, the bill form and the appointment screen
        @BindParam("start_hour") String startHour,
        @BindParam("end_hour") String endHour,
        @BindParam("every_min") String everyMin,
        @BindParam("mygroup_no") String groupNo,
        String dxCode,
        @BindParam("default_servicetype") String billingForm,
        @BindParam("color_template") String colourTemplate,
        String prescriptionQrCodes,
        @BindParam("appointmentScreenFormsNameDisplayLength") String linkNameLength,
        @BindParam("encounterFormName") List<String> encounterForms,
        @BindParam("eformId") List<Integer> eForms,
        // What is chosen for the session
        String site,
        @BindParam("case_program_id") List<String> programs,
        @BindParam("ticklerforproviderno") String ticklerProvider,
        // The settings of the schedule
        @BindParam(UserProperty.SCHEDULE_WEEK_VIEW_WEEKENDS) String weekends,
        @BindParam(UserProperty.SCHEDULE_WORKSPACE_ENABLED) String workspace,
        @BindParam(ProviderPreferencesForm.WORKSPACE_SHOWN) String workspaceShown,
        @BindParam(UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG) String confirmRiskyDrag,
        @BindParam(ProviderPreferencesForm.CONFIRM_RISKY_DRAG_SHOWN) String confirmRiskyDragShown,
        @BindParam(UserProperty.SCHEDULE_NAVIGATION_MODE) String navigation,
        // Prescriptions
        @BindParam(ProviderPreferencesForm.CARLOS_RX) String carlosRx,
        @BindParam(ProviderPreferencesForm.CARLOS_RX_SHOWN) String carlosRxShown,
        @BindParam(ProviderPreferencesForm.ONLY_ON_THE_WHOLE_PAGE) String rxPageSize,
        @BindParam("rx_show_patient_dob") String rxShowsBirthDate,
        @BindParam("rx_default_quantity") String rxQuantity,
        // The record of a patient and the chart
        @BindParam("default_sex") String sex,
        @BindParam("HC_Type") String healthCardType,
        @BindParam("cpp_single_line") String cppSingleLine,
        @BindParam("cme_note_date") String staleNoteDate,
        @BindParam("cme_note_format") String staleNoteFormat,
        String encounterWindowWidth,
        String encounterWindowHeight,
        String encounterWindowMaximize,
        String quickChartSize,
        @BindParam(ProviderPreferencesForm.CHART_LAYOUT) String chartLayout,
        @BindParam(ProviderPreferencesForm.CHART_LAYOUT_SHOWN) String chartLayoutShown,
        // Consultations
        @BindParam("consultation_time_period_warning") String consultationPeriod,
        @BindParam("consultation_team_warning") String consultationTeam,
        @BindParam("workload_management") String workload,
        @BindParam("consultation_req_paste_fmt") String consultationPasteFormat,
        // Labs, documents, eForms, preventions and the dashboard
        @BindParam("lab_ack_comment") String labComment,
        @BindParam("patient_name_length") String patientNameLength,
        @BindParam("display_document_as") String documentsAs,
        @BindParam("edoc_browser_in_document_report") String browserInDocumentReport,
        @BindParam("edoc_browser_in_master_file") String browserInMasterFile,
        @BindParam("favourite_eform_group") String eFormGroup,
        @BindParam("dashboard_share") String dashboardShare,
        @BindParam("prevention_sso_warning") String ssoWarning,
        @BindParam("prevention_ispa_warning") String ispaWarning,
        @BindParam("prevention_non_ispa_warning") String nonIspaWarning,
        // The address on prescriptions and letters, and the appointment card
        String rxAddress,
        String rxCity,
        String rxProvince,
        String rxPostal,
        String rxPhone,
        @BindParam("faxnumber") String fax,
        String appointmentCardName,
        String appointmentCardPhone,
        String appointmentCardFax) {

    /** Only the form of the whole Preferences page has this field, with the value 1. */
    static final String WHOLE_PAGE = "fullPreferenceForm";

    /** A list that only the form of the whole page has. A page that was opened before an upgrade sends no {@link #WHOLE_PAGE}. */
    static final String ONLY_ON_THE_WHOLE_PAGE = "rx_page_size";

    /** The choice of a provider who follows the clinic. */
    static final String CLINIC_DEFAULT = "clinicDefault";

    static final String CARLOS_RX = "carlosrx.enabled";
    static final String CHART_LAYOUT = "chartspace_layout";

    // Each of these fields has the choice with which the page was drawn.
    static final String CARLOS_RX_SHOWN = "carlosrx.enabled_shown";
    static final String CHART_LAYOUT_SHOWN = "chartspace_layout_shown";
    static final String WORKSPACE_SHOWN = "schedule_open_workspace_shown";
    static final String CONFIRM_RISKY_DRAG_SHOWN = "schedule_confirm_risky_drag_shown";

    /** The settings of the chart, each under its name in {@link EchartDisplayPreference}. One that was not sent is missing. */
    static Map<String, String> chartSettings(HttpServletRequest request) {
        Map<String, String> settings = new LinkedHashMap<>();
        for (EchartDisplayPreference setting : EchartDisplayPreference.values()) {
            putIfSent(settings, setting.propertyName(), request.getParameter(setting.propertyName()));
        }
        return settings;
    }

    @AssertTrue(message = "provider.providerpreference.js.scheduleInvalidNumbers")
    public boolean isScheduleReadable() {
        return !hasHours() || isHour(number(startHour)) && isHour(number(endHour));
    }

    @AssertTrue(message = "provider.providerpreference.js.scheduleInvalidNumbers")
    public boolean isPeriodReadable() {
        return StringUtils.isBlank(everyMin) || number(everyMin) != null;
    }

    @AssertTrue(message = "provider.providerpreference.js.startBeforeEnd")
    public boolean isDayInOrder() {
        return !hasHours() || !isScheduleReadable() || number(startHour) < number(endHour);
    }

    @AssertTrue(message = "provider.providerupdatepreference.error.linkNameLength")
    public boolean isLinkNameLengthReadable() {
        Integer length = number(linkNameLength);
        return StringUtils.isBlank(linkNameLength) || length != null && length >= 0;
    }

    @AssertTrue(message = "provider.providerupdatepreference.error.dxCodeTooLong")
    public boolean isDxCodeStorable() {
        return ProviderPreference.defaultDxCodeFits(StringUtils.trimToNull(dxCode));
    }

    @AssertTrue(message = "provider.providerupdatepreference.error.consultationPeriod")
    public boolean isConsultationPeriodReadable() {
        return ConsultationWarningPeriod.isValid(consultationPeriod);
    }

    /** Whether this is the form of the whole page, the only one that has every box and list. */
    public boolean whole() {
        return "1".equals(fullPreferenceForm) || fullPreferenceForm == null && rxPageSize != null;
    }

    /** Whether both hours were sent. One alone changes nothing. */
    public boolean hasHours() {
        return StringUtils.isNoneBlank(startHour, endHour);
    }

    /** The number in a text that keeps the rules of this form, {@code null} without one. */
    public static Integer number(String text) {
        try {
            return StringUtils.isBlank(text) ? null : Integer.valueOf(text.trim());
        } catch (NumberFormatException _) {
            return null;
        }
    }

    private static boolean isHour(Integer number) {
        return number != null && number >= 0 && number <= 23;
    }

    /** The provider whose ticklers are asked about, {@code null} without one. */
    public String warnsForProvider() {
        String provider = StringUtils.trimToNull(ticklerProvider);
        return "null".equalsIgnoreCase(provider) ? null : provider;
    }

    /** The numbers that are checked before they are stored, by the name of their setting. One that was not sent is missing. */
    public Map<String, String> phones() {
        Map<String, String> phones = new LinkedHashMap<>();
        putIfSent(phones, "rxPhone", rxPhone);
        putIfSent(phones, "faxnumber", fax);
        putIfSent(phones, "appointmentCardPhone", appointmentCardPhone);
        putIfSent(phones, "appointmentCardFax", appointmentCardFax);
        return phones;
    }

    /**
     * Whether another layout of the chart was chosen on this page. A new choice removes the provider's own layout, which
     * may have been made in the layout editor since the page was drawn.
     */
    public boolean changesChartLayout() {
        return isChanged(chartLayout, chartLayoutShown);
    }

    /** Whether another schedule was chosen on this page. */
    boolean changesWorkspace() {
        return whole() && isChanged(workspace, workspaceShown)
                && (CLINIC_DEFAULT.equals(workspace) || isTrueOrFalse(workspace));
    }

    /** How the links of the schedule open from here on, {@code null} if that was not sent. */
    String navigationMode() {
        return navigation == null ? null : UserProperty.resolveScheduleNavigationMode(navigation, false);
    }

    /**
     * What the form of the whole page stores as pairs of a name and a value, without the numbers and the settings of the
     * chart. A text that was emptied is stored empty, and one that was not sent stays as it is.
     */
    public Map<String, String> settings() {
        Map<String, String> settings = new LinkedHashMap<>();
        putSchedule(settings);
        putPrescriptions(settings);
        putChart(settings);
        putIfSent(settings, UserProperty.CONSULTATION_TIME_PERIOD_WARNING, consultationPeriod);
        putIfSent(settings, UserProperty.CONSULTATION_TEAM_WARNING, consultationTeam);
        putIfSent(settings, UserProperty.WORKLOAD_MANAGEMENT, workload);
        putIfSent(settings, UserProperty.CONSULTATION_REQ_PASTE_FMT, consultationPasteFormat);
        settings.put(UserProperty.LAB_ACK_COMMENT, yesOrNo(labComment));
        putIfSent(settings, UserProperty.PATIENT_NAME_LENGTH, patientNameLength);
        putIfSent(settings, UserProperty.DISPLAY_DOCUMENT_AS, documentsAs);
        settings.put(UserProperty.EDOC_BROWSER_IN_DOCUMENT_REPORT, yesOrNo(browserInDocumentReport));
        settings.put(UserProperty.EDOC_BROWSER_IN_MASTER_FILE, yesOrNo(browserInMasterFile));
        putIfSent(settings, UserProperty.EFORM_FAVOURITE_GROUP, eFormGroup);
        settings.put(UserProperty.DASHBOARD_SHARE, yesOrNo(dashboardShare));
        settings.put(UserProperty.PREVENTION_SSO_WARNING, Boolean.toString(ssoWarning != null));
        settings.put(UserProperty.PREVENTION_ISPA_WARNING, Boolean.toString(ispaWarning != null));
        settings.put(UserProperty.PREVENTION_NON_ISPA_WARNING, Boolean.toString(nonIspaWarning != null));
        putIfSent(settings, "rxAddress", rxAddress);
        putIfSent(settings, "rxCity", rxCity);
        putIfSent(settings, "rxProvince", rxProvince);
        putIfSent(settings, "rxPostal", rxPostal);
        putIfSent(settings, "appointmentCardName", appointmentCardName);
        return settings;
    }

    private void putSchedule(Map<String, String> settings) {
        settings.put(UserProperty.SCHEDULE_WEEK_VIEW_WEEKENDS, Boolean.toString("true".equalsIgnoreCase(StringUtils.trim(weekends))));
        if (changesWorkspace()) {
            // An empty value is no choice, so what the clinic decides later reaches the provider.
            settings.put(UserProperty.SCHEDULE_WORKSPACE_ENABLED, CLINIC_DEFAULT.equals(workspace) ? "" : workspace);
        }
        putIfChanged(settings, UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG, confirmRiskyDrag, confirmRiskyDragShown);
        if (navigation != null) {
            String mode = navigationMode();
            settings.put(UserProperty.SCHEDULE_NAVIGATION_MODE, mode);
            // Pages outside the schedule read this older setting. Only the choice of tabs switches it on.
            settings.put(UserProperty.ENCOUNTER_OPEN_IN_TAB,
                    UserProperty.SCHEDULE_NAVIGATION_MODE_TAB.equals(mode) ? "yes" : "no");
        }
    }

    private void putPrescriptions(Map<String, String> settings) {
        putIfChanged(settings, CARLOS_RX, carlosRx, carlosRxShown);
        putIfSent(settings, UserProperty.RX_PAGE_SIZE, rxPageSize);
        settings.put(UserProperty.RX_SHOW_PATIENT_DOB, yesOrNo(rxShowsBirthDate));
        putIfSent(settings, UserProperty.RX_DEFAULT_QUANTITY, rxQuantity);
    }

    private void putChart(Map<String, String> settings) {
        putIfSent(settings, UserProperty.DEFAULT_SEX, sex);
        putIfSent(settings, UserProperty.HC_TYPE, healthCardType);
        settings.put(UserProperty.CPP_SINGLE_LINE, yesOrNo(cppSingleLine));
        // These two lists have no entry for "nothing".
        putIfSent(settings, UserProperty.STALE_NOTEDATE, StringUtils.trimToNull(staleNoteDate));
        putIfSent(settings, UserProperty.STALE_FORMAT, StringUtils.trimToNull(staleNoteFormat));
        putIfSent(settings, "encounterWindowWidth", encounterWindowWidth);
        putIfSent(settings, "encounterWindowHeight", encounterWindowHeight);
        settings.put("encounterWindowMaximize", yesOrNo(encounterWindowMaximize));
        putIfSent(settings, "quickChartSize", quickChartSize);
    }

    private static void putIfSent(Map<String, String> settings, String name, String sent) {
        if (sent != null) {
            settings.put(name, sent.trim());
        }
    }

    /** For a pair of Yes and No. Any other value leaves the setting as it is. */
    private static void putIfChanged(Map<String, String> settings, String name, String chosen, String shown) {
        if (isTrueOrFalse(chosen) && isChanged(chosen, shown)) {
            settings.put(name, chosen);
        }
    }

    private static boolean isTrueOrFalse(String chosen) {
        return "true".equals(chosen) || "false".equals(chosen);
    }

    /**
     * Another window may have stored a newer choice since the page was drawn, which a save of something else must not undo.
     * If the page does not say what it has shown, the choice counts as changed.
     */
    private static boolean isChanged(String chosen, String shown) {
        return chosen != null && !Objects.equals(chosen, shown);
    }

    private static String yesOrNo(String box) {
        return box == null ? "no" : "yes";
    }
}
