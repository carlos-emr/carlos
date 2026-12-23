/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.io.IOException;
import java.util.List;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;
import org.springframework.web.util.WebUtils;

import io.github.carlos_emr.carlos.commn.SiteChoice;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * Changes the Schedule Workspace's view context ({@code POST /schedule/workspace/context}, #7452):
 * the schedule view (a group, one provider, or the provider's own schedule) and, in a multisite
 * clinic, the site.
 *
 * <p>Only a view the selector offers the caller is accepted ({@code _grp_<group>}, a provider
 * number, or {@code .default}). With {@code _pref w} it is saved as the provider's preference, as the
 * legacy selector saves it, so both schedules open on it; without, it applies to this session's
 * workspace only and the answer says so ({@code persisted: false}). The site is remembered for the
 * session, as the legacy pages remember it ({@code site_selected}); {@code none} or an empty value is
 * "All clinics", and a site the caller is not offered is refused.</p>
 *
 * <p>A request that changes both is all or nothing: the site is remembered only after the group has
 * been checked against the new site's selector and saved, so a refused group leaves the session as it
 * was.</p>
 *
 * <p>POST only (405 otherwise), {@code _appointment r}. Answers 200 with the context now, 400 for a
 * malformed request, and 422 for a choice the caller is not offered.</p>
 *
 * @since 2026-12-21
 */
@Component(ScheduleWorkspaceContextAction.SPRING_BEAN_NAME)
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class ScheduleWorkspaceContextAction extends ActionSupport {

    public static final String SPRING_BEAN_NAME = "scheduleWorkspaceContextAction";

    private static final String SITE_SELECTED = "site_selected";
    private static final String ALL_SITES = "none";
    private static final int MAX_VALUE_LENGTH = 255;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient ScheduleWorkspaceSettingsLoader settingsLoader;
    private final transient ScheduleResourceResolver resourceResolver;
    private final transient ScheduleContextPersister contextPersister;
    private final transient SiteDao siteDao;

    /**
     * @param securityInfoManager the {@code _appointment} and {@code _pref} checks
     * @param settingsLoader      the provider's schedule settings
     * @param resourceResolver    the selector's site scope and choices
     * @param contextPersister    saves the chosen view as the provider's preference
     * @param siteDao             the sites a multisite login is offered
     */
    @Autowired
    public ScheduleWorkspaceContextAction(SecurityInfoManager securityInfoManager,
                                          ScheduleWorkspaceSettingsLoader settingsLoader,
                                          ScheduleResourceResolver resourceResolver,
                                          ScheduleContextPersister contextPersister, SiteDao siteDao) {
        this.securityInfoManager = securityInfoManager;
        this.settingsLoader = settingsLoader;
        this.resourceResolver = resourceResolver;
        this.contextPersister = contextPersister;
        this.siteDao = siteDao;
    }

    /**
     * Checks and applies one change of view context, writing the JSON answer itself.
     *
     * @return {@link #NONE}: the response is complete
     * @throws IOException when the response cannot be written
     * @throws SecurityException without a session or {@code _appointment} read
     */
    @Override
    public String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        // A write: refuse every other method before any other work, GET and HEAD included.
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || loggedInInfo.getLoggedInProviderNo() == null) {
            throw new SecurityException("missing session");
        }
        if (!securityInfoManager.hasPrivilegeOrThrow(loggedInInfo, "_appointment", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_appointment)");
        }
        String group = request.getParameter("group");
        String site = request.getParameter("site");
        if ((group == null && site == null) || tooLong(group) || tooLong(site)) {
            ScheduleJson.error(response, HttpServletResponse.SC_BAD_REQUEST, "badRequest");
            return NONE;
        }
        HttpSession session = request.getSession(false);
        if (session == null) {
            throw new SecurityException("missing session");
        }
        Outcome outcome;
        // One change at a time per session, and never between a range read's site and group: the
        // range, move and page reads snapshot the site and the group, saved one included, under the same
        // lock (ScheduleViewContextLoader).
        synchronized (WebUtils.getSessionMutex(session)) {
            outcome = apply(loggedInInfo, session, group, site);
        }
        if (outcome.error() != null) {
            ScheduleJson.error(response, 422, outcome.error());
            return NONE;
        }
        ScheduleJson.write(response, HttpServletResponse.SC_OK, outcome.context());
        return NONE;
    }

    /**
     * Applies a group or site choice to the session and, with {@code _pref} write, to the saved
     * preference. Called under the session mutex.
     *
     * @return the context now, or the refusal; nothing is changed by a refusal
     */
    private Outcome apply(LoggedInInfo loggedInInfo, HttpSession session, String group, String site) {
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        String sessionGroup = session.getAttribute(ScheduleRangeComposer.ViewContext.SESSION_GROUP) instanceof String
                chosenGroup ? chosenGroup : null;
        ScheduleWorkspaceSettings settings = settingsLoader.load(providerNo).withMyGroupNo(sessionGroup);
        String selectedSite = session.getAttribute(SITE_SELECTED) instanceof String remembered ? remembered : null;
        boolean siteChosen = false;
        if (site != null && settings.multisites()) {
            String chosen = site.isEmpty() || ALL_SITES.equals(site) ? null : site;
            List<Site> offered = SiteChoice.offeredSites(siteDao, providerNo,
                    SiteChoice.hasAccessPrivacy(securityInfoManager, loggedInInfo));
            if (chosen != null && SiteChoice.offeredOrNull(chosen, offered) == null) {
                return Outcome.refused("siteNotOffered");
            }
            selectedSite = chosen;
            siteChosen = true;
        }

        String currentGroup = settings.myGroupNo();
        boolean persisted = sessionGroup == null;
        if (group != null) {
            ScheduleSiteScope sites = resourceResolver.siteScope(loggedInInfo, selectedSite, settings.multisites());
            String stored = offeredGroup(loggedInInfo, sites, group);
            if (stored == null) {
                return Outcome.refused("groupNotOffered");
            }
            if (securityInfoManager.hasPrivilegeOrThrow(loggedInInfo, "_pref", SecurityInfoManager.WRITE, null)) {
                ProviderPreference preference = contextPersister.saveGroup(providerNo, stored);
                // The legacy pages read the session copy: keep it in step, as the legacy selector does.
                session.setAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE, preference); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- the DAO-stored preference row, holding only a value the selector offered
                session.removeAttribute(ScheduleRangeComposer.ViewContext.SESSION_GROUP);
                persisted = true;
            } else {
                session.setAttribute(ScheduleRangeComposer.ViewContext.SESSION_GROUP, stored); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- only a value the caller's selector offered (offeredGroup)
                persisted = false;
            }
            currentGroup = stored;
        }
        // Remembered last: a refused or failed group change above leaves the session's site as it was.
        if (siteChosen) {
            session.setAttribute(SITE_SELECTED, selectedSite); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- only a site this login is offered (SiteChoice.offeredOrNull), or null
        }
        return new Outcome(new ContextDto(currentGroup, selectedSite == null ? ALL_SITES : selectedSite, persisted),
                null);
    }

    /** A context change's answer: the context now, or the refusal's error code. */
    private record Outcome(ContextDto context, String error) {
        static Outcome refused(String error) {
            return new Outcome(null, error);
        }
    }

    /**
     * The stored form of a selector choice: the group name without its {@code _grp_} prefix, the
     * provider number, or {@code .default}; {@code null} for a choice the caller is not offered.
     */
    private String offeredGroup(LoggedInInfo loggedInInfo, ScheduleSiteScope sites, String value) {
        if (ScheduleWorkspaceSettings.DEFAULT_GROUP.equals(value)) {
            return value;
        }
        for (ScheduleResourceResolver.GroupOption option : resourceResolver.groupOptions(loggedInInfo, sites)) {
            if (option.value().equals(value)) {
                return option.group() ? value.substring(ScheduleResourceResolver.GROUP_PREFIX.length()) : value;
            }
        }
        return null;
    }

    private static boolean tooLong(String value) {
        return value != null && value.length() > MAX_VALUE_LENGTH;
    }

    /**
     * The view context now.
     *
     * @param group     the schedule view
     * @param site      the session's site, {@code none} for all clinics
     * @param persisted the view is the saved preference; {@code false} when it applies to this
     *                  session only
     */
    record ContextDto(String group, String site, boolean persisted) {
    }
}
