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
package io.github.carlos_emr.carlos.integration.ereferral.web;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralWorkflowService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * {@code GET /ereferral/viewDetail}: read-only clinician view showing referral details, SDC
 * {@code QuestionnaireResponse} records, communication thread, and consolidated PDF print link
 * ({@code _con r} or {@code _ereferral r} + #3903 patient chart {@code _demographic r} + CAISI).
 *
 * @since 2026-12-21
 */
public class ViewEReferralDetail2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient SmartFeatureAvailability availability;
    private final transient EReferralRequestDao requestDao;
    private final transient EReferralConfigDao configDao;
    private final transient EReferralCommunicationDao communicationDao;
    private final transient EReferralQuestionnaireResponseDao qrDao;
    private transient CaseManagementManager caseManagementManager;

    private String serviceRequestId;

    public ViewEReferralDetail2Action() {
        this(
                SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(SmartFeatureAvailability.class),
                SpringUtils.getBean(EReferralRequestDao.class),
                SpringUtils.getBean(EReferralCommunicationDao.class),
                SpringUtils.getBean(EReferralQuestionnaireResponseDao.class),
                SpringUtils.getBean(EReferralConfigDao.class));
        this.caseManagementManager = resolveOptionalBean(CaseManagementManager.class);
    }

    public ViewEReferralDetail2Action(
            SecurityInfoManager securityInfoManager,
            SmartFeatureAvailability availability,
            EReferralRequestDao requestDao,
            EReferralCommunicationDao communicationDao,
            EReferralQuestionnaireResponseDao qrDao,
            EReferralConfigDao configDao) {
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.availability = Objects.requireNonNull(availability, "availability");
        this.requestDao = Objects.requireNonNull(requestDao, "requestDao");
        this.communicationDao = Objects.requireNonNull(communicationDao, "communicationDao");
        this.qrDao = Objects.requireNonNull(qrDao, "qrDao");
    }

    /** Injects optional {@link CaseManagementManager} for CAISI program-domain isolation. */
    @Autowired(required = false)
    public void setCaseManagementManager(CaseManagementManager caseManagementManager) {
        this.caseManagementManager = caseManagementManager;
    }

    public String getServiceRequestId() {
        return serviceRequestId;
    }

    @StrutsParameter
    public void setServiceRequestId(String serviceRequestId) {
        this.serviceRequestId = serviceRequestId;
    }

    @Override
    public String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        boolean hasGlobalRead = securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.CON, SecurityInfoManager.READ, null)
                || securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.EREFERRAL, SecurityInfoManager.READ, null);
        if (!hasGlobalRead) {
            throw new SecurityException("missing required sec object (_con/_ereferral)");
        }
        if (!availability.isOntarioBillingRegion()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        if (!"GET".equals(request.getMethod())) {
            response.setHeader("Allow", "GET");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (serviceRequestId == null || !serviceRequestId.matches("^[A-Za-z0-9._-]{1,128}$")) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        Optional<EReferralRequest> foundOpt = requestDao.findByFhirServiceRequestId(serviceRequestId);
        if (foundOpt.isEmpty()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        EReferralRequest entity = foundOpt.get();
        String providerNo = loggedInInfo != null ? loggedInInfo.getLoggedInProviderNo() : null;
        if (!SmartPrivileges.hasPatientChartAccess(securityInfoManager, loggedInInfo, entity.getDemographicNo())
                || !SmartPrivileges.hasEReferralReadAccess(securityInfoManager, loggedInInfo, entity.getDemographicNo())
                || !SmartPrivileges.isInProgramDomain(caseManagementManager, providerNo, entity.getDemographicNo())) {
            throw new SecurityException("missing required sec object (_demographic/_con)");
        }

        List<EReferralCommunication> comms = entity.isRevoked()
                ? List.of() : communicationDao.findByEReferralRequestId(entity.getId());
        List<EReferralQuestionnaireResponse> qrs = entity.isRevoked()
                ? List.of() : qrDao.findByEReferralRequestId(entity.getId());

        request.setAttribute("ereferralLocale", LocaleUtils.resolveBundleLocale(request));
        request.setAttribute("ereferralRequest", entity);
        request.setAttribute("ereferralCommunications", comms);
        request.setAttribute("ereferralQuestionnaires", qrs);
        String demoStr = String.valueOf(entity.getDemographicNo());
        boolean canWrite = (securityInfoManager.hasPrivilegeReadOnly(
                        loggedInInfo, SmartPrivileges.CON, SecurityInfoManager.WRITE, null)
                    || securityInfoManager.hasPrivilegeReadOnly(
                        loggedInInfo, SmartPrivileges.EREFERRAL, SecurityInfoManager.WRITE, null))
                && (securityInfoManager.hasPrivilegeReadOnly(
                        loggedInInfo, SmartPrivileges.CON, SecurityInfoManager.WRITE, demoStr)
                    || securityInfoManager.hasPrivilegeReadOnly(
                        loggedInInfo, SmartPrivileges.EREFERRAL, SecurityInfoManager.WRITE, demoStr));
        request.setAttribute("ereferralCanWrite", Boolean.valueOf(canWrite));
        request.setAttribute("ereferralCanSend", canWrite && entity.allowsMessaging()
                && configDao.findSingleton().flatMap(EReferralConfig::directPartnerEndpoint).isPresent());
        boolean canTransition = canWrite && !entity.isRevoked() && entity.getStatus() != null;
        request.setAttribute("ereferralCanConvert", canTransition
                && EReferralRequest.WORKFLOW_ECONSULT.equals(entity.getWorkflowKind())
                && !EReferralRequest.isTerminalStatus(entity.getStatus()));
        var review = canTransition ? EReferralWorkflowService.pendingReview(entity).orElse(null) : null;
        request.setAttribute("ereferralCanReconcile", review != null);
        request.setAttribute("ereferralCorrectionMessageId", review != null ? review.messageId() : null);
        request.setAttribute("ereferralCorrectionVersion", review != null ? review.version() : null);
        return SUCCESS;
    }

    private static <T> T resolveOptionalBean(Class<T> type) {
        try {
            return SpringUtils.getBean(type);
        } catch (RuntimeException ignored) {
            return null;
        }
    }
}
