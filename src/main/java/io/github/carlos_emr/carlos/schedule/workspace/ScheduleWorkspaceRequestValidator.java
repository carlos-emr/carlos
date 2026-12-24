/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.io.IOException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Checks a Schedule Workspace read before anything is loaded (#7452).
 *
 * <p>The order is the contract: HTTP method (405), session, {@code _appointment r}, the view's
 * parameters (400), then the view's own security object ({@code _day r} or {@code _month r}). A
 * failed privilege check throws {@link SecurityException}, which the scheduling package maps to its
 * 403 page; a 405 or 400 is written to the response and the caller returns {@code NONE}.</p>
 *
 * <p>The events endpoint takes exact ISO dates ({@code start} inclusive, {@code end} exclusive) and
 * refuses a range wider than the view allows, so one request can never read a year of
 * appointments. The page takes the legacy schedule's {@code year}/{@code month}/{@code day}, which
 * the legacy navigation links compute leniently (day {@code 0} is the last day of the previous
 * month, day {@code -1} the day before), so they are resolved the same lenient way
 * ({@link ScheduleViewRoute#lenientDate}).</p>
 *
 * @since 2026-12-21
 */
@Component
public class ScheduleWorkspaceRequestValidator {

    private static final Pattern ISO_DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
    private static final int MIN_YEAR = 1900;
    private static final int MAX_YEAR = 2999;
    /** The legacy month view's {@code providerview} value for "All providers". */
    static final String ALL_PROVIDERS = "all";

    private final SecurityInfoManager securityInfoManager;
    private final Clock clock;

    /**
     * Creates the validator; dates without a value default to today in the server's time zone.
     *
     * @param securityInfoManager checks the caller's schedule read privileges
     */
    @Autowired
    public ScheduleWorkspaceRequestValidator(SecurityInfoManager securityInfoManager) {
        this(securityInfoManager, Clock.systemDefaultZone());
    }

    ScheduleWorkspaceRequestValidator(SecurityInfoManager securityInfoManager, Clock clock) {
        this.securityInfoManager = securityInfoManager;
        this.clock = clock;
    }

    /**
     * Validates an events read ({@code /schedule/workspace/events} or {@code /poll}).
     *
     * @param request  the request
     * @param response receives the 405 or 400 when a check fails
     * @return the validated read, or empty when an error status was written
     * @throws SecurityException without a session or a required read privilege, and for an ER clerk
     * @throws IOException       if writing the error status fails
     */
    public Optional<ScheduleWorkspaceRequest> validateRange(HttpServletRequest request,
                                                            HttpServletResponse response) throws IOException {
        if (!readMethod(request, response)) {
            return Optional.empty();
        }
        LoggedInInfo loggedInInfo = requireLogin(request);
        ScheduleViewRoute.refuseErClerk(securityInfoManager, loggedInInfo);
        requireAppointmentReader(loggedInInfo);
        Optional<ScheduleWorkspaceMode> mode = ScheduleWorkspaceMode.parse(request.getParameter("mode"));
        LocalDate start = isoDate(request.getParameter("start"));
        LocalDate end = isoDate(request.getParameter("end"));
        if (mode.isEmpty() || start == null || end == null || !end.isAfter(start) || !supported(start, end)
                || ChronoUnit.DAYS.between(start, end) > mode.get().maxDays()) {
            return badRequest(response);
        }
        String zoomProvider = null;
        if ("1".equals(request.getParameter("view"))) {
            zoomProvider = ScheduleViewRoute.validated("curProvider", request.getParameter("curProvider"));
            if (zoomProvider == null) {
                return badRequest(response);
            }
        } else if (!flag(request.getParameter("view"))) {
            return badRequest(response);
        }
        String weekProvider = null;
        if (mode.get() == ScheduleWorkspaceMode.WEEK) {
            weekProvider = ScheduleViewRoute.validated("provider_no", request.getParameter("provider_no"));
            if (weekProvider == null) {
                return badRequest(response);
            }
        }
        if (!flag(request.getParameter("viewall"))) {
            return badRequest(response);
        }
        String providerView = request.getParameter("providerview");
        if (providerView != null && !providerView.isEmpty() && !ALL_PROVIDERS.equals(providerView)) {
            return badRequest(response);
        }
        requireView(loggedInInfo, mode.get());
        return Optional.of(new ScheduleWorkspaceRequest(loggedInInfo, mode.get(), start, end, zoomProvider,
                weekProvider, "1".equals(request.getParameter("viewall")),
                mode.get() == ScheduleWorkspaceMode.MONTH && ALL_PROVIDERS.equals(providerView),
                LocaleUtils.resolveBundleLocale(request)));
    }

    /**
     * Validates the page request ({@code /schedule/workspace}). Unknown or malformed context
     * parameters fall back to the legacy schedule's defaults (today, the caller's group, the day
     * view) instead of failing, because the page is reached by redirect from legacy links.
     *
     * @param request  the request
     * @param response receives the 405 when the method is not GET or HEAD, and the redirect of an ER clerk
     *                 to that role's own page, where the legacy schedule address leads as well
     * @return the page's starting view, with {@code start} the anchor date and {@code end} the day
     *         after it; empty when an error status or the redirect was written
     * @throws SecurityException without a session or a required read privilege
     * @throws IOException       if writing the error status fails
     */
    public Optional<ScheduleWorkspaceRequest> validatePage(HttpServletRequest request,
                                                           HttpServletResponse response) throws IOException {
        if (!readMethod(request, response)) {
            return Optional.empty();
        }
        LoggedInInfo loggedInInfo = requireLogin(request);
        if (ScheduleViewRoute.erClerk(securityInfoManager, loggedInInfo)) {
            redirectErClerk(request, response);
            return Optional.empty();
        }
        requireAppointmentReader(loggedInInfo);
        ScheduleWorkspaceMode mode = ScheduleWorkspaceMode.parse(ScheduleViewRoute.mode(request.getParameter("mode")))
                .orElse(ScheduleWorkspaceMode.DAY);
        String weekProvider = ScheduleViewRoute.validated("provider_no", request.getParameter("provider_no"));
        if (mode == ScheduleWorkspaceMode.WEEK && weekProvider == null) {
            // As the legacy page: a week view without a provider is the day sheet.
            mode = ScheduleWorkspaceMode.DAY;
        }
        if (mode != ScheduleWorkspaceMode.WEEK) {
            weekProvider = null;
        }
        String zoomProvider = "1".equals(request.getParameter("view"))
                ? ScheduleViewRoute.validated("curProvider", request.getParameter("curProvider")) : null;
        requireView(loggedInInfo, mode);
        LocalDate date = lenientDate(request.getParameter("year"), request.getParameter("month"),
                request.getParameter("day"));
        return Optional.of(new ScheduleWorkspaceRequest(loggedInInfo, mode, date, date.plusDays(1), zoomProvider,
                weekProvider, "1".equals(request.getParameter("viewall")),
                mode == ScheduleWorkspaceMode.MONTH && ALL_PROVIDERS.equals(request.getParameter("providerview")),
                LocaleUtils.resolveBundleLocale(request)));
    }

    /**
     * The date the legacy links mean: {@code GregorianCalendar}'s lenient reading of year, month
     * and day, so {@code day=0} is the last day of the previous month. A missing or malformed part is
     * today's, within the month asked for, and a year out of range gives today
     * ({@link ScheduleViewRoute#lenientDate}); the legacy pages fail on a missing part.
     */
    LocalDate lenientDate(String year, String month, String day) {
        return ScheduleViewRoute.lenientDate(year, month, day, LocalDate.now(clock));
    }

    private void requireView(LoggedInInfo loggedInInfo, ScheduleWorkspaceMode mode) {
        String object = mode.securityObject();
        if (!securityInfoManager.hasPrivilegeOrThrow(loggedInInfo, object, SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (" + object + ")");
        }
    }

    // FindSecBugs UNVALIDATED_REDIRECT: the target is the container's own context path and a constant
    // application route, and nothing the request sends takes part in it.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT",
            justification = "container context path and a constant application route; no request parameter takes part")
    private static void redirectErClerk(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.sendRedirect(request.getContextPath() + ScheduleViewRoute.ER_CLERK_PATH);
    }

    private static LoggedInInfo requireLogin(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || loggedInInfo.getLoggedInProviderNo() == null) {
            throw new SecurityException("missing session");
        }
        return loggedInInfo;
    }

    private void requireAppointmentReader(LoggedInInfo loggedInInfo) {
        if (!securityInfoManager.hasPrivilegeOrThrow(loggedInInfo, "_appointment", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_appointment)");
        }
    }

    private static boolean readMethod(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String method = request.getMethod();
        if ("GET".equals(method) || "HEAD".equals(method)) {
            return true;
        }
        response.setHeader("Allow", "GET, HEAD");
        response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        return false;
    }

    private static Optional<ScheduleWorkspaceRequest> badRequest(HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_BAD_REQUEST);
        return Optional.empty();
    }

    private static boolean flag(String value) {
        return value == null || "0".equals(value) || "1".equals(value);
    }

    /**
     * Whether a range holds a supported day. A month or a week may begin before the first one, in the grid
     * row that holds it, and end after the last.
     */
    private static boolean supported(LocalDate start, LocalDate exclusiveEnd) {
        return exclusiveEnd.minusDays(1).getYear() >= MIN_YEAR && start.getYear() <= MAX_YEAR;
    }

    private static LocalDate isoDate(String value) {
        if (value == null || !ISO_DATE.matcher(value).matches()) {
            return null;
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException invalid) {
            return null;
        }
    }
}
