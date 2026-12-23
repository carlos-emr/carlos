/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.UserProperty;

/**
 * Reads {@link ScheduleWorkspaceSettings} for one provider: one preference row, one batch of user
 * properties, the clinic's stored resource address and the clinic properties (#7452).
 *
 * <p>Unlike the legacy page's {@code ProviderPreferencesUIBean.getProviderPreference}, a read never
 * creates the provider's preference row: a provider without one gets the entity's defaults (8 to
 * 18, 15-minute slots), so a GET stays free of writes. Hours and slot length outside a usable range
 * fall back to those defaults rather than drawing an empty or endless grid.</p>
 *
 * @since 2026-12-21
 */
@Service
public class ScheduleWorkspaceSettingsLoader {

    private static final int DEFAULT_START_HOUR = 8;
    private static final int DEFAULT_END_HOUR = 18;
    private static final int DEFAULT_EVERY_MIN = 15;
    private static final int MAX_EVERY_MIN = 120;
    private static final int SHORT_NAME_LENGTH = 11;
    private static final int FULL_NAME_LENGTH = 25;

    private static final List<String> USER_PROPERTIES = List.of(UserProperty.PATIENT_NAME_LENGTH,
            UserProperty.SCHEDULE_WEEK_VIEW_WEEKENDS, UserProperty.HIDE_OLD_ECHART_LINK_IN_APPT,
            UserProperty.SCHEDULE_NAVIGATION_MODE, UserProperty.ENCOUNTER_OPEN_IN_TAB);
    /** The clinic-wide property that replaces {@code resource_base_url}, as the legacy day page reads it. */
    static final String RESOURCE_BASE_URL_PROPERTY = "resource_baseurl";

    private final ProviderPreferenceDao providerPreferenceDao;
    private final UserPropertyDAO userPropertyDao;
    private final ScheduleWorkspacePreferenceResolver preferenceResolver;
    private final Properties properties;
    private final boolean multisites;

    /**
     * Builds the loader with Spring-managed DAOs and captures the running clinic's
     * {@link CarlosProperties} and multisites flag for subsequent loads.
     *
     * @param providerPreferenceDao reads per-provider schedule hours, slot length and default group
     * @param userPropertyDao       reads per-provider schedule display and navigation preferences
     * @param preferenceResolver    resolves the workspace opt-in preference
     */
    @Autowired
    public ScheduleWorkspaceSettingsLoader(ProviderPreferenceDao providerPreferenceDao,
                                           UserPropertyDAO userPropertyDao,
                                           ScheduleWorkspacePreferenceResolver preferenceResolver) {
        this(providerPreferenceDao, userPropertyDao, preferenceResolver, CarlosProperties.getInstance(),
                IsPropertiesOn.isMultisitesEnable());
    }

    ScheduleWorkspaceSettingsLoader(ProviderPreferenceDao providerPreferenceDao, UserPropertyDAO userPropertyDao,
                                    ScheduleWorkspacePreferenceResolver preferenceResolver, Properties properties,
                                    boolean multisites) {
        this.providerPreferenceDao = providerPreferenceDao;
        this.userPropertyDao = userPropertyDao;
        this.preferenceResolver = preferenceResolver;
        this.properties = properties;
        this.multisites = multisites;
    }

    /**
     * @param providerNo the logged-in provider
     * @return the provider's settings, never {@code null}
     */
    @Transactional(readOnly = true)
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value
    // (clinic configuration flag); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "case-insensitive comparison of an internal/domain value "
                    + "(clinic configuration flag); not a security or authorization decision")
    public ScheduleWorkspaceSettings load(String providerNo) {
        ProviderPreference stored = providerPreferenceDao.find(providerNo);
        ProviderPreference preference = stored != null ? stored : new ProviderPreference();
        int startHour = hour(preference.getStartHour(), DEFAULT_START_HOUR);
        int endHour = hour(preference.getEndHour(), DEFAULT_END_HOUR);
        if (endHour < startHour) {
            startHour = DEFAULT_START_HOUR;
            endHour = DEFAULT_END_HOUR;
        }
        Integer every = preference.getEveryMin();
        int everyMin = every == null || every < 1 || every > MAX_EVERY_MIN ? DEFAULT_EVERY_MIN : every;
        String group = group(preference);

        Map<String, String> user = userPropertyDao.getProviderPropertiesByNames(providerNo, USER_PROPERTIES);
        if (user == null) {
            user = Map.of();
        }
        String weekends = user.get(UserProperty.SCHEDULE_WEEK_VIEW_WEEKENDS);
        boolean weekendsInWeekView = weekends == null || weekends.isBlank() || Boolean.parseBoolean(weekends.trim());

        return new ScheduleWorkspaceSettings(startHour, endHour, everyMin, group,
                positive(user.get(UserProperty.PATIENT_NAME_LENGTH)),
                "true".equalsIgnoreCase(property("APPT_SHOW_FULL_NAME", "")) ? FULL_NAME_LENGTH : SHORT_NAME_LENGTH,
                weekendsInWeekView,
                "yes".equals(property("SHOW_APPT_REASON", null)),
                checked("TOGGLE_REASON_BY_PROVIDER", "yes", true),
                "yes".equals(property("receptionist_alt_view", null)),
                "yes".equalsIgnoreCase(property("SHOW_APPT_TYPE_WITH_REASON", "")),
                "true".equalsIgnoreCase(property("APPT_SHOW_SHORT_LETTERS", "false")),
                "true".equals(property("displayAlertsOnScheduleScreen", null)),
                "true".equals(property("displayNotesOnScheduleScreen", null)),
                !"Y".equals(user.get(UserProperty.HIDE_OLD_ECHART_LINK_IN_APPT)),
                "true".equalsIgnoreCase(property("display_timeline", "true")),
                active("view.appointmentdaysheetbutton"),
                checked("eform_in_appointment", "yes", false),
                checked("ENABLE_APPT_DOC_COLOR", "yes", false),
                multisites,
                property("billregion", "").trim().toUpperCase(Locale.ROOT),
                property("default_view", ""),
                Math.max(0, positive(property("refresh.appointmentprovideradminday.jsp", "-1"))),
                preferenceResolver.resolve(providerNo).confirmRiskyDrag(),
                stored == null ? ScheduleWorkspaceSettings.ScreenLinks.NONE : screenLinks(stored),
                UserProperty.resolveScheduleNavigationMode(user.get(UserProperty.SCHEDULE_NAVIGATION_MODE),
                        "yes".equalsIgnoreCase(user.get(UserProperty.ENCOUNTER_OPEN_IN_TAB))),
                resourceBaseUrl());
    }

    /**
     * The address the Resources and Help shortcuts open, as {@code appointmentprovideradminday.jsp}
     * picks it: {@code resource_base_url}, unless a {@code resource_baseurl} property is stored.
     */
    private String resourceBaseUrl() {
        UserProperty stored = userPropertyDao.getProp(RESOURCE_BASE_URL_PROPERTY);
        if (stored != null) {
            return stored.getValue() == null ? "" : stored.getValue().trim();
        }
        return property("resource_base_url", "");
    }

    /** Copies the preference's lazily loaded link collections while the transaction is open. */
    private static ScheduleWorkspaceSettings.ScreenLinks screenLinks(ProviderPreference preference) {
        List<String> forms = new ArrayList<>();
        if (preference.getAppointmentScreenForms() != null) {
            for (String form : preference.getAppointmentScreenForms()) {
                if (form != null && !form.isBlank()) {
                    forms.add(form);
                }
            }
        }
        Collections.sort(forms);
        List<ScheduleWorkspaceSettings.ScreenEForm> eforms = new ArrayList<>();
        if (preference.getAppointmentScreenEForms() != null) {
            for (ProviderPreference.EformLink eform : preference.getAppointmentScreenEForms()) {
                if (eform != null) {
                    eforms.add(new ScheduleWorkspaceSettings.ScreenEForm(eform.getAppointmentScreenEForm(),
                            eform.geteFormName() == null ? "" : eform.geteFormName()));
                }
            }
        }
        List<ScheduleWorkspaceSettings.ScreenQuickLink> quickLinks = new ArrayList<>();
        if (preference.getAppointmentScreenQuickLinks() != null) {
            for (ProviderPreference.QuickLink link : preference.getAppointmentScreenQuickLinks()) {
                if (link != null && link.getUrl() != null) {
                    quickLinks.add(new ScheduleWorkspaceSettings.ScreenQuickLink(
                            link.getName() == null ? "" : link.getName(), link.getUrl()));
                }
            }
        }
        return new ScheduleWorkspaceSettings.ScreenLinks(List.copyOf(forms), List.copyOf(eforms),
                List.copyOf(quickLinks), Math.max(1, preference.getAppointmentScreenLinkNameDisplayLength()));
    }

    private String property(String key, String fallback) {
        String value = properties.getProperty(key);
        return value == null ? fallback : value.trim();
    }

    /** {@code CarlosPropertiesCheck}'s rule: equal to {@code value}, or the default when unset. */
    private boolean checked(String key, String value, boolean whenUnset) {
        String stored = properties.getProperty(key);
        return stored == null ? whenUnset : value.equals(stored.trim());
    }

    /** {@code CarlosProperties.isPropertyActive}: true, yes or on. */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value
    // (clinic configuration flag); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "case-insensitive comparison of an internal/domain value "
                    + "(clinic configuration flag); not a security or authorization decision")
    private boolean active(String key) {
        String value = property(key, "").toLowerCase(Locale.ROOT);
        return "true".equals(value) || "yes".equals(value) || "on".equals(value);
    }

    /**
     * The provider's saved schedule view alone, as {@link #load} reads it, for a caller that must
     * read it together with other session state (see {@link ScheduleViewContextLoader}).
     *
     * @param providerNo the provider whose preference is read
     * @return the saved group name, provider number or {@code .default}; never {@code null}
     */
    @Transactional(readOnly = true)
    public String savedGroup(String providerNo) {
        ProviderPreference stored = providerPreferenceDao.find(providerNo);
        return group(stored != null ? stored : new ProviderPreference());
    }

    /** The saved view, {@code .default} when none is chosen. */
    private static String group(ProviderPreference preference) {
        String group = preference.getMyGroupNo();
        return group == null || group.isBlank() ? ScheduleWorkspaceSettings.DEFAULT_GROUP : group;
    }

    private static int hour(Integer value, int fallback) {
        return value == null || value < 0 || value > 23 ? fallback : value;
    }

    private static int positive(String value) {
        if (value == null) {
            return 0;
        }
        try {
            int parsed = Integer.parseInt(value.trim());
            return Math.max(parsed, 0);
        } catch (NumberFormatException notANumber) {
            return 0;
        }
    }
}
