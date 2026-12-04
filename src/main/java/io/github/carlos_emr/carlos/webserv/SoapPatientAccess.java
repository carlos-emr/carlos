/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Applies patient-scoped privileges and chart access to SOAP operations.
 *
 * @since 2026-12-04
 */
final class SoapPatientAccess {
    static final int MAX_BLOCKED_PAGES = 20;

    private SoapPatientAccess() {
    }

    static boolean allowed(SecurityInfoManager security, LoggedInInfo caller, String object,
            String privilege, Integer patient, boolean readOnly) {
        if (caller == null || patient == null || patient <= 0) {
            return false;
        }
        String scope = patient.toString();
        return (readOnly
                ? security.hasPrivilegeReadOnly(caller, object, privilege, scope)
                : security.hasPrivilege(caller, object, privilege, scope))
                && security.isAllowedAccessToPatientRecord(caller, patient);
    }

    static <T> Predicate<T> patientRows(SecurityInfoManager security, LoggedInInfo caller, String object,
            Function<T, Integer> patient) {
        Map<Integer, Boolean> decisions = new HashMap<>();
        return row -> row != null && decisions.computeIfAbsent(patient.apply(row),
                id -> allowed(security, caller, object, SecurityInfoManager.READ, id, true));
    }

    static <T> List<T> readablePage(Date after, boolean inclusive, int limit,
            BiFunction<Date, Integer, List<T>> fetch, Predicate<T> readable, Function<T, Date> cursor) {
        Date position = after;
        for (int attempt = 0; attempt < MAX_BLOCKED_PAGES; attempt++) {
            List<T> rows = fetch.apply(position, limit);
            if (rows == null || rows.isEmpty()) {
                break;
            }
            List<T> visible = rows.stream().filter(readable).toList();
            if (!visible.isEmpty()) {
                return visible;
            }
            Date last = rows.stream().filter(Objects::nonNull).map(cursor)
                    .filter(Objects::nonNull).max(Date::compareTo).orElse(null);
            if (last == null || (inclusive && last.getTime() == Long.MAX_VALUE)) {
                break;
            }
            Date next = inclusive ? new Date(last.getTime() + 1L) : last;
            if (position != null && !next.after(position)) {
                break;
            }
            position = next;
        }
        return List.of();
    }
}
