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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.Provider;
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
    private static final Pattern CHARACTER_REFERENCE = Pattern.compile("&(#[xX]([0-9A-Fa-f]{1,6})|#([0-9]{1,7})|(amp|lt|gt|quot|apos|nbsp));");

    /**
     * The words the scripts show: name in the page's JSON, message key, and the English text used
     * when a bundle lacks the key.
     */
    private static final String[][] LABELS = {
            {"week", "provider.appointmentProviderAdminDay.week", "Week"},
            {"timeline", "schedule.workspace.timeline", "Timeline"},
            {"prevDay", "provider.appointmentProviderAdminDay.viewPrevDay", "View Previous DAY"},
            {"nextDay", "provider.appointmentProviderAdminDay.viewNextDay", "View Next DAY"},
            {"prevWeek", "provider.appointmentProviderAdminDay.weekBack", "Previous week"},
            {"nextWeek", "provider.appointmentProviderAdminDay.weekForward", "Next week"},
            {"prevMonth", "provider.appointmentProviderAdminDay.monthBack", "Previous month"},
            {"nextMonth", "provider.appointmentProviderAdminDay.monthForward", "Next month"},
            {"weekLetter", "provider.appointmentProviderAdminDay.weekLetter", "W"},
            {"weekView", "provider.appointmentProviderAdminDay.weekView", "Week view"},
            {"zoomView", "provider.appointmentProviderAdminDay.zoomView", "zoom view"},
            {"expandReason", "provider.appointmentProviderAdminDay.expandreason", "Expand Reason"},
            {"notOnSchedule", "provider.appointmentProviderAdminDay.msgNotOnSched", "not on Schedule"},
            {"lastMonth", "provider.appointmentprovideradminmonth.btnLastMonth", "Last Month"},
            {"nextMonthLink", "provider.appointmentprovideradminmonth.btnNextMonth", "Next Month"},
            {"miniWeek", "provider.appointmentprovideradminmonth.msgWeek", "Week"},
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
                    "This appointment's status cannot be changed that way."},
            {"statusFailed", "schedule.workspace.statusFailed",
                    "The appointment status could not be changed. Try again."},
            {"moveFailed", "schedule.workspace.moveFailed", "The appointment could not be moved."},
            {"crossesMidnight", "schedule.workspace.crossesMidnight", "An appointment cannot run past midnight."},
            {"siteMismatch", "schedule.workspace.siteMismatch",
                    "That provider does not work at this appointment's site."},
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
            {"contextFailed", "schedule.workspace.contextFailed", "The schedule view could not be changed."},
            {"contextUnknown", "schedule.workspace.contextUnknown",
                    "CARLOS did not confirm the new schedule view. Reload the page to see the view in use."},
            {"badge.tickler", "schedule.workspace.badge.tickler", "Tickler"},
            {"badge.alert", "schedule.workspace.badge.alert", "Alert"},
            {"badge.notes", "schedule.workspace.badge.notes", "Notes"},
            {"badge.prevention", "schedule.workspace.badge.prevention", "Prevention warning"},
            {"tabAlertsFailed", "schedule.workspace.tabAlertsFailed", "Inbox counts could not be refreshed."},
            {"dismiss", "schedule.workspace.dismiss", "Dismiss"},
            {"noProviders", "schedule.workspace.noProviders", "No provider in this view is scheduled on this day."},
            {"rangeLoading", "schedule.workspace.rangeLoading",
                    "The schedule is still loading. Try again in a moment."},
            {"groupView", "provider.appointmentProviderAdminDay.viewAllProv", "View all providers in the group"},
            {"multiplierError", "provider.appointmentProviderAdminDay.multiplierError",
                    "Please enter a valid number between 1 and 99"},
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

    /**
     * The words {@code workspace.jsp} shows, by message key, with the English text used when a bundle
     * lacks the key. Read on the server so the page gets plain text: several translations of these
     * legacy keys underline an access key ({@code <u>V</u>er todos}) or spell letters as character
     * references ({@code Miesi&#X105;c}), which the page would otherwise show literally once encoded.
     */
    private static final String[][] PAGE_LABELS = {
            {"provider.appointmentProviderAdminDay.title", "Appointment Access"},
            {"schedule.workspace.title", "Schedule"},
            {"schedule.workspace.openLegacy", "Open legacy schedule"},
            {"schedule.workspace.openLegacyTitle", "Open this view in the legacy schedule"},
            {"provider.appointmentProviderAdminDay.viewPrevDay", "View Previous DAY"},
            {"provider.appointmentProviderAdminDay.viewNextDay", "View Next DAY"},
            {"provider.appointmentProviderAdminDay.clickToOpenCalendar", "Click to open calendar"},
            {"provider.appointmentProviderAdminDay.weekLetter", "W"},
            {"appointment.addappointment.msgM", "M"},
            {"provider.appointmentProviderAdminDay.monthBack", "Previous month"},
            {"provider.appointmentProviderAdminDay.weekBack", "Previous week"},
            {"provider.appointmentProviderAdminDay.multiplier", "Enter number of weeks/months to jump"},
            {"provider.appointmentProviderAdminDay.weekForward", "Next week"},
            {"provider.appointmentProviderAdminDay.monthForward", "Next month"},
            {"provider.appointmentProviderAdminDay.weeks", "weeks"},
            {"provider.appointmentProviderAdminDay.months", "months"},
            {"provider.appointmentProviderAdminDay.hideCancelled", "Hide cancelled appointments"},
            {"provider.appointmentProviderAdminDay.showCancelled", "Show cancelled appointments"},
            {"provider.appointmentProviderAdminDay.viewAllProv", "View all providers in the group"},
            {"provider.appointmentProviderAdminDay.viewAll", "All"},
            {"provider.appointmentProviderAdminDay.schedView", "Schedule"},
            {"provider.appointmentProviderAdminDay.viewDaySched", "View your daily schedule"},
            {"provider.appointmentProviderAdminDay.viewMonthSched", "View your monthly template"},
            {"tickler.ticklerEdit.btnToday", "Today"},
            {"global.day", "Day"},
            {"provider.appointmentprovideradminmonth.btnMonth", "Month"},
            {"schedule.workspace.timeline", "Timeline"},
            {"schedule.workspace.allProviders", "All providers"},
            {"provider.appointmentProviderAdminDay.findProvider", "Find a Provider"},
            {"provider.appointmentProviderAdminDay.enterLastname", "Enter Lastname"},
            {"provider.appointmentprovideradminmonth.btnGo", "GO"},
            {"provider.appointmentprovideradminmonth.formAllClinics", "---all clinic---"},
            {"global.group", "Group"},
            {"global.default", "default"},
            {"schedule.workspace.refresh", "Refresh"},
            {"schedule.workspace.loading", "Loading the schedule..."},
            {"schedule.workspace.clinicMessage", "Clinic message"},
            {"schedule.workspace.dismiss", "Dismiss"},
            {"schedule.workspace.clinicMessagesFailed", "Clinic messages could not be loaded."},
            {"schedule.workspace.sessionOnlyGroup", "View filter changed for this session only."},
            {"schedule.workspace.calendarLabel", "Appointment schedule"},
            {"provider.appointmentProviderAdminDay.quickSearch.placeholder", "Search"},
            {"provider.appointmentProviderAdminDay.quickSearch.ariaLabel",
                    "Search patients by name, HIN, phone, or address"},
            {"provider.appointmentProviderAdminDay.quickSearch.clearTitle", "Clear search"},
            {"provider.providerchangepassword.title", "Change Password"},
    };

    private final ScheduleWorkspaceSettingsLoader settingsLoader;
    private final ScheduleResourceResolver resourceResolver;
    private final ClinicMessageManager clinicMessageManager;
    private final SecurityInfoManager securityInfoManager;
    private final Properties properties;
    private final Clock clock;

    /**
     * Creates the assembler, reading settings from {@code CarlosProperties} and the date from the
     * server's clock.
     *
     * @param settingsLoader       loads the provider's schedule preferences
     * @param resourceResolver     decides which provider columns the caller is offered
     * @param clinicMessageManager reads the clinic's banner message
     * @param securityInfoManager  checks the privileges that show or hide page controls
     */
    @Autowired
    public ScheduleWorkspaceViewModelAssembler(ScheduleWorkspaceSettingsLoader settingsLoader,
                                               ScheduleResourceResolver resourceResolver,
                                               ClinicMessageManager clinicMessageManager,
                                               SecurityInfoManager securityInfoManager) {
        this(settingsLoader, resourceResolver, clinicMessageManager, securityInfoManager,
                CarlosProperties.getInstance(), Clock.systemDefaultZone());
    }

    ScheduleWorkspaceViewModelAssembler(ScheduleWorkspaceSettingsLoader settingsLoader,
                                        ScheduleResourceResolver resourceResolver,
                                        ClinicMessageManager clinicMessageManager,
                                        SecurityInfoManager securityInfoManager,
                                        Properties properties, Clock clock) {
        this.settingsLoader = settingsLoader;
        this.resourceResolver = resourceResolver;
        this.clinicMessageManager = clinicMessageManager;
        this.securityInfoManager = securityInfoManager;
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
        ScheduleWorkspaceSettings settings = settingsLoader.load(self).withMyGroupNo(view.group());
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

        List<ScheduleWorkspaceViewModel.SiteOption> siteOptions = siteOptions(sites);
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
                selectedSite.isEmpty() ? "none" : selectedSite, page.legacyUrl(), settings.navigationMode(),
                ScheduleShortcutComposer.compose(ScheduleMessages.of(locale),
                        new ScheduleShortcutComposer.Context(page.contextPath(), self, userName(loggedInInfo),
                                settings, settings.resourceBaseUrl())),
                labels(locale));
        return new ScheduleWorkspaceViewModel(assetVersion(), fullCalendarLocale, json(config), page.legacyUrl(),
                request.mode().parameter(), request.viewAll(), canDay, canMonth, weekProviderName, groupOptions,
                selectedGroup, groupSessionOnly, settings.multisites(), siteOptions, selectedSite, selectedSiteColour,
                List.copyOf(messages), messagesFailed, pageLabels(locale));
    }

    /** The provider's first and last name, as the legacy shortcuts pass it to Messenger and Consultations. */
    static String userName(LoggedInInfo loggedInInfo) {
        Provider provider = loggedInInfo == null ? null : loggedInInfo.getLoggedInProvider();
        if (provider == null) {
            return "";
        }
        String first = provider.getFirstName() == null ? "" : provider.getFirstName();
        String last = provider.getLastName() == null ? "" : provider.getLastName();
        return first + " " + last;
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

    /** The site selector's choices: the sites the scope offers, with their colours, read once per page. */
    private static List<ScheduleWorkspaceViewModel.SiteOption> siteOptions(ScheduleSiteScope sites) {
        List<ScheduleWorkspaceViewModel.SiteOption> options = new ArrayList<>();
        for (String site : sites.offered()) {
            options.add(new ScheduleWorkspaceViewModel.SiteOption(site, sites.colours().getOrDefault(site, "")));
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

    /**
     * @param locale the request locale
     * @return the words the scripts show, by the name they look them up under, as plain text
     */
    static Map<String, String> labels(Locale locale) {
        ScheduleMessages messages = ScheduleMessages.of(locale);
        Map<String, String> labels = new LinkedHashMap<>();
        for (String[] label : LABELS) {
            labels.put(label[0], plainText(messages.get(label[1], label[2])));
        }
        return labels;
    }

    /**
     * @param locale the request locale
     * @return the words the page shows, by message key, as plain text
     */
    static Map<String, String> pageLabels(Locale locale) {
        ScheduleMessages messages = ScheduleMessages.of(locale);
        Map<String, String> labels = new LinkedHashMap<>();
        for (String[] label : PAGE_LABELS) {
            labels.put(label[0], plainText(messages.get(label[0], label[1])));
        }
        return Map.copyOf(labels);
    }

    /**
     * A bundle message as plain text: tags removed (legacy labels underline their access key,
     * {@code <u>T</u>oday}) and character references decoded (some translations spell letters as
     * {@code &#X119;}). The result is text for the scripts' {@code textContent} and for the JSP's
     * encoder; it is never markup.
     *
     * @param message a bundle message
     * @return the message as plain text
     */
    static String plainText(String message) {
        if (message == null) {
            return "";
        }
        String text = MARKUP.matcher(message).replaceAll("");
        Matcher reference = CHARACTER_REFERENCE.matcher(text);
        StringBuilder decoded = new StringBuilder(text.length());
        while (reference.find()) {
            reference.appendReplacement(decoded, Matcher.quoteReplacement(decode(reference)));
        }
        reference.appendTail(decoded);
        return decoded.toString();
    }

    private static String decode(Matcher reference) {
        if (reference.group(4) != null) {
            return switch (reference.group(4)) {
                case "amp" -> "&";
                case "lt" -> "<";
                case "gt" -> ">";
                case "quot" -> "\"";
                case "apos" -> "'";
                default -> "\u00a0";
            };
        }
        int codePoint = reference.group(2) != null ? Integer.parseInt(reference.group(2), 16)
                : Integer.parseInt(reference.group(3));
        // A reference to nothing printable (a control character, a lone surrogate, past Unicode) is
        // left as it was rather than decoded into something the page should not hold.
        if (!Character.isValidCodePoint(codePoint) || Character.isISOControl(codePoint)
                || (codePoint >= Character.MIN_SURROGATE && codePoint <= Character.MAX_SURROGATE)) {
            return reference.group();
        }
        return new String(Character.toChars(codePoint));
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
                  String legacyUrl, String navigationMode, List<ScheduleShortcutComposer.Shortcut> shortcuts,
                  Map<String, String> labels) {
    }
}
