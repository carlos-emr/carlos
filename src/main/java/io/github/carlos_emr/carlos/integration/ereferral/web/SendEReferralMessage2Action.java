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
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralActorRole;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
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
 * {@code POST /ereferral/sendMessage}: POST-only clinician mutator recording and staging an
 * outbound eReferral/eConsult clarification {@code Communication} ({@code _con w} or
 * {@code _ereferral w}).
 *
 * @since 2026-12-21
 */
public class SendEReferralMessage2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient SmartFeatureAvailability availability;
    private final transient EReferralConfigDao configDao;
    private final transient EReferralRequestDao requestDao;
    private final transient EReferralCommunicationDao communicationDao;
    private final transient EReferralMessageLogDao messageLogDao;
    private final transient Clock clock;
    private transient TransactionTemplate transactionTemplate;
    private transient CaseManagementManager caseManagementManager;

    private String serviceRequestId;
    private String messageText;

    public SendEReferralMessage2Action(
            SecurityInfoManager securityInfoManager,
            SmartFeatureAvailability availability,
            EReferralConfigDao configDao,
            EReferralRequestDao requestDao,
            EReferralCommunicationDao communicationDao,
            EReferralMessageLogDao messageLogDao,
            @Qualifier("smartClock") Clock clock) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.availability = Objects.requireNonNull(availability, "availability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.requestDao = Objects.requireNonNull(requestDao, "requestDao");
        this.communicationDao = Objects.requireNonNull(communicationDao, "communicationDao");
        this.messageLogDao = Objects.requireNonNull(messageLogDao, "messageLogDao");
        this.clock = clock != null ? clock : Clock.systemUTC();
        PlatformTransactionManager txMgr = resolveOptionalBean(PlatformTransactionManager.class);
        this.transactionTemplate = txMgr != null ? new TransactionTemplate(txMgr) : null;
        this.caseManagementManager = resolveOptionalBean(CaseManagementManager.class);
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

    @StrutsParameter
    public void setMessageText(String messageText) {
        this.messageText = messageText;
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
        if (serviceRequestId == null || !serviceRequestId.matches("^[A-Za-z0-9._-]{1,128}$")
                || messageText == null || messageText.isBlank() || messageText.length() > 8192) {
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
        if (isNonMessageable(entity)) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }

        Boolean persisted = persistMessageAtomically(providerNo);
        if (!Boolean.TRUE.equals(persisted)) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }

        redirectToDetail(request, response, serviceRequestId);
        return NONE;
    }

    private static boolean isNonMessageable(EReferralRequest entity) {
        if (entity == null || entity.isRevoked()) {
            return true;
        }
        String status = entity.getStatus();
        return status != null
                && (com.google.common.base.Ascii.equalsIgnoreCase(EReferralRequest.STATUS_REVOKED, status)
                        || com.google.common.base.Ascii.equalsIgnoreCase("entered-in-error", status));
    }

    private Boolean persistMessageAtomically(String providerNo) {
        if (transactionTemplate != null) {
            return transactionTemplate.execute(status -> persistLockedMessage(providerNo));
        }
        return persistLockedMessage(providerNo);
    }

    private Boolean persistLockedMessage(String providerNo) {
        Optional<EReferralRequest> lockedOpt = requestDao.findByFhirServiceRequestIdForUpdate(serviceRequestId);
        if (lockedOpt.isEmpty()) {
            lockedOpt = requestDao.findByFhirServiceRequestId(serviceRequestId);
        }
        if (lockedOpt.isEmpty() || isNonMessageable(lockedOpt.get())) {
            return Boolean.FALSE;
        }
        EReferralRequest entity = lockedOpt.get();
        boolean isRmsTarget = EReferralActorRole.RMS_TARGET.getWireCode().equals(entity.getActorRole());
        LocalDateTime now = LocalDateTime.now(clock.withZone(ZoneOffset.UTC));
        String fhirCommId = "comm-" + UUID.randomUUID();
        EReferralCommunication comm = new EReferralCommunication();
        comm.setFhirCommunicationId(fhirCommId);
        comm.setEreferralRequestId(entity.getId());
        comm.setDirection(EReferralMessageLog.DIRECTION_OUTBOUND);
        comm.setSenderRole(isRmsTarget ? "PROVIDER" : "REQUESTER");
        comm.setSentAt(now);
        comm.setPayloadRedacted(false);
        comm.setMessageText(messageText.trim());
        comm.setLastUpdateUser(providerNo);
        comm.setLastUpdateDate(now);
        communicationDao.persist(comm);

        Optional<EReferralConfig> configOpt = configDao.findSingleton();
        if (configOpt.isPresent() && isOutboundDeliveryConfigured(configOpt.get())) {
            EReferralEventCode eventCode = isRmsTarget
                    ? EReferralEventCode.SEND_COMMUNICATION_FROM_PROVIDER
                    : EReferralEventCode.SEND_COMMUNICATION_FROM_REQUESTER;
            EReferralMessageLog staged = new EReferralMessageLog();
            staged.setMessageHeaderId("mh-" + fhirCommId);
            staged.setEventCode(eventCode.getCode());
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
        return Boolean.TRUE;
    }

    private static boolean isOutboundDeliveryConfigured(EReferralConfig config) {
        return config.isEnabled()
                && config.isDirectMessagingEnabled()
                && config.getPccgEndpointUrl() != null
                && !config.getPccgEndpointUrl().isBlank();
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
