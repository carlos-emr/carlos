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
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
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
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * {@code POST /ereferral/convertToReferral}: POST-only clinician mutator converting an Ontario
 * eConsult to a formal eReferral ({@code _con w}).
 *
 * @since 2026-12-21
 */
public class ConvertEConsultToReferral2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient SmartFeatureAvailability availability;
    private final transient EReferralRequestDao requestDao;
    private final transient SmartAuditService auditService;
    private final transient Clock clock;
    private transient SmartPlatformConfigDao configDao;
    private transient EReferralMessageLogDao messageLogDao;
    private transient TransactionTemplate transactionTemplate;

    private String serviceRequestId;

    public ConvertEConsultToReferral2Action(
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
        this.configDao = resolveOptionalBean(SmartPlatformConfigDao.class);
        this.messageLogDao = resolveOptionalBean(EReferralMessageLogDao.class);
        PlatformTransactionManager txManager = resolveOptionalBean(PlatformTransactionManager.class);
        this.transactionTemplate = txManager != null ? new TransactionTemplate(txManager) : null;
    }

    public void setConfigDao(SmartPlatformConfigDao configDao) {
        this.configDao = configDao;
    }

    public void setMessageLogDao(EReferralMessageLogDao messageLogDao) {
        this.messageLogDao = messageLogDao;
    }

    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transactionTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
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

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_con)");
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
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        EReferralRequest entity = foundOpt.get();
        if (entity.getDemographicNo() != null && entity.getDemographicNo() > 0) {
            if (!SmartPrivileges.hasPatientChartAccess(
                    securityInfoManager, loggedInInfo, entity.getDemographicNo())) {
                throw new SecurityException("missing required sec object (_demographic)");
            }
            if (!securityInfoManager.hasPrivilege(
                    loggedInInfo, "_con", SecurityInfoManager.WRITE, String.valueOf(entity.getDemographicNo()))) {
                throw new SecurityException("missing required sec object (_con)");
            }
        }
        if (entity.isRevoked()) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }

        LocalDateTime now = LocalDateTime.now(clock.withZone(ZoneOffset.UTC));
        Boolean converted = convertAndRecordAtomically(entity, loggedInInfo.getLoggedInProviderNo(), now);
        if (!Boolean.TRUE.equals(converted)) {
            // Already a referral, or withdrawn in the meantime, for example by a double click. The page shows which.
            redirectToDetail(request, response, serviceRequestId);
            return NONE;
        }

        if (auditService != null) {
            auditService.record(
                    loggedInInfo.getLoggedInProviderNo(), entity.getDemographicNo(),
                    "ECONSULT_CONVERTED_TO_EREFERRAL", "RMS_SOURCE", null,
                    "SUCCESS", UUID.randomUUID().toString(), null);
        }

        redirectToDetail(request, response, serviceRequestId);
        return NONE;
    }

    private Boolean convertAndRecordAtomically(EReferralRequest entity, String providerNo, LocalDateTime now) {
        if (transactionTemplate != null) {
            return transactionTemplate.execute(status -> convertAndRecord(entity, providerNo, now));
        }
        return convertAndRecord(entity, providerNo, now);
    }

    private Boolean convertAndRecord(EReferralRequest entity, String providerNo, LocalDateTime now) {
        int updated = requestDao.convertToReferralIfActive(serviceRequestId, providerNo, now);
        if (updated == 0) {
            return Boolean.FALSE;
        }
        recordConversion(entity, providerNo, now);
        return Boolean.TRUE;
    }

    /**
     * Keeps an entry for the conversion, and queues it as a notice to the partner when there is an address to send it to.
     * The entry is needed without an address too: the partner's later Tasks still carry the code of an eConsult, and only
     * the entry tells that a clinician here made it a referral.
     */
    private void recordConversion(EReferralRequest entity, String providerNo, LocalDateTime now) {
        if (messageLogDao == null) {
            return;
        }
        boolean queued = configDao != null && configDao.findSingleton()
                .filter(SmartPlatformConfig::isMessageDeliveryConfigured).isPresent();
        EReferralMessageLog staged = new EReferralMessageLog();
        staged.setMessageHeaderId(EReferralMessageLog.CONVERSION_HEADER_PREFIX + UUID.randomUUID());
        staged.setEventCode(EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST.getCode());
        staged.setDirection(EReferralMessageLog.DIRECTION_OUTBOUND);
        staged.setServiceRequestRef(entity.getFhirServiceRequestId());
        staged.setCorrelationId(UUID.randomUUID().toString());
        staged.setOutcome(queued ? EReferralMessageLog.OUTCOME_RETRY_PENDING : EReferralMessageLog.OUTCOME_CANCELLED);
        staged.setRetryCount(0);
        staged.setNextRetryAt(queued ? now : null);
        staged.setDeadLettered(false);
        staged.setErrorCategory(queued ? null : "PARTNER_ENDPOINT_UNCONFIGURED");
        staged.setCreatedAt(now);
        staged.setLastUpdateUser(providerNo);
        staged.setLastUpdateDate(now);
        messageLogDao.persist(staged);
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
