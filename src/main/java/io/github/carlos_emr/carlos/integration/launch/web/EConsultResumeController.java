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
package io.github.carlos_emr.carlos.integration.launch.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.integration.launch.service.ContextualLaunchService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * {@code GET /econsult/resume}: handles {@code OneIdReturnDestination.ECONSULT_RESUME} after ONE ID
 * step-up or reconnect for OntarioMD OTNhub eConsult / eReferral Contextual Launch.
 *
 * <p>Launches nothing itself. A clinician can have eConsult open for several patients in several
 * windows of one session, and only the window knows which of them it left with. The page's script
 * ({@code econsult-resume.js}) reads the note the window kept and sends it back to {@code /econsult}
 * for that patient, where the access check runs. Enforces {@code _ereferral r} or {@code _con r} and
 * GET-only method semantics.</p>
 *
 * @since 2026-12-21
 */
public class EConsultResumeController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient SmartFeatureAvailability availability;
    private final transient boolean resolveLaunchLazily;
    private transient ContextualLaunchService contextualLaunchService;

    /** Default Struts/Spring constructor resolving Ontario launch beans lazily only when Ontario is active. */
    public EConsultResumeController() {
        this.securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
        SmartFeatureAvailability resolvedAvailability = resolveOptionalBean(SmartFeatureAvailability.class);
        this.availability = resolvedAvailability != null ? resolvedAvailability : new SmartFeatureAvailability();
        this.resolveLaunchLazily = true;
    }

    /**
     * Injectable constructor for Spring XML wiring and unit testing.
     *
     * @param securityInfoManager     SecurityInfoManager RBAC privilege evaluator
     * @param contextualLaunchService ContextualLaunchService OntarioMD contextual launch coordinator
     */
    public EConsultResumeController(
            SecurityInfoManager securityInfoManager,
            ContextualLaunchService contextualLaunchService) {
        this(securityInfoManager, contextualLaunchService, null);
    }

    /**
     * Injectable constructor allowing explicit billing-region isolation testing.
     *
     * @param securityInfoManager     SecurityInfoManager RBAC privilege evaluator
     * @param contextualLaunchService ContextualLaunchService OntarioMD contextual launch coordinator
     * @param availability            SmartFeatureAvailability optional billing-region availability guard
     */
    public EConsultResumeController(
            SecurityInfoManager securityInfoManager,
            ContextualLaunchService contextualLaunchService,
            SmartFeatureAvailability availability) {
        this.securityInfoManager = securityInfoManager;
        this.contextualLaunchService = contextualLaunchService;
        this.availability = availability;
        this.resolveLaunchLazily = false;
    }

    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (loggedInInfo == null
                || (!securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.EREFERRAL, "r", null)
                        && !securityInfoManager.hasPrivilege(loggedInInfo, "_con", "r", null))) {
            throw new SecurityException("missing required sec object (" + SmartPrivileges.EREFERRAL + " or _con)");
        }
        if (!"GET".equals(request.getMethod())) {
            response.setHeader("Allow", "GET");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (availability != null && !availability.isOntarioBillingRegion()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        ContextualLaunchService launchService = resolveContextualLaunchService();
        if (launchService == null || !launchService.isEnabled()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setHeader("X-Frame-Options", "DENY");

        request.setAttribute("econsultResumeLocale", LocaleUtils.resolveBundleLocale(request));
        request.setAttribute("econsultResumeStatus", "CONNECTED");
        return SUCCESS;
    }

    private ContextualLaunchService resolveContextualLaunchService() {
        if (contextualLaunchService == null && resolveLaunchLazily) {
            contextualLaunchService = resolveOptionalBean(ContextualLaunchService.class);
        }
        return contextualLaunchService;
    }

    private static <T> T resolveOptionalBean(Class<T> type) {
        try {
            return SpringUtils.getBean(type);
        } catch (RuntimeException ignored) {
            return null;
        }
    }
}
