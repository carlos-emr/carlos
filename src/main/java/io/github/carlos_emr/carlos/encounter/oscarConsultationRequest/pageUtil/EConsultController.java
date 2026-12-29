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
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchRequest;
import io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchResult;
import io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchTarget;
import io.github.carlos_emr.carlos.integration.launch.service.ContextualLaunchService;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Clean-room Struts 7 action mapped to {@code /econsult} launching OntarioMD OTNhub eConsult
 * over CARLOS's {@link ContextualLaunchService} (ONE ID + CMS + SMART EHR launch).
 *
 * <p>Enforces {@code _con r} or {@code _ereferral r}, patient-chart {@code _demographic r}, and
 * CAISI program-domain isolation, relies exclusively on CARLOS's modern ONE ID grant enforcement
 * and {@link OneIdReturnDestination#ECONSULT_RESUME} step-up flow (zero reliance on retired
 * legacy {@code "oneid_token"} session attributes), and fails closed with HTTPS allowlist
 * validation.</p>
 *
 * @since 2026-12-21
 */
@PageController
public class EConsultController extends PageSupport {

    private static final long serialVersionUID = 1L;
    private static final String RESULT_STEP_UP = "stepUp";
    private static final String RESULT_CHOOSE_ORGANISATION = "chooseOrganisation";
    private static final String RESULT_CONTINUE = "continueLaunch";
    private static final String RESULT_NOT_LAUNCHED = "notLaunched";
    /** The page's status when the window is back from ONE ID and nothing has been launched yet. */
    private static final String STATUS_CONTINUE = "CONTINUE";

    private final transient SecurityInfoManager securityInfoManager;
    private final transient SmartFeatureAvailability availability;
    private final transient boolean resolveLaunchLazily;
    private transient ContextualLaunchService contextualLaunchService;
    private transient CaseManagementManager caseManagementManager;
    private transient DemographicDao demographicDao;

    @FormField
    private String demographicNo;
    @FormField
    private String encounterId;
    @FormField
    private String serviceRequestId;

    public EConsultController() {
        this.securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
        SmartFeatureAvailability resolvedAvailability = resolveOptionalBean(SmartFeatureAvailability.class);
        this.availability = resolvedAvailability != null ? resolvedAvailability : new SmartFeatureAvailability();
        this.resolveLaunchLazily = true;
        this.caseManagementManager = resolveOptionalBean(CaseManagementManager.class);
        this.demographicDao = resolveOptionalBean(DemographicDao.class);
    }

    public EConsultController(
            SecurityInfoManager securityInfoManager,
            ContextualLaunchService contextualLaunchService) {
        this(securityInfoManager, contextualLaunchService, (SmartFeatureAvailability) null);
    }

    public EConsultController(
            SecurityInfoManager securityInfoManager,
            ContextualLaunchService contextualLaunchService,
            SmartFeatureAvailability availability) {
        this.securityInfoManager = securityInfoManager;
        this.contextualLaunchService = contextualLaunchService;
        this.availability = availability;
        this.resolveLaunchLazily = false;
    }

    /** Injects optional {@link CaseManagementManager} for CAISI program-domain isolation. */
    public EConsultController(
            SecurityInfoManager securityInfoManager,
            ContextualLaunchService contextualLaunchService,
            DemographicDao demographicDao) {
        this(securityInfoManager, contextualLaunchService);
        this.demographicDao = demographicDao;
    }

    @Autowired(required = false)
    public void setCaseManagementManager(CaseManagementManager caseManagementManager) {
        this.caseManagementManager = caseManagementManager;
    }

    public String getDemographicNo() {
        return demographicNo;
    }

    public void setDemographicNo(String demographicNo) {
        this.demographicNo = demographicNo;
    }

    public String getEncounterId() {
        return encounterId;
    }

    public void setEncounterId(String encounterId) {
        this.encounterId = encounterId;
    }

    public String getServiceRequestId() {
        return serviceRequestId;
    }

    public void setServiceRequestId(String serviceRequestId) {
        this.serviceRequestId = serviceRequestId;
    }

    @RequestMapping(path = "/econsult", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "stepUp", view = "/WEB-INF/jsp/launch/econsultResume.jsp")
    @Outcome(name = "chooseOrganisation", view = "/WEB-INF/jsp/launch/econsultResume.jsp")
    @Outcome(name = "continueLaunch", view = "/WEB-INF/jsp/launch/econsultResume.jsp")
    @Outcome(name = "notLaunched", view = "/WEB-INF/jsp/launch/econsultResume.jsp")
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT",
            justification = "Redirects strictly to validated HTTPS OTNhub URL from ContextualLaunchService")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");

        String method = request.getMethod();
        if (!"GET".equals(method) && !"POST".equals(method)) {
            response.setHeader("Allow", "GET, POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || loggedInInfo.getLoggedInProviderNo() == null) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return NONE;
        }
        boolean hasGlobalRead = securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.CON, SecurityInfoManager.READ, null)
                || securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.EREFERRAL, SecurityInfoManager.READ, null);
        if (!hasGlobalRead) {
            throw new SecurityException("missing required sec object (_con/_ereferral)");
        }
        if (availability != null && !availability.isOntarioBillingRegion()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        int parsedDemoNo = parsePositiveInt(demographicNo != null
                ? demographicNo : request.getParameter("demographicNo"));
        if (parsedDemoNo <= 0) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        if (!SmartPrivileges.hasPatientChartAccess(securityInfoManager, loggedInInfo, parsedDemoNo)
                || !SmartPrivileges.hasEReferralReadAccess(securityInfoManager, loggedInInfo, parsedDemoNo)
                || !SmartPrivileges.isInProgramDomain(
                        caseManagementManager, loggedInInfo.getLoggedInProviderNo(), parsedDemoNo)) {
            throw new SecurityException("missing required sec object (_demographic/_con)");
        }

        ContextualLaunchService launchService = resolveContextualLaunchService();
        if (launchService == null) {
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return NONE;
        }

        if ("1".equals(request.getParameter("resumed"))) {
            // The window has been away at ONE ID: say whose eConsult opens before it does. The launch
            // is prepared only when the user goes on. While the page waits, another window can put its
            // own patient into the context service, and a launch prepared earlier would show that one.
            if (!launchService.isEnabled()) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return NONE;
            }
            return showPage(request, response, STATUS_CONTINUE, parsedDemoNo, RESULT_CONTINUE);
        }

        String correlationId = UUID.randomUUID().toString();
        ContextualLaunchRequest launchRequest = new ContextualLaunchRequest(
                ContextualLaunchTarget.OTNHUB_ECONSULT,
                parsedDemoNo,
                encounterId,
                serviceRequestId,
                null,
                correlationId);
        ContextualLaunchResult result = launchService.prepareLaunch(
                request, loggedInInfo, launchRequest);

        switch (result.status()) {
            case READY -> response.sendRedirect(result.launchUrl());
            case STEP_UP_REQUIRED -> {
                OneIdReturnDestination dest = result.returnDestination() != null
                        ? result.returnDestination()
                        : OneIdReturnDestination.ECONSULT_RESUME;
                request.setAttribute("econsultStepUpDestination", dest.name());
                return showPage(request, response, result.status().name(), parsedDemoNo, RESULT_STEP_UP);
            }
            case AUTHORITY_PENDING -> {
                // Not a redirect: the window must note its patient before it leaves.
                return showPage(request, response, result.status().name(), parsedDemoNo, RESULT_CHOOSE_ORGANISATION);
            }
            case DENIED -> response.sendError(HttpServletResponse.SC_FORBIDDEN);
            case DISABLED -> response.sendError(HttpServletResponse.SC_NOT_FOUND);
            default -> {
                if (result.isExplainedToUser()) {
                    // The user must learn why eConsult did not open and what to do (CM08.01, CM08.02).
                    request.setAttribute("econsultErrorCategory", result.errorCategory());
                    request.setAttribute("econsultMissingItems", result.missingItems());
                    return showPage(request, response, result.status().name(), parsedDemoNo, RESULT_NOT_LAUNCHED);
                }
                response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            }
        }
        return NONE;
    }

    /** Prepares the page that names the patient and gives the window what it must note for ONE ID. */
    private String showPage(HttpServletRequest request, HttpServletResponse response,
            String status, int patientNo, String resultName) {
        response.setHeader("X-Frame-Options", "DENY");
        Demographic patient = demographicDao == null ? null : demographicDao.getDemographicById(patientNo);
        request.setAttribute("econsultPatientName", patient == null ? "" : patient.getFormattedName());
        request.setAttribute("econsultDemographicNo", patientNo);
        request.setAttribute("econsultEncounterId", encounterId);
        request.setAttribute("econsultServiceRequestId", serviceRequestId);
        request.setAttribute("econsultResumeLocale", LocaleUtils.resolveBundleLocale(request));
        request.setAttribute("econsultResumeStatus", status);
        return resultName;
    }

    private static int parsePositiveInt(String raw) {
        if (raw == null || raw.isBlank() || !raw.trim().matches("^[0-9]{1,9}$")) {
            return -1;
        }
        try {
            int parsed = Integer.parseInt(raw.trim());
            return parsed > 0 ? parsed : -1;
        } catch (NumberFormatException ignored) {
            return -1;
        }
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
