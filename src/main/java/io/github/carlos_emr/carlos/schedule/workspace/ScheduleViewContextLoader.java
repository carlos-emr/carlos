/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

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
 * under a per-session read/write lock ({@link #contextLock(HttpSession)}) shared with
 * {@link ScheduleWorkspaceContextAction}: concurrent reads share the read lock and never hold
 * {@link WebUtils#getSessionMutex(HttpSession)} across database I/O, while a context write takes the
 * write lock only when committing. A page, a range, a move or a status change therefore never pairs
 * one context change's site with another's group, without serializing concurrent reads or blocking
 * unrelated session work behind database latency.</p>
 *
 * @since 2026-12-21
 */
@Component
public class ScheduleViewContextLoader {

    /** The legacy session attribute holding the selected site. */
    static final String SITE_SELECTED = "site_selected";
    /** Per-session read/write lock coordinating workspace view-context reads and commits. */
    static final String CONTEXT_LOCK = ScheduleViewContextLoader.class.getName() + ".CONTEXT_LOCK";

    /** How often this session's workspace has stored a site, counted by {@link #rememberSite}. */
    private static final String SITE_CHOICES = ScheduleViewContextLoader.class.getName() + ".SITE_CHOICES";

    private final ScheduleWorkspaceSettingsLoader settingsLoader;

    /**
     * @param settingsLoader the group the login saved, used when the session has none
     */
    @Autowired
    public ScheduleViewContextLoader(ScheduleWorkspaceSettingsLoader settingsLoader) {
        this.settingsLoader = settingsLoader;
    }

    /**
     * Returns this session's view-context read/write lock, creating it atomically under the session
     * mutex once per session. Lock ordering across the workspace is strictly {@code contextLock}
     * before {@link WebUtils#getSessionMutex(HttpSession)}; this method must be called before
     * acquiring either lock.
     *
     * @param session the active HTTP session
     * @return the session's context lock
     */
    static ReentrantReadWriteLock contextLock(HttpSession session) {
        synchronized (WebUtils.getSessionMutex(session)) {
            if (session.getAttribute(CONTEXT_LOCK) instanceof ReentrantReadWriteLock lock) {
                return lock;
            }
            ReentrantReadWriteLock created = new ReentrantReadWriteLock();
            session.setAttribute(CONTEXT_LOCK, created);
            return created;
        }
    }

    /**
     * How often the workspace has stored a site in this session. A page load compares it before it stores
     * its own: the site alone does not show that the same one was chosen again meanwhile, with a group.
     *
     * @param session the active HTTP session
     * @return the number of {@link #rememberSite} calls so far
     */
    static int siteChoices(HttpSession session) {
        synchronized (WebUtils.getSessionMutex(session)) {
            return session.getAttribute(SITE_CHOICES) instanceof Integer count ? count : 0;
        }
    }

    /**
     * Stores a chosen site and counts the choice. The caller holds the write lock of
     * {@link #contextLock(HttpSession)}, so that no group is being checked against the site it replaces.
     *
     * @param session the active HTTP session
     * @param site    a site this login is offered, or {@code null} for all clinics
     */
    static void rememberSite(HttpSession session, String site) {
        synchronized (WebUtils.getSessionMutex(session)) {
            session.setAttribute(SITE_SELECTED, site); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- only a site this login is offered (SiteChoice.offeredOrNull), or null
            session.setAttribute(SITE_CHOICES, siteChoices(session) + 1);
        }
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
        Lock readLock = contextLock(session).readLock();
        readLock.lock();
        try {
            Object site;
            boolean mobile;
            String sessionGroup;
            synchronized (WebUtils.getSessionMutex(session)) {
                site = session.getAttribute(SITE_SELECTED);
                mobile = session.getAttribute("mobileOptimized") != null;
                sessionGroup = session.getAttribute(ScheduleRangeComposer.ViewContext.SESSION_GROUP)
                        instanceof String chosen ? chosen : null;
            }
            String group = sessionGroup != null ? sessionGroup : settingsLoader.savedGroup(providerNo);
            return new ScheduleRangeComposer.ViewContext(request.getContextPath(),
                    site instanceof String name ? name : null, mobile, sessionGroup, group);
        } finally {
            readLock.unlock();
        }
    }
}
