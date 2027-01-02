/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.smart.service;

import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionBindingEvent;
import jakarta.servlet.http.HttpSessionBindingListener;
import java.io.IOException;
import java.io.ObjectOutputStream;
import java.io.Serial;
import java.io.Serializable;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Supplier;
import org.springframework.web.util.WebUtils;

/**
 * Tracks only opaque grant IDs and launch digests owned by one clinician session.
 * No HTTP session, session ID or raw credential is retained. Logout and timeout both
 * unbind this attribute, even for sessions outside the node's user registry.
 */
public final class SmartSessionBinding implements HttpSessionBindingListener, Serializable {
    @Serial
    private static final long serialVersionUID = 1L;
    private static final String ATTRIBUTE = SmartSessionBinding.class.getName();
    private static final String REVOKER_ATTRIBUTE = SmartSessionBinding.class.getName() + ".revoker";
    // Preserve identifiers and expiry times during session passivation. Caffeine serializes
    // cache configuration only, which would lose the identifiers needed at logout.
    private final LinkedHashMap<String, Instant> launches = new LinkedHashMap<>();
    private final LinkedHashMap<String, Instant> grants = new LinkedHashMap<>();
    private volatile boolean ended;

    private SmartSessionBinding() {
    }

    /**
     * Registers a lazy revocation collaborator supplier on the servlet context without storing
     * any Spring bean in static state or on serializable session bindings.
     *
     * @param servletContext ServletContext receiving the supplier attribute
     * @param revoker        Supplier resolving {@link SmartGrantRevocationCollaborator} on session end
     */
    public static void registerRevoker(ServletContext servletContext,
            Supplier<SmartGrantRevocationCollaborator> revoker) {
        if (servletContext != null) {
            servletContext.setAttribute(REVOKER_ATTRIBUTE, revoker);
        }
    }

    @Serial
    private synchronized void writeObject(ObjectOutputStream out) throws IOException {
        out.defaultWriteObject();
    }

    static SmartSessionBinding forSession(HttpSession session) {
        if (session != null) {
            try {
                // Requests can have different servlet wrappers for the same session.
                synchronized (WebUtils.getSessionMutex(session)) {
                    var binding = (SmartSessionBinding) session.getAttribute(ATTRIBUTE);
                    if (binding == null) {
                        binding = new SmartSessionBinding();
                        session.setAttribute(ATTRIBUTE, binding);
                    }
                    return binding;
                }
            } catch (IllegalStateException expired) {
                // The container has already invalidated this session.
            }
        }
        throw sessionEnded();
    }

    private static SmartProtocolException sessionEnded() {
        return new SmartProtocolException(401, "access_denied", "Clinician session ended");
    }

    synchronized void trackLaunch(String tokenHash) {
        if (ended) {
            throw sessionEnded();
        }
        Instant now = Instant.now();
        discardExpired(launches, now);
        launches.put(tokenHash, now.plus(SmartEhrLaunchService.DEFAULT_LAUNCH_TTL));
    }

    synchronized void trackGrant(String grantId) {
        if (ended) {
            throw sessionEnded();
        }
        Instant now = Instant.now();
        discardExpired(grants, now);
        grants.put(grantId, now.plus(SmartAuthorizationService.SESSION_GRANT_TTL));
    }

    private static void discardExpired(LinkedHashMap<String, Instant> entries, Instant now) {
        // Each collection has one fixed lifetime, so the oldest entries expire first.
        while (!entries.isEmpty() && !entries.firstEntry().getValue().isAfter(now)) {
            entries.pollFirstEntry();
        }
    }

    boolean isLive() {
        return !ended;
    }

    @Override
    public void valueUnbound(HttpSessionBindingEvent event) {
        List<String> grantIds;
        List<String> launchHashes;
        synchronized (this) {
            ended = true;
            Instant now = Instant.now();
            discardExpired(grants, now);
            discardExpired(launches, now);
            grantIds = List.copyOf(grants.keySet());
            launchHashes = List.copyOf(launches.keySet());
            grants.clear();
            launches.clear();
        }
        if (grantIds.isEmpty() && launchHashes.isEmpty()) {
            return;
        }
        ServletContext ctx = event == null || event.getSession() == null ? null : event.getSession().getServletContext();
        Object attr = ctx == null ? null : ctx.getAttribute(REVOKER_ATTRIBUTE);
        if (!(attr instanceof Supplier<?> supplier)) {
            MiscUtils.getLogger().warn("SMART session cleanup skipped: revoker is not registered");
            return;
        }
        try {
            Object resolved = supplier.get();
            if (!(resolved instanceof SmartGrantRevocationCollaborator revoker)) {
                MiscUtils.getLogger().warn("SMART session cleanup skipped: revoker is unavailable");
                return;
            }
            revoker.revokeSessionOnLogout(grantIds, launchHashes);
        } catch (RuntimeException failure) {
            // Bearer and code checks already see the ended binding even during an outage.
            MiscUtils.getLogger().warn("SMART session cleanup failed: {}", failure.getClass().getName());
        }
    }
}
