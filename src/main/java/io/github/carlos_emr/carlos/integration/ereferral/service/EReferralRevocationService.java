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
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.transaction.annotation.Transactional;

/**
 * Mandatory Ontario eReferral–eConsult Revocation PHI-Removal service.
 *
 * <p>When a verified {@code revoke-service-request} message is processed (or a local draft/outbound
 * referral is revoked), this service atomically erases all PHI-bearing fields across:</p>
 * <ul>
 *   <li>{@code ereferral_request.payload_json}, {@code appointments_json} and the waiting correction in
 *       {@code pending_correction_json} (set to {@code null})</li>
 *   <li>{@code ereferral_communication.message_text} (set to {@code null}, {@code payload_redacted = true})</li>
 *   <li>{@code ereferral_questionnaire_response.response_json} and {@code narrative_html} (set to {@code null})</li>
 *   <li>Pending outbound retry queue rows for the revoked referral and any linked {@link ConsultationRequest}</li>
 * </ul>
 *
 * <p>Attachments that wait for Ocean stay: an attachment batch names only the patient, so it can belong to another
 * referral that is still going out.</p>
 *
 * <p>Strictly non-PHI tombstone metadata ({@code fhirServiceRequestId}, {@code status = REVOKED},
 * {@code taskStatus = cancelled}, {@code revoked = true}, {@code revokedAt}, correlation audit row)
 * is retained for PHIPA accountability and idempotent re-delivery handling.</p>
 *
 * @since 2026-12-21
 */
public class EReferralRevocationService {

    /**
     * Summary of the atomic PHI-erasure operation (strictly zero PHI). {@code partnerNotTold} says that somebody here
     * has to tell the partner, as {@link #isPartnerNotTold} decides it.
     */
    public record RevocationReceipt(
            String fhirServiceRequestId,
            boolean found,
            int communicationsErased,
            int questionnaireResponsesErased,
            LocalDateTime revokedAt,
            boolean partnerNotTold) {
    }

    private final EReferralRequestDao requestDao;
    private final EReferralCommunicationDao communicationDao;
    private final EReferralQuestionnaireResponseDao questionnaireResponseDao;
    private final SmartAuditService auditService;
    private final Clock clock;
    private EReferralMessageLogDao messageLogDao;
    private ConsultationRequestDao consultationRequestDao;
    private EReferralConfigDao configDao;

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

    /** Injects {@link EReferralMessageLogDao} to cancel pending retries and stage outbound revocations. */
    public void setMessageLogDao(EReferralMessageLogDao messageLogDao) {
        this.messageLogDao = messageLogDao;
    }

    /** Injects {@link EReferralConfigDao} for the partner a revocation notice goes to; without it none is sent. */
    public void setConfigDao(EReferralConfigDao configDao) {
        this.configDao = configDao;
    }

    /** Injects {@link ConsultationRequestDao} to cancel linked CARLOS consultation requests on revocation. */
    public void setConsultationRequestDao(ConsultationRequestDao consultationRequestDao) {
        this.consultationRequestDao = consultationRequestDao;
    }

    /**
     * Atomically revokes an eReferral/eConsult by its FHIR {@code ServiceRequest.id} and erases
     * every stored PHI field across request, communication, and questionnaire response rows. A referral that is
     * revoked already keeps the time of its first revocation.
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
     * and linked consultation requests, and optionally leaves an outbound
     * {@code revoke-service-request} message for the partner: queued when CARLOS can send it now, else kept for an
     * administrator. A referral that is revoked already gets no
     * second message.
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
        // Locked, so that of two revocations at the same moment the second one sees that the first was made.
        Optional<EReferralRequest> foundOpt = requestDao.findByFhirServiceRequestIdForUpdate(fhirServiceRequestId);
        if (foundOpt.isEmpty()) {
            recordAudit(actorUser, null, clientId, "NOT_FOUND", correlationId, "SERVICE_REQUEST_NOT_FOUND");
            return new RevocationReceipt(fhirServiceRequestId, false, 0, 0, now, false);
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
            req.setPayloadJson(null);
            req.setAppointmentsJson(null);
            req.setPendingCorrectionJson(null);
            req.setPendingCorrectionAt(null);
            recordAudit(actorUser, req.getDemographicNo(), clientId, "ALREADY_REVOKED", correlationId, null);
            return new RevocationReceipt(fhirServiceRequestId, true, communications, responses,
                    req.getRevokedAt() != null ? req.getRevokedAt() : now,
                    messageLogDao != null && isPartnerNotTold(
                            messageLogDao.findByServiceRequestRef(fhirServiceRequestId), findConfig()));
        }
        Long reqId = req.getId();

        // Erase entity fields directly AND issue bulk DAO erasure so both in-memory/detached and DB states clear.
        req.setPayloadJson(null);
        req.setAppointmentsJson(null);
        req.setPendingCorrectionJson(null);
        req.setPendingCorrectionAt(null);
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
                comm.setEarlierTextsJson(null);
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

        boolean partnerNotTold = false;
        if (messageLogDao != null) {
            messageLogDao.cancelPendingByServiceRequestRef(fhirServiceRequestId, actorUser, now);
            if (enqueueOutboundRevocation) {
                EReferralMessageLog notice = createNotice(fhirServiceRequestId, actorUser, correlationId, now);
                messageLogDao.persist(notice);
                partnerNotTold = notice.isDeadLettered();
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

        recordAudit(actorUser, req.getDemographicNo(), clientId, "REVOKED_PHI_ERASED", correlationId, null);
        return new RevocationReceipt(
                fhirServiceRequestId,
                true,
                Math.max(erasedComms, bulkComms),
                Math.max(erasedQrs, bulkQrs),
                now,
                partnerNotTold);
    }

    /**
     * Whether the partner does not know that this clinic revoked a referral and will not learn it unless somebody acts:
     * a notice exists, none was delivered, and none can be sent with the present settings.
     *
     * @param messages the entries of the message log about the referral
     * @param config   the present settings, or {@code null} when there are none
     */
    public static boolean isPartnerNotTold(List<EReferralMessageLog> messages, EReferralConfig config) {
        List<EReferralMessageLog> notices = messages.stream()
                .filter(message -> EReferralMessageLog.DIRECTION_OUTBOUND.equals(message.getDirection())
                        && EReferralEventCode.REVOKE_SERVICE_REQUEST.getCode().equals(message.getEventCode()))
                .toList();
        String address = config != null && config.isMessageDeliveryConfigured() ? config.findPartnerMessagingUrl() : null;
        return !notices.isEmpty() && notices.stream().noneMatch(notice ->
                EReferralMessageLog.OUTCOME_SENT.equals(notice.getOutcome())
                        || !notice.isDeadLettered() && notice.isForPartnerAt(address));
    }

    private EReferralConfig findConfig() {
        return configDao == null ? null : configDao.findSingleton().orElse(null);
    }

    /**
     * The notice for the partner, bound to the address it is for. While it cannot be sent, it is not queued: the queue
     * would send it on its own whenever messaging is switched on, perhaps months later. It goes straight to the
     * messages an administrator decides on.
     */
    private EReferralMessageLog createNotice(
            String fhirServiceRequestId, String actorUser, String correlationId, LocalDateTime now) {
        EReferralConfig config = findConfig();
        String address = config != null ? config.findPartnerMessagingUrl() : null;
        EReferralMessageLog notice = new EReferralMessageLog();
        notice.setMessageHeaderId("mh-rev-" + UUID.randomUUID());
        notice.setEventCode(EReferralEventCode.REVOKE_SERVICE_REQUEST.getCode());
        notice.setDirection(EReferralMessageLog.DIRECTION_OUTBOUND);
        notice.setServiceRequestRef(fhirServiceRequestId);
        if (address != null) {
            notice.setPartnerAddress(address);
        }
        notice.setCorrelationId(
                correlationId != null && !correlationId.isBlank() ? correlationId : UUID.randomUUID().toString());
        notice.setRetryCount(0);
        if (config != null && config.isMessageDeliveryConfigured()) {
            notice.setOutcome(EReferralMessageLog.OUTCOME_RETRY_PENDING);
            notice.setNextRetryAt(now);
        } else {
            boolean messagingOn = config != null && config.isEnabled() && config.isDirectMessagingEnabled();
            notice.setOutcome(EReferralMessageLog.OUTCOME_DEAD_LETTER);
            notice.setDeadLettered(true);
            notice.setErrorCategory(messagingOn ? "PARTNER_ENDPOINT_UNCONFIGURED" : "DIRECT_MESSAGING_DISABLED");
        }
        notice.setCreatedAt(now);
        notice.setLastUpdateUser(actorUser);
        notice.setLastUpdateDate(now);
        return notice;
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
