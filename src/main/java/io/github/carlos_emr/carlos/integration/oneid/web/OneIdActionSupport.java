/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.integration.oneid.web;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Shared base support for Ontario ONE ID Struts 2 actions, enforcing controlled off-state
 * responses ({@code 404} non-ON, {@code 503} ON), {@code Cache-Control: no-store} +
 * {@code Referrer-Policy: no-referrer} headers, HTTP method allowlists, and {@code 303 See Other}
 * redirects without eagerly instantiating lazy ONE ID Spring beans on non-Ontario deployments.
 *
 * @since 2026-12-05
 */
public abstract class OneIdActionSupport extends ActionSupport {

    private static final long serialVersionUID = 1L;

    /**
     * Returns the current HTTP servlet request from Struts {@link ServletActionContext}.
     *
     * @return HttpServletRequest active request
     */
    protected HttpServletRequest request() {
        return ServletActionContext.getRequest();
    }

    /**
     * Returns the current HTTP servlet response from Struts {@link ServletActionContext}.
     *
     * @return HttpServletResponse active response
     */
    protected HttpServletResponse response() {
        return ServletActionContext.getResponse();
    }

    /**
     * Applies mandatory {@code Cache-Control: no-store}, {@code Pragma: no-cache}, and
     * {@code Referrer-Policy: no-referrer} security headers.
     *
     * @param response HttpServletResponse servlet response
     */
    protected static void applySensitiveHeaders(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
        response.setHeader("Pragma", "no-cache");
        response.setHeader("Referrer-Policy", "no-referrer");
    }

    /**
     * Rejects an unsupported HTTP method with {@code 405 Method Not Allowed} and explicit
     * {@code Allow} header before touching any service or DAO.
     *
     * @param response     HttpServletResponse servlet response
     * @param allowedHeader String {@code Allow} header value (e.g., {@code "POST"})
     * @return String {@link #NONE}
     * @throws IOException if writing error response fails
     */
    protected static String rejectMethod(HttpServletResponse response, String allowedHeader) throws IOException {
        applySensitiveHeaders(response);
        response.setHeader("Allow", allowedHeader);
        response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        return NONE;
    }

    /**
     * Emits the controlled unavailable response ({@code 404} non-ON / {@code 503} ON +
     * {@code Cache-Control: no-store}) without creating a session or querying {@code oneid_*} tables.
     *
     * @param response     HttpServletResponse servlet response
     * @param availability OneIdFeatureAvailability Ontario region evaluator
     * @return String {@link #NONE}
     */
    protected static String sendUnavailable(
            HttpServletResponse response, OneIdFeatureAvailability availability) {
        applySensitiveHeaders(response);
        availability.applyUnavailableHeadersAndStatus(response);
        return NONE;
    }

    /**
     * Emits an explicit {@code 303 See Other} redirect with {@code Cache-Control: no-store} and
     * {@code Referrer-Policy: no-referrer}.
     *
     * @param response HttpServletResponse servlet response
     * @param location String validated target URL or same-origin path
     * @return String {@link #NONE}
     */
    // FindSecBugs UNVALIDATED_REDIRECT: caller supplies either a server-owned pinned broker URL or closed local enum path.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "location is strictly a server-owned pinned broker authorizeUrl or closed server-side OneIdReturnDestination path")
    protected static String redirectSeeOther(HttpServletResponse response, String location) {
        applySensitiveHeaders(response);
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", location);
        return NONE;
    }

    /**
     * Redirects via {@code 303 See Other} to {@code /oneId/status} with a safe code and support ref.
     *
     * @param request    HttpServletRequest current request
     * @param response   HttpServletResponse servlet response
     * @param code       String allowlisted reason/error code
     * @param supportRef String optional audit correlation reference
     * @return String {@link #NONE}
     */
    protected static String redirectToStatus(
            HttpServletRequest request, HttpServletResponse response, String code, String supportRef) {
        StringBuilder url = new StringBuilder(
                OneIdReturnDestination.ONEID_STATUS.resolvePath(request.getContextPath()));
        url.append("?code=").append(URLEncoder.encode(
                code != null && !code.isBlank() ? code : "ONEID_ERROR", StandardCharsets.UTF_8));
        if (supportRef != null && !supportRef.isBlank()) {
            url.append("&ref=").append(URLEncoder.encode(supportRef, StandardCharsets.UTF_8));
        }
        return redirectSeeOther(response, url.toString());
    }

    /**
     * Enforces an authenticated CARLOS privilege check via {@link SecurityInfoManager#hasPrivilege}.
     *
     * @param securityInfoManager SecurityInfoManager security info manager
     * @param request             HttpServletRequest active request
     * @param objectName          String required security object
     * @param privilege           String required privilege level ({@code "r"}, {@code "w"}, etc.)
     * @return LoggedInInfo verified logged-in info
     * @throws SecurityException when session or privilege is missing
     */
    protected static LoggedInInfo requirePrivilege(
            SecurityInfoManager securityInfoManager,
            HttpServletRequest request,
            String objectName,
            String privilege) {
        LoggedInInfo info = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (info == null || securityInfoManager == null
                || !securityInfoManager.hasPrivilege(info, objectName, privilege, null)) {
            throw new SecurityException("missing required sec object (" + objectName + ")");
        }
        return info;
    }

    /**
     * Lazily resolves a Spring bean unless an injected override was supplied for unit testing.
     *
     * @param injected T optional constructor-injected instance
     * @param type     Class&lt;T&gt; Spring bean type
     * @param <T>      bean type
     * @return T resolved bean
     */
    protected static <T> T resolveBean(T injected, Class<T> type) {
        return injected != null ? injected : SpringUtils.getBean(type);
    }

    /**
     * Resolves remote IP safely without trusting untrusted spoofable headers.
     *
     * @param request HttpServletRequest current request
     * @return String remote address
     */
    protected static String resolveClientIp(HttpServletRequest request) {
        String addr = request.getRemoteAddr();
        return addr != null ? addr : "";
    }
}
