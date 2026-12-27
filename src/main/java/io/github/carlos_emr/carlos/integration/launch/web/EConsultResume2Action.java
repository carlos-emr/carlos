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

import io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchRequest;
import io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchResult;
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
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * {@code GET /econsult/resume}: handles {@code OneIdReturnDestination.ECONSULT_RESUME} after ONE ID
 * step-up or reconnect for OntarioMD OTNhub eConsult / eReferral Contextual Launch.
 *
 * <p>Reads only non-PHI session resume metadata (never accepting raw redirect URLs from query
 * parameters), enforces {@code _ereferral r} and GET-only method semantics, and renders
 * {@code /WEB-INF/jsp/launch/econsultResume.jsp} with either the validated HTTPS launch URL or
 * status feedback.</p>
 *
 * @since 2026-12-21
 */
public class EConsultResume2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient SmartFeatureAvailability availability;
    private final transient boolean resolveLaunchLazily;
    private transient ContextualLaunchService contextualLaunchService;

    /** Default Struts/Spring constructor resolving Ontario launch beans lazily only when Ontario is active. */
    public EConsultResume2Action() {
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
    public EConsultResume2Action(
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
    public EConsultResume2Action(
            SecurityInfoManager securityInfoManager,
            ContextualLaunchService contextualLaunchService,
            SmartFeatureAvailability availability) {
        this.securityInfoManager = securityInfoManager;
        this.contextualLaunchService = contextualLaunchService;
        this.availability = availability;
        this.resolveLaunchLazily = false;
    }

    @Override
    public String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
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
        String correlationId = UUID.randomUUID().toString();
        response.setHeader("X-Correlation-ID", correlationId);

        Locale locale = LocaleUtils.resolveBundleLocale(request);
        request.setAttribute("econsultResumeLocale", locale);

        Optional<ContextualLaunchRequest> pendingOpt =
                launchService.readPendingResumeRequest(request, correlationId);
        if (pendingOpt.isPresent()) {
            ContextualLaunchResult result =
                    launchService.prepareLaunch(request, loggedInInfo, pendingOpt.get());
            request.setAttribute("econsultResumeStatus", result.status().name());
            if (result.status() == ContextualLaunchResult.Status.READY) {
                request.setAttribute("econsultLaunchUrl", result.launchUrl());
            } else if (result.status() == ContextualLaunchResult.Status.STEP_UP_REQUIRED) {
                String destName = result.returnDestination() != null
                        ? result.returnDestination().name()
                        : "ECONSULT_RESUME";
                request.setAttribute("econsultStepUpDestination", destName);
                request.setAttribute("econsultErrorCategory", result.errorCategory());
            } else {
                request.setAttribute("econsultErrorCategory", result.errorCategory());
            }
        } else {
            request.setAttribute("econsultResumeStatus", "CONNECTED");
        }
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
