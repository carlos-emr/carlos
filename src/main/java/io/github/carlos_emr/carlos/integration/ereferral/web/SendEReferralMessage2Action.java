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

import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralActorRole;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Qualifier;

/**
 * {@code POST /ereferral/sendMessage}: POST-only clinician mutator recording and staging an
 * outbound eReferral/eConsult clarification {@code Communication} ({@code _con w}).
 *
 * @since 2026-12-21
 */
public class SendEReferralMessage2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient SmartFeatureAvailability availability;
    private final transient SmartPlatformConfigDao configDao;
    private final transient EReferralRequestDao requestDao;
    private final transient EReferralCommunicationDao communicationDao;
    private final transient EReferralMessageLogDao messageLogDao;
    private final transient Clock clock;

    private String serviceRequestId;
    private String messageText;

    public SendEReferralMessage2Action(
            SecurityInfoManager securityInfoManager,
            SmartFeatureAvailability availability,
            SmartPlatformConfigDao configDao,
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
    }

    public void setServiceRequestId(String serviceRequestId) {
        this.serviceRequestId = serviceRequestId;
    }

    public void setMessageText(String messageText) {
        this.messageText = messageText;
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
        if (serviceRequestId == null || !serviceRequestId.matches("^[A-Za-z0-9._-]{1,128}$")
                || messageText == null || messageText.isBlank() || messageText.length() > 8192) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        Optional<EReferralRequest> foundOpt = requestDao.findByFhirServiceRequestId(serviceRequestId);
        if (foundOpt.isEmpty() || foundOpt.get().isRevoked()) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        EReferralRequest entity = foundOpt.get();
        if (entity.getDemographicNo() != null && entity.getDemographicNo() > 0
                && !securityInfoManager.hasPrivilege(
                        loggedInInfo, "_demographic", "r", String.valueOf(entity.getDemographicNo()))) {
            throw new SecurityException("missing required sec object (_demographic)");
        }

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
        comm.setLastUpdateUser(loggedInInfo.getLoggedInProviderNo());
        comm.setLastUpdateDate(now);
        communicationDao.persist(comm);

        Optional<SmartPlatformConfig> configOpt = configDao.findSingleton();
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
            staged.setLastUpdateUser(loggedInInfo.getLoggedInProviderNo());
            staged.setLastUpdateDate(now);
            messageLogDao.persist(staged);
        }

        String ctx = request.getContextPath() != null ? request.getContextPath() : "";
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", ctx + "/ereferral/viewDetail?serviceRequestId=" + serviceRequestId);
        return NONE;
    }

    private static boolean isOutboundDeliveryConfigured(SmartPlatformConfig config) {
        if (!config.isEnabled() || !config.isDirectMessagingEnabled()) {
            return false;
        }
        boolean hasPccg = config.getPccgEndpointUrl() != null && !config.getPccgEndpointUrl().isBlank();
        boolean hasPartner = config.getAllowedPartnerOrigins() != null
                && !config.getAllowedPartnerOrigins().isBlank();
        return hasPccg || hasPartner;
    }
}
