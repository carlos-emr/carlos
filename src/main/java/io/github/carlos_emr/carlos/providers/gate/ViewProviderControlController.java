/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.providers.gate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

import jakarta.servlet.http.HttpSession;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleViewRoute;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspacePreferenceResolver;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * View gate for {@code provider/providercontrol.jsp} (the provider dashboard /
 * schedule landing page). Enforces {@code _appointment} {@code r} privilege
 * before Struts renders the JSP. Entry point referenced from the login redirect
 * ({@code struts-login.xml}), {@code LoginFilter} refresh list,
 * {@code PersonaService} navbar, and numerous intra-module links.
 *
 * <p>This action should remain the schedule landing target after successful login. Forwarding the
 * JSP from a public filter would skip this provider gate and make unauthenticated behavior depend
 * on JSP scriptlets instead of the shared Struts security boundary.</p>
 *
 * <p>Because login lands here without the user asking for anything, a caller without the
 * schedule privilege gets a specific 403 page instead of the generic security exception (issue
 * #2689): it says whether the account has no role at all or a role without schedule access, and
 * what to ask an administrator for. It is still a refusal; nothing of the schedule renders.</p>
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewProviderControlController extends BaseProviderViewGateController {

    /** Result naming the schedule-unavailable page. */
    static final String NO_SCHEDULE_ACCESS = "noScheduleAccess";

    /** Request attribute: {@code true} when the account holds no active role at all. */
    static final String NO_ROLE_ATTRIBUTE = "noRoleAssigned";

    private static final Logger LOGGER = MiscUtils.getLogger();

    /**
     * Decides whether this schedule request opens in the Schedule Workspace (#7452); {@code null}
     * only in tests built with {@link #ViewProviderControlController(SecurityInfoManager)}, which
     * always render the legacy schedule.
     */
    private final ScheduleWorkspacePreferenceResolver workspacePreferences;

    public ViewProviderControlController() {
        super();
        this.workspacePreferences = SpringUtils.getBean(ScheduleWorkspacePreferenceResolver.class);
    }

    ViewProviderControlController(SecurityInfoManager securityInfoManager) {
        this(securityInfoManager, null);
    }

    ViewProviderControlController(SecurityInfoManager securityInfoManager,
                               ScheduleWorkspacePreferenceResolver workspacePreferences) {
        super(securityInfoManager);
        this.workspacePreferences = workspacePreferences;
    }

    /**
     * Sends a provider who chose the Schedule Workspace (Preferences &gt; Schedule) to
     * {@code /schedule/workspace}, carrying the date, view and group (#7452).
     *
     * <p>Only a plain schedule view moves: a {@code GET} or {@code HEAD} that lands on the
     * schedule ({@code displaymode} absent) or asks for the day or month page. Every other display
     * mode (status changes, preference saves, group pages) and every {@code POST} stays on the
     * legacy page exactly as before. The mobile and archive views, the ER clerk landing and a caller
     * without the day ({@code _day r}) or month ({@code _month r}) schedule privilege stay too. So
     * does a month page that picks one provider or group ({@code providerview} other than
     * {@code all}, the legacy month's own selector): the workspace month draws the caller's
     * schedule view or every provider, and would show a different month than the one asked for.
     * With the preference off, which is the default, nothing here changes the legacy page.</p>
     *
     * <p>{@code scheduleView=legacy}, the workspace's "Open legacy schedule" link, stays on the legacy
     * page and is remembered for the session ({@link ScheduleViewRoute#LEGACY_CHOICE}): the legacy
     * pages' own links do not carry it, and the next one would otherwise lead back to the workspace.
     * It lasts until the workspace is opened again: from the legacy month page's top menu, with the
     * browser's Back button, or by asking for the schedule at its bare address, as signing in does.</p>
     *
     * <p>A bare request, which the legacy page answers by redirecting to today with the clinic's
     * {@code default_schedule_viewall}, carries that same {@code viewall} to the workspace.</p>
     */
    // FindSecBugs UNVALIDATED_REDIRECT: the redirect goes to this application's own workspace route
    // (ScheduleViewRoute.workspaceUrl: context path, fixed path, fixed mode, re-encoded parameters
    // that each passed a fixed shape), never to a URL taken from the request.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "same-origin redirect to this application's /schedule/workspace route built by ScheduleViewRoute from validated, re-encoded parameters, never to a URL taken from the request")
    @Override
    protected String checkRequest(HttpServletRequest request, HttpServletResponse response,
                                  LoggedInInfo loggedInInfo) throws IOException {
        if (workspacePreferences == null || !opensInWorkspace(request, loggedInInfo)) {
            return null;
        }
        HttpSession session = request.getSession(false);
        if (ScheduleViewRoute.legacyRequested(request)) {
            if ("GET".equals(request.getMethod())) {
                session.setAttribute(ScheduleViewRoute.LEGACY_CHOICE, Boolean.TRUE);
            }
            return null;
        }
        // The bare address asks for the schedule afresh; every link of a legacy page names a date.
        if (session.getAttribute(ScheduleViewRoute.LEGACY_CHOICE) != null && !ScheduleViewRoute.isLanding(request)) {
            return null;
        }
        response.sendRedirect(ScheduleViewRoute.workspaceUrl(request.getContextPath(), request, landingViewAll()));
        return NONE;
    }

    /** The {@code viewall} the legacy landing page adds to a bare request ({@code providercontrol.jsp}). */
    private static String landingViewAll() {
        return CarlosProperties.getInstance().getProperty("default_schedule_viewall", "").startsWith("false")
                ? "0" : "1";
    }

    /** Whether this login's schedule opens in the workspace for this request, unless the legacy one was chosen. */
    private boolean opensInWorkspace(HttpServletRequest request, LoggedInInfo loggedInInfo) {
        String method = request.getMethod();
        if (!"GET".equals(method) && !"HEAD".equals(method)) {
            return false;
        }
        String displayMode = request.getParameter("displaymode");
        boolean month = "month".equals(displayMode);
        if (!"day".equals(displayMode) && !month && !ScheduleViewRoute.isLanding(request)) {
            // Without a display mode only the bare landing request is a schedule: the legacy page
            // answers any other such request with 404, and still does.
            return false;
        }
        // The legacy month page shows the provider or group of mygroup_no when providerview names none:
        // its site selector sends the group that way.
        String providerView = request.getParameter("providerview");
        String group = request.getParameter("mygroup_no");
        boolean picksOne = providerView == null || providerView.isEmpty()
                ? group != null && !group.isEmpty() : !"all".equals(providerView);
        if (month && picksOne && !ScheduleViewRoute.legacyRequested(request)) {
            // Asked for with scheduleView=legacy, it is still the legacy schedule being chosen: the
            // checks go on, so that checkRequest remembers it.
            return false;
        }
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute("mobileOptimized") != null
                || "true".equals(String.valueOf(session.getAttribute("archiveView")))) {
            return false;
        }
        if (loggedInInfo == null || loggedInInfo.getLoggedInProviderNo() == null) {
            return false;
        }
        return mayOpenWorkspace(securityInfoManager(), loggedInInfo, month ? "_month" : "_day")
                && workspacePreferences.resolve(loggedInInfo.getLoggedInProviderNo()).openWorkspace();
    }

    /**
     * Whether this login's rights let its schedule open in the workspace: it reads appointments, as every
     * schedule needs, and the schedule asked for. An ER clerk's never does: that role has its own landing
     * page. The Preferences page asks this too, so that it offers the choice only
     * where the choice is followed.
     *
     * @param securityInfoManager the login's rights and roles
     * @param loggedInInfo        the login
     * @param scheduleObject      {@code _day} or {@code _month}, the schedule asked for
     * @return {@code true} when the schedule may open there
     */
    public static boolean mayOpenWorkspace(SecurityInfoManager securityInfoManager, LoggedInInfo loggedInInfo,
                                           String scheduleObject) {
        return !ScheduleViewRoute.erClerk(securityInfoManager, loggedInInfo)
                && securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "r", null)
                && securityInfoManager.hasPrivilege(loggedInInfo, scheduleObject, "r", null);
    }

    @Override
    protected String getSecurityObject() {
        return "_appointment";
    }

    @Override
    protected String getAccessRight() {
        return "r";
    }

    @Override
    protected String renderPrivilegeDenied(HttpServletRequest request, HttpServletResponse response,
                                           LoggedInInfo loggedInInfo) {
        boolean noRole = securityInfoManager().getRoles(loggedInInfo).isEmpty();
        // Same facts the generic refusal logs (action, path, provider, object), without the query
        // string; the role state tells an administrator which fix the user needs.
        if (LOGGER.isWarnEnabled()) {
            LOGGER.warn("Authorization refused in action provider/providercontrol ({} {}) provider={}: "
                            + "missing required sec object (_appointment); {}",
                    LogSafe.sanitize(request.getMethod()),
                    LogSafe.sanitizeUri(request.getRequestURI()),
                    LogSafe.sanitize(loggedInInfo == null ? null : loggedInInfo.getLoggedInProviderNo()),
                    noRole ? "no active role assigned" : "active roles lack schedule access");
        }
        request.setAttribute(NO_ROLE_ATTRIBUTE, noRole);
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        return NO_SCHEDULE_ACCESS;
    }

    @RequestMapping(path = "/provider/providercontrol", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/provider/providercontrol.jsp")
    @Outcome(name = "noScheduleAccess", view = "/WEB-INF/jsp/provider/noScheduleAccess.jsp")
    public String providercontrol() throws Exception {
        return execute();
    }
}
