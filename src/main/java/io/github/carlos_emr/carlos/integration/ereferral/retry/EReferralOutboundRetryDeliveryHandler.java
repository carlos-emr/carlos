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
package io.github.carlos_emr.carlos.integration.ereferral.retry;

import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4RestResourceMapper;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageValidationException;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralDirectMessagingService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralOutboundTransport;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralPartnerCredentialService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralStoredRequest;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartOriginValidator;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.Communication;
import org.hl7.fhir.r4.model.MessageHeader;
import org.hl7.fhir.r4.model.ServiceRequest;
import org.hl7.fhir.r4.model.Task;

/**
 * Spring-wired {@link EReferralRetryWorkerService.RetryDeliveryHandler} delegating due outbound
 * {@link EReferralMessageLog} retries to {@link EReferralOutboundTransport}.
 *
 * <p>Rebuilds the FHIR R4 message bundle from persisted domain entities (never transmitting
 * revoked referral payloads) and routes to the configured HTTPS partner endpoint.</p>
 *
 * @since 2026-12-21
 */
@edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
        value = "IMPROPER_UNICODE",
        justification = "ASCII FHIR TaskStatus code normalization using Locale.ROOT")
public class EReferralOutboundRetryDeliveryHandler implements EReferralRetryWorkerService.RetryDeliveryHandler {

    private static final String PROCESS_MESSAGE = "/$process-message";
    private static final SmartOriginValidator ORIGINS = new SmartOriginValidator();

    private final EReferralOutboundTransport outboundTransport;
    private final EReferralConfigDao configDao;
    private final EReferralRequestDao requestDao;
    private final EReferralCommunicationDao communicationDao;
    private final EReferralDirectMessagingService messagingService;

    /**
     * Constructs the outbound retry delivery handler.
     *
     * @param outboundTransport EReferralOutboundTransport HTTPS/PCCG outbound transport
     * @param configDao         EReferralConfigDao platform configuration DAO
     * @param requestDao        EReferralRequestDao eReferral request DAO
     * @param communicationDao  EReferralCommunicationDao communication DAO
     * @param messagingService  verifies partner-supplied patient identifiers for reconciliation
     */
    public EReferralOutboundRetryDeliveryHandler(
            EReferralOutboundTransport outboundTransport,
            EReferralConfigDao configDao,
            EReferralRequestDao requestDao,
            EReferralCommunicationDao communicationDao,
            EReferralDirectMessagingService messagingService) {
        this.outboundTransport = Objects.requireNonNull(outboundTransport, "outboundTransport");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.requestDao = Objects.requireNonNull(requestDao, "requestDao");
        this.communicationDao = communicationDao;
        this.messagingService = Objects.requireNonNull(messagingService, "messagingService");
    }

    private SmartPlatformConfigDao smartPlatformConfigDao;

    /**
     * Injects the shared {@code SmartPlatformConfigDao} so Ontario outbound retries use the
     * clinic's SMART FHIR base URL when {@code ereferral_config.fhir_base_url} is blank.
     *
     * @param smartPlatformConfigDao SmartPlatformConfigDao optional shared platform config DAO
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSmartPlatformConfigDao(
            SmartPlatformConfigDao smartPlatformConfigDao) {
        this.smartPlatformConfigDao = smartPlatformConfigDao;
    }

    @Override
    public EReferralRetryWorkerService.RetryAttemptOutcome attemptRedelivery(EReferralMessageLog entry) {
        if (entry == null || entry.getServiceRequestRef() == null || entry.getServiceRequestRef().isBlank()) {
            return new EReferralRetryWorkerService.RetryAttemptOutcome(false, 400, "INVALID_MESSAGE_LOG");
        }
        Optional<EReferralConfig> configOpt = configDao.findSingleton();
        if (configOpt.isEmpty() || !configOpt.get().isEnabled() || !configOpt.get().isDirectMessagingEnabled()) {
            return new EReferralRetryWorkerService.RetryAttemptOutcome(false, 503, "DIRECT_MESSAGING_DISABLED");
        }
        EReferralConfig config = configOpt.get();
        Optional<String> endpoint = config.directPartnerEndpoint();
        if (endpoint.isEmpty()) {
            return new EReferralRetryWorkerService.RetryAttemptOutcome(false, 503, "PARTNER_ENDPOINT_UNCONFIGURED");
        }
        String targetUrl = endpoint.get();
        Optional<EReferralEventCode> eventOpt = EReferralEventCode.fromCode(entry.getEventCode());
        if (eventOpt.isEmpty()) {
            return new EReferralRetryWorkerService.RetryAttemptOutcome(false, 422, "UNSUPPORTED_EVENT_CODE");
        }
        EReferralEventCode eventCode = eventOpt.get();
        if (eventCode == EReferralEventCode.REVOKE_SERVICE_REQUEST && !entry.isForPartnerAt(targetUrl)) {
            // Another partner must not learn of the referral. An administrator decides on a notice without an address.
            return new EReferralRetryWorkerService.RetryAttemptOutcome(false, 409,
                    entry.getSourceEndpoint().isEmpty() ? "PARTNER_ADDRESS_UNKNOWN" : "PARTNER_ADDRESS_CHANGED");
        }

        Optional<EReferralRequest> reqOpt = requestDao.findByFhirServiceRequestId(entry.getServiceRequestRef());
        if (reqOpt.isEmpty()) {
            return new EReferralRetryWorkerService.RetryAttemptOutcome(false, 404, "SERVICE_REQUEST_NOT_FOUND");
        }
        EReferralRequest req = reqOpt.get();
        if (req.isRevoked() && eventCode != EReferralEventCode.REVOKE_SERVICE_REQUEST) {
            return new EReferralRetryWorkerService.RetryAttemptOutcome(false, 410, "SERVICE_REQUEST_REVOKED");
        }

        String sourceEndpoint = resolveSourceEndpoint(config);
        Bundle bundle;
        try {
            bundle = rebuildOutboundBundle(entry, eventCode, req, config, sourceEndpoint, targetUrl);
        } catch (EReferralMessageValidationException invalid) {
            return new EReferralRetryWorkerService.RetryAttemptOutcome(
                    false, invalid.getHttpStatus(), invalid.getErrorCategory());
        }
        if (bundle == null) {
            return new EReferralRetryWorkerService.RetryAttemptOutcome(false, 422, "OUTBOUND_BUNDLE_UNAVAILABLE");
        }

        EReferralOutboundTransport.DeliveryResult result = outboundTransport.redeliverViaDirectPartnerWithoutLogging(
                targetUrl,
                EReferralPartnerCredentialService.CREDENTIAL_KEY,
                bundle,
                entry.getCorrelationId());
        return new EReferralRetryWorkerService.RetryAttemptOutcome(
                result.delivered(), result.httpStatus(), result.errorCategory());
    }

    private Bundle rebuildOutboundBundle(
            EReferralMessageLog entry,
            EReferralEventCode eventCode,
            EReferralRequest req,
            EReferralConfig config,
            String sourceEndpoint,
            String targetUrl) {
        String headerId = entry.getMessageHeaderId();
        if (eventCode == EReferralEventCode.SEND_COMMUNICATION_FROM_REQUESTER
                || eventCode == EReferralEventCode.SEND_COMMUNICATION_FROM_PROVIDER) {
            if (communicationDao == null || req.getId() == null) {
                return null;
            }
            EReferralCommunication target = resolveOutboundCommunication(headerId, req.getId());
            if (target == null || target.isPayloadRedacted()) {
                return null;
            }
            // The partner knows the shared ServiceRequest, but its local Patient ID may differ.
            // Let the bundle builder supply basedOn and omit the optional local chart reference.
            Communication comm = FhirR4RestResourceMapper.toFhirCommunication(target, null);
            return EReferralMessageBundleBuilder.buildCommunicationBundle(
                    eventCode, headerId, sourceEndpoint, targetUrl, req.getFhirServiceRequestId(), comm, null);
        }
        if (eventCode.getBundleFamily() == EReferralEventCode.BundleFamily.SERVICE_REQUEST) {
            // A locally staged reconciliation is a status update. The incoming correction
            // carries the partner's header, clinical notes and potentially an obsolete status.
            boolean reconciliation = entry.isReconciliationNotification();
            if (!reconciliation && eventCode != EReferralEventCode.REVOKE_SERVICE_REQUEST
                    && req.getPayloadJson() != null && !req.getPayloadJson().isBlank()) {
                return readdressStoredMessage(req, eventCode, headerId, sourceEndpoint, targetUrl);
            }
            ServiceRequest srStub = new ServiceRequest();
            srStub.setId(req.getFhirServiceRequestId());
            if (eventCode == EReferralEventCode.REVOKE_SERVICE_REQUEST) {
                srStub.setStatus(ServiceRequest.ServiceRequestStatus.REVOKED);
            } else if (reconciliation) {
                if (!req.allowsReconciliationNotification()) {
                    throw new EReferralMessageValidationException(409, "conflict", "RECONCILIATION_SUPERSEDED",
                            "The referral has closed or requires a new correction review");
                }
                srStub.setSubject(messagingService.verifiedReconciliationSubject(req, config, headerId));
                srStub.setStatus(FhirR4RestResourceMapper.parseServiceRequestStatus(req.getStatus()));
            } else {
                srStub.setStatus(ServiceRequest.ServiceRequestStatus.ACTIVE);
            }
            srStub.setIntent(ServiceRequest.ServiceRequestIntent.ORDER);
            return EReferralMessageBundleBuilder.buildServiceRequestBundle(
                    eventCode, headerId, sourceEndpoint, targetUrl, srStub, null, null);
        }
        if (headerId != null && headerId.startsWith(EReferralMessageLog.CONVERSION_HEADER_PREFIX)) {
            // The consult has been answered, and the answer is that the patient must be seen.
            Bundle answered = EReferralMessageBundleBuilder.buildTaskBundle(
                    eventCode,
                    headerId,
                    null,
                    sourceEndpoint,
                    targetUrl,
                    req.getFhirServiceRequestId(),
                    Task.TaskStatus.COMPLETED,
                    EReferralRequest.WORKFLOW_ECONSULT,
                    "The patient needs to be seen in person",
                    true);
            addReferral(answered, req, targetUrl);
            return answered;
        }
        Task.TaskStatus taskStatus = Task.TaskStatus.REQUESTED;
        if (req.getTaskStatus() != null && !req.getTaskStatus().isBlank()) {
            try {
                taskStatus = Task.TaskStatus.fromCode(req.getTaskStatus().trim().toLowerCase(java.util.Locale.ROOT));
            } catch (RuntimeException ignored) {
                taskStatus = Task.TaskStatus.REQUESTED;
            }
        }
        Bundle status = EReferralMessageBundleBuilder.buildTaskBundle(
                eventCode,
                headerId,
                null,
                sourceEndpoint,
                targetUrl,
                req.getFhirServiceRequestId(),
                taskStatus,
                req.getWorkflowKind(),
                "Outbound status delivery",
                req.isInPersonVisitRequired());
        addReferral(status, req, targetUrl);
        return status;
    }

    /**
     * Puts the referral, its patient and the people it names into a status message, but only for the partner that sent
     * the referral. Anybody else at the address learns no more than the id of the referral.
     */
    private static void addReferral(Bundle taskMessage, EReferralRequest req, String targetUrl) {
        EReferralStoredRequest stored = EReferralStoredRequest.read(req);
        if (isSentBy(targetUrl, stored.message())) {
            EReferralMessageBundleBuilder.addReferral(taskMessage, stored.request(), stored.message());
        }
    }

    /**
     * Whether a received message names the address of the partner, or one below it, as its sender. The path counts too,
     * because one server can hold the systems of several clinics.
     */
    private static boolean isSentBy(String partnerAddress, Bundle received) {
        if (!(received.getEntryFirstRep().getResource() instanceof MessageHeader header)) {
            return false;
        }
        String partner = serverAndPath(partnerAddress);
        String sender = serverAndPath(header.getSource().getEndpoint());
        return partner != null && sender != null && sender.startsWith(partner);
    }

    /**
     * An address in one form, whether it is given with {@code $process-message} or without, or {@code null} when it is
     * not the address of a server. The samples of the guide have {@code http}, so the scheme does not count.
     */
    private static String serverAndPath(String address) {
        try {
            URI uri = new URI(address == null ? "" : address.trim());
            if (uri.getHost() == null) {
                return null;
            }
            String path = uri.getPath();
            String folder = path.endsWith(PROCESS_MESSAGE)
                    ? path.substring(0, path.length() - PROCESS_MESSAGE.length()) : path;
            return ORIGINS.canonicalOrigin(uri) + (folder.endsWith("/") ? folder : folder + "/");
        } catch (URISyntaxException notAnAddress) {
            return null;
        }
    }

    /**
     * The stored message came from the partner. Sent back as it is, it would carry the partner's own message id and
     * sender address, so its content goes out under a header of this clinic.
     */
    private static Bundle readdressStoredMessage(
            EReferralRequest req,
            EReferralEventCode eventCode,
            String headerId,
            String sourceEndpoint,
            String targetUrl) {
        ServiceRequest referral = new ServiceRequest();
        referral.setId(req.getFhirServiceRequestId());
        Bundle own = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                eventCode, headerId, sourceEndpoint, targetUrl, referral, null, null);
        Bundle message = EReferralMessageBundleBuilder.parseBundle(req.getPayloadJson());
        message.setId(own.getIdElement().getIdPart());
        message.setTimestamp(own.getTimestamp());
        message.getEntry().removeIf(entry -> entry.getResource() instanceof MessageHeader);
        message.getEntry().addFirst(own.getEntryFirstRep());
        return message;
    }

    private EReferralCommunication resolveOutboundCommunication(String headerId, Long requestId) {
        if (headerId != null && headerId.startsWith("mh-comm-")) {
            String boundCommId = headerId.substring("mh-".length());
            Optional<EReferralCommunication> boundOpt = communicationDao.findByFhirCommunicationId(boundCommId);
            if (boundOpt.isEmpty()) {
                return null;
            }
            EReferralCommunication bound = boundOpt.get();
            if (!Objects.equals(requestId, bound.getEreferralRequestId())
                    || !EReferralMessageLog.DIRECTION_OUTBOUND.equals(bound.getDirection())) {
                return null;
            }
            return bound;
        }
        List<EReferralCommunication> comms = communicationDao.findByEReferralRequestId(requestId);
        if (comms == null || comms.isEmpty()) {
            return null;
        }
        for (int i = comms.size() - 1; i >= 0; i--) {
            EReferralCommunication candidate = comms.get(i);
            if (candidate != null
                    && EReferralMessageLog.DIRECTION_OUTBOUND.equals(candidate.getDirection())) {
                return candidate;
            }
        }
        return null;
    }

    private String resolveSourceEndpoint(EReferralConfig config) {
        if (config.getFhirBaseUrl() != null && !config.getFhirBaseUrl().isBlank()) {
            return config.getFhirBaseUrl().trim();
        }
        if (smartPlatformConfigDao != null) {
            String shared = smartPlatformConfigDao.findSingleton()
                    .map(SmartPlatformConfig::getFhirBaseUrl)
                    .filter(url -> url != null && !url.isBlank())
                    .map(String::trim)
                    .orElse(null);
            if (shared != null) {
                return shared;
            }
        }
        return "https://carlos.local/fhir/r4";
    }
}
