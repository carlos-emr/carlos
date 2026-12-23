/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.util.WebUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

/**
 * Reads the session state a Schedule Workspace read depends on as one snapshot (#7452).
 *
 * <p>The remembered site ({@code site_selected}), the mobile schedule flag and the schedule view in
 * effect (the view chosen for this session only, or else the saved preference) are read together
 * under the session mutex, the lock {@link ScheduleWorkspaceContextAction} changes the site and the
 * group under. A page, a range or a move therefore never pairs one context change's site with
 * another's group, including a group the change saved to the preference: that read is inside the
 * lock too, so the composers are handed the snapshot instead of reading the preference again.</p>
 *
 * @since 2026-12-21
 */
@Component
public class ScheduleViewContextLoader {

    /** The legacy session attribute holding the selected site. */
    static final String SITE_SELECTED = "site_selected";

    private final ScheduleWorkspaceSettingsLoader settingsLoader;

    /**
     * @param settingsLoader the group the login saved, used when the session has none
     */
    @Autowired
    public ScheduleViewContextLoader(ScheduleWorkspaceSettingsLoader settingsLoader) {
        this.settingsLoader = settingsLoader;
    }

    /**
     * Snapshots the session state for one read.
     *
     * @param request    the request whose session is read; no session is created
     * @param providerNo the logged-in provider, whose saved schedule view applies when the session
     *                   has none of its own
     * @return the view context; without a session, one with no site, not mobile, and the saved view
     *         left to be read when used
     */
    public ScheduleRangeComposer.ViewContext load(HttpServletRequest request, String providerNo) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return new ScheduleRangeComposer.ViewContext(request.getContextPath(), null, false, null);
        }
        synchronized (WebUtils.getSessionMutex(session)) {
            Object site = session.getAttribute(SITE_SELECTED);
            boolean mobile = session.getAttribute("mobileOptimized") != null;
            String sessionGroup = session.getAttribute(ScheduleRangeComposer.ViewContext.SESSION_GROUP)
                    instanceof String chosen ? chosen : null;
            String group = sessionGroup != null ? sessionGroup : settingsLoader.savedGroup(providerNo);
            return new ScheduleRangeComposer.ViewContext(request.getContextPath(),
                    site instanceof String name ? name : null, mobile, sessionGroup, group);
        }
    }
}
