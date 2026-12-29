/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.hrm.web;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Shared HTTP method, RBAC privilege, PRG redirect, and header helpers for OntarioMD HRM
 * administration Struts 7 actions.
 *
 * @since 2026-12-20
 */
final class HrmAdminSupport {

    static final String PRIV_HRM_ADMIN = "_hrm.administrator";
    static final String PRIV_ADMIN_HRM = "_admin.hrm";
    static final String MISSING_ADMIN_PRIVILEGE = "missing required sec object (_hrm.administrator)";

    private static final DateTimeFormatter UTC_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'UTC'").withZone(ZoneOffset.UTC);

    private HrmAdminSupport() {
    }

    static boolean requirePost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String method = request.getMethod();
        if (method == null || !"POST".equalsIgnoreCase(method.trim())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return false;
        }
        return true;
    }

    static boolean requireGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String method = request.getMethod();
        if (method != null && !"GET".equalsIgnoreCase(method.trim()) && !"HEAD".equalsIgnoreCase(method.trim())) {
            response.setHeader("Allow", "GET");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return false;
        }
        return true;
    }

    static boolean hasAdminPrivilege(
            SecurityInfoManager securityInfoManager, LoggedInInfo loggedInInfo, String right) {
        if (securityInfoManager == null || loggedInInfo == null) {
            return false;
        }
        return securityInfoManager.hasPrivilege(loggedInInfo, PRIV_HRM_ADMIN, right, null)
                || securityInfoManager.hasPrivilege(loggedInInfo, PRIV_ADMIN_HRM, right, null);
    }

    static LoggedInInfo requireAdminPrivilege(
            SecurityInfoManager securityInfoManager, HttpServletRequest request, String right) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!hasAdminPrivilege(securityInfoManager, loggedInInfo, right)) {
            throw new SecurityException(MISSING_ADMIN_PRIVILEGE);
        }
        return loggedInInfo;
    }

    static void applyNoStoreHeaders(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
        response.setHeader("Pragma", "no-cache");
        response.setHeader("X-Content-Type-Options", "nosniff");
    }

    @SuppressFBWarnings(
            value = "UNVALIDATED_REDIRECT",
            justification = "relativePath is validated as a same-origin application-relative path starting with '/' without protocol-relative prefix or CR/LF")
    static void redirectSeeOther(
            HttpServletRequest request, HttpServletResponse response, String relativePath) {
        if (relativePath == null
                || !relativePath.startsWith("/")
                || relativePath.startsWith("//")
                || relativePath.indexOf('\r') >= 0
                || relativePath.indexOf('\n') >= 0) {
            throw new IllegalArgumentException("Redirect target must be an application-relative path");
        }
        applyNoStoreHeaders(response);
        String ctx = request.getContextPath();
        String location = (ctx == null ? "" : ctx) + relativePath;
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", location);
    }

    static String formatInstantUtc(Instant instant) {
        return instant == null ? "" : UTC_FORMATTER.format(instant);
    }

    static Integer parseInteger(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Integer.valueOf(Integer.parseInt(raw.trim()));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static Long parsePositiveLong(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            long value = Long.parseLong(raw.trim());
            return value > 0L ? Long.valueOf(value) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    static String normalizeToken(String raw) {
        return raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
    }

    static <T> T optionalBean(Class<T> type) {
        try {
            return SpringUtils.getBean(type);
        } catch (RuntimeException ignored) {
            return null;
        }
    }
}
