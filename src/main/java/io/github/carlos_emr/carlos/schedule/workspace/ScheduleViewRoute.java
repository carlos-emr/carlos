/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.PMmodule.web.utils.UserRoleUtils;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Routes between the legacy schedule ({@code /provider/providercontrol}) and the Schedule
 * Workspace ({@code /schedule/workspace}) (#7452), in both directions, carrying the schedule's
 * context parameters.
 *
 * <p>Every carried value is checked against a fixed shape and re-encoded; a value that does not
 * fit is dropped rather than passed along, so neither URL ever repeats request text unchecked.
 * Only paths of this application are built: the redirect target is never taken from the
 * request.</p>
 *
 * <p>{@code scheduleView=legacy} marks a legacy URL so the routing seam never sends it back to the
 * workspace: it is how the workspace's "Open legacy schedule" link works for a provider who chose
 * the workspace.</p>
 *
 * <p>The legacy navigation links compute dates leniently ({@code day=-1} on the previous-week link
 * is two days before the first of the month, {@code month=0} is December of the year before), as
 * {@code GregorianCalendar} reads them. The date travels resolved the same way, as plain calendar
 * values, so the other page opens on the same day.</p>
 *
 * @since 2026-12-21
 */
public final class ScheduleViewRoute {

    /** Request parameter that picks a schedule view for one request. */
    public static final String VIEW_PARAMETER = "scheduleView";

    /** {@link #VIEW_PARAMETER} value that opens the legacy schedule whatever the preference says. */
    public static final String LEGACY = "legacy";

    /**
     * Session attribute set while a provider who opens the schedule in the workspace is looking at the
     * legacy one ({@link #LEGACY} asked for): the legacy pages' own links do not carry
     * {@link #VIEW_PARAMETER}, so without it their next click would leave. Opening the workspace
     * page, or changing the workspace preference, ends it, and the bare schedule address
     * ({@link #isLanding}) opens the workspace whatever it says.
     */
    public static final String LEGACY_CHOICE = "scheduleLegacyChosen";

    /** The workspace route, relative to the context path. */
    public static final String WORKSPACE_PATH = "/schedule/workspace";

    /** The legacy schedule route, relative to the context path. */
    public static final String LEGACY_PATH = "/provider/providercontrol";

    /** The page an ER clerk's schedule address leads to, relative to the context path. */
    static final String ER_CLERK_PATH = "/provider/ViewErClerk";

    /** Workspace mode parameter: {@code day}, {@code week}, {@code month} or {@code timeline}. */
    public static final String MODE_PARAMETER = "mode";

    private static final Pattern NUMBER = Pattern.compile("\\d{1,4}");
    /** A legacy date part: the navigation links can send a day or month below one. */
    private static final Pattern SIGNED_NUMBER = Pattern.compile("-?\\d{1,4}");
    private static final int MIN_YEAR = 1900;
    private static final int MAX_YEAR = 2999;
    private static final java.util.Set<String> DATE_PARAMETERS = java.util.Set.of("year", "month", "day");
    private static final Pattern FLAG = Pattern.compile("[01]");
    private static final Pattern BOOLEAN = Pattern.compile("true|false");
    private static final Pattern PROVIDER = Pattern.compile("[A-Za-z0-9._-]{1,32}");
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9._-]{1,64}");
    private static final Pattern MODE = Pattern.compile("day|week|month|timeline");
    private static final int MAX_TEXT_LENGTH = 255;

    /**
     * The schedule's context parameters, in the order they are written, with the shape each value
     * must have. {@code providerview} and {@code site} carry clinic-entered names (a group or a
     * site), so they are checked as text: no control characters and at most 255 characters.
     */
    private static final Map<String, Pattern> CONTEXT_PARAMETERS = contextParameters();

    private ScheduleViewRoute() {
    }

    private static Map<String, Pattern> contextParameters() {
        Map<String, Pattern> parameters = new LinkedHashMap<>();
        parameters.put("year", NUMBER);
        parameters.put("month", NUMBER);
        parameters.put("day", NUMBER);
        parameters.put("view", FLAG);
        parameters.put("viewall", FLAG);
        parameters.put("weekView", BOOLEAN);
        parameters.put("provider_no", PROVIDER);
        parameters.put("curProvider", PROVIDER);
        parameters.put("providerview", null);
        parameters.put("site", null);
        parameters.put("scheduleNav", FLAG);
        parameters.put("record", TOKEN);
        parameters.put("module", TOKEN);
        return parameters;
    }

    /**
     * Whether the login is an ER clerk. That role has a landing page of its own in place of a schedule
     * ({@code ProviderScheduleController}), so neither schedule opens for it, whatever else its role may read.
     *
     * @param securityInfoManager the login's roles
     * @param loggedInInfo        the login
     * @return {@code true} when one of its active roles is {@code er_clerk}
     */
    public static boolean erClerk(SecurityInfoManager securityInfoManager, LoggedInInfo loggedInInfo) {
        return OscarRoleObjectPrivilege.hasExactActiveRole(
                securityInfoManager, loggedInInfo, UserRoleUtils.Roles.er_clerk.name());
    }

    /**
     * Whether the login's schedule may open in the workspace: it reads appointments and the schedule asked for, and is
     * no ER clerk. The Preferences page asks this too, so that it offers the choice only where the choice is followed.
     *
     * @param securityInfoManager the login's rights and roles
     * @param loggedInInfo        the login
     * @param scheduleObject      {@code _day} or {@code _month}, the schedule asked for
     * @return {@code true} when the schedule may open there
     */
    public static boolean mayOpenWorkspace(SecurityInfoManager securityInfoManager, LoggedInInfo loggedInInfo,
                                           String scheduleObject) {
        return !erClerk(securityInfoManager, loggedInInfo)
                && securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "r", null)
                && securityInfoManager.hasPrivilege(loggedInInfo, scheduleObject, "r", null);
    }

    /**
     * Refuses a request for the workspace's data that comes from an ER clerk.
     *
     * @param securityInfoManager the login's roles
     * @param loggedInInfo        the login
     * @throws SecurityException for an ER clerk
     */
    static void refuseErClerk(SecurityInfoManager securityInfoManager, LoggedInInfo loggedInInfo) {
        if (erClerk(securityInfoManager, loggedInInfo)) {
            throw new SecurityException("the er_clerk role has no schedule view");
        }
    }

    /**
     * @param request a schedule request
     * @return {@code true} when it asks for the legacy schedule explicitly
     */
    public static boolean legacyRequested(HttpServletRequest request) {
        return LEGACY.equals(request.getParameter(VIEW_PARAMETER));
    }

    /**
     * The workspace mode a legacy schedule request stands for.
     *
     * @param displayMode the legacy {@code displaymode} ({@code null}, empty, {@code day} or
     *                    {@code month})
     * @param weekView    the legacy {@code weekView} parameter
     * @return {@code month}, {@code week} or {@code day}
     */
    public static String modeForLegacy(String displayMode, String weekView) {
        if ("month".equals(displayMode)) {
            return "month";
        }
        return "true".equals(weekView) ? "week" : "day";
    }

    /**
     * @param request a schedule request
     * @return {@code true} for the bare landing request ({@code ProviderScheduleController} answers it by
     *         redirecting to today with the clinic's {@code default_schedule_viewall}): no date,
     *         {@code displaymode} or {@code dboperation}
     */
    public static boolean isLanding(HttpServletRequest request) {
        return request.getParameter("year") == null && request.getParameter("month") == null
                && request.getParameter("day") == null && request.getParameter("displaymode") == null
                && request.getParameter("dboperation") == null;
    }

    /**
     * The workspace URL for a legacy schedule request.
     *
     * @param contextPath    the web application context path
     * @param request        the legacy request whose context parameters travel along
     * @param landingViewAll the {@code viewall} the legacy landing page would add to a bare request
     *                       ({@code 1} unless {@code default_schedule_viewall=false}), or
     *                       {@code null} for none; an explicit {@code viewall} always wins
     * @return {@code <context>/schedule/workspace?mode=...} with the validated context parameters
     */
    public static String workspaceUrl(String contextPath, HttpServletRequest request, String landingViewAll) {
        return workspaceUrl(contextPath, request, landingViewAll, LocalDate.now());
    }

    static String workspaceUrl(String contextPath, HttpServletRequest request, String landingViewAll,
                               LocalDate today) {
        String mode = modeForLegacy(request.getParameter("displaymode"), request.getParameter("weekView"));
        if ("day".equals(mode) && "timeline".equals(request.getParameter(MODE_PARAMETER))) {
            // The timeline is a day sheet to the legacy page, so the workspace names it when it asks
            // for the schedule again (after the preferences were saved).
            mode = "timeline";
        }
        String context = context(request, today);
        if (landingViewAll != null && FLAG.matcher(landingViewAll).matches() && isLanding(request)
                && validated("viewall", request.getParameter("viewall")) == null) {
            context += "&viewall=" + landingViewAll;
        }
        return contextPath + WORKSPACE_PATH + "?" + MODE_PARAMETER + "=" + mode + context;
    }

    /**
     * The date legacy {@code year}, {@code month} and {@code day} values mean, read as
     * {@code GregorianCalendar} reads them: leniently, so {@code day=0} is the last day of the
     * previous month and {@code day=-1} the day before. A missing or malformed part is today's, but a
     * month asked for without a day stays that month: on the 31st, February opens on its last day. A
     * year outside 1900 to 2999, before or after resolving, gives today.
     *
     * @param year  the {@code year} parameter, or {@code null}
     * @param month the {@code month} parameter, or {@code null}
     * @param day   the {@code day} parameter, or {@code null}
     * @param today the clinic's current date
     * @return the resolved date
     */
    public static LocalDate lenientDate(String year, String month, String day, LocalDate today) {
        int y = part(year, today.getYear());
        int m = part(month, today.getMonthValue());
        if (y < MIN_YEAR || y > MAX_YEAR) {
            return today;
        }
        // Four digits a part at most, so this stays far inside LocalDate's range.
        LocalDate first = LocalDate.of(y, 1, 1).plusMonths(m - 1L);
        int d = part(day, Math.min(today.getDayOfMonth(), first.lengthOfMonth()));
        LocalDate resolved = first.plusDays(d - 1L);
        return resolved.getYear() < MIN_YEAR || resolved.getYear() > MAX_YEAR ? today : resolved;
    }

    private static boolean wellFormed(String value) {
        return value != null && SIGNED_NUMBER.matcher(value).matches();
    }

    private static int part(String value, int fallback) {
        return value != null && SIGNED_NUMBER.matcher(value).matches() ? Integer.parseInt(value) : fallback;
    }

    /**
     * The legacy schedule URL for a workspace request: the same date, view and group, marked
     * {@code scheduleView=legacy} so the routing seam leaves it on the legacy page. It always names the
     * date: the legacy month page fails without one.
     *
     * @param contextPath the web application context path
     * @param request     the workspace request whose context parameters travel along
     * @param date        the date the workspace shows
     * @return the legacy day or month URL
     */
    public static String legacyUrl(String contextPath, HttpServletRequest request, LocalDate date) {
        // The view the workspace shows, as its validator reads the mode, decides the legacy view: a
        // weekView the request also carries is not copied, so the two pages never disagree.
        String mode = mode(request.getParameter(MODE_PARAMETER));
        boolean month = "month".equals(mode);
        StringBuilder url = new StringBuilder(contextPath).append(LEGACY_PATH).append('?')
                .append(VIEW_PARAMETER).append('=').append(LEGACY)
                .append(month ? "&displaymode=month&dboperation=searchappointmentmonth"
                        : "&displaymode=day&dboperation=searchappointmentday");
        url.append(context(request, date, "weekView"));
        // A week view without a provider is drawn as the day sheet, so its legacy link is the day too.
        if ("week".equals(mode) && validated("provider_no", request.getParameter("provider_no")) != null) {
            url.append("&weekView=true");
        }
        return url.toString();
    }

    /**
     * The legacy schedule address with a zoomed provider's name. The legacy day sheet heads the one
     * column with {@code curProviderName} and looks no name up: without it the heading reads "null",
     * or the caller's own schedule opens instead.
     *
     * @param legacyUrl    an address from {@link #legacyUrl}
     * @param providerName the zoomed provider's name, looked up rather than taken from the request;
     *                     empty or {@code null} without a zoom
     * @return the address, with the name when there is one
     */
    public static String withProviderName(String legacyUrl, String providerName) {
        return providerName == null || providerName.isEmpty() ? legacyUrl
                : legacyUrl + "&curProviderName=" + URLEncoder.encode(providerName, StandardCharsets.UTF_8);
    }

    /**
     * @param name  a context parameter name
     * @param value its raw value
     * @return the value when it has the parameter's shape, otherwise {@code null}
     */
    static String validated(String name, String value) {
        if (value == null || value.isEmpty() || !CONTEXT_PARAMETERS.containsKey(name)) {
            return null;
        }
        Pattern shape = CONTEXT_PARAMETERS.get(name);
        if (shape == null) {
            return isPlainText(value) ? value : null;
        }
        return shape.matcher(value).matches() ? value : null;
    }

    /**
     * @param value a workspace {@code mode} parameter
     * @return the mode when valid, otherwise {@code day}
     */
    public static String mode(String value) {
        return value != null && MODE.matcher(value).matches() ? value : "day";
    }

    private static boolean isPlainText(String value) {
        if (value.length() > MAX_TEXT_LENGTH) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            if (Character.isISOControl(value.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * @param request a schedule request
     * @param today   the date a partial date is completed from
     * @return the well-formed context parameters, each as {@code &name=value}, with a date when it has one
     */
    private static String context(HttpServletRequest request, LocalDate today) {
        LocalDate date = null;
        // Carried only when some part is a number: malformed parts alone are dropped, as any other
        // malformed value is, and the other page opens on today.
        if (wellFormed(request.getParameter("year")) || wellFormed(request.getParameter("month"))
                || wellFormed(request.getParameter("day"))) {
            date = lenientDate(request.getParameter("year"), request.getParameter("month"),
                    request.getParameter("day"), today);
        }
        return context(request, date, null);
    }

    /**
     * @param request a schedule request
     * @param date    the date to name, or {@code null} for none
     * @param left    a context parameter to leave out, or {@code null}
     * @return the date and the well-formed context parameters, each as {@code &name=value}
     */
    private static String context(HttpServletRequest request, LocalDate date, String left) {
        StringBuilder query = new StringBuilder();
        for (String name : CONTEXT_PARAMETERS.keySet()) {
            if (DATE_PARAMETERS.contains(name)) {
                if (date != null) {
                    int value = "year".equals(name) ? date.getYear()
                            : "month".equals(name) ? date.getMonthValue() : date.getDayOfMonth();
                    query.append('&').append(name).append('=').append(value);
                }
                continue;
            }
            String value = name.equals(left) ? null : validated(name, request.getParameter(name));
            if (value != null) {
                query.append('&').append(name).append('=').append(URLEncoder.encode(value, StandardCharsets.UTF_8));
            }
        }
        return query.toString();
    }
}
