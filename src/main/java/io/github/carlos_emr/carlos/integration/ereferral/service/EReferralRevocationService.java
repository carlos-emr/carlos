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

import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralActorRole;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.transaction.annotation.Transactional;

/**
 * Mandatory Ontario eReferral–eConsult Revocation PHI-Removal service.
 *
 * <p>When a verified {@code revoke-service-request} message is processed (or a local draft/outbound
 * referral is revoked), this service atomically erases all PHI-bearing fields across:</p>
 * <ul>
 *   <li>{@code ereferral_request.payload_json} (set to {@code null})</li>
 *   <li>{@code ereferral_communication.message_text} (set to {@code null}, {@code payload_redacted = true})</li>
 *   <li>{@code ereferral_questionnaire_response.response_json} and {@code narrative_html} (set to {@code null})</li>
 *   <li>Any staged revocation-scoped attachment blobs via an optional cleanup hook</li>
 *   <li>Pending outbound retry queue rows for the revoked referral and any linked {@link ConsultationRequest}</li>
 * </ul>
 *
 * <p>Strictly non-PHI tombstone metadata ({@code fhirServiceRequestId}, {@code status = REVOKED},
 * {@code taskStatus = cancelled}, {@code revoked = true}, {@code revokedAt}, correlation audit row)
 * is retained for PHIPA accountability and idempotent re-delivery handling.</p>
 *
 * @since 2026-12-21
 */
public class EReferralRevocationService {

    /** Summary of the atomic PHI-erasure operation (strictly zero PHI). */
    public record RevocationReceipt(
            String fhirServiceRequestId,
            boolean found,
            int communicationsErased,
            int questionnaireResponsesErased,
            LocalDateTime revokedAt) {
    }

    private final EReferralRequestDao requestDao;
    private final EReferralCommunicationDao communicationDao;
    private final EReferralQuestionnaireResponseDao questionnaireResponseDao;
    private final SmartAuditService auditService;
    private final Clock clock;
    private EReferralMessageLogDao messageLogDao;
    private ConsultationRequestDao consultationRequestDao;
    private Consumer<Long> stagedAttachmentPurger = ignored -> { };

    public EReferralRevocationService(
            EReferralRequestDao requestDao,
            EReferralCommunicationDao communicationDao,
            EReferralQuestionnaireResponseDao questionnaireResponseDao,
            SmartAuditService auditService,
            Clock clock) {
        this.requestDao = Objects.requireNonNull(requestDao, "requestDao");
        this.communicationDao = Objects.requireNonNull(communicationDao, "communicationDao");
        this.questionnaireResponseDao = Objects.requireNonNull(
                questionnaireResponseDao, "questionnaireResponseDao");
        this.auditService = auditService;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /**
     * Registers an optional hook to purge staged revocation-scoped attachment blobs for a request id.
     *
     * @param stagedAttachmentPurger Consumer&lt;Long&gt; cleanup hook receiving {@code ereferral_request.id}
     */
    public void setStagedAttachmentPurger(Consumer<Long> stagedAttachmentPurger) {
        this.stagedAttachmentPurger = stagedAttachmentPurger != null ? stagedAttachmentPurger : ignored -> { };
    }

    /** Injects {@link EReferralMessageLogDao} to cancel pending retries and stage outbound revocations. */
    public void setMessageLogDao(EReferralMessageLogDao messageLogDao) {
        this.messageLogDao = messageLogDao;
    }

    /** Injects {@link ConsultationRequestDao} to cancel linked CARLOS consultation requests on revocation. */
    public void setConsultationRequestDao(ConsultationRequestDao consultationRequestDao) {
        this.consultationRequestDao = consultationRequestDao;
    }

    /**
     * Atomically revokes an eReferral/eConsult by its FHIR {@code ServiceRequest.id} and erases
     * every stored PHI field across request, communication, and questionnaire response rows.
     *
     * @param fhirServiceRequestId String canonical FHIR ServiceRequest id
     * @param actorUser            String CARLOS provider/system actor identifier
     * @param clientId             String optional SMART client id
     * @param correlationId        String non-PHI audit correlation id
     * @return RevocationReceipt non-PHI summary of erased rows
     */
    @Transactional
    public RevocationReceipt revokeAndErasePhi(
            String fhirServiceRequestId,
            String actorUser,
            String clientId,
            String correlationId) {
        return revokeAndErasePhiInternal(fhirServiceRequestId, actorUser, clientId, correlationId, false);
    }

    /**
     * Atomically revokes a locally initiated eReferral/eConsult, cancels pending outbound retries
     * and linked consultation requests, and optionally enqueues an outbound
     * {@code revoke-service-request} message for partner delivery.
     */
    @Transactional
    public RevocationReceipt revokeAndErasePhi(
            String fhirServiceRequestId,
            String actorUser,
            String clientId,
            String correlationId,
            boolean enqueueOutboundRevocation) {
        return revokeAndErasePhiInternal(
                fhirServiceRequestId, actorUser, clientId, correlationId, enqueueOutboundRevocation);
    }

    private RevocationReceipt revokeAndErasePhiInternal(
            String fhirServiceRequestId,
            String actorUser,
            String clientId,
            String correlationId,
            boolean enqueueOutboundRevocation) {
        LocalDateTime now = LocalDateTime.now(clock.withZone(ZoneOffset.UTC));
        Optional<EReferralRequest> foundOpt = requestDao.findByFhirServiceRequestIdForUpdate(fhirServiceRequestId);
        if (foundOpt.isEmpty()) {
            recordAudit(actorUser, null, clientId, "NOT_FOUND", correlationId, "SERVICE_REQUEST_NOT_FOUND");
            return new RevocationReceipt(fhirServiceRequestId, false, 0, 0, now);
        }

        EReferralRequest req = foundOpt.get();
        req.setReconciliationHcn(null);
        if (req.isRevoked()) {
            // Repair late writes from earlier deployments without resending a revocation.
            int communications = communicationDao.eraseMessageTextByRequestId(req.getId(), now, actorUser);
            int responses = questionnaireResponseDao.erasePhiByRequestId(req.getId(), now, actorUser);
            if (messageLogDao != null) {
                messageLogDao.cancelPendingByServiceRequestRef(fhirServiceRequestId, actorUser, now);
            }
            if (req.getId() != null) {
                stagedAttachmentPurger.accept(req.getId());
            }
            recordAudit(actorUser, req.getDemographicNo(), clientId, "ALREADY_REVOKED", correlationId, null);
            return new RevocationReceipt(
                    fhirServiceRequestId,
                    true,
                    communications,
                    responses,
                    req.getRevokedAt() != null ? req.getRevokedAt() : now);
        }
        Long reqId = req.getId();

        // Erase entity fields directly AND issue bulk DAO erasure so both in-memory/detached and DB states clear.
        req.setPayloadJson(null);
        req.setRevoked(true);
        req.setInPersonVisitRequired(false);
        req.setRevokedAt(now);
        req.setStatus(EReferralRequest.STATUS_REVOKED);
        req.setTaskStatus("cancelled");
        req.setLastUpdateUser(actorUser);
        req.setLastUpdateDate(now);
        requestDao.merge(req);
        requestDao.erasePayloadOnRevocation(reqId, now, actorUser);

        List<EReferralCommunication> comms = communicationDao.findByEReferralRequestId(reqId);
        int erasedComms = 0;
        if (comms != null) {
            for (EReferralCommunication comm : comms) {
                comm.setMessageText(null);
                comm.setPayloadRedacted(true);
                comm.setLastUpdateUser(actorUser);
                comm.setLastUpdateDate(now);
                communicationDao.merge(comm);
                erasedComms++;
            }
        }
        int bulkComms = communicationDao.eraseMessageTextByRequestId(reqId, now, actorUser);

        List<EReferralQuestionnaireResponse> qrs = questionnaireResponseDao.findByEReferralRequestId(reqId);
        int erasedQrs = 0;
        if (qrs != null) {
            for (EReferralQuestionnaireResponse qr : qrs) {
                qr.setResponseJson(null);
                qr.setNarrativeHtml(null);
                qr.setStatus("entered-in-error");
                qr.setLastUpdateUser(actorUser);
                qr.setLastUpdateDate(now);
                questionnaireResponseDao.merge(qr);
                erasedQrs++;
            }
        }
        int bulkQrs = questionnaireResponseDao.erasePhiByRequestId(reqId, now, actorUser);

        if (messageLogDao != null) {
            messageLogDao.cancelPendingByServiceRequestRef(fhirServiceRequestId, actorUser, now);
            if (enqueueOutboundRevocation) {
                EReferralMessageLog outboundRevoke = new EReferralMessageLog();
                outboundRevoke.setMessageHeaderId("mh-rev-" + UUID.randomUUID());
                outboundRevoke.setEventCode(EReferralEventCode.REVOKE_SERVICE_REQUEST.getCode());
                outboundRevoke.setDirection(EReferralMessageLog.DIRECTION_OUTBOUND);
                outboundRevoke.setServiceRequestRef(fhirServiceRequestId);
                outboundRevoke.setCorrelationId(
                        correlationId != null && !correlationId.isBlank() ? correlationId : UUID.randomUUID().toString());
                outboundRevoke.setOutcome(EReferralMessageLog.OUTCOME_RETRY_PENDING);
                outboundRevoke.setRetryCount(0);
                outboundRevoke.setNextRetryAt(now);
                outboundRevoke.setDeadLettered(false);
                outboundRevoke.setCreatedAt(now);
                outboundRevoke.setLastUpdateUser(actorUser);
                outboundRevoke.setLastUpdateDate(now);
                messageLogDao.persist(outboundRevoke);
            }
        }

        if (consultationRequestDao != null && req.getConsultationRequestId() != null) {
            ConsultationRequest consult = consultationRequestDao.find(req.getConsultationRequestId());
            if (consult != null) {
                consult.setStatus("4");
                consult.setStatusText("Cancelled (eReferral revoked)");
                consult.setLastUpdateDate(Date.from(now.toInstant(ZoneOffset.UTC)));
                consultationRequestDao.merge(consult);
            }
        }

        if (reqId != null) {
            stagedAttachmentPurger.accept(reqId);
        }

        recordAudit(actorUser, req.getDemographicNo(), clientId, "REVOKED_PHI_ERASED", correlationId, null);
        return new RevocationReceipt(
                fhirServiceRequestId,
                true,
                Math.max(erasedComms, bulkComms),
                Math.max(erasedQrs, bulkQrs),
                now);
    }

    private void recordAudit(
            String providerNo,
            Integer demographicNo,
            String clientId,
            String outcome,
            String correlationId,
            String errorCategory) {
        if (auditService != null) {
            auditService.recordInTransaction(
                    providerNo,
                    demographicNo,
                    "EREFERRAL_REVOKE_PHI_ERASURE",
                    EReferralActorRole.RMS_TARGET.getWireCode(),
                    clientId,
                    outcome,
                    correlationId,
                    errorCategory);
        }
    }
}
