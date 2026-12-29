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
package io.github.carlos_emr.carlos.integration.ereferral.service;

import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.transaction.annotation.Transactional;

/**
 * Commits each clinician workflow transition together with its optional partner notification
 * and success audit. The conditional update is authoritative if a concurrent request has
 * changed the referral since the controller checked chart access.
 */
public class EReferralWorkflowService {

    private final EReferralRequestDao requestDao;
    private final EReferralConfigDao configDao;
    private final EReferralMessageLogDao messageLogDao;
    private final SmartAuditService auditService;
    private final Clock clock;

    public EReferralWorkflowService(
            EReferralRequestDao requestDao,
            EReferralConfigDao configDao,
            EReferralMessageLogDao messageLogDao,
            SmartAuditService auditService,
            Clock clock) {
        this.requestDao = Objects.requireNonNull(requestDao, "requestDao");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.messageLogDao = Objects.requireNonNull(messageLogDao, "messageLogDao");
        this.auditService = Objects.requireNonNull(auditService, "auditService");
        this.clock = Objects.requireNonNull(clock, "clock").withZone(ZoneOffset.UTC);
    }

    /** Returns false when the request is no longer a convertible eConsult. */
    @Transactional
    public boolean convertToReferral(EReferralRequest request, String providerNo) {
        Optional<EReferralRequest> locked = lockAuthorizedRequest(request);
        if (locked.isEmpty()) {
            return false;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (requestDao.convertToReferralIfActive(request.getFhirServiceRequestId(), providerNo, now) == 0) {
            return false;
        }
        notifyAndAudit(locked.get(), providerNo, now, "mh-conv-", EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST,
                "ECONSULT_CONVERTED_TO_EREFERRAL");
        return true;
    }

    /** One source for the partner reference on the page and the version checked on submit. */
    public record CorrectionReview(String messageId, String version) {}

    public static Optional<CorrectionReview> pendingReview(EReferralRequest request) {
        if (request.isRevoked() || !request.awaitsCorrection()) {
            return Optional.empty();
        }
        return EReferralDirectMessagingService.correctionHeaderId(request)
                .map(id -> new CorrectionReview(id, DigestUtils.sha256Hex(request.getPayloadJson())));
    }

    /** Compare the submitted version with the locked row, including changes after the controller's read. */
    @Transactional
    public boolean reconcileCorrection(EReferralRequest request, String providerNo, String reviewedVersion) {
        Optional<EReferralRequest> locked = lockAuthorizedRequest(request);
        if (reviewedVersion == null || locked.flatMap(EReferralWorkflowService::pendingReview)
                .map(CorrectionReview::version).filter(reviewedVersion::equals).isEmpty()) {
            return false;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (requestDao.reconcileCorrectionIfActive(request.getFhirServiceRequestId(), providerNo, now) == 0) {
            return false;
        }
        // A replacement accepted by the old Ontario handler may still have its predecessor
        // queued. Retire it under the same lock, even when direct delivery is now disabled.
        messageLogDao.cancelSupersededReconciliations(locked.get().getFhirServiceRequestId(), providerNo, now);
        notifyAndAudit(locked.get(), providerNo, now, EReferralMessageLog.RECONCILIATION_HEADER_PREFIX,
                EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST,
                "EREFERRAL_DATA_CORRECTION_RECONCILED");
        return true;
    }

    /** A concurrent change must not move the transition to a different chart or referral. */
    private Optional<EReferralRequest> lockAuthorizedRequest(EReferralRequest request) {
        return requestDao.findByFhirServiceRequestIdForUpdate(request.getFhirServiceRequestId())
                .filter(current -> !current.isRevoked()
                        && Objects.equals(current.getId(), request.getId())
                        && Objects.equals(current.getDemographicNo(), request.getDemographicNo()));
    }

    private void notifyAndAudit(
            EReferralRequest request, String providerNo, LocalDateTime now, String headerPrefix,
            EReferralEventCode event, String operation) {
        String correlationId = UUID.randomUUID().toString();
        Optional<String> endpoint = configDao.findSingleton().flatMap(EReferralConfig::directPartnerEndpoint);
        boolean deliver = endpoint.isPresent();
        // A local conversion is part of the referral history even without an outbound endpoint.
        if (deliver || EReferralMessageLog.CONVERSION_HEADER_PREFIX.equals(headerPrefix)) {
            EReferralMessageLog staged = new EReferralMessageLog();
            staged.setMessageHeaderId(headerPrefix + UUID.randomUUID());
            staged.setEventCode(event.getCode());
            staged.setDirection(EReferralMessageLog.DIRECTION_OUTBOUND);
            staged.setServiceRequestRef(request.getFhirServiceRequestId());
            staged.setCorrelationId(correlationId);
            endpoint.ifPresent(staged::setPartnerAddress);
            staged.setOutcome(deliver ? EReferralMessageLog.OUTCOME_RETRY_PENDING
                    : EReferralMessageLog.OUTCOME_CANCELLED);
            staged.setRetryCount(0);
            staged.setNextRetryAt(deliver ? now : null);
            staged.setDeadLettered(false);
            staged.setCreatedAt(now);
            staged.setLastUpdateUser(providerNo);
            staged.setLastUpdateDate(now);
            messageLogDao.persist(staged);
        }
        auditService.recordSuccess(providerNo, request.getDemographicNo(), operation, "RMS_SOURCE",
                null, correlationId, null);
    }
}
