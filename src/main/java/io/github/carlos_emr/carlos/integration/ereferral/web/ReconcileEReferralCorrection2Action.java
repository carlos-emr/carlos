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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RedirectValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * {@code POST /ereferral/reconcileCorrection}: POST-only clinician mutator marking a pending
 * {@code notify-data-correction} review as reconciled ({@code _con w} or {@code _ereferral w}).
 *
 * @since 2026-12-21
 */
public class ReconcileEReferralCorrection2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient SmartFeatureAvailability availability;
    private final transient EReferralRequestDao requestDao;
    private final transient SmartAuditService auditService;
    private final transient Clock clock;
    private transient EReferralConfigDao configDao;
    private transient EReferralMessageLogDao messageLogDao;
    private transient CaseManagementManager caseManagementManager;
    private transient TransactionTemplate transactionTemplate;

    private String serviceRequestId;

    public ReconcileEReferralCorrection2Action(
            SecurityInfoManager securityInfoManager,
            SmartFeatureAvailability availability,
            EReferralRequestDao requestDao,
            SmartAuditService auditService,
            @Qualifier("smartClock") Clock clock) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.availability = Objects.requireNonNull(availability, "availability");
        this.requestDao = Objects.requireNonNull(requestDao, "requestDao");
        this.auditService = auditService;
        this.clock = clock != null ? clock : Clock.systemUTC();
        this.configDao = resolveOptionalBean(EReferralConfigDao.class);
        this.messageLogDao = resolveOptionalBean(EReferralMessageLogDao.class);
        this.caseManagementManager = resolveOptionalBean(CaseManagementManager.class);
        PlatformTransactionManager txMgr = resolveOptionalBean(PlatformTransactionManager.class);
        this.transactionTemplate = txMgr != null ? new TransactionTemplate(txMgr) : null;
    }

    public void setConfigDao(EReferralConfigDao configDao) {
        this.configDao = configDao;
    }

    public void setMessageLogDao(EReferralMessageLogDao messageLogDao) {
        this.messageLogDao = messageLogDao;
    }

    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transactionTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
    }

    /** Injects optional {@link CaseManagementManager} for CAISI program-domain isolation. */
    @Autowired(required = false)
    public void setCaseManagementManager(CaseManagementManager caseManagementManager) {
        this.caseManagementManager = caseManagementManager;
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

        boolean hasGlobalWrite = securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.CON, SecurityInfoManager.WRITE, null)
                || securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.EREFERRAL, SecurityInfoManager.WRITE, null);
        if (!hasGlobalWrite) {
            throw new SecurityException("missing required sec object (_con/_ereferral)");
        }
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!availability.isOntarioBillingRegion()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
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
                || !SmartPrivileges.hasEReferralWriteAccess(securityInfoManager, loggedInInfo, entity.getDemographicNo())
                || !SmartPrivileges.isInProgramDomain(caseManagementManager, providerNo, entity.getDemographicNo())) {
            throw new SecurityException("missing required sec object (_demographic/_con)");
        }
        if (entity.isRevoked()) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }

        Boolean reconciled = reconcileAtomically(providerNo);
        if (!Boolean.TRUE.equals(reconciled)) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }

        if (auditService != null) {
            auditService.record(
                    providerNo, entity.getDemographicNo(),
                    "EREFERRAL_DATA_CORRECTION_RECONCILED", "RMS_SOURCE", null,
                    "SUCCESS", UUID.randomUUID().toString(), null);
        }

        redirectToDetail(request, response, serviceRequestId);
        return NONE;
    }

    private Boolean reconcileAtomically(String providerNo) {
        if (transactionTemplate != null) {
            return transactionTemplate.execute(status -> reconcileLocked(providerNo));
        }
        return reconcileLocked(providerNo);
    }

    private Boolean reconcileLocked(String providerNo) {
        Optional<EReferralRequest> lockedOpt = requestDao.findByFhirServiceRequestIdForUpdate(serviceRequestId)
                .or(() -> requestDao.findByFhirServiceRequestId(serviceRequestId));
        if (lockedOpt.isEmpty() || lockedOpt.get().isRevoked()) {
            return Boolean.FALSE;
        }
        EReferralRequest entity = lockedOpt.get();
        LocalDateTime now = LocalDateTime.now(clock.withZone(ZoneOffset.UTC));
        int updated = requestDao.reconcileCorrectionIfActive(serviceRequestId, providerNo, now);
        if (updated == 0) {
            return Boolean.FALSE;
        }
        stageOutboundReconcileNotification(entity, providerNo, now);
        return Boolean.TRUE;
    }

    private void stageOutboundReconcileNotification(
            EReferralRequest entity, String providerNo, LocalDateTime now) {
        if (configDao == null || messageLogDao == null) {
            return;
        }
        Optional<EReferralConfig> configOpt = configDao.findSingleton();
        if (configOpt.isEmpty() || !isDirectPartnerConfigured(configOpt.get())) {
            return;
        }
        EReferralMessageLog staged = new EReferralMessageLog();
        staged.setMessageHeaderId("mh-rec-" + UUID.randomUUID());
        staged.setEventCode(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST.getCode());
        staged.setDirection(EReferralMessageLog.DIRECTION_OUTBOUND);
        staged.setServiceRequestRef(entity.getFhirServiceRequestId());
        staged.setCorrelationId(UUID.randomUUID().toString());
        staged.setOutcome(EReferralMessageLog.OUTCOME_RETRY_PENDING);
        staged.setRetryCount(0);
        staged.setNextRetryAt(now);
        staged.setDeadLettered(false);
        staged.setCreatedAt(now);
        staged.setLastUpdateUser(providerNo);
        staged.setLastUpdateDate(now);
        messageLogDao.persist(staged);
    }

    private static boolean isDirectPartnerConfigured(EReferralConfig config) {
        return config.isEnabled()
                && config.isDirectMessagingEnabled()
                && config.getPccgEndpointUrl() != null
                && config.getPccgEndpointUrl().trim().startsWith("https://");
    }

    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT",
            justification = "Same-application context-relative redirect validated by RedirectValidationUtils with URL-encoded regex-validated serviceRequestId")
    private static void redirectToDetail(
            HttpServletRequest request, HttpServletResponse response, String srId) throws IOException {
        String ctx = request.getContextPath() != null ? request.getContextPath() : "";
        String encoded = URLEncoder.encode(srId, StandardCharsets.UTF_8);
        String target = ctx + "/ereferral/viewDetail?serviceRequestId=" + encoded;
        if (!RedirectValidationUtils.isValidRelativeRedirect(target)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", target);
    }

    private static <T> T resolveOptionalBean(Class<T> type) {
        try {
            return SpringUtils.getBean(type);
        } catch (RuntimeException ignored) {
            return null;
        }
    }
}
