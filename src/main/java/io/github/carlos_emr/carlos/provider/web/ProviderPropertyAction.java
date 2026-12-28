/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * Originally written for Centre for Research on Inner City Health, St. Michael's Hospital.
 * Now maintained by the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 */


package io.github.carlos_emr.carlos.provider.web;

import java.util.List;
import jakarta.persistence.PersistenceException;
import org.apache.commons.lang3.StringUtils;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferencePersister;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleViewRoute;
import io.github.carlos_emr.carlos.carlosrx.RxPageResolver;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Handles saving all {@link UserProperty}-based provider preferences from the
 * consolidated preferences page ({@code providerpreference.jsp}) form submission.
 *
 * <p>This action class is the second half of the two-part preference save mechanism:
 * <ol>
 *   <li>{@code ProviderPreferencesUIBean.updateOrCreateProviderPreferences()} saves the
 *       {@code ProviderPreference} entity (schedule, billing fields)</li>
 *   <li><strong>This class</strong> saves all remaining preferences stored as individual
 *       {@link UserProperty} key-value pairs in the {@code property} table</li>
 * </ol>
 *
 * <p>Preferences are organized into logical groups (schedule, prescriptions, clinical,
 * consultation, display, contact, etc.) using one of five save strategies depending on
 * how the preference value should be interpreted from the HTML form:
 * <ul>
 *   <li>{@link #saveIfPresent} - text/select fields: only saves if non-empty</li>
 *   <li>{@link #saveAllowEmpty} - text fields that can be cleared (e.g., appointment card)</li>
 *   <li>{@link #saveCheckbox} - checkboxes stored as "yes"/"no"</li>
 *   <li>{@link #saveBooleanCheckbox} - checkboxes stored as "true"/"false" (prevention prefs)</li>
 *   <li>{@link #saveBoolean} - boolean-parsed with create-or-update pattern (schedule weekends)</li>
 * </ul>
 *
 * @see io.github.carlos_emr.carlos.web.admin.ProviderPreferencesUIBean
 * @see UserProperty
 * @see UserPropertyDAO
 * @since 2007-12-21 (original), enhanced 2026-02-14 for consolidated preferences
 */
public final class ProviderPropertyAction {

    private ProviderPropertyAction() {
    }

    /**
     * Request parameter that only the full Preferences form ({@code providerpreference.jsp}) posts.
     * Kept here, on a class with no static Spring lookups, so checking it loads nothing else.
     *
     * <p>The schedule's group, site and provider switches post to the same save route with only the
     * fields they change (issue #6911). An absent checkbox or list means "off" or "none" on the full
     * form, so on any other post the checkbox-backed and list-backed preferences are left as stored.
     */
    public static final String FULL_FORM_PARAMETER = "fullPreferenceForm";

    private static final String SHOWN_SUFFIX = "_shown";

    /** The ChartSpace layout choice the Preferences page was drawn with, posted beside the select. */
    static final String CHARTSPACE_LAYOUT_SHOWN = "chartspace_layout_shown";

    /**
     * A field only the full Preferences form posts, and always posts (a select). A Preferences page
     * opened before the upgrade that added {@link #FULL_FORM_PARAMETER} has no marker but carries
     * this, and is still the whole form; no schedule switch posts it.
     */
    static final String FULL_FORM_ONLY_FIELD = "rx_page_size";

    /**
     * Whether this save request is the full Preferences form, the only post that carries every
     * checkbox and list of the page.
     *
     * @param request the preference save request
     * @return {@code true} when {@link #FULL_FORM_PARAMETER} is {@code "1"}, or when it is absent and
     *         the post carries {@link #FULL_FORM_ONLY_FIELD} (a page opened before the marker existed)
     */
    public static boolean isFullPreferenceForm(HttpServletRequest request) {
        String marker = request.getParameter(FULL_FORM_PARAMETER);
        return "1".equals(marker) || (marker == null && request.getParameter(FULL_FORM_ONLY_FIELD) != null);
    }

    /** Used by the JSP before the ProviderPreference entity or session settings are changed. */
    public static ProviderPhoneProperties fullFormPhones(HttpServletRequest request, String provider) {
        String attribute = ProviderPhoneProperties.class.getName() + ".fullForm";
        var alreadyChecked = (ProviderPhoneProperties) request.getAttribute(attribute);
        if (alreadyChecked != null) return alreadyChecked;
        UserPropertyDAO dao = SpringUtils.getBean(UserPropertyDAO.class);
        var phones = new ProviderPhoneProperties(dao, provider);
        if (isFullPreferenceForm(request)) {
            for (String key : List.of("rxPhone", "faxnumber", "appointmentCardPhone", "appointmentCardFax")) {
                phones.add(key, key, request.getParameter(key), null);
            }
        }
        request.setAttribute(attribute, phones);
        return phones;
    }

    /**
     * Saves all UserProperty-based preferences submitted from {@code providerpreference.jsp}.
     * Called from {@code providerupdatepreference.jsp} after the main
     * {@code ProviderPreference} entity is saved by {@code ProviderPreferencesUIBean}.
     *
     * <p>Each preference group uses the appropriate save strategy based on the HTML
     * form element type and the expected storage format in the {@code property} table.
     * Only the full Preferences form is saved here
     * ({@link #isFullPreferenceForm}): the schedule's group, site
     * and provider switches post to the same route without the page's checkboxes, and
     * writes nothing to the {@code property} table.
     *
     * @param request {@link HttpServletRequest} containing form parameters from the
     *                preferences page POST submission
     * @throws SecurityException if the session has expired (null loggedInInfo) or if the
     *         provider lacks write ("w") access to the "_pref" security object
     * @throws PersistenceException if any preference fails to save to the database,
     *         preventing silent partial saves
     * @since 2026-02-10
     */
    public static void updateOrCreateProviderProperties(HttpServletRequest request) throws PersistenceException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            throw new SecurityException("Session expired: cannot save preferences without an authenticated session");
        }

        // Security check: verify user has write access to preferences
        SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_pref", "w", null)) {
            throw new SecurityException("missing required sec object (_pref w)");
        }

        // The schedule's group, site and provider switches reach this save with only the fields they
        // change. Every checkbox below writes "no" when its box is absent, so on those posts the
        // clinician's yes/no preferences were turned off (issue #6911). Only the full Preferences form
        // carries every field; any other post leaves the property table as it is.
        if (!isFullPreferenceForm(request)) {
            return;
        }

        UserPropertyDAO propertyDAO = SpringUtils.getBean(UserPropertyDAO.class);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        io.github.carlos_emr.carlos.utility.ConsultationWarningPeriod.validate(
                request.getParameter("consultation_time_period_warning"));

        var phones = fullFormPhones(request, providerNo);
        var checkedPhones = phones.check();
        if (checkedPhones.refused()) {
            request.setAttribute("phoneFormErrors", checkedPhones.errors());
            return;
        }

        phones.save(checkedPhones);

        // Schedule preferences
        saveBoolean(request, propertyDAO, providerNo, UserProperty.SCHEDULE_WEEK_VIEW_WEEKENDS);
        // Schedule Workspace (#7452): radios saved only when changed here; an absent or malformed value
        // leaves the stored one.
        saveScheduleWorkspaceChoice(request, propertyDAO, providerNo);
        if (changedHere(request, UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG, SCHEDULE_CONFIRM_RISKY_DRAG_SHOWN_PARAMETER)) {
            saveTrueFalseIfPresent(request, propertyDAO, providerNo, UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG);
        }

        // Prescription preferences (rx_page_size and rx_default_quantity can be cleared, so use saveAllowEmpty)
        if (changedHere(request, RxPageResolver.PROPERTY, RxPageResolver.PROPERTY + SHOWN_SUFFIX)) {
            saveTrueFalseIfPresent(request, propertyDAO, providerNo, RxPageResolver.PROPERTY);
        }
        saveAllowEmpty(request, propertyDAO, providerNo, UserProperty.RX_PAGE_SIZE, FULL_FORM_ONLY_FIELD);
        saveCheckbox(request, propertyDAO, providerNo, UserProperty.RX_SHOW_PATIENT_DOB, "rx_show_patient_dob");
        saveAllowEmpty(request, propertyDAO, providerNo, UserProperty.RX_DEFAULT_QUANTITY, "rx_default_quantity");

        // Clinical preferences (dropdowns with "--" empty option, so use saveAllowEmpty)
        saveAllowEmpty(request, propertyDAO, providerNo, UserProperty.DEFAULT_SEX, "default_sex");
        saveAllowEmpty(request, propertyDAO, providerNo, UserProperty.HC_TYPE, "HC_Type");
        saveCheckbox(request, propertyDAO, providerNo, UserProperty.CPP_SINGLE_LINE, "cpp_single_line");

        // Stale date preferences
        saveIfPresent(request, propertyDAO, providerNo, UserProperty.STALE_NOTEDATE, "cme_note_date");
        saveIfPresent(request, propertyDAO, providerNo, UserProperty.STALE_FORMAT, "cme_note_format");

        // Consultation preferences
        saveAllowEmpty(request, propertyDAO, providerNo, UserProperty.CONSULTATION_TIME_PERIOD_WARNING, "consultation_time_period_warning");
        saveAllowEmpty(request, propertyDAO, providerNo, UserProperty.CONSULTATION_TEAM_WARNING, "consultation_team_warning");
        saveAllowEmpty(request, propertyDAO, providerNo, UserProperty.WORKLOAD_MANAGEMENT, "workload_management");
        saveAllowEmpty(request, propertyDAO, providerNo, UserProperty.CONSULTATION_REQ_PASTE_FMT, "consultation_req_paste_fmt");

        // Lab preferences
        saveCheckbox(request, propertyDAO, providerNo, UserProperty.LAB_ACK_COMMENT, "lab_ack_comment");

        // Display preferences
        saveAllowEmpty(request, propertyDAO, providerNo, UserProperty.PATIENT_NAME_LENGTH, "patient_name_length");
        saveAllowEmpty(request, propertyDAO, providerNo, UserProperty.DISPLAY_DOCUMENT_AS, "display_document_as");
        saveCheckbox(request, propertyDAO, providerNo, UserProperty.EDOC_BROWSER_IN_DOCUMENT_REPORT, "edoc_browser_in_document_report");
        saveCheckbox(request, propertyDAO, providerNo, UserProperty.EDOC_BROWSER_IN_MASTER_FILE, "edoc_browser_in_master_file");
        saveAllowEmpty(request, propertyDAO, providerNo, "encounterWindowWidth", "encounterWindowWidth");
        saveAllowEmpty(request, propertyDAO, providerNo, "encounterWindowHeight", "encounterWindowHeight");
        saveCheckbox(request, propertyDAO, providerNo, "encounterWindowMaximize", "encounterWindowMaximize");
        saveScheduleNavigationMode(request, propertyDAO, providerNo);
        saveAllowEmpty(request, propertyDAO, providerNo, "quickChartSize", "quickChartSize");

        // eChart display settings (Yes/No radios; an absent or malformed value leaves the stored one).
        // This is the only writer of the Documents grouping preference: a blank or malformed value
        // leaves it as stored rather than clearing it.
        SpringUtils.getBean(EchartDisplayPreferencePersister.class).persist(providerNo, request::getParameter);
        // ChartSpace layout (#4349): a preset id, or blank for the clinic default; an unknown id is ignored.
        // Saved only when the provider changed the choice on this page: a different choice deletes their
        // customised layout, and the template editor (another window) may have chosen and customised a
        // layout since this page was drawn. A page from before this field saves as it always did.
        String chosenLayout = request.getParameter(
                io.github.carlos_emr.carlos.chartspace.ChartSpaceLayoutService.PROVIDER_PROPERTY);
        String shownLayout = request.getParameter(CHARTSPACE_LAYOUT_SHOWN);
        if (shownLayout == null || !shownLayout.equals(chosenLayout)) {
            SpringUtils.getBean(io.github.carlos_emr.carlos.chartspace.ChartSpaceLayoutService.class)
                    .saveProviderChoice(providerNo, chosenLayout);
        }

        // Contact info (use saveAllowEmpty so users can clear previously set values)
        saveAllowEmpty(request, propertyDAO, providerNo, "rxAddress", "rxAddress");
        saveAllowEmpty(request, propertyDAO, providerNo, "rxCity", "rxCity");
        saveAllowEmpty(request, propertyDAO, providerNo, "rxProvince", "rxProvince");
        saveAllowEmpty(request, propertyDAO, providerNo, "rxPostal", "rxPostal");

        // Provider colour is managed exclusively via setProviderColour / ProviderColourUpdater,
        // which writes to the property table under "ProviderColour" via PropertyDao.
        // Both PropertyDao and UserPropertyDAO read from the same underlying property table,
        // so providerpreference.jsp can read it via UserPropertyDAO for display.
        // Do not persist colour here to maintain a single write path.

        // eForm group (has "None" empty option, so use saveAllowEmpty)
        saveAllowEmpty(request, propertyDAO, providerNo, UserProperty.EFORM_FAVOURITE_GROUP, "favourite_eform_group");

        // Dashboard
        saveCheckbox(request, propertyDAO, providerNo, UserProperty.DASHBOARD_SHARE, "dashboard_share");

        // Appointment card
        saveAllowEmpty(request, propertyDAO, providerNo, "appointmentCardName", "appointmentCardName");

        // Prevention
        saveBooleanCheckbox(request, propertyDAO, providerNo, UserProperty.PREVENTION_SSO_WARNING, "prevention_sso_warning");
        saveBooleanCheckbox(request, propertyDAO, providerNo, UserProperty.PREVENTION_ISPA_WARNING, "prevention_ispa_warning");
        saveBooleanCheckbox(request, propertyDAO, providerNo, UserProperty.PREVENTION_NON_ISPA_WARNING, "prevention_non_ispa_warning");
    }

    /**
     * Saves a property only if the form parameter is present and non-empty.
     * Used for text inputs and select dropdowns where an empty value means "no change".
     *
     * @param request   {@link HttpServletRequest} containing form parameters
     * @param dao       {@link UserPropertyDAO} for database persistence
     * @param providerNo String provider number identifying the user
     * @param propName  String property key stored in the {@code property} table
     * @param paramName String HTML form parameter name to read from the request
     * @throws PersistenceException if the save operation fails
     */
    private static void saveIfPresent(HttpServletRequest request, UserPropertyDAO dao,
                                      String providerNo, String propName, String paramName) throws PersistenceException {
        String value = StringUtils.trimToNull(request.getParameter(paramName));
        if (value != null) {
            try {
                dao.saveProp(providerNo, propName, value);
            } catch (PersistenceException e) {
                MiscUtils.getLogger().error("Failed to save preference '{}' for provider {}", propName, providerNo, e);
                throw e;  // Propagate to caller
            }
        }
    }

    /**
     * Saves a property even if the value is empty string (for text fields that can be cleared).
     * Unlike {@link #saveIfPresent}, this persists blank values so users can clear previously
     * set text (e.g., appointment card name/phone/fax). If the form parameter is entirely
     * absent from the request (not submitted), no change is made.
     *
     * @param request   {@link HttpServletRequest} containing form parameters
     * @param dao       {@link UserPropertyDAO} for database persistence
     * @param providerNo String provider number identifying the user
     * @param propName  String property key stored in the {@code property} table
     * @param paramName String HTML form parameter name to read from the request
     * @throws PersistenceException if the save operation fails
     */
    private static void saveAllowEmpty(HttpServletRequest request, UserPropertyDAO dao,
                                       String providerNo, String propName, String paramName) throws PersistenceException {
        String value = request.getParameter(paramName);
        if (value != null) {
            try {
                dao.saveProp(providerNo, propName, value.trim());
            } catch (PersistenceException e) {
                MiscUtils.getLogger().error("Failed to save preference '{}' for provider {}", propName, providerNo, e);
                throw e;  // Propagate to caller
            }
        }
    }

    private static void saveScheduleNavigationMode(HttpServletRequest request, UserPropertyDAO dao,
                                                   String providerNo) throws PersistenceException {
        String submittedMode = request.getParameter(UserProperty.SCHEDULE_NAVIGATION_MODE);
        if (submittedMode == null) {
            // Older forms, tests, or partial preference posts may not include the new selector.
            // In that case do not rewrite either the new mode or the legacy tab flag.
            return;
        }

        String mode = StringUtils.defaultIfBlank(submittedMode, UserProperty.SCHEDULE_NAVIGATION_MODE_POPUP);
        if (!UserProperty.SCHEDULE_NAVIGATION_MODE_TAB.equals(mode)
                && !UserProperty.SCHEDULE_NAVIGATION_MODE_FOCUSED.equals(mode)) {
            mode = UserProperty.SCHEDULE_NAVIGATION_MODE_POPUP;
        }

        try {
            dao.saveProp(providerNo, UserProperty.SCHEDULE_NAVIGATION_MODE, mode);
            // The legacy flag is still read by non-schedule pages. Only the
            // explicit "Tabs" mode should keep that wider behavior enabled.
            dao.saveProp(providerNo, UserProperty.ENCOUNTER_OPEN_IN_TAB,
                    UserProperty.SCHEDULE_NAVIGATION_MODE_TAB.equals(mode) ? "yes" : "no");
        } catch (PersistenceException e) {
            MiscUtils.getLogger().error("Failed to save schedule navigation mode for provider {}", providerNo, e);
            throw e;
        }
    }

    /**
     * Saves a checkbox as "yes"/"no" (used by most OSCAR checkbox preferences).
     * HTML checkboxes only submit a value when checked; an absent parameter means unchecked.
     *
     * @param request   {@link HttpServletRequest} containing form parameters
     * @param dao       {@link UserPropertyDAO} for database persistence
     * @param providerNo String provider number identifying the user
     * @param propName  String property key stored in the {@code property} table
     * @param paramName String HTML form parameter name to read from the request
     * @throws PersistenceException if the save operation fails
     */
    private static void saveCheckbox(HttpServletRequest request, UserPropertyDAO dao,
                                     String providerNo, String propName, String paramName) throws PersistenceException {
        String value = request.getParameter(paramName);
        try {
            dao.saveProp(providerNo, propName, value != null ? "yes" : "no");
        } catch (PersistenceException e) {
            MiscUtils.getLogger().error("Failed to save preference '{}' for provider {}", propName, providerNo, e);
            throw e;  // Propagate to caller
        }
    }

    /**
     * Saves a checkbox as "true"/"false" (used by prevention preferences).
     * Prevention preferences historically use "true"/"false" strings rather than
     * the "yes"/"no" convention used by most other OSCAR preferences.
     *
     * @param request   {@link HttpServletRequest} containing form parameters
     * @param dao       {@link UserPropertyDAO} for database persistence
     * @param providerNo String provider number identifying the user
     * @param propName  String property key stored in the {@code property} table
     * @param paramName String HTML form parameter name to read from the request
     * @throws PersistenceException if the save operation fails
     */
    private static void saveBooleanCheckbox(HttpServletRequest request, UserPropertyDAO dao,
                                            String providerNo, String propName, String paramName) throws PersistenceException {
        String value = request.getParameter(paramName);
        try {
            dao.saveProp(providerNo, propName, value != null ? "true" : "false");
        } catch (PersistenceException e) {
            MiscUtils.getLogger().error("Failed to save preference '{}' for provider {}", propName, providerNo, e);
            throw e;  // Propagate to caller
        }
    }

    /**
     * Request parameter carrying the Schedule Workspace choice the page showed: the provider's own
     * {@code "true"} or {@code "false"}, or {@link #CLINIC_DEFAULT_CHOICE}.
     */
    static final String SCHEDULE_WORKSPACE_SHOWN_PARAMETER = UserProperty.SCHEDULE_WORKSPACE_ENABLED + SHOWN_SUFFIX;

    /** Request parameter carrying the risky-move confirmation the page showed. */
    static final String SCHEDULE_CONFIRM_RISKY_DRAG_SHOWN_PARAMETER = UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG + SHOWN_SUFFIX;

    /** The Schedule Workspace choice of a provider who follows the clinic. */
    static final String CLINIC_DEFAULT_CHOICE = "clinicDefault";

    /**
     * Whether the value posted differs from the one the page was drawn with. Another Preferences page
     * may have saved a newer choice since, which a save of something else must not undo. A page that
     * does not say what it showed counts as changed.
     */
    private static boolean changedHere(HttpServletRequest request, String propName, String shownParameter) {
        String chosen = request.getParameter(propName);
        return chosen != null && !chosen.equals(request.getParameter(shownParameter));
    }

    /**
     * Saves the "Open Schedule in Modern Calendar" choice (#7452) only when the provider changed it
     * on this page. Choosing the clinic default clears the provider's own choice, so whatever the
     * clinic decides later reaches them; an own Yes or No holds even while the clinic says the same.
     * A page without this field, or a malformed value, leaves the stored choice as it is.
     *
     * @throws PersistenceException if the save fails
     */
    private static void saveScheduleWorkspaceChoice(HttpServletRequest request, UserPropertyDAO dao,
                                                    String providerNo) throws PersistenceException {
        String chosen = request.getParameter(UserProperty.SCHEDULE_WORKSPACE_ENABLED);
        boolean clinicDefault = CLINIC_DEFAULT_CHOICE.equals(chosen);
        if (!clinicDefault && !"true".equals(chosen) && !"false".equals(chosen)) {
            return;
        }
        if (!changedHere(request, UserProperty.SCHEDULE_WORKSPACE_ENABLED, SCHEDULE_WORKSPACE_SHOWN_PARAMETER)) {
            return;
        }
        saveOwnValue(dao, providerNo, UserProperty.SCHEDULE_WORKSPACE_ENABLED, clinicDefault ? "" : chosen);
        // A new choice also ends an "Open legacy schedule" made earlier in this session.
        request.getSession().removeAttribute(ScheduleViewRoute.LEGACY_CHOICE);
    }

    /**
     * Saves a Yes/No radio pair that posts {@code "true"} or {@code "false"} under the property name.
     * Unlike {@link #saveBoolean}, an absent or malformed value leaves the stored value as it is, so a
     * page opened before the field existed never turns the setting off.
     *
     * @throws PersistenceException if the save fails
     */
    private static void saveTrueFalseIfPresent(HttpServletRequest request, UserPropertyDAO dao,
                                               String providerNo, String propName) throws PersistenceException {
        String value = request.getParameter(propName);
        if (!"true".equals(value) && !"false".equals(value)) {
            return;
        }
        saveOwnValue(dao, providerNo, propName, value);
    }

    private static void saveOwnValue(UserPropertyDAO dao, String providerNo, String propName, String value)
            throws PersistenceException {
        try {
            dao.saveProp(providerNo, propName, value);
        } catch (PersistenceException e) {
            MiscUtils.getLogger().error("Failed to save preference '{}' for provider {}", propName, providerNo, e);
            throw e;  // Propagate to caller
        }
    }

    /**
     * Saves a boolean-parsed property using {@code Boolean.parseBoolean()}.
     * Unlike {@link #saveIfPresent} and {@link #saveAllowEmpty} which store the raw form value, this method parses
     * the value as a boolean first, coercing {@code null} or non-boolean strings
     * to {@code "false"}. Uses the three-argument convenience method which handles
     * the load-or-create pattern internally. Used for the schedule weekends preference.
     *
     * @param request   {@link HttpServletRequest} containing form parameters
     * @param dao       {@link UserPropertyDAO} for database persistence
     * @param providerNo String provider number identifying the user
     * @param propName  String property key (also used as the HTML parameter name)
     * @throws PersistenceException if the save operation fails
     */
    private static void saveBoolean(HttpServletRequest request, UserPropertyDAO dao,
                                    String providerNo, String propName) throws PersistenceException {
        String value = StringUtils.trimToNull(request.getParameter(propName));
        String booleanValue = String.valueOf(Boolean.parseBoolean(value));
        try {
            dao.saveProp(providerNo, propName, booleanValue);
        } catch (PersistenceException e) {
            MiscUtils.getLogger().error("Failed to save preference '{}' for provider {}", propName, providerNo, e);
            throw e;  // Propagate to caller
        }
    }
}
