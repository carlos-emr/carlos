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

import java.io.Serializable;
import java.util.LinkedHashMap;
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
            return new Scope(user.getSecurityNo(), actor.getLoggedInProviderNo(), definition.digest(), patient, source);
        }
    }
    private record Ticket(Scope scope, String fingerprint) implements Serializable {}

    static NativeEditors forSession(HttpSession session) {
        if (session == null) throw new SecurityException("Authenticated session required");
        synchronized (session) {
            if (session.getAttribute(KEY) instanceof NativeEditors editors) return editors;
            var editors = new NativeEditors();
            session.setAttribute(KEY, editors);
            return editors;
        }
    }

    synchronized String issue(LoggedInInfo actor, Definition definition, RehabSnapshot source) {
        String token = UUID.randomUUID().toString();
        var scope = Scope.of(actor, definition, source.patient(), source.source());
        if (tickets.size() >= CAPACITY) tickets.pollFirstEntry();
        tickets.put(token, new Ticket(scope, source.fingerprint()));
        return token;
    }

    synchronized String claim(String token, LoggedInInfo actor, Definition definition, int patient, int source) {
        var stored = tickets.get(token);
        if (stored == null) throw new RehabSubmission.Stale();
        if (!stored.scope().equals(Scope.of(actor, definition, patient, source))) {
            throw new SecurityException("Inconsistent editor context");
        }
        tickets.remove(token);
        return stored.fingerprint();
    }
}
