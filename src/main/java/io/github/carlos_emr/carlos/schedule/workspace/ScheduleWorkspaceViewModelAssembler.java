/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Pattern;

import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.SiteChoice;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.commn.model.SystemMessage;
import io.github.carlos_emr.carlos.managers.ClinicMessageManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.BuildInfo;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Assembles {@link ScheduleWorkspaceViewModel} for {@link ViewScheduleWorkspaceAction}: the page frame,
 * the group and site choices the caller is offered, the clinic messages, and the JSON settings the
 * page's scripts read. No appointment and no patient detail is put in the page; those come from
 * {@code /schedule/workspace/events}, checked per request.
 *
 * <p>A clinic message that cannot be loaded does not stop the schedule from opening: the page says
 * the messages are unavailable rather than showing none.</p>
 *
 * @since 2026-12-21
 */
@Service
public class ScheduleWorkspaceViewModelAssembler {

    private static final Logger LOGGER = MiscUtils.getLogger();

    /** The key FullCalendar Scheduler accepts for software released under the AGPL, as CARLOS is. */
    static final String AGPL_LICENSE_KEY = "AGPL-My-Frontend-And-Backend-Are-Open-Source";
    /** The {@code carlos.properties} key that replaces it with a commercial key. */
    static final String LICENSE_KEY_PROPERTY = "schedule.workspace.fullcalendar_license_key";
    private static final Pattern LICENSE_KEY = Pattern.compile("[A-Za-z0-9-]{1,100}");
    // Ten hex characters: plenty to tell builds apart, short enough to keep URLs readable.
    private static final int ASSET_TOKEN_LENGTH = 10;
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern MARKUP = Pattern.compile("<[^>]*>");

    /**
     * The words the scripts show: name in the page's JSON, message key, and the English text used
     * when a bundle lacks the key.
     */
    private static final String[][] LABELS = {
            {"day", "global.day", "Day"},
            {"week", "provider.appointmentProviderAdminDay.week", "Week"},
            {"month", "global.month", "Month"},
            {"timeline", "schedule.workspace.timeline", "Timeline"},
            {"today", "global.today", "Today"},
            {"prevDay", "provider.appointmentProviderAdminDay.viewPrevDay", "View Previous DAY"},
            {"nextDay", "provider.appointmentProviderAdminDay.viewNextDay", "View Next DAY"},
            {"prevWeek", "provider.appointmentProviderAdminDay.weekBack", "Previous week"},
            {"nextWeek", "provider.appointmentProviderAdminDay.weekForward", "Next week"},
            {"prevMonth", "provider.appointmentProviderAdminDay.monthBack", "Previous month"},
            {"nextMonth", "provider.appointmentProviderAdminDay.monthForward", "Next month"},
            {"weeks", "provider.appointmentProviderAdminDay.weeks", "weeks"},
            {"months", "provider.appointmentProviderAdminDay.months", "months"},
            {"weekLetter", "provider.appointmentProviderAdminDay.weekLetter", "W"},
            {"monthLetter", "appointment.addappointment.msgM", "M"},
            {"weekView", "provider.appointmentProviderAdminDay.weekView", "Week view"},
            {"zoomView", "provider.appointmentProviderAdminDay.zoomView", "zoom view"},
            {"expandReason", "provider.appointmentProviderAdminDay.expandreason", "Expand Reason"},
            {"notOnSchedule", "provider.appointmentProviderAdminDay.msgNotOnSched", "not on Schedule"},
            {"sameDay", "provider.appointmentProviderAdminDay.sameDay",
                    "Sorry, this appointment can only be booked the same day."},
            {"sameWeek", "provider.appointmentProviderAdminDay.sameWeek",
                    "Sorry, this appointment can only be booked within one week of the appointment time."},
            {"confirmBooking", "provider.appointmentProviderAdminDay.confirmBooking",
                    "Are you sure you would like to book an appointment here"},
            {"confirmOnCall", "provider.appointmentProviderAdminDay.confirmOnCall",
                    "This is an On Call Urgent appointment. Are you sure you want to book?"},
            {"onUnbilled", "provider.appointmentProviderAdminDay.onUnbilled",
                    "You are about to delete the previous billing, are you sure?"},
            {"restricted", "schedule.workspace.restricted", "Occupied (Restricted)"},
            {"loading", "schedule.workspace.loading", "Loading the schedule..."},
            {"loadFailed", "schedule.workspace.loadFailed", "The schedule could not be loaded."},
            {"retry", "schedule.workspace.retry", "Retry"},
            {"reload", "schedule.workspace.reload", "Reload page"},
            {"sessionExpired", "schedule.workspace.sessionExpired",
                    "Your session has ended. Sign in again to keep working."},
            {"signIn", "schedule.workspace.signIn", "Sign in again"},
            {"stale", "schedule.workspace.stale",
                    "Someone else changed this appointment. The schedule has been refreshed: check it and try again."},
            {"forbidden", "schedule.workspace.forbidden", "You do not have permission to do that."},
            {"notFound", "schedule.workspace.notFound",
                    "This appointment no longer exists. The schedule has been refreshed."},
            {"invalidTransition", "schedule.workspace.invalidTransition",
                    "The appointment status could not be changed."},
            {"moveFailed", "schedule.workspace.moveFailed", "The appointment could not be moved."},
            {"crossesMidnight", "schedule.workspace.crossesMidnight", "An appointment cannot run past midnight."},
            {"overlap", "schedule.workspace.overlap",
                    "This time overlaps another appointment on this schedule. Move it anyway?"},
            {"confirmMoveBilled", "schedule.workspace.confirmMoveBilled",
                    "This appointment has been billed. Move it anyway?"},
            {"confirmMoveProvider", "schedule.workspace.confirmMoveProvider",
                    "Move this appointment to another provider's schedule?"},
            {"moved", "schedule.workspace.moved", "Appointment moved."},
            {"csrfFailed", "schedule.workspace.csrfFailed",
                    "CARLOS refused the request because this page's security token is missing or out of date. Reload the page and try again."},
            {"networkError", "schedule.workspace.networkError",
                    "CARLOS could not be reached. Check the connection and try again."},
            {"warning.patientAlerts", "schedule.workspace.warning.patientAlerts",
                    "Patient alerts and notes could not be loaded."},
            {"warning.ticklers", "schedule.workspace.warning.ticklers", "Tickler notes could not be loaded."},
            {"warning.preventions", "schedule.workspace.warning.preventions",
                    "Prevention warnings could not be loaded."},
            {"warning.doctorColours", "schedule.workspace.warning.doctorColours",
                    "Most responsible provider colours could not be loaded."},
            {"warning.pregnancy", "schedule.workspace.warning.pregnancy", "Pregnancy forms could not be loaded."},
            {"warning.other", "schedule.workspace.warning.other", "Some schedule details could not be loaded."},
            {"sessionOnlyGroup", "schedule.workspace.sessionOnlyGroup",
                    "View filter changed for this session only."},
            {"contextFailed", "schedule.workspace.contextFailed", "The schedule view could not be changed."},
            {"tabAlertsFailed", "schedule.workspace.tabAlertsFailed", "Inbox counts could not be refreshed."},
            {"openLegacy", "schedule.workspace.openLegacy", "Open legacy schedule"},
            {"allProviders", "schedule.workspace.allProviders", "All providers"},
            {"refresh", "schedule.workspace.refresh", "Refresh"},
            {"dismiss", "schedule.workspace.dismiss", "Dismiss"},
            {"close", "global.close", "Close"},
            {"noProviders", "schedule.workspace.noProviders", "No provider in this view has a schedule."},
            {"quickSearch.noPatientsFound", "provider.appointmentProviderAdminDay.quickSearch.noPatientsFound",
                    "No patients found"},
            {"quickSearch.addNewPatient", "provider.appointmentProviderAdminDay.quickSearch.addNewPatient",
                    "+ Add New Patient"},
            {"quickSearch.badgeMasterFile", "provider.appointmentProviderAdminDay.quickSearch.badgeMasterFile",
                    "Master File"},
            {"quickSearch.badgeEChart", "provider.appointmentProviderAdminDay.quickSearch.badgeEChart", "E-Chart"},
            {"quickSearch.badgePrescriptions", "provider.appointmentProviderAdminDay.quickSearch.badgePrescriptions",
                    "Prescriptions"},
            {"quickSearch.badgeApptTitle", "provider.appointmentProviderAdminDay.quickSearch.badgeApptTitle",
                    "Find Next Open Slot for MRP"},
            {"quickSearch.labelDob", "provider.appointmentProviderAdminDay.quickSearch.labelDob", "DOB:"},
            {"quickSearch.labelHin", "provider.appointmentProviderAdminDay.quickSearch.labelHin", "HIN:"},
            {"quickSearch.noMrpAlert", "provider.appointmentProviderAdminDay.quickSearch.noMrpAlert",
                    "Patient has no Most Responsible Provider assigned."},
            {"quickSearch.noSlotsAlert", "provider.appointmentProviderAdminDay.quickSearch.noSlotsAlert",
                    "No available appointment slots found in the next {0} days for this patient's MRP."},
            {"quickSearch.slotErrorAlert", "provider.appointmentProviderAdminDay.quickSearch.slotErrorAlert",
                    "Could not find next available slot. Please try again."},
            {"quickSearch.failed", "schedule.workspace.quickSearchFailed", "The patient search failed."},
    };

    private final ScheduleWorkspaceSettingsLoader settingsLoader;
    private final ScheduleResourceResolver resourceResolver;
    private final ClinicMessageManager clinicMessageManager;
    private final SecurityInfoManager securityInfoManager;
    private final SiteDao siteDao;
    private final Properties properties;
    private final Clock clock;

    @Autowired
    public ScheduleWorkspaceViewModelAssembler(ScheduleWorkspaceSettingsLoader settingsLoader,
                                               ScheduleResourceResolver resourceResolver,
                                               ClinicMessageManager clinicMessageManager,
                                               SecurityInfoManager securityInfoManager, SiteDao siteDao) {
        this(settingsLoader, resourceResolver, clinicMessageManager, securityInfoManager, siteDao,
                CarlosProperties.getInstance(), Clock.systemDefaultZone());
    }

    ScheduleWorkspaceViewModelAssembler(ScheduleWorkspaceSettingsLoader settingsLoader,
                                        ScheduleResourceResolver resourceResolver,
                                        ClinicMessageManager clinicMessageManager,
                                        SecurityInfoManager securityInfoManager, SiteDao siteDao,
                                        Properties properties, Clock clock) {
        this.settingsLoader = settingsLoader;
        this.resourceResolver = resourceResolver;
        this.clinicMessageManager = clinicMessageManager;
        this.securityInfoManager = securityInfoManager;
        this.siteDao = siteDao;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Builds the page.
     *
     * @param request the validated page request
     * @param view    the session state the view depends on
     * @param page    where the page was asked for: the context path, the legacy schedule's address
     *                and the session's creation time (part of the clinic message dismissal keys)
     * @return the page's view model
     * @throws SecurityException when the request names a week or zoomed provider the caller is not
     *                           offered
     */
    public ScheduleWorkspaceViewModel assemble(ScheduleWorkspaceRequest request,
                                               ScheduleRangeComposer.ViewContext view, PageContext page) {
        LoggedInInfo loggedInInfo = request.loggedInInfo();
        String self = request.providerNo();
        ScheduleWorkspaceSettings settings = settingsLoader.load(self).withMyGroupNo(view.sessionGroup());
        ScheduleSiteScope sites = resourceResolver.siteScope(loggedInInfo, view.rememberedSite(), settings.multisites());
        String weekProviderName = "";
        if (request.weekProvider() != null) {
            requireOffered(loggedInInfo, settings, sites, view.mobile(), request.weekProvider());
            weekProviderName = resourceResolver.resolve(request, settings, sites, view.mobile()).get(0).name();
        }
        if (request.zoomProvider() != null) {
            requireOffered(loggedInInfo, settings, sites, view.mobile(), request.zoomProvider());
        }
        List<ScheduleResourceResolver.GroupOption> groupOptions = resourceResolver.groupOptions(loggedInInfo, sites);
        String selectedGroup = selectedGroup(settings.myGroupNo(), groupOptions);
        boolean canEdit = has(loggedInInfo, "_appointment", SecurityInfoManager.WRITE);
        boolean canSavePreference = has(loggedInInfo, "_pref", SecurityInfoManager.WRITE);
        boolean canDay = has(loggedInInfo, "_day", SecurityInfoManager.READ);
        boolean canMonth = has(loggedInInfo, "_month", SecurityInfoManager.READ);
        boolean groupSessionOnly = view.sessionGroup() != null;

        List<ScheduleWorkspaceViewModel.SiteOption> siteOptions = siteOptions(loggedInInfo, settings.multisites());
        String selectedSite = sites.selected() == null ? "" : sites.selected();
        String selectedSiteColour = sites.selected() == null ? ""
                : sites.colours().getOrDefault(sites.selected(), "");

        List<ScheduleWorkspaceViewModel.ClinicMessage> messages = new ArrayList<>();
        boolean messagesFailed = false;
        try {
            List<SystemMessage> active = clinicMessageManager.getActiveMessagesForSchedule(loggedInInfo,
                    sites.selected());
            for (SystemMessage message : active == null ? List.<SystemMessage>of() : active) {
                messages.add(new ScheduleWorkspaceViewModel.ClinicMessage(dismissKey(self, page.sessionCreated(),
                        message), message.getMessage() == null ? "" : message.getMessage()));
            }
        } catch (RuntimeException failure) {
            // The schedule still opens; the page says the messages are missing rather than showing none.
            LOGGER.warn("Schedule workspace could not load clinic messages ({})", failure.getClass().getSimpleName());
            messages.clear();
            messagesFailed = true;
        }

        Locale locale = request.locale();
        String fullCalendarLocale = fullCalendarLocale(locale);
        Config config = new Config(page.contextPath(), request.mode().parameter(), request.start().toString(),
                LocalDate.now(clock).toString(), request.zoomProvider(), request.weekProvider(), request.viewAll(),
                request.allProviders(), self, canEdit, canDay, canMonth, canSavePreference, settings.startHour(),
                settings.endHour(), settings.everyMin(), settings.weekendsInWeekView(), settings.showReasonDefault(),
                settings.toggleReasonByProvider(), settings.displayTimeline(), settings.refreshSeconds(),
                settings.confirmRiskyDrag(), fullCalendarLocale.isEmpty() ? "en" : fullCalendarLocale,
                licenseKey(), selectedGroup, groupSessionOnly, settings.multisites(),
                selectedSite.isEmpty() ? "none" : selectedSite, page.legacyUrl(), labels(locale));
        return new ScheduleWorkspaceViewModel(assetVersion(), fullCalendarLocale, json(config), page.legacyUrl(),
                request.mode().parameter(), request.viewAll(), canDay, canMonth, weekProviderName, groupOptions,
                selectedGroup, groupSessionOnly, settings.multisites(), siteOptions, selectedSite, selectedSiteColour,
                List.copyOf(messages), messagesFailed);
    }

    private void requireOffered(LoggedInInfo loggedInInfo, ScheduleWorkspaceSettings settings,
                                ScheduleSiteScope sites, boolean mobile, String providerNo) {
        if (!resourceResolver.mayView(loggedInInfo, settings, sites, mobile, providerNo)) {
            throw new SecurityException("schedule not offered");
        }
    }

    /**
     * The selector value of the saved view, as the legacy selector marks it: a provider of that
     * number, else a group of that name, else the default.
     */
    static String selectedGroup(String myGroupNo, List<ScheduleResourceResolver.GroupOption> options) {
        if (myGroupNo == null || myGroupNo.isBlank()) {
            return ScheduleWorkspaceSettings.DEFAULT_GROUP;
        }
        String group = null;
        for (ScheduleResourceResolver.GroupOption option : options) {
            if (!option.group() && option.value().equals(myGroupNo)) {
                return option.value();
            }
            if (option.group() && option.value().equals(ScheduleResourceResolver.GROUP_PREFIX + myGroupNo)) {
                group = option.value();
            }
        }
        return group != null ? group : ScheduleWorkspaceSettings.DEFAULT_GROUP;
    }

    private List<ScheduleWorkspaceViewModel.SiteOption> siteOptions(LoggedInInfo loggedInInfo, boolean multisites) {
        if (!multisites) {
            return List.of();
        }
        List<ScheduleWorkspaceViewModel.SiteOption> options = new ArrayList<>();
        List<Site> offered = SiteChoice.offeredSites(siteDao, loggedInInfo.getLoggedInProviderNo(),
                SiteChoice.hasAccessPrivacy(securityInfoManager, loggedInInfo));
        for (Site site : offered == null ? List.<Site>of() : offered) {
            if (site.getName() != null) {
                options.add(new ScheduleWorkspaceViewModel.SiteOption(site.getName(),
                        SiteChoice.cssColor(site.getBgColor(), "")));
            }
        }
        return List.copyOf(options);
    }

    /** The legacy schedule's dismissal key for a clinic message, character for character. */
    static String dismissKey(String providerNo, long sessionCreated, SystemMessage message) {
        long expiry = message.getExpiryDate() != null ? message.getExpiryDate().getTime() : 0L;
        int hash = message.getMessage() != null ? message.getMessage().hashCode() : 0;
        return "clinicMsgDismissed:" + (providerNo == null ? "" : providerNo) + ":" + sessionCreated + ":"
                + message.getId() + ":" + expiry + ":" + hash;
    }

    /**
     * @param locale the request locale
     * @return the vendored FullCalendar locale for it, or empty for English (built in) and every
     *         language CARLOS has no translation for
     */
    static String fullCalendarLocale(Locale locale) {
        if (locale == null) {
            return "";
        }
        return switch (locale.getLanguage()) {
            case "fr" -> "fr";
            case "es" -> "es";
            case "pl" -> "pl";
            case "pt" -> "pt-br";
            default -> "";
        };
    }

    /** The Scheduler licence key: a configured key of the expected shape, else the AGPL key. */
    String licenseKey() {
        String configured = properties == null ? null : properties.getProperty(LICENSE_KEY_PROPERTY);
        if (configured != null) {
            configured = configured.trim();
            if (LICENSE_KEY.matcher(configured).matches()) {
                return configured;
            }
            if (!configured.isEmpty()) {
                LOGGER.warn("Ignoring {}: not a FullCalendar licence key", LICENSE_KEY_PROPERTY);
            }
        }
        return AGPL_LICENSE_KEY;
    }

    /** @return ten lower-case hex characters that change with every build */
    static String assetVersion() {
        BuildInfo build = BuildInfo.getInstance();
        String seed = build.getBuildTag() + '|' + build.getBuildDate();
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(seed.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash).substring(0, ASSET_TOKEN_LENGTH);
        } catch (NoSuchAlgorithmException e) {
            // Every Java platform must provide SHA-256.
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    static Map<String, String> labels(Locale locale) {
        ScheduleMessages messages = ScheduleMessages.of(locale);
        Map<String, String> labels = new LinkedHashMap<>();
        for (String[] label : LABELS) {
            // Some legacy labels underline their access key (<u>T</u>oday); the scripts set text.
            labels.put(label[0], MARKUP.matcher(messages.get(label[1], label[2])).replaceAll(""));
        }
        return labels;
    }

    private static String json(Config config) {
        try {
            return JSON.writeValueAsString(config);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Schedule workspace settings could not be written", e);
        }
    }

    private boolean has(LoggedInInfo loggedInInfo, String object, String privilege) {
        return securityInfoManager.hasPrivilege(loggedInInfo, object, privilege, null);
    }

    /**
     * Where the page was asked for.
     *
     * @param contextPath    the web application's context path
     * @param legacyUrl      the legacy schedule for the same view
     * @param sessionCreated the session's creation time, in epoch milliseconds
     */
    public record PageContext(String contextPath, String legacyUrl, long sessionCreated) {
    }

    /**
     * The settings {@code workspace-*.js} read from the page, as JSON. Only the caller's own
     * settings and rights: nothing about a patient.
     */
    record Config(String contextPath, String mode, String date, String today, String zoomProvider,
                  String weekProvider, boolean viewAll, boolean allProviders, String providerNo, boolean canEdit,
                  boolean canDay, boolean canMonth, boolean canSavePreference, int startHour, int endHour,
                  int everyMin, boolean weekends, boolean showReasonDefault, boolean toggleReasonByProvider,
                  boolean displayTimeline, int refreshSeconds, boolean confirmRiskyDrag, String locale,
                  String licenseKey, String group, boolean groupSessionOnly, boolean multisites, String site,
                  String legacyUrl, Map<String, String> labels) {
    }
}
