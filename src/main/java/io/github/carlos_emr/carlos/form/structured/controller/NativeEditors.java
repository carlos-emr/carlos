/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.structured.controller;

import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.form.structured.service.RehabSnapshot;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpSession;
import org.springframework.web.util.WebUtils;

import java.io.Serializable;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.function.Supplier;
import java.util.UUID;

/**
 * Server-side opening tickets for multiple chart windows. A read-only view never gets one.
 * The transactional baseline check protects against concurrent requests including retries
 * arriving on separate nodes. At most one transaction can commit against a given baseline.
 */
final class NativeEditors implements Serializable {
    private static final long serialVersionUID = 1L;
    private static final int CAPACITY = 64;
    private static final String KEY = NativeEditors.class.getName();
    private final LinkedHashMap<String, Ticket> tickets = new LinkedHashMap<>();

    private record Scope(int account, String provider, String digest, int patient, int source)
            implements Serializable {
        static Scope of(LoggedInInfo actor, Definition definition, int patient, int source) {
            var user = actor.getLoggedInSecurity();
            if (user == null || user.getSecurityNo() == null || actor.getLoggedInProviderNo() == null) {
                throw new SecurityException("Authenticated actor required");
            }
            return new Scope(user.getSecurityNo(), actor.getLoggedInProviderNo(), definition.key(), patient, source);
        }
    }
    private record Ticket(Scope scope, String fingerprint, String appointment) implements Serializable {}

    static NativeEditors forSession(HttpSession session) {
        if (session == null) throw new SecurityException("Authenticated session required");
        synchronized (WebUtils.getSessionMutex(session)) {
            if (session.getAttribute(KEY) instanceof NativeEditors editors) return editors;
            var editors = new NativeEditors();
            session.setAttribute(KEY, editors);
            return editors;
        }
    }

    synchronized String issue(LoggedInInfo actor, Definition definition, RehabSnapshot source) {
        return issue(actor, definition, source.patient(), source.source(), source.fingerprint());
    }

    synchronized String issue(LoggedInInfo actor, Definition d, int patient, int source, String fingerprint) {
        return issue(actor, d, patient, source, fingerprint, "");
    }

    synchronized String issue(LoggedInInfo actor, Definition d, int patient, int source,
                              String fingerprint, String appointment) {
        String token = UUID.randomUUID().toString();
        var scope = Scope.of(actor, d, patient, source);
        if (tickets.size() >= CAPACITY) tickets.pollFirstEntry();
        tickets.put(token, new Ticket(scope, fingerprint, appointment));
        return token;
    }

    /** Reserve the immutable opening until commit. The ledger serializes concurrent requests. */
    record Pending(String key, String fingerprint, String appointment) {
        @Override public String toString() { return "Pending[redacted]"; }
    }

    synchronized Pending pending(String token, LoggedInInfo actor, int patient, int source) {
        var ticket = tickets.get(token);
        if (ticket == null) return null;
        var user = actor.getLoggedInSecurity();
        var scope = ticket.scope();
        if (user == null || !Integer.valueOf(scope.account()).equals(user.getSecurityNo())
                || !scope.provider().equals(actor.getLoggedInProviderNo())
                || scope.patient() != patient || scope.source() != source) {
            throw new SecurityException("Inconsistent editor context");
        }
        return new Pending(scope.digest(), ticket.fingerprint(), ticket.appointment());
    }

    synchronized void committed(String token) { tickets.remove(token); }

    /** Original JSPs predate editor tokens. Retain their opening scope across a live installation. */
    private final LinkedHashMap<String, Integer> legacy = new LinkedHashMap<>();
    // An in-flight save is local to this process. The database serializes writers on different nodes.
    private transient Set<String> reservations;

    private static String legacyKey(LoggedInInfo actor, String view, int patient, int source) {
        return actor.getLoggedInSecurity().getSecurityNo() + "/" + actor.getLoggedInProviderNo()
                + "/" + view + "/" + patient + "/" + source;
    }

    /** Hold one opening across the proxied save, without holding a session monitor during database work. */
    <T> T saveLegacy(LoggedInInfo actor, String view, int patient, int source, boolean required, Supplier<T> save) {
        String key = legacyKey(actor, view, patient, source);
        boolean tracked;
        synchronized (this) {
            tracked = legacy.containsKey(key);
            if (required && !tracked) throw new RehabSubmission.Stale();
            if (reservations == null) reservations = new HashSet<>();
            if (!reservations.add(key)) throw new RehabSubmission.Stale();
        }
        boolean committed = false;
        try {
            T result = save.get();
            committed = true;
            return result;
        } finally {
            synchronized (this) {
                if (committed && tracked) consume(key, false);
                reservations.remove(key);
            }
        }
    }

    private void consume(String key, boolean required) {
        Integer count = legacy.remove(key);
        if (count == null) {
            if (required) throw new RehabSubmission.Stale();
            return;
        }
        if (count > 1) legacy.put(key, count - 1);
    }

    synchronized void legacy(LoggedInInfo actor, String view, int patient, int source, boolean consume) {
        legacy(actor, view, patient, source, consume, true);
    }

    synchronized void legacy(LoggedInInfo actor, String view, int patient, int source, boolean consume, boolean required) {
        String key = legacyKey(actor, view, patient, source);
        if (consume) {
            if (reservations != null && reservations.contains(key)) throw new RehabSubmission.Stale();
            consume(key, required);
        } else {
            if (!legacy.containsKey(key) && legacy.size() >= CAPACITY) {
                // Never evict an opening between the write and its commit or rollback.
                String oldest = legacy.keySet().stream()
                        .filter(open -> reservations == null || !reservations.contains(open))
                        .findFirst().orElseThrow(RehabSubmission.Stale::new);
                legacy.remove(oldest);
            }
            legacy.merge(key, 1, (a, b) -> Math.min(CAPACITY, a + b));
        }
    }

}
