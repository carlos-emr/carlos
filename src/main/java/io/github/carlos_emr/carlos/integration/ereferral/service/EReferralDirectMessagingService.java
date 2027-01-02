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

import org.hl7.fhir.r4.model.Base;
import org.springframework.beans.factory.annotation.Autowired;
import org.hl7.fhir.r4.model.DomainResource;
import org.apache.commons.lang3.math.NumberUtils;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartOriginValidator;
import io.github.carlos_emr.carlos.integration.fhir.r4.CanadianIdentifierSystems;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestExtDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequestExt;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.enumerator.ConsultationRequestExtKey;
import io.github.carlos_emr.carlos.integration.ereferral.analytics.CwmAnalyticsContributorService;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralActorRole;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageValidationException;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartScopeParser;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.charset.StandardCharsets;
import java.text.Collator;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hl7.fhir.instance.model.api.IIdType;
import org.hl7.fhir.r4.model.Appointment;
import org.hl7.fhir.r4.model.BooleanType;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.Communication;
import org.hl7.fhir.r4.model.Extension;
import org.hl7.fhir.r4.model.IdType;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.MessageHeader;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.QuestionnaireResponse;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.Resource;
import org.hl7.fhir.r4.model.ServiceRequest;
import org.hl7.fhir.r4.model.Task;
import org.springframework.transaction.annotation.Transactional;

/**
 * Clean-room Ontario eReferral–eConsult FHIR R4 Direct Messaging ({@code $process-message})
 * engine implementing all four {@code MessageDefinition} bundle families and all 10+
 * {@code MessageHeader.eventCoding} events from {@code ca-on-ereferral-r4-iguide v1.0.0 TU}.
 *
 * <p>Guarantees:</p>
 * <ul>
 *   <li>Zero SQL outside Ontario ({@code billregion=ON}) and fail-closed when disabled.</li>
 *   <li>Strict payload size limits (10 MiB default / 15 MiB hard ceiling inside MariaDB {@code MEDIUMTEXT}).</li>
 *   <li>SMART patient-context isolation ({@code patient/*}) and #3903 patient-chart RBAC
 *       enforcement on clinician-launched bearer tokens.</li>
 *   <li>Strict HTTP 409 immutability on already-revoked {@code EReferralRequest} tombstones.</li>
 *   <li>Idempotency keyed on {@code MessageHeader.id} via {@code ereferral_message_log}.</li>
 *   <li>A referral is filed with the patient its request names, and a message is about the referral its header names,
 *       in whatever order they come. A message with several that leaves this open is refused.</li>
 *   <li>A correction, or an update that is not certainly about the same patient, waits beside the referral until a
 *       clinician decides on it ({@link #decideOnCorrection}).</li>
 *   <li>Mandatory atomic PHI erasure via {@link EReferralRevocationService} on
 *       {@code revoke-service-request}.</li>
 *   <li>The performer's answer that the patient needs to be seen (Task extension) is stored for the
 *       clinician, and turns an eConsult into an eReferral.</li>
 *   <li>Zero PHI in application logs, {@code ereferral_message_log}, or {@code OperationOutcome}.</li>
 * </ul>
 *
 * @since 2026-12-21
 */
@edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
        value = "IMPROPER_UNICODE",
        justification = "ASCII FHIR URN, coding, and TaskStatus normalization using Locale.ROOT")
public class EReferralDirectMessagingService {

    /** Default maximum inbound FHIR message bundle payload size (10 MiB). */
    public static final int DEFAULT_MAX_PAYLOAD_BYTES = 10 * 1024 * 1024;

    /** Absolute hard cap on inbound FHIR message bundle payload size (15 MiB, safely within MariaDB MEDIUMTEXT). */
    public static final int HARD_MAX_PAYLOAD_BYTES = 15 * 1024 * 1024;

    /** Why a patient has no Ontario number: the address in the Ontario guide and the pan-Canadian one. */
    private static final Set<String> REASON_FOR_NO_HCN_URLS = Set.of(
            "http://ehealthontario.ca/fhir/StructureDefinition/ext-reason-for-no-HCN",
            "http://fhir.infoway-inforoute.ca/io/CA-eReC/StructureDefinition/CA-eReC-reason-for-no-HCN-EXT");
    /** The health numbers of the other provinces and territories, under their address or their registered OID. */
    private static final Pattern OTHER_JURISDICTION_HCN_SYSTEM = Pattern.compile(
            "https://fhir\\.infoway-inforoute\\.ca/NamingSystem/ca-(ab|bc|mb|nb|nl|ns|nt|nu|pe|qc|sk|yt)-patient-healthcare-id"
                    + "|urn:oid:2\\.16\\.840\\.1\\.113883\\.4\\.(12|13|20|50|51|52|53|54|55|56|57|58)");
    /** FHIR R4, data type {@code id}. The pages of CARLOS and its REST address open no referral with another id. */
    private static final Pattern FHIR_ID = Pattern.compile("[A-Za-z0-9\\-.]{1,64}");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int MAX_ID_LEN = 128;
    private static final int MAX_STATUS_LEN = 32;
    private static final int MAX_ACTOR_LEN = 64;
    private static final int MAX_URL_LEN = 255;

    private static final String ISSUE_REQUIRED = "required";
    private static final String ISSUE_NOT_FOUND = "not-found";
    private static final String ISSUE_CONFLICT = "conflict";
    private static final String ISSUE_FORBIDDEN = "forbidden";
    private static final String ERR_MISSING_SR = "MISSING_SERVICE_REQUEST";
    private static final String ERR_MISSING_SR_ID = "MISSING_SERVICE_REQUEST_ID";
    private static final String ERR_INVALID_SR_ID = "INVALID_SERVICE_REQUEST_ID";
    private static final String SR_REFERENCE = "ServiceRequest/";
    private static final String UUID_ADDRESS = "urn:uuid:";
    private static final String ERR_SR_NOT_FOUND = "SERVICE_REQUEST_NOT_FOUND";
    private static final String OUTCOME_DENIED = "DENIED";
    private static final String MSG_SR_NOT_FOUND = "Referenced ServiceRequest not found";
    private static final String ACK_PREFIX = "ack-";
    private static final String APPOINTMENT_OVERTAKEN =
            "Appointment recorded, except where a newer report of it is known";

    private static final Logger LOG = LogManager.getLogger(EReferralDirectMessagingService.class);

    /** Outcome returned to HTTP/dispatcher callers for a processed {@code $process-message} call. */
    public record ProcessMessageResult(
            int httpStatus,
            String responseJson,
            String messageHeaderId,
            String eventCode,
            String serviceRequestId,
            boolean idempotentReplay) {
    }

    private record CallerAuthorization(
            boolean enforced,
            boolean patientScopedOnly,
            boolean canUpdateAppointment,
            String clientId,
            String providerNo,
            Integer boundDemographicNo,
            EReferralEventCode event,
            String correlationId) {
    }

    private final SmartFeatureAvailability availability;
    private final EReferralConfigDao configDao;
    private final EReferralRequestDao requestDao;
    private final EReferralMessageLogDao messageLogDao;
    private final EReferralCommunicationDao communicationDao;
    private final EReferralQuestionnaireResponseDao questionnaireResponseDao;
    private final EReferralRevocationService revocationService;
    private final SdcQuestionnaireService sdcService;
    private final CwmAnalyticsContributorService analyticsService;
    private final ConsultationRequestDao consultationRequestDao;
    private final ConsultationRequestExtDao consultationRequestExtDao;
    private final SecurityInfoManager securityInfoManager;
    private final SmartAuditService auditService;
    private final Clock clock;
    private DemographicDao demographicDao;
    private int maxPayloadBytes = DEFAULT_MAX_PAYLOAD_BYTES;

    /** Backward-compatible 13-arg constructor (unit tests without SecurityInfoManager). */
    public EReferralDirectMessagingService(
            SmartFeatureAvailability availability,
            EReferralConfigDao configDao,
            EReferralRequestDao requestDao,
            EReferralMessageLogDao messageLogDao,
            EReferralCommunicationDao communicationDao,
            EReferralQuestionnaireResponseDao questionnaireResponseDao,
            EReferralRevocationService revocationService,
            SdcQuestionnaireService sdcService,
            CwmAnalyticsContributorService analyticsService,
            ConsultationRequestDao consultationRequestDao,
            ConsultationRequestExtDao consultationRequestExtDao,
            SmartAuditService auditService,
            Clock clock) {
        this(
                availability,
                configDao,
                requestDao,
                messageLogDao,
                communicationDao,
                questionnaireResponseDao,
                revocationService,
                sdcService,
                analyticsService,
                consultationRequestDao,
                consultationRequestExtDao,
                null,
                auditService,
                clock);
    }

    /** Full Spring-wired constructor enforcing #3903 chart authorization via {@link SecurityInfoManager}. */
    public EReferralDirectMessagingService(
            SmartFeatureAvailability availability,
            EReferralConfigDao configDao,
            EReferralRequestDao requestDao,
            EReferralMessageLogDao messageLogDao,
            EReferralCommunicationDao communicationDao,
            EReferralQuestionnaireResponseDao questionnaireResponseDao,
            EReferralRevocationService revocationService,
            SdcQuestionnaireService sdcService,
            CwmAnalyticsContributorService analyticsService,
            ConsultationRequestDao consultationRequestDao,
            ConsultationRequestExtDao consultationRequestExtDao,
            SecurityInfoManager securityInfoManager,
            SmartAuditService auditService,
            Clock clock) {
        this.availability = Objects.requireNonNull(availability, "availability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.requestDao = Objects.requireNonNull(requestDao, "requestDao");
        this.messageLogDao = Objects.requireNonNull(messageLogDao, "messageLogDao");
        this.communicationDao = Objects.requireNonNull(communicationDao, "communicationDao");
        this.questionnaireResponseDao = Objects.requireNonNull(questionnaireResponseDao, "questionnaireResponseDao");
        this.revocationService = Objects.requireNonNull(revocationService, "revocationService");
        this.sdcService = sdcService != null ? sdcService : new SdcQuestionnaireService();
        this.analyticsService = analyticsService;
        this.consultationRequestDao = consultationRequestDao;
        this.consultationRequestExtDao = consultationRequestExtDao;
        this.securityInfoManager = securityInfoManager;
        this.auditService = auditService;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /**
     * Injects {@link DemographicDao} for finding the chart that holds the Ontario health card number of
     * an inbound message. Without it no new referral can be filed.
     *
     * @param demographicDao DemographicDao patient lookup DAO
     */
    public void setDemographicDao(DemographicDao demographicDao) {
        this.demographicDao = demographicDao;
    }

    public void setMaxPayloadBytes(int configuredBytes) {
        int clamped = Math.max(1024, Math.min(configuredBytes, HARD_MAX_PAYLOAD_BYTES));
        this.maxPayloadBytes = clamped;
    }

    public int getMaxPayloadBytes() {
        return maxPayloadBytes;
    }

    /**
     * Processes an inbound FHIR R4 {@code POST /fhir/r4/$process-message} JSON payload authenticated
     * by a SMART-on-FHIR v2.0 {@link SmartAuthorizationService.SmartPrincipal}, enforcing strict
     * {@code patient/*} isolation and #3903 patient-chart privilege checks.
     */
    @Transactional
    public ProcessMessageResult processInboundMessage(
            String rawJson,
            SmartAuthorizationService.SmartPrincipal principal,
            String correlationId) {
        return processInboundInternal(
                rawJson, eventCode -> buildCallerAuthorization(principal, eventCode, correlationId), correlationId);
    }

    /**
     * Processes an inbound FHIR R4 {@code POST /fhir/r4/$process-message} JSON payload for trusted
     * internal or isolated unit-test callers.
     */
    @Transactional
    public ProcessMessageResult processInboundMessage(
            String rawJson,
            String clientId,
            String actorProviderNo,
            Integer defaultDemographicNo,
            String correlationId) {
        CallerAuthorization caller = new CallerAuthorization(
                false, false, true, clientId, actorProviderNo, defaultDemographicNo, null, correlationId);
        return processInboundInternal(rawJson, eventCode -> caller, correlationId);
    }

    /**
     * Ends the wait of a correction: takes it over into the referral, or drops it and keeps the referral as it is.
     * The caller has checked that the clinician may change this referral.
     *
     * @param serviceRequestId String FHIR id of the referral
     * @param receivedAt       LocalDateTime when the correction the clinician saw arrived
     * @param contentAppliedAt LocalDateTime the time the referral kept for the values the clinician saw as the present
     *                         ones, or {@code null} when it knows none
     * @param accept           boolean whether to take the correction over
     * @param providerNo       String the deciding clinician
     * @return boolean false when that correction does not wait (any more), for example because a newer one replaced it,
     *         or when the referral has other values by now
     */
    @Transactional
    public boolean decideOnCorrection(
            String serviceRequestId, LocalDateTime receivedAt, LocalDateTime contentAppliedAt, boolean accept,
            String providerNo) {
        EReferralRequest entity = requestDao.findByFhirServiceRequestIdForUpdate(serviceRequestId).orElse(null);
        if (entity == null || entity.isRevoked() || entity.getPendingCorrectionAt() == null
                || !entity.getPendingCorrectionAt().equals(receivedAt)
                || !Objects.equals(entity.getContentAppliedAt(), contentAppliedAt)) {
            return false;
        }
        LocalDateTime now = LocalDateTime.now(clock.withZone(ZoneOffset.UTC));
        String actor = truncate(providerNo, MAX_ACTOR_LEN);
        if (accept) {
            Bundle bundle = EReferralMessageBundleBuilder.parseBundle(entity.getPendingCorrectionJson());
            String status = EReferralCorrectionLoader.statusAfterAccepting(entity);
            if (!Objects.equals(entity.getStatus(), status)) {
                // It counts from its arrival, not from the decision. Without another status the time stays as it is:
                // moving it would read as if the requester had only now completed a completed referral.
                entity.setStatus(status);
                entity.setContentAppliedAt(entity.getPendingCorrectionAt());
            }
            entity.setPayloadJson(entity.getPendingCorrectionJson());
            ServiceRequest order = EReferralCorrectionLoader.requestIn(bundle, serviceRequestId);
            Patient patient = patientOf(order, bundle);
            String hcn = patient == null ? null : extractOntarioHcn(patient);
            if (order.hasSubject() && order.getSubject().hasIdentifier()) {
                hcn = validateSubjectAndReconcileHcn(order.getSubject(), hcn);
            }
            if (hcn == null) {
                for (QuestionnaireResponse qr : resourcesIn(bundle, QuestionnaireResponse.class)) {
                    if (qr.hasSubject() && qr.getSubject().hasIdentifier()
                            && EReferralEventCode.ONTARIO_HCN_SYSTEM.equals(qr.getSubject().getIdentifier().getSystem())) {
                        hcn = validateSubjectAndReconcileHcn(qr.getSubject(), hcn);
                    }
                }
            }
            if (hcn != null && isVerifiedCard(entity.getDemographicNo(), hcn)) {
                entity.setReconciliationHcn(hcn);
            }
            persistBundleQuestionnaireResponses(bundle, entity, actor, now);
        }
        entity.setPendingCorrectionJson(null);
        entity.setPendingCorrectionAt(null);
        entity.setLastUpdateUser(actor);
        entity.setLastUpdateDate(now);
        requestDao.merge(entity);
        auditService.recordInTransaction(providerNo, entity.getDemographicNo(),
                accept ? "EREFERRAL_DATA_CORRECTION_ACCEPTED" : "EREFERRAL_DATA_CORRECTION_DECLINED", "RMS_SOURCE",
                null, "SUCCESS", UUID.randomUUID().toString(), null);
        return true;
    }

    private ProcessMessageResult processInboundInternal(
            String rawJson,
            Function<EReferralEventCode, CallerAuthorization> authorization,
            String correlationId) {
        String corr = (correlationId == null || correlationId.isBlank())
                ? UUID.randomUUID().toString()
                : truncate(correlationId.trim(), 64);
        if (!availability.isOntarioBillingRegion()) {
            throw new EReferralMessageValidationException(
                    404, "not-supported", "NON_ONTARIO_REGION", "Ontario eReferral messaging is not enabled");
        }
        Optional<EReferralConfig> configOpt = configDao.findSingleton();
        if (configOpt.isEmpty() || !configOpt.get().isEnabled() || !configOpt.get().isDirectMessagingEnabled()) {
            throw new EReferralMessageValidationException(
                    503, "not-supported", "DIRECT_MESSAGING_DISABLED", "eReferral direct messaging is disabled");
        }
        if (rawJson == null || rawJson.isBlank()) {
            throw new EReferralMessageValidationException(
                    400, ISSUE_REQUIRED, "EMPTY_PAYLOAD", "FHIR message Bundle body is required");
        }
        int byteLen = rawJson.getBytes(StandardCharsets.UTF_8).length;
        if (byteLen > maxPayloadBytes || byteLen > HARD_MAX_PAYLOAD_BYTES) {
            throw new EReferralMessageValidationException(
                    413, "too-long", "PAYLOAD_TOO_LARGE", "FHIR message Bundle exceeds maximum payload limit");
        }

        Bundle bundle;
        List<String> referralIds;
        try {
            bundle = EReferralMessageBundleBuilder.parseBundle(rawJson);
            referralIds = serviceRequestIdsAsSent(rawJson);
        } catch (RuntimeException | JsonProcessingException ex) {
            throw new EReferralMessageValidationException(
                    400, "structure", "INVALID_FHIR_BUNDLE", "Payload is not a valid FHIR R4 Bundle");
        }
        if (bundle.getType() != Bundle.BundleType.MESSAGE) {
            throw new EReferralMessageValidationException(
                    400, "invariant", "INVALID_BUNDLE_TYPE", "Bundle.type must be 'message'");
        }
        if (bundle.getEntry().isEmpty()
                || !(bundle.getEntry().getFirst().getResource() instanceof MessageHeader header)) {
            throw new EReferralMessageValidationException(
                    400, "invariant", "MISSING_MESSAGE_HEADER", "First Bundle.entry must be a MessageHeader");
        }
        String messageHeaderId = extractResourceId(header);
        if (messageHeaderId == null || messageHeaderId.isBlank()) {
            throw new EReferralMessageValidationException(
                    400, ISSUE_REQUIRED, "MISSING_MESSAGE_HEADER_ID", "MessageHeader.id is required for idempotency");
        }
        if (messageHeaderId.length() > MAX_ID_LEN) {
            throw new EReferralMessageValidationException(
                    422, "too-long", "MESSAGE_HEADER_ID_TOO_LONG", "MessageHeader.id exceeds 128 characters");
        }
        String rawEventCode = header.hasEventCoding() ? header.getEventCoding().getCode() : null;
        EReferralEventCode eventCode = EReferralEventCode.fromCode(rawEventCode).orElseThrow(() ->
                new EReferralMessageValidationException(
                        422, "code-invalid", "UNSUPPORTED_EVENT_CODE",
                        "Unsupported or missing MessageHeader.eventCoding.code"));

        CallerAuthorization caller = authorization.apply(eventCode);
        for (String referralId : referralIds) {
            requireFhirId(referralId, caller);
        }
        // Split service records are checked together by requireRecordOf under the referral lock.
        if (eventCode != EReferralEventCode.NOTIFY_ADD_SERVICE_RECORD
                && eventCode != EReferralEventCode.NOTIFY_UPDATE_SERVICE_RECORD) {
            validateMessageFocus(bundle, header, eventCode.getBundleFamily());
        }

        LocalEndpoints endpoints = resolveLocalEndpoints(configOpt.get());
        String senderEndpoint = header.hasSource() ? header.getSource().getEndpoint() : null;

        // FHIR R4 3.4.1.4: the same header id and Bundle.id is a repeated request and gets the first answer again. A
        // known header id in a new Bundle is a message sent again, and is processed again.
        String clientId = caller.clientId() == null ? "" : truncate(caller.clientId(), MAX_ID_LEN);
        String sourceEndpoint = senderEndpoint == null ? "" : truncate(senderEndpoint.trim(), MAX_URL_LEN);
        String bundleId = truncate(extractResourceId(bundle), MAX_ID_LEN);
        String focusRef = truncate(focusOf(bundle, header, eventCode), MAX_URL_LEN);
        EReferralMessageLog log =
                messageLogDao.findInbound(clientId, sourceEndpoint, messageHeaderId).orElse(null);
        boolean known = log != null;
        if (known) {
            if (!eventCode.getCode().equals(log.getEventCode())
                    || eventCode.getBundleFamily() == EReferralEventCode.BundleFamily.SERVICE_REQUEST
                            && !Objects.equals(focusRef, log.getFocusRef())) {
                throw headerIdOfAnotherMessage();
            }
            if (bundleId != null && bundleId.equals(log.getBundleId()) && log.getResponseJson() != null
                    && !canNowBeWithdrawn(log, caller)) {
                // A withdrawal was only noted when the referral is unknown or closed to the caller.
                Integer patient = EReferralMessageLog.OUTCOME_WITHDRAWAL_RECORDED.equals(log.getOutcome()) ? null
                        : requirePermittedReferral(
                                requestDao.findByFhirServiceRequestId(log.getServiceRequestRef()), caller)
                                .getDemographicNo();
                recordAuditInTransaction(caller.providerNo(), patient, eventCode.getCode(),
                        eventCode.getReceiverRole(), caller.clientId(), "IDEMPOTENT_REPLAY", corr, null);
                return new ProcessMessageResult(
                        200, log.getResponseJson(), messageHeaderId, eventCode.getCode(), log.getServiceRequestRef(), true);
            }
        }


        LocalDateTime now = LocalDateTime.now(clock.withZone(ZoneOffset.UTC));
        String actor = truncate(
                (caller.providerNo() == null || caller.providerNo().isBlank()) ? "system" : caller.providerNo().trim(),
                MAX_ACTOR_LEN);

        DispatchOutcome outcome = switch (eventCode) {
            case ADD_SERVICE_REQUEST -> handleAddServiceRequest(
                    bundle, header, rawJson, endpoints, senderEndpoint, actor, caller, now, known,
                    clientId, sourceEndpoint);
            case NOTIFY_UPDATE_SERVICE_REQUEST -> handleUpdateServiceRequest(
                    bundle, header, rawJson, endpoints, senderEndpoint, actor, caller, now);
            case NOTIFY_DATA_CORRECTION -> handleDataCorrection(
                    bundle, header, rawJson, endpoints, senderEndpoint, actor, caller, now);
            case REVOKE_SERVICE_REQUEST -> handleRevokeServiceRequest(
                    bundle, header, endpoints, senderEndpoint, actor, caller, corr);
            case NOTIFY_ADD_SERVICE_RECORD, NOTIFY_UPDATE_SERVICE_RECORD -> handleServiceRecordRouting(
                    bundle, header, eventCode, endpoints, senderEndpoint, actor, caller, now);
            case NOTIFY_ADD_PROCESS_REQUEST, NOTIFY_UPDATE_PROCESS_REQUEST -> handleProcessRequestTask(
                    bundle, header, eventCode, endpoints, senderEndpoint, actor, caller, now);
            case NOTIFY_ADD_APPOINTMENT -> handleAppointment(
                    bundle, header, eventCode, endpoints, senderEndpoint, actor, caller, now,
                    () -> caller);
            case SEND_COMMUNICATION_FROM_REQUESTER, SEND_COMMUNICATION_FROM_PROVIDER -> handleCommunication(
                    bundle, header, eventCode, endpoints, senderEndpoint, actor, caller, now);
        };

        String serviceRequestRef = truncate(outcome.serviceRequestId(), MAX_ID_LEN);
        if (!known) {
            log = new EReferralMessageLog();
            log.setDirection(EReferralMessageLog.DIRECTION_INBOUND);
            log.setClientId(clientId);
            log.setSourceEndpoint(sourceEndpoint);
            log.setMessageHeaderId(messageHeaderId);
            log.setEventCode(eventCode.getCode());
            log.setServiceRequestRef(serviceRequestRef);
            log.setRetryCount(0);
            log.setDeadLettered(false);
            log.setCreatedAt(now);
        } else if (!Objects.equals(serviceRequestRef, log.getServiceRequestRef())) {
            throw headerIdOfAnotherMessage();
        }
        String responseJson = EReferralMessageBundleBuilder.encode(outcome.responseBundle());
        log.setBundleId(bundleId);
        log.setFocusRef(focusRef);
        log.setResponseJson(responseJson);
        log.setCorrelationId(corr);
        log.setHttpStatus(200);
        log.setOutcome(outcome.logOutcome());
        log.setLastUpdateUser(actor);
        log.setLastUpdateDate(now);
        if (known) {
            messageLogDao.merge(log);
        } else {
            messageLogDao.persist(log);
        }

        recordAuditInTransaction(actor, outcome.demographicNo(), eventCode.getCode(),
                eventCode.getReceiverRole(), caller.clientId(),
                EReferralMessageLog.OUTCOME_PROCESSED.equals(outcome.logOutcome()) ? "SUCCESS" : outcome.logOutcome(),
                corr, null);
        LOG.info("Processed inbound FHIR eReferral event [event={}, correlationId={}]", eventCode.getCode(), corr);

        return new ProcessMessageResult(
                200,
                responseJson,
                messageHeaderId,
                eventCode.getCode(),
                outcome.serviceRequestId(),
                false);
    }

    /**
     * Refuses a referral id that breaks the FHIR rule. A referral that is stored under such an id stays open to its
     * sender, who is the only one that can still change or withdraw it.
     */
    private void requireFhirId(String referralId, CallerAuthorization caller) {
        if (FHIR_ID.matcher(referralId).matches()
                || requestDao.findByFhirServiceRequestId(referralId)
                        .filter(found -> isAuthorizedForPatient(caller, found.getDemographicNo())).isPresent()) {
            return;
        }
        throw new EReferralMessageValidationException(
                422, "value", ERR_INVALID_SR_ID,
                "ServiceRequest.id must have 1 to 64 characters: letters without accents, digits, hyphens and dots");
    }

    /** Whether a withdrawal erased nothing because the referral was closed to its sender, and now is not. */
    private boolean canNowBeWithdrawn(EReferralMessageLog log, CallerAuthorization caller) {
        return EReferralMessageLog.OUTCOME_WITHDRAWAL_RECORDED.equals(log.getOutcome())
                && requestDao.findByFhirServiceRequestId(log.getServiceRequestRef())
                        .filter(found -> isAuthorizedForPatient(caller, found.getDemographicNo())).isPresent();
    }

    private static EReferralMessageValidationException headerIdOfAnotherMessage() {
        return new EReferralMessageValidationException(
                409, ISSUE_CONFLICT, "MESSAGE_HEADER_ID_REUSED",
                "MessageHeader.id was already used for another message; send this message with a new id");
    }

    /** The resource a message is about, as type and id: its ServiceRequest, or for other messages what the header names. */
    private static String focusOf(Bundle bundle, MessageHeader header, EReferralEventCode eventCode) {
        if (eventCode.getBundleFamily() != EReferralEventCode.BundleFamily.SERVICE_REQUEST) {
            for (Reference focus : header.getFocus()) {
                if (focus.getResource() instanceof Resource resource) {
                    return resource.fhirType() + "/" + extractResourceId(resource);
                }
                if (focus.getReferenceElement().hasResourceType()) {
                    return focus.getReferenceElement().getResourceType() + "/" + focus.getReferenceElement().getIdPart();
                }
            }
        }
        String serviceRequestId = eventCode == EReferralEventCode.REVOKE_SERVICE_REQUEST
                ? resolveRevokeTargetServiceRequestId(bundle, header)
                : resolveTargetServiceRequestId(bundle, header);
        return serviceRequestId == null ? null : "ServiceRequest/" + serviceRequestId;
    }

    private record DispatchOutcome(
            Bundle responseBundle, String serviceRequestId, Integer demographicNo, String logOutcome) {

        DispatchOutcome(Bundle responseBundle, String serviceRequestId, Integer demographicNo) {
            this(responseBundle, serviceRequestId, demographicNo, EReferralMessageLog.OUTCOME_PROCESSED);
        }
    }

    private DispatchOutcome handleAddServiceRequest(
            Bundle bundle,
            MessageHeader header,
            String rawJson,
            LocalEndpoints endpoints,
            String senderEndpoint,
            String actor,
            CallerAuthorization caller,
            LocalDateTime now,
            boolean known,
            String clientId,
            String sourceEndpoint) {
        ServiceRequest sr = requireRequestToKeep(bundle, header);
        rejectRevokedOrErrorServiceRequestStatus(sr);
        requireFirstResource(bundle, Patient.class, "MISSING_PATIENT");
        Patient patient = requireClearPatientOf(sr, bundle);
        ReferralPatient identity = resolveReferralPatient(bundle, sr, true, endpoints.resourceBase());
        String ontarioHcn = identity.hcn();

        String srId = requireBoundedResourceId(sr, ERR_MISSING_SR_ID);
        String workflowKind = detectWorkflowKind(sr);
        // Check access to an explicitly identified local chart before looking up its card.
        // A partner patient id with a different server base is not a local chart number.
        if (identity.demographicNo() != null) {
            authorizeCallerForPatient(caller, identity.demographicNo());
        }
        Integer targetDemo = resolveDemographicNo(
                patient, sr, ontarioHcn, caller.boundDemographicNo(), endpoints.resourceBase());
        if (!Objects.equals(targetDemo, identity.demographicNo())) {
            authorizeCallerForPatient(caller, targetDemo);
        }

        Optional<EReferralRequest> existingOpt = requestDao.findServiceRequestIdCollisionForAdd(srId);
        if (existingOpt.isPresent()) {
            EReferralRequest existing = requirePermittedReferral(existingOpt, caller);
            if (!srId.equals(existing.getFhirServiceRequestId())) {
                throw new EReferralMessageValidationException(
                        409, ISSUE_CONFLICT, "SERVICE_REQUEST_ID_CONFLICT",
                        "ServiceRequest.id conflicts with a different stored identifier");
            }
            if (existing.isRevoked()) {
                throw new EReferralMessageValidationException(
                        409, ISSUE_CONFLICT, "SERVICE_REQUEST_REVOKED",
                        "Cannot recreate or overwrite a revoked ServiceRequest");
            }
            if (existing.getDemographicNo() != null && existing.getDemographicNo() > 0
                    && targetDemo > 0 && !existing.getDemographicNo().equals(targetDemo)) {
                throw new EReferralMessageValidationException(
                        409, ISSUE_CONFLICT, "PATIENT_REPARENT_FORBIDDEN",
                        "Duplicate add-service-request cannot re-parent an existing ServiceRequest to another patient");
            }
            if (!known && !holdsContentOf(existing, sr)) {
                throw new EReferralMessageValidationException(
                        409, ISSUE_CONFLICT, "SERVICE_REQUEST_ID_IN_USE",
                        "A ServiceRequest with this id is already recorded with other content; "
                                + "send notify-update-service-request to change it");
            }
            // Idempotent duplicate add-service-request: preserve existing state and avoid duplicate extensions.
            Bundle idempotentAck = EReferralMessageBundleBuilder.buildTaskBundle(
                    EReferralEventCode.NOTIFY_ADD_PROCESS_REQUEST,
                    ACK_PREFIX + UUID.randomUUID(),
                    extractResourceId(header),
                    endpoints.messageSource(),
                    senderEndpoint,
                    srId,
                    parseTaskStatusOrDefault(existing.getTaskStatus(), Task.TaskStatus.RECEIVED),
                    existing.getWorkflowKind(),
                    "ServiceRequest already recorded",
                    false);
            return new DispatchOutcome(idempotentAck, srId, existing.getDemographicNo());
        }

        if (messageLogDao.hasWithdrawal(clientId, sourceEndpoint, srId)) {
            throw new EReferralMessageValidationException(
                    409, ISSUE_CONFLICT, "SERVICE_REQUEST_REVOKED",
                    "This ServiceRequest was withdrawn before it arrived; send a new referral with a new id");
        }

        EReferralRequest entity = new EReferralRequest();
        entity.setFhirServiceRequestId(srId);
        entity.setDemographicNo(targetDemo);

        entity.setProviderNo(actor);
        entity.setWorkflowKind(workflowKind);
        entity.setActorRole(EReferralActorRole.RMS_TARGET.getWireCode());
        entity.setStatus(truncate(sr.hasStatus() ? sr.getStatus().toCode() : "active", MAX_STATUS_LEN));
        entity.setTaskStatus("received");
        entity.setPlacerIdentifier(truncate(extractFirstIdentifier(sr), MAX_ID_LEN));
        entity.setRevoked(false);
        entity.setCreatedAt(now);
        applyContent(entity, rawJson, now);
        entity.setLastUpdateUser(actor);
        entity.setLastUpdateDate(now);
        requireNobodyElse(entity, bundle, sr, patient, caller.boundDemographicNo(), endpoints.resourceBase());
        verifyRelatedSubjects(bundle, identity, targetDemo);
        requestDao.persist(entity);

        persistBundleQuestionnaireResponses(bundle, entity, actor, now);
        syncConsultationRequestExtIfLinked(entity, now);
        emitRedactedAnalytics(entity, EReferralEventCode.ADD_SERVICE_REQUEST, sr, false);

        Bundle response = EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_ADD_PROCESS_REQUEST,
                ACK_PREFIX + UUID.randomUUID(),
                extractResourceId(header),
                endpoints.messageSource(),
                senderEndpoint,
                srId,
                Task.TaskStatus.RECEIVED,
                workflowKind,
                "ServiceRequest accepted",
                false);
        return new DispatchOutcome(response, srId, targetDemo);
    }

    /** Compares what is requested, whatever ids and addresses the two messages use for it. */
    private static boolean holdsContentOf(EReferralRequest entity, ServiceRequest sr) {
        if (entity.getPayloadJson() == null) {
            return true;
        }
        return EReferralMessageBundleBuilder.parseBundle(entity.getPayloadJson()).getEntry().stream()
                .map(Bundle.BundleEntryComponent::getResource)
                .filter(ServiceRequest.class::isInstance)
                .filter(stored -> entity.getFhirServiceRequestId().equals(extractResourceId(stored)))
                .allMatch(stored -> EReferralCorrectionLoader.contentOf(stored)
                        .equals(EReferralCorrectionLoader.contentOf(sr)));
    }

    private DispatchOutcome handleUpdateServiceRequest(
            Bundle bundle,
            MessageHeader header,
            String rawJson,
            LocalEndpoints endpoints,
            String senderEndpoint,
            String actor,
            CallerAuthorization caller,
            LocalDateTime now) {
        ServiceRequest sr = requireRequestToKeep(bundle, header);
        rejectRevokedOrErrorServiceRequestStatus(sr);
        String srId = requireBoundedResourceId(sr, ERR_MISSING_SR_ID);
        EReferralRequest entity = requirePermittedReferral(requestDao.findByFhirServiceRequestIdForUpdate(srId), caller);
        rejectIfRevoked(entity, "Cannot update a revoked ServiceRequest");
        rejectIfTerminal(entity, "Cannot update a terminal ServiceRequest");
        if (!isAboutPatientOf(entity, bundle, sr, caller.boundDemographicNo(), endpoints.resourceBase())) {
            holdForDecision(entity, bundle, rawJson, actor, now);
            return new DispatchOutcome(
                    EReferralMessageBundleBuilder.buildTaskBundle(
                            EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST,
                            ACK_PREFIX + UUID.randomUUID(),
                            extractResourceId(header),
                            endpoints.messageSource(),
                            senderEndpoint,
                            srId,
                            parseTaskStatusOrDefault(entity.getTaskStatus(), Task.TaskStatus.ONHOLD),
                            entity.getWorkflowKind(),
                            "Update not applied yet: a clinician has to confirm the patient first",
                            false),
                    srId, entity.getDemographicNo());
        }

        // Apply authoritative Source updates without clobbering RMS Target taskStatus history.
        if (entity.getReconciliationHcn() == null && entity.getPayloadJson() != null
                && correctionHeaderId(entity).isPresent() && !entity.awaitsCorrection()) {
            // Keep the reviewed binding when a status-only update replaces a legacy payload.
            entity.setReconciliationHcn(verifiedLegacyCorrectionHcn(entity, endpoints.resourceBase()));
        }
        if (entity.awaitsCorrection()) {
            if (!isStatusUpdateForCorrection(bundle, sr, entity)) {
                throw new EReferralMessageValidationException(
                        409, ISSUE_CONFLICT, "CORRECTION_PENDING", "Data correction awaits review");
            }
        } else {
            applyContent(entity, rawJson, now);
        }
        if (sr.hasStatus()) {
            entity.applyRelatedStatus(truncate(sr.getStatus().toCode(), MAX_STATUS_LEN));
        }
        saveWorkflowStatus(entity, actor, now);

        persistBundleQuestionnaireResponses(bundle, entity, actor, now);
        emitRedactedAnalytics(entity, EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, sr, false);

        Bundle response = EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST,
                ACK_PREFIX + UUID.randomUUID(),
                extractResourceId(header),
                endpoints.messageSource(),
                senderEndpoint,
                srId,
                parseTaskStatusOrDefault(entity.getTaskStatus(), Task.TaskStatus.INPROGRESS),
                entity.getWorkflowKind(),
                "ServiceRequest updated",
                false);
        return new DispatchOutcome(response, srId, entity.getDemographicNo());
    }

    private DispatchOutcome handleDataCorrection(
            Bundle bundle,
            MessageHeader header,
            String rawJson,
            LocalEndpoints endpoints,
            String senderEndpoint,
            String actor,
            CallerAuthorization caller,
            LocalDateTime now) {
        ServiceRequest sr = requireRequestToKeep(bundle, header);
        rejectRevokedOrErrorServiceRequestStatus(sr);
        String srId = requireBoundedResourceId(sr, ERR_MISSING_SR_ID);
        EReferralRequest entity = requirePermittedReferral(requestDao.findByFhirServiceRequestIdForUpdate(srId), caller);
        rejectIfRevoked(entity, "Cannot apply data correction to a revoked ServiceRequest");
        if (!"completed".equalsIgnoreCase(entity.getStatus())) {
            rejectIfTerminal(entity, "Cannot apply data correction to a terminal ServiceRequest");
        }

        // A clinician decides on every correction; only one that names somebody else's chart is refused outright.
        isAboutPatientOf(entity, bundle, sr, caller.boundDemographicNo(), endpoints.resourceBase());
        holdForDecision(entity, bundle, rawJson, actor, now);

        Bundle response = EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST,
                ACK_PREFIX + UUID.randomUUID(),
                extractResourceId(header),
                endpoints.messageSource(),
                senderEndpoint,
                srId,
                parseTaskStatusOrDefault(entity.getTaskStatus(), Task.TaskStatus.ONHOLD),
                entity.getWorkflowKind(),
                "Data correction queued for clinician review",
                false);
        return new DispatchOutcome(response, srId, entity.getDemographicNo());
    }

    private DispatchOutcome handleRevokeServiceRequest(
            Bundle bundle,
            MessageHeader header,
            LocalEndpoints endpoints,
            String senderEndpoint,
            String actor,
            CallerAuthorization caller,
            String correlationId) {
        String srId = resolveRevokeTargetServiceRequestId(bundle, header);
        if (srId == null && hasResource(bundle, ServiceRequest.class)) {
            throw unclearRequest();
        }
        if (srId == null || srId.isBlank()) {
            throw new EReferralMessageValidationException(
                    422, ISSUE_REQUIRED, ERR_MISSING_SR,
                    "revoke-service-request requires a ServiceRequest resource or focus reference");
        }
        // What is erased cannot be brought back, so the header must not name another referral than the message holds.
        if (serviceRequestIdsOf(header.getFocus(), bundle, caller).stream()
                .anyMatch(named -> !named.equalsIgnoreCase(srId))) {
            throw unclearRequest();
        }
        EReferralRequest entity = requestDao.findByFhirServiceRequestIdForUpdate(srId)
                .filter(found -> isAuthorizedForPatient(caller, found.getDemographicNo()))
                .orElse(null);
        if (entity == null) {
            // The same answer whether the referral is unknown or closed to the caller, so that it cannot be used to
            // find out which referrals exist. The entry in the message log keeps a late add-service-request out.
            return new DispatchOutcome(
                    EReferralMessageBundleBuilder.buildTaskBundle(
                            EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST,
                            ACK_PREFIX + UUID.randomUUID(),
                            extractResourceId(header),
                            endpoints.messageSource(),
                            senderEndpoint,
                            srId,
                            Task.TaskStatus.RECEIVED,
                            EReferralRequest.WORKFLOW_EREFERRAL,
                            "Withdrawal recorded. No referral with this id is open to the sender here, so nothing was erased",
                            false),
                    srId, null, EReferralMessageLog.OUTCOME_WITHDRAWAL_RECORDED);
        }
        verifyReferralPatient(bundle, entity.getDemographicNo(), endpoints.resourceBase());
        revocationService.revokeAndErasePhi(srId, actor, caller.clientId(), correlationId);

        Bundle response = EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST,
                ACK_PREFIX + UUID.randomUUID(),
                extractResourceId(header),
                endpoints.messageSource(),
                senderEndpoint,
                srId,
                Task.TaskStatus.CANCELLED,
                entity.getWorkflowKind(),
                "ServiceRequest revoked and PHI erased",
                false);
        return new DispatchOutcome(response, srId, entity.getDemographicNo());
    }

    private DispatchOutcome handleServiceRecordRouting(
            Bundle bundle,
            MessageHeader header,
            EReferralEventCode eventCode,
            LocalEndpoints endpoints,
            String senderEndpoint,
            String actor,
            CallerAuthorization caller,
            LocalDateTime now) {
        ServiceRequest sr = requireRecordOf(bundle, header, caller);
        rejectRevokedOrErrorServiceRequestStatus(sr);
        String routingSrId = requireBoundedResourceId(sr, ERR_MISSING_SR_ID);
        EReferralRequest entity = requirePermittedReferral(findReferralOf(sr, bundle, caller), caller);
        rejectIfRevoked(entity, "Cannot route a revoked ServiceRequest");
        rejectIfTerminal(entity, "Cannot route a terminal ServiceRequest");
        Patient linked = findStoredPatient(entity);
        if (linked != null && !hasResource(bundle, Patient.class) && sr.hasSubject()
                && ("Patient/" + extractResourceId(linked)).equals(sr.getSubject().getReference())) {
            isAboutPatientOf(entity, bundle, sr, caller.boundDemographicNo(), endpoints.resourceBase());
        } else {
            verifyReferralPatient(bundle, sr, entity.getDemographicNo(), endpoints.resourceBase());
        }

        entity.setCentralIntakeRoutingId(truncate(routingSrId, MAX_ID_LEN));
        if (sr.hasStatus()) {
            entity.applyRelatedStatus(truncate(sr.getStatus().toCode(), MAX_STATUS_LEN));
        }
        saveWorkflowStatus(entity, actor, now);
        emitRedactedAnalytics(entity, eventCode, sr, false);

        Bundle response = EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST,
                ACK_PREFIX + UUID.randomUUID(),
                extractResourceId(header),
                endpoints.messageSource(),
                senderEndpoint,
                entity.getFhirServiceRequestId(),
                parseTaskStatusOrDefault(entity.getTaskStatus(), Task.TaskStatus.INPROGRESS),
                entity.getWorkflowKind(),
                "Central Intake service record recorded",
                false);
        return new DispatchOutcome(response, entity.getFhirServiceRequestId(), entity.getDemographicNo());
    }

    /**
     * The record a routing message reports. A referral can be split, and the header then names every record of it. The
     * first one that is based on a referral here stands for them, unless another is based on another referral.
     */
    private ServiceRequest requireRecordOf(Bundle bundle, MessageHeader header, CallerAuthorization caller) {
        List<ServiceRequest> named = requestsNamedBy(header, bundle);
        if (onlyOne(named) != null || named.isEmpty()) {
            return requireRequestOf(bundle, header);
        }
        Map<String, ServiceRequest> firstByReferral = new LinkedHashMap<>();
        for (ServiceRequest candidate : named) {
            findReferralOf(candidate, bundle, caller)
                    .filter(referral -> isAuthorizedForPatient(caller, referral.getDemographicNo()))
                    .ifPresent(referral -> firstByReferral.putIfAbsent(referral.getFhirServiceRequestId(), candidate));
        }
        if (firstByReferral.size() > 1) {
            throw unclearRequest();
        }
        return firstByReferral.values().stream().findFirst().orElseGet(named::getFirst);
    }

    /** The referral a record is based on, or the one that has the id of the record itself. */
    private Optional<EReferralRequest> findReferralOf(ServiceRequest sr, Bundle bundle, CallerAuthorization caller) {
        List<String> origins = serviceRequestIdsOf(sr.getBasedOn(), bundle, caller).stream().distinct().toList();
        if (origins.size() > 1) {
            throw ambiguousServiceRequest();
        }
        String id = origins.isEmpty() ? extractResourceId(sr) : origins.getFirst();
        return requestDao.findByFhirServiceRequestIdForUpdate(id);
    }

    private DispatchOutcome handleProcessRequestTask(
            Bundle bundle,
            MessageHeader header,
            EReferralEventCode eventCode,
            LocalEndpoints endpoints,
            String senderEndpoint,
            String actor,
            CallerAuthorization caller,
            LocalDateTime now) {
        boolean carriesAppointment = hasResource(bundle, Appointment.class);
        if (carriesAppointment && !hasResource(bundle, Task.class)) {
            // The performer reports a changed appointment with this event, with or without a Task.
            return handleAppointment(
                    bundle, header, eventCode, endpoints, senderEndpoint, actor, caller, now, () -> caller);
        }
        Task task = requireNamedOrFirstResource(bundle, header, Task.class, "MISSING_TASK");
        if (task.getStatus() == null) {
            throw new EReferralMessageValidationException(
                    422, ISSUE_REQUIRED, "MISSING_TASK_STATUS", "Task.status is required");
        }
        // The guide requires the referral in basedOn. Not every sender fills focus, and it can name something else.
        String srId = targetServiceRequestId(
                Stream.concat(Stream.of(task.getFocus()), task.getBasedOn().stream()).toList(), bundle, header, caller);
        if (srId == null || srId.isBlank()) {
            throw new EReferralMessageValidationException(
                    422, ISSUE_REQUIRED, "MISSING_TASK_FOCUS",
                    "Task.basedOn or Task.focus must reference a ServiceRequest");
        }

        EReferralRequest entity =
                requirePermittedReferral(requestDao.findByFhirServiceRequestIdForUpdate(srId), caller);
        rejectIfRevoked(entity, "Cannot update Task for a revoked ServiceRequest");
        // A visit request may arrive after the requester marked a consultation complete.
        if (!"completed".equalsIgnoreCase(entity.getStatus())) {
            rejectIfTerminal(entity, "Cannot update Task for a terminal ServiceRequest");
        }
        verifyReferralPatient(bundle, entity.getDemographicNo(), endpoints.resourceBase());
        LocalDateTime reportedAt = timeOf(task, bundle, now);
        // Messages can overtake each other. An older report still brings what no newer one has answered.
        boolean overtaken = reportedAt != null && entity.getTaskAppliedAt() != null
                && reportedAt.isBefore(entity.getTaskAppliedAt());
        boolean allAppointments = !carriesAppointment || storeAppointments(bundle, entity, now, caller, () -> caller);

        Extension answer = findNeedToBeSeenAnswer(task);
        if (overtaken) {
            answer = communicationDao.hasNeedsToBeSeenAnswerSince(entity.getId(), reportedAt) ? null : answer;
        } else {
            // The status of the referral belongs to the one who asked. A Task says only how far the performer is.
            entity.setTaskStatus(truncate(task.getStatus().toCode(), MAX_STATUS_LEN));
            if (reportedAt != null) {
                entity.setTaskAppliedAt(reportedAt);
            }
            // The Tasks of an eConsult keep their code after the consult became a referral; that must not undo it.
            if (isEconsultTask(task) && !isConvertedToReferral(entity)) {
                entity.setWorkflowKind(EReferralRequest.WORKFLOW_ECONSULT);
            }
        }
        boolean needToBeSeen = answer != null && isTrue(answer);
        if (answer != null) {
            entity.setInPersonVisitRequired(needToBeSeen);
            // Order answers by the specialist's clock. A late "yes" still needs attention until a Task
            // newer than the one already on file arrives, even when several reports arrive together.
            LocalDateTime visibleThrough = overtaken && needToBeSeen ? entity.getTaskAppliedAt() : null;
            communicationDao.saveNeedsToBeSeen(entity.getId(), needToBeSeen,
                    reportedAt == null ? now : reportedAt, visibleThrough, actor, now);
        }
        boolean convertedFromEconsult = false;
        if (needToBeSeen && EReferralRequest.WORKFLOW_ECONSULT.equals(entity.getWorkflowKind())) {
            entity.setWorkflowKind(EReferralRequest.WORKFLOW_EREFERRAL);
            convertedFromEconsult = true;
        }
        if (!overtaken && entity.awaitsCorrection()) {
            entity.applyRelatedStatus(mapReferralStatusFromTask(
                    task.getStatus(), entity.workflowStatus(), entity.isInPersonVisitRequired()));
        }
        if (!overtaken && task.getStatus() == Task.TaskStatus.REJECTED) {
            entity.setReconciliationHcn(null);
            messageLogDao.cancelSupersededReconciliations(srId, actor, now);
        }
        entity.setLastUpdateUser(actor);
        entity.setLastUpdateDate(now);
        requestDao.merge(entity);

        emitRedactedAnalytics(entity, eventCode, null, convertedFromEconsult);

        String done = convertedFromEconsult ? "Converted eConsult to eReferral"
                : overtaken ? "Task recorded; its status was not applied because a newer one is known"
                : "Task status recorded";
        Bundle response = EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST,
                ACK_PREFIX + UUID.randomUUID(),
                extractResourceId(header),
                endpoints.messageSource(),
                senderEndpoint,
                srId,
                overtaken ? parseTaskStatusOrDefault(entity.getTaskStatus(), task.getStatus()) : task.getStatus(),
                entity.getWorkflowKind(),
                allAppointments ? done : done + ". " + APPOINTMENT_OVERTAKEN,
                entity.isInPersonVisitRequired()
                        ? answer == null ? EReferralEventCode.NEED_TO_BE_SEEN_EXTENSION_URL : answer.getUrl() : null);
        return new DispatchOutcome(response, srId, entity.getDemographicNo(),
                overtaken || !allAppointments
                        ? EReferralMessageLog.OUTCOME_OVERTAKEN : EReferralMessageLog.OUTCOME_PROCESSED);
    }

    /**
     * When the reported state came about: {@code Task.lastModified}, else the time the message was put together.
     *
     * @return LocalDateTime UTC time, or {@code null} when the message gives none to the second
     */
    private static LocalDateTime timeOf(Task task, Bundle bundle, LocalDateTime arrival) {
        return task.getLastModifiedElement().hasTime()
                ? notAfter(arrival, task.getLastModified()) : timeOf(bundle, arrival);
    }

    /** When a message was put together, in UTC, or {@code null} when it does not say. */
    static LocalDateTime timeOf(Bundle bundle, LocalDateTime arrival) {
        return notAfter(arrival, bundle.getTimestamp());
    }

    /** A sender whose clock is ahead must not keep later reports out. */
    private static LocalDateTime notAfter(LocalDateTime arrival, Date time) {
        if (time == null) {
            return null;
        }
        LocalDateTime reported = LocalDateTime.ofInstant(time.toInstant(), ZoneOffset.UTC);
        return (reported.isAfter(arrival) ? arrival : reported).truncatedTo(ChronoUnit.MILLIS);
    }

    private DispatchOutcome handleAppointment(
            Bundle bundle,
            MessageHeader header,
            EReferralEventCode eventCode,
            LocalEndpoints endpoints,
            String senderEndpoint,
            String actor,
            CallerAuthorization caller,
            LocalDateTime now,
            Supplier<CallerAuthorization> forChanges) {
        Appointment appt = requireFirstResource(bundle, Appointment.class, "MISSING_APPOINTMENT");
        String srId = targetServiceRequestId(appt.getBasedOn(), bundle, header, caller);
        if (srId == null || srId.isBlank()) {
            throw new EReferralMessageValidationException(
                    422, ISSUE_REQUIRED, "MISSING_APPOINTMENT_BASED_ON",
                    "Appointment.basedOn must reference a ServiceRequest");
        }
        EReferralRequest entity = requirePermittedReferral(requestDao.findByFhirServiceRequestIdForUpdate(srId), caller);
        rejectIfRevoked(entity, "Cannot attach Appointment to a revoked ServiceRequest");
        rejectIfTerminal(entity, "Cannot attach Appointment to a terminal ServiceRequest");
        verifyReferralPatient(bundle, entity.getDemographicNo(), endpoints.resourceBase());
        boolean allApplied = storeAppointments(bundle, entity, now, caller, forChanges);

        // Preserve ServiceRequest.status (e.g. "active") rather than overwriting it with Appointment.status.
        entity.setLastUpdateUser(actor);
        entity.setLastUpdateDate(now);
        requestDao.merge(entity);

        emitRedactedAnalytics(entity, eventCode, null, false);

        Bundle response = EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST,
                ACK_PREFIX + UUID.randomUUID(),
                extractResourceId(header),
                endpoints.messageSource(),
                senderEndpoint,
                srId,
                parseTaskStatusOrDefault(entity.getTaskStatus(), Task.TaskStatus.ACCEPTED),
                entity.getWorkflowKind(),
                allApplied ? "Appointment recorded" : APPOINTMENT_OVERTAKEN,
                false);
        return new DispatchOutcome(response, srId, entity.getDemographicNo(),
                allApplied ? EReferralMessageLog.OUTCOME_PROCESSED : EReferralMessageLog.OUTCOME_OVERTAKEN);
    }

    /**
     * Stores every appointment of a message with its referral, or refuses the message. The caller must hold the
     * lock on the row: the stored appointments are read, completed and written back. They are ordered by the time of
     * the message, since a Task sent along can be older than the news about its appointment.
     *
     * @param forChanges Supplier what the caller may do to an appointment stored before: a permission to add one is
     *                   not a permission to change it
     * @return boolean false when a newer report of an appointment was known and has been kept
     */
    private boolean storeAppointments(
            Bundle bundle, EReferralRequest entity, LocalDateTime now, CallerAuthorization caller,
            Supplier<CallerAuthorization> forChanges) {
        LocalDateTime reportedAt = timeOf(bundle, now);
        List<EReferralAppointments.Entry> reported = new ArrayList<>();
        List<Appointment> appointments = bundle.getEntry().stream()
                .map(Bundle.BundleEntryComponent::getResource)
                .filter(Appointment.class::isInstance)
                .map(Appointment.class::cast)
                .toList();
        for (Appointment appointment : appointments) {
            requireBoundedResourceId(appointment, "MISSING_APPOINTMENT_ID");
            if (appointment.getStatus() == null) {
                throw new EReferralMessageValidationException(
                        422, ISSUE_REQUIRED, "MISSING_APPOINTMENT_STATUS", "Appointment.status is required");
            }
            List<String> basedOn = serviceRequestIdsOf(appointment.getBasedOn(), bundle, caller);
            boolean ofThisReferral = basedOn.isEmpty()
                    ? appointment.getBasedOn().stream().noneMatch(EReferralDirectMessagingService::leadsNowhere)
                    : basedOn.contains(entity.getFhirServiceRequestId());
            if (!ofThisReferral) {
                throw new EReferralMessageValidationException(
                        422, "invariant", "APPOINTMENT_REFERRAL_MISMATCH",
                        "Every Appointment must be based on the ServiceRequest of the message");
            }
            reported.add(EReferralAppointments.describe(appointment, bundle, reportedAt));
        }
        String stored = entity.getAppointmentsJson();
        boolean allApplied = !reported.removeIf(entry -> EReferralAppointments.isOvertaken(stored, entry));
        if (reported.isEmpty()) {
            return allApplied;
        }
        if (EReferralAppointments.changesAny(stored, reported)) {
            CallerAuthorization change = forChanges.get();
            if (change.enforced() && !change.canUpdateAppointment()) {
                throw new EReferralMessageValidationException(
                        403, ISSUE_FORBIDDEN, "INSUFFICIENT_SCOPE", "Changing an appointment requires update permission");
            }
            authorizeCallerForPatient(change, entity.getDemographicNo());
        }
        String merged = EReferralAppointments.merge(stored, reported);
        entity.setAppointmentsJson(merged);
        syncConsultationAppointment(entity, stored);
        return allApplied;
    }

    private void syncConsultationAppointment(EReferralRequest entity, String previous) {
        if (consultationRequestDao == null || entity.getConsultationRequestId() == null) {
            return;
        }
        // Clinic staff can edit the linked appointment. Do not replay the old time when a
        // message only adds an unrelated appointment or repeats information we already held.
        Instant chosen = consultationStart(entity.getAppointmentsJson());
        if (Objects.equals(chosen, consultationStart(previous))) {
            return;
        }
        ConsultationRequest consult = consultationRequestDao.find(entity.getConsultationRequestId());
        if (consult == null) {
            return;
        }
        Date synced = chosen != null ? Date.from(chosen) : null;
        Date syncedTime = io.github.carlos_emr.carlos.utility.TimeOfDay.of(synced);
        if (!Objects.equals(consult.getAppointmentDate(), synced)
                || !Objects.equals(consult.getAppointmentTime(), syncedTime)) {
            consult.setAppointmentDate(synced);
            consult.setAppointmentTime(synced);
            consultationRequestDao.merge(consult);
        }
    }

    private static Instant consultationStart(String appointments) {
        Instant latestActive = null;
        Instant latestFulfilled = null;
        for (EReferralAppointments.Entry entry : EReferralAppointments.read(appointments)) {
            if (entry.start() == null || entry.start().isBlank()) {
                continue;
            }
            String status = entry.status() == null ? "" : entry.status().trim().toLowerCase(Locale.ROOT);
            if ("cancelled".equals(status) || "entered-in-error".equals(status) || "noshow".equals(status)) {
                continue;
            }
            Instant start;
            try {
                start = Instant.parse(entry.start());
            } catch (RuntimeException ignored) {
                continue;
            }
            if ("fulfilled".equals(status)) {
                if (latestFulfilled == null || start.isAfter(latestFulfilled)) {
                    latestFulfilled = start;
                }
            } else if (latestActive == null || start.isAfter(latestActive)) {
                latestActive = start;
            }
        }
        return latestActive != null ? latestActive : latestFulfilled;
    }

    private DispatchOutcome handleCommunication(
            Bundle bundle,
            MessageHeader header,
            EReferralEventCode eventCode,
            LocalEndpoints endpoints,
            String senderEndpoint,
            String actor,
            CallerAuthorization caller,
            LocalDateTime now) {
        Communication comm = requireNamedOrFirstResource(
                bundle, header, Communication.class, "MISSING_COMMUNICATION");
        String commId = requireBoundedResourceId(comm, "MISSING_COMMUNICATION_ID");
        String srId = targetServiceRequestId(comm.getBasedOn(), bundle, header, caller);
        if (srId == null || srId.isBlank()) {
            throw new EReferralMessageValidationException(
                    422, ISSUE_REQUIRED, "MISSING_COMMUNICATION_BASED_ON",
                    "Communication.basedOn must reference a ServiceRequest");
        }
        EReferralRequest entity = requirePermittedReferral(requestDao.findByFhirServiceRequestIdForUpdate(srId), caller);
        rejectIfRevoked(entity, "Cannot attach Communication to revoked ServiceRequest");
        verifyReferralPatient(bundle, entity.getDemographicNo(), endpoints.resourceBase());

        StringBuilder msgText = new StringBuilder();
        for (Communication.CommunicationPayloadComponent part : comm.getPayload()) {
            if (part.hasContentStringType()) {
                if (!msgText.isEmpty()) {
                    msgText.append('\n');
                }
                msgText.append(part.getContentStringType().getValue());
            }
        }
        Long expectedParentId = entity.getId() != null ? entity.getId() : 0L;
        Optional<EReferralCommunication> existingComm = communicationDao.findByFhirCommunicationId(commId);
        if (existingComm.isPresent()) {
            EReferralCommunication prior = existingComm.get();
            if (!Objects.equals(prior.getEreferralRequestId(), expectedParentId)) {
                throw new EReferralMessageValidationException(
                        409, ISSUE_CONFLICT, "COMMUNICATION_PARENT_MISMATCH",
                        "Communication id is already bound to a different ServiceRequest");
            }
            if (!EReferralMessageLog.DIRECTION_INBOUND.equals(prior.getDirection())) {
                throw new EReferralMessageValidationException(
                        409, ISSUE_CONFLICT, "COMMUNICATION_ID_IN_USE",
                        "Communication id belongs to a message this clinic wrote");
            }
            if (prior.isPayloadRedacted()) {
                throw new EReferralMessageValidationException(
                        409, ISSUE_CONFLICT, "COMMUNICATION_REDACTED",
                        "Cannot resurrect a redacted Communication tombstone");
            }
        }
        EReferralCommunication row = existingComm.orElseGet(EReferralCommunication::new);
        String text = msgText.isEmpty() ? null : msgText.toString();
        if (row.getMessageText() != null && !row.getMessageText().equals(text)) {
            // Somebody may have acted on the earlier text.
            row.setEarlierTextsJson(EReferralEarlierTexts.add(
                    row.getEarlierTextsJson(), row.getMessageText(), row.getSentAt()));
        }
        row.setFhirCommunicationId(commId);
        row.setEreferralRequestId(expectedParentId);
        row.setDirection(EReferralMessageLog.DIRECTION_INBOUND);
        row.setSenderRole(eventCode == EReferralEventCode.SEND_COMMUNICATION_FROM_PROVIDER
                ? "PROVIDER" : "REQUESTER");
        row.setSentAt(comm.hasSent()
                ? LocalDateTime.ofInstant(comm.getSent().toInstant(), ZoneOffset.UTC)
                : now);
        row.setPayloadRedacted(false);
        row.setMessageText(text);
        row.setLastUpdateUser(actor);
        row.setLastUpdateDate(now);
        if (row.getId() == null) {
            communicationDao.persist(row);
        } else {
            communicationDao.merge(row);
        }

        Bundle response = EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST,
                ACK_PREFIX + UUID.randomUUID(),
                extractResourceId(header),
                endpoints.messageSource(),
                senderEndpoint,
                srId,
                parseTaskStatusOrDefault(entity.getTaskStatus(), Task.TaskStatus.INPROGRESS),
                entity.getWorkflowKind(),
                "Communication recorded",
                false);
        return new DispatchOutcome(response, srId, entity.getDemographicNo());
    }

    /**
     * Works out for whom the caller may send this event: the scopes must allow this kind of change, and a clinician
     * behind the token must be allowed to change consultations, as on the pages of CARLOS.
     */
    private CallerAuthorization buildCallerAuthorization(
            SmartAuthorizationService.SmartPrincipal principal, EReferralEventCode eventCode, String correlationId) {
        if (principal == null || principal.grantedScopes() == null || principal.grantedScopes().isBlank()) {
            throw new EReferralMessageValidationException(
                    403, ISSUE_FORBIDDEN, "INSUFFICIENT_SCOPE", "SMART principal and write scope required");
        }
        List<SmartScopeParser.ParsedScope> parsed = SmartScopeParser.parse(principal.grantedScopes());
        boolean patientWrite = hasEventWriteInContext(parsed, "patient", eventCode);
        boolean userWrite = hasEventWriteInContext(parsed, "user", eventCode);
        if (!patientWrite && !userWrite) {
            recordRefusal(principal, eventCode, correlationId, "INSUFFICIENT_SCOPE");
            throw new EReferralMessageValidationException(
                    403, ISSUE_FORBIDDEN, "INSUFFICIENT_SCOPE", "SMART write scope required for $process-message");
        }
        LoggedInInfo clinician = new LoggedInInfo();
        Provider provider = new Provider();
        provider.setProviderNo(principal.providerNo());
        clinician.setLoggedInProvider(provider);
        if (securityInfoManager == null || !(securityInfoManager.hasPrivilege(clinician, "_con", "w", null)
                || securityInfoManager.hasPrivilege(clinician, SmartPrivileges.EREFERRAL_CLINICAL, "w", null))) {
            recordRefusal(principal, eventCode, correlationId, "CONSULTATION_ACCESS_DENIED");
            throw new EReferralMessageValidationException(
                    403, ISSUE_FORBIDDEN, "CONSULTATION_ACCESS_DENIED", "Consultation write access required");
        }
        boolean patientScopedOnly = patientWrite && !userWrite;
        return new CallerAuthorization(
                true,
                patientScopedOnly,
                parsed.stream().anyMatch(scope -> ("user".equals(scope.context())
                        || patientScopedOnly && "patient".equals(scope.context())) && scope.allows("Appointment", 'u')),
                principal.clientId(),
                principal.providerNo(),
                principal.demographicNo(),
                eventCode,
                correlationId);
    }

    /**
     * Audits a message that was refused before it was known which patient it is about.
     *
     * @param principal     SmartPrincipal the refused caller
     * @param eventCode     EReferralEventCode the event, or null when the message was not read
     * @param correlationId String request correlation id
     * @param reason        String fixed reason code
     */
    public void recordRefusal(
            SmartAuthorizationService.SmartPrincipal principal,
            EReferralEventCode eventCode,
            String correlationId,
            String reason) {
        recordAudit(principal.providerNo(), null, eventCode == null ? "UNREAD" : eventCode.getCode(),
                eventCode == null ? null : eventCode.getReceiverRole(), principal.clientId(),
                OUTCOME_DENIED, correlationId, reason);
    }

    private static boolean hasEventWriteInContext(
            List<SmartScopeParser.ParsedScope> parsed, String ctx, EReferralEventCode eventCode) {
        return parsed.stream().anyMatch(s -> ctx.equals(s.context()) && scopeAllowsEvent(s, eventCode));
    }

    private static boolean scopeAllowsEvent(SmartScopeParser.ParsedScope scope, EReferralEventCode eventCode) {
        return switch (eventCode) {
            case ADD_SERVICE_REQUEST -> scope.allows("ServiceRequest", 'c');
            case NOTIFY_UPDATE_SERVICE_REQUEST,
                    NOTIFY_DATA_CORRECTION,
                    NOTIFY_ADD_SERVICE_RECORD,
                    NOTIFY_UPDATE_SERVICE_RECORD -> scope.allows("ServiceRequest", 'u');
            case REVOKE_SERVICE_REQUEST -> scope.allows("ServiceRequest", 'd');
            case NOTIFY_ADD_PROCESS_REQUEST -> scope.allows("Task", 'c');
            case NOTIFY_UPDATE_PROCESS_REQUEST -> scope.allows("Task", 'u');
            case NOTIFY_ADD_APPOINTMENT -> scope.allows("Appointment", 'c')
                    || scope.allows("Appointment", 'u');
            case SEND_COMMUNICATION_FROM_REQUESTER,
                    SEND_COMMUNICATION_FROM_PROVIDER -> scope.allows("Communication", 'c');
        };
    }

    /**
     * Returns the referral a message is about, or refuses the message with one answer for a referral that is unknown
     * and one the caller may not touch: a different answer would tell anybody which referral ids exist here.
     */
    private EReferralRequest requirePermittedReferral(Optional<EReferralRequest> found, CallerAuthorization caller) {
        return found.filter(entity -> isAuthorizedForPatient(caller, entity.getDemographicNo()))
                .orElseThrow(() -> new EReferralMessageValidationException(
                        404, ISSUE_NOT_FOUND, ERR_SR_NOT_FOUND, MSG_SR_NOT_FOUND));
    }

    private boolean isAuthorizedForPatient(CallerAuthorization caller, Integer demographicNo) {
        try {
            authorizeCallerForPatient(caller, demographicNo);
            return true;
        } catch (EReferralMessageValidationException refusal) {
            LOG.warn("eReferral message names a referral its sender may not touch [reason={}]", refusal.getErrorCategory());
            return false;
        }
    }

    private void authorizeCallerForPatient(CallerAuthorization caller, Integer targetDemographicNo) {
        if (!caller.enforced()) {
            return;
        }
        try {
            requireAccessToPatient(caller, targetDemographicNo);
        } catch (EReferralMessageValidationException refusal) {
            // The sender may be told that the referral is unknown. The audit says what happened, and to whose record.
            recordAudit(caller.providerNo(), targetDemographicNo, caller.event().getCode(),
                    caller.event().getReceiverRole(), caller.clientId(), OUTCOME_DENIED, caller.correlationId(),
                    refusal.getErrorCategory());
            throw refusal;
        }
    }

    private void requireAccessToPatient(CallerAuthorization caller, Integer targetDemographicNo) {
        if (targetDemographicNo == null || targetDemographicNo <= 0) {
            throw new EReferralMessageValidationException(
                    403, ISSUE_FORBIDDEN, "PATIENT_CONTEXT_REQUIRED",
                    "Target patient demographic context is required");
        }
        if (caller.patientScopedOnly()) {
            if (caller.boundDemographicNo() == null || !caller.boundDemographicNo().equals(targetDemographicNo)) {
                throw new EReferralMessageValidationException(
                        403, ISSUE_FORBIDDEN, "CROSS_PATIENT_ACCESS_DENIED",
                        "Patient-scoped SMART token cannot modify another patient's referral");
            }
            if (!isClinicianChartAuthorized(caller.providerNo(), targetDemographicNo)) {
                throw new EReferralMessageValidationException(
                        403, ISSUE_FORBIDDEN, "CHART_ACCESS_DENIED",
                        "Clinician lacks chart authorization for target patient");
            }
            return;
        }
        if (!isClinicianChartAuthorized(caller.providerNo(), targetDemographicNo)) {
            throw new EReferralMessageValidationException(
                    403, ISSUE_FORBIDDEN, "CHART_ACCESS_DENIED",
                    "Clinician lacks chart authorization for target patient");
        }
    }

    private boolean isClinicianChartAuthorized(String providerNo, int demographicNo) {
        if (securityInfoManager == null || providerNo == null || providerNo.isBlank()) {
            return false;
        }
        if (SmartPrivileges.isMergedChart(demographicMergedDao, demographicNo)) {
            return false;
        }
        LoggedInInfo syntheticInfo = new LoggedInInfo();
        Provider p = new Provider();
        p.setProviderNo(providerNo);
        syntheticInfo.setLoggedInProvider(p);
        return SmartPrivileges.hasPatientChartAccess(securityInfoManager, syntheticInfo, demographicNo)
                && SmartPrivileges.hasEReferralWriteAccess(securityInfoManager, syntheticInfo, demographicNo)
                && SmartPrivileges.isInProgramDomain(caseManagementManager, providerNo, demographicNo);
    }

    private static void rejectIfRevoked(EReferralRequest entity, String message) {
        if (entity.isRevoked()) {
            throw new EReferralMessageValidationException(
                    409, ISSUE_CONFLICT, "SERVICE_REQUEST_REVOKED", message);
        }
    }

    private static Integer extractNumericPatientId(Patient patient) {
        return parseChartNo(patient.getIdElement());
    }

    private static Integer extractSubjectPatientId(ServiceRequest sr) {
        return sr.hasSubject() && sr.getSubject().hasReference()
                ? parseChartNo(new IdType(sr.getSubject().getReference().trim()))
                : null;
    }

    private static Integer parseChartNo(IdType id) {
        String idPart = id.getIdPart();
        if (idPart == null || !idPart.matches("^[0-9]{1,9}$")) {
            return null;
        }
        int parsed = Integer.parseInt(idPart);
        return parsed > 0 ? Integer.valueOf(parsed) : null;
    }

    private static void applyContent(EReferralRequest entity, String message, LocalDateTime now) {
        entity.setPayloadJson(message);
        // The column keeps milliseconds, and a decision names the values it was made on by this time.
        entity.setContentAppliedAt(now.truncatedTo(ChronoUnit.MILLIS));
    }

    /**
     * Keeps a message beside its referral, which stays as it is until a clinician decides. The newest message counts:
     * each one carries the whole referral.
     */
    private void holdForDecision(
            EReferralRequest entity, Bundle bundle, String rawJson, String actor, LocalDateTime now) {
        // Refuses here, where the sender can be told, what could not be stored after the decision.
        checkBundleQuestionnaireResponses(bundle, entity);
        entity.setReconciliationHcn(null);
        messageLogDao.cancelSupersededReconciliations(entity.getFhirServiceRequestId(), actor, now);
        entity.setPendingCorrectionJson(rawJson);
        // The column keeps milliseconds, and the decision names the correction by this time.
        entity.setPendingCorrectionAt(now.truncatedTo(ChronoUnit.MILLIS));
        entity.setLastUpdateUser(actor);
        entity.setLastUpdateDate(now);
        requestDao.merge(entity);
    }

    /**
     * Compares everybody a message calls its patient with the chart of the referral. A changed health card number is
     * no reason to refuse, since corrections exist to report one. Only a patient known here under another chart is.
     *
     * @return boolean true when the message is about the patient of the chart, false when that cannot be told
     */
    private boolean isAboutPatientOf(
            EReferralRequest entity, Bundle bundle, ServiceRequest sr, Integer launchDemographicNo, String localEndpoint) {
        List<Patient> patients = everybodyNamedIn(bundle, sr);
        Patient ofRequest = requireClearPatientOf(sr, bundle);
        if (ofRequest != null && !patients.contains(ofRequest)) {
            patients.add(ofRequest);
        }
        boolean certain = true;
        for (Patient patient : patients) {
            certain &= isPatientOf(entity, patient, launchDemographicNo, localEndpoint);
        }
        boolean explicitChart = false;
        if (sr.hasSubject() && sr.getSubject().hasReference()) {
            IdType address = new IdType(sr.getSubject().getReference().trim());
            if (address.hasBaseUrl() && ofRequest == null) {
                // A foreign absolute reference cannot be resolved against a local chart.
                verifyReferralPatient(bundle, sr, entity.getDemographicNo(), localEndpoint);
                return certain;
            }
            if ("Patient".equals(address.getResourceType())
                    && (!address.hasBaseUrl() || localEndpoint != null && SmartOriginValidator.sameHttpsResource(
                            withoutTrailingSlash(localEndpoint) + "/Patient/" + address.getIdPart(),
                            address.toVersionless().getValue()))) {
                Integer chart = parsePatientNumber(address.getIdPart());
                explicitChart = chart != null && chart.equals(entity.getDemographicNo());
                if (chart != null && !explicitChart
                        && (ofRequest == null || !address.getIdPart().equals(extractResourceId(ofRequest)))) {
                    throw subjectMismatch();
                }
            }
        }
        if (ofRequest == null || extractOntarioHcn(ofRequest) != null) {
            Patient known = findStoredPatient(entity);
            boolean knownReference = ofRequest == null && known != null && sr.hasSubject()
                    && ("Patient/" + extractResourceId(known)).equals(sr.getSubject().getReference());
            if (knownReference && !explicitChart) {
                // A repeat reference can identify the stored partner patient without resending
                // that Patient. The rest of the message must still agree with the chart.
                String hcn = validateSubjectAndReconcileHcn(sr.getSubject(), extractOntarioHcn(known));
                PatientReferences refs = new PatientReferences(extractResourceId(known), null, null, localEndpoint);
                ReferralPatient resolved = verifyRelatedSubjects(bundle,
                        new ReferralPatient(entity.getDemographicNo(), hcn, refs), entity.getDemographicNo());
                if (resolved.hcn() != null) {
                    verifyExplicitDemographicMatchesHcn(entity.getDemographicNo(), resolved.hcn());
                }
            } else if (certain || explicitChart || resourcesIn(bundle, QuestionnaireResponse.class).stream()
                    .anyMatch(qr -> qr.hasSubject() && qr.getSubject().hasIdentifier())) {
                verifyReferralPatient(bundle, sr, entity.getDemographicNo(), localEndpoint);
            }
        }
        return certain;
    }

    /**
     * Refuses a new referral when its message calls somebody else the patient of the request or of a form. Nobody looks
     * at it before it is in the chart, as somebody does at an update that waits. With only one Patient in the message, a
     * reference that leads nowhere is no such case: samples of the guide have it. Another number, name or birth date is.
     * A name that only looks different is none, when the birth date is the same.
     */
    private void requireNobodyElse(
            EReferralRequest entity, Bundle bundle, ServiceRequest sr, Patient patient, Integer launchDemographicNo,
            String localEndpoint) {
        boolean onlyPatient = onlyOne(resourcesIn(bundle, Patient.class)) != null;
        String hcn = withoutVersionCode(findOntarioHcn(patient));
        for (Patient named : everybodyNamedIn(bundle, sr)) {
            if (named == patient || isPatientOf(entity, named, launchDemographicNo, localEndpoint)) {
                continue;
            }
            String namedHcn = withoutVersionCode(findOntarioHcn(named));
            Demographic chart = demographicDao.getDemographicById(entity.getDemographicNo());
            boolean somebodyElse = !hcn.isEmpty() && !namedHcn.isEmpty() ? !namedHcn.equals(hcn)
                    : !onlyPatient || chart != null && !namesNobodyElse(named, chart, patient)
                            && !isNameInAnotherForm(named, patient);
            if (somebodyElse) {
                throw new EReferralMessageValidationException(
                        422, "invariant", "PATIENT_SUBJECT_MISMATCH",
                        "Every subject in the message must be the Patient of the ServiceRequest");
            }
        }
    }

    /**
     * Whether two records with one birth date can give the name of one person in two forms: an initial or a short form of
     * the given name, a name without its accents, another family name after a marriage. A twin has another given name.
     */
    private static boolean isNameInAnotherForm(Patient one, Patient other) {
        Collator letters = Collator.getInstance(Locale.CANADA_FRENCH);
        letters.setStrength(Collator.PRIMARY);
        String birthDate = one.getBirthDateElement().getValueAsString();
        return birthDate != null && birthDate.equals(other.getBirthDateElement().getValueAsString())
                && one.getName().stream().anyMatch(name -> other.getName().stream().anyMatch(known -> {
                    String given = normalizeName(name.getGivenAsSingleString());
                    String knownGiven = normalizeName(known.getGivenAsSingleString());
                    return letters.equals(normalizeName(name.getFamily()), normalizeName(known.getFamily()))
                            ? given.isEmpty() || knownGiven.isEmpty()
                                    || letters.equals(given.substring(0, 1), knownGiven.substring(0, 1))
                            : isSameGivenName(given, knownGiven);
                }));
    }

    /** Everybody the request and the forms of a message call their patient. A form can leave that to its own request. */
    private static List<Patient> everybodyNamedIn(Bundle bundle, ServiceRequest sr) {
        List<Patient> patients = new ArrayList<>(patientsNamedBy(sr.getSubject(), sr, bundle));
        for (Bundle.BundleEntryComponent entry : bundle.getEntry()) {
            if (entry.getResource() instanceof QuestionnaireResponse qr) {
                if (qr.hasSubject()) {
                    patients.addAll(patientsNamedBy(qr.getSubject(), qr, bundle));
                } else {
                    allNamedBy(qr.getBasedOn(), qr, bundle, ServiceRequest.class).forEach(request ->
                            patients.addAll(patientsNamedBy(request.getSubject(), request, bundle)));
                }
            }
        }
        return patients;
    }

    /**
     * Everybody a subject names: the Patient of the message it points to, or each one it can mean, and what the reference
     * itself says when the message holds no such Patient or the reference carries a health card number of its own.
     */
    private static List<Patient> patientsNamedBy(Reference subject, Resource holder, Bundle bundle) {
        Patient inMessage = findPatient(subject, holder, bundle);
        List<Patient> named = new ArrayList<>(inMessage != null
                ? List.of(inMessage) : namedBy(subject, holder, bundle, Patient.class));
        Patient byReference = new Patient();
        IdType id = idIn(subject, Patient.class);
        if (id != null) {
            byReference.setId(id);
        }
        if (subject.hasIdentifier()) {
            byReference.addIdentifier(subject.getIdentifier());
        }
        if (named.isEmpty() ? !subject.isEmpty() : findOntarioHcn(byReference) != null) {
            named.add(byReference);
        }
        return named;
    }

    /**
     * A form as it is stored. A later message can replace the one it came in, and a relative reference would then be read
     * at the server of the referral. When the form is at another server, a reference to a Patient there gets its whole
     * address, unless it means the patient of the referral.
     */
    static QuestionnaireResponse formToStore(QuestionnaireResponse sent, ServiceRequest sr, Bundle bundle) {
        String server = serverOf(sent, bundle);
        if (server == null || server.equalsIgnoreCase(serverOf(sr, bundle))) {
            return sent;
        }
        Patient ofReferral = patientOf(sr, bundle);
        QuestionnaireResponse form = sent.copy();
        for (Reference reference : EReferralMessageBundleBuilder.FHIR_R4.newTerser()
                .getAllPopulatedChildElementsOfType(form, Reference.class)) {
            IdType id = idIn(reference, Patient.class);
            if (id != null && id.hasResourceType() && !id.hasBaseUrl()
                    && findPatient(reference, sent, bundle) != ofReferral) {
                reference.setReference(new IdType(server, id.getResourceType(), id.getIdPart(), null).getValue());
            }
        }
        return form;
    }

    /** Like {@link #patientOf}, but refuses a message with several Patients that does not say which one is meant. */
    private static Patient requireClearPatientOf(ServiceRequest sr, Bundle bundle) {
        Patient patient = patientOf(sr, bundle);
        if (patient == null && hasResource(bundle, Patient.class)) {
            throw new EReferralMessageValidationException(
                    422, "invariant", "UNCLEAR_PATIENT",
                    "ServiceRequest.subject must reference the one Patient of the message that is meant");
        }
        return patient;
    }

    /**
     * The Patient of the message a request is about: the one its subject points to, else the one whose health card number
     * it gives, else the only one. {@code null} when there is none, or several and the subject leaves open which.
     */
    static Patient patientOf(ServiceRequest sr, Bundle bundle) {
        List<Patient> meant = namedBy(sr.getSubject(), sr, bundle, Patient.class);
        if (meant.isEmpty()) {
            meant = resourcesIn(bundle, Patient.class);
            if (onlyOne(meant) == null) {
                meant = patientsWithNumberOf(sr.getSubject(), bundle);
            }
        }
        return onlyOne(meant);
    }

    /** The Patients of the message with the Ontario health card number that a reference gives; none when it gives none. */
    static List<Patient> patientsWithNumberOf(Reference reference, Bundle bundle) {
        String hcn = withoutVersionCode(findOntarioHcn(new Patient().addIdentifier(reference.getIdentifier())));
        return hcn.isEmpty() ? List.of() : resourcesIn(bundle, Patient.class).stream()
                .filter(patient -> hcn.equals(withoutVersionCode(findOntarioHcn(patient)))).toList();
    }

    /**
     * The Patient a reference points to, in the message or inside the resource that has the reference, or {@code null}.
     *
     * @param holder Resource the resource of the message that has the reference
     */
    static Patient findPatient(Reference reference, Resource holder, Bundle bundle) {
        if (reference.getReferenceElement().isLocal()) {
            return reference.getResource() instanceof Patient patient ? patient : null;
        }
        return onlyOne(namedBy(reference, holder, bundle, Patient.class));
    }

    /**
     * The resources of one kind in the message that a reference can mean; more than one when it leaves open which. The
     * entry at the address counts first, whatever version is named. FHIR reads a relative reference at the server of the
     * entry that holds it. As in the examples of the guide, the id counts else, whatever the fullUrl of its entry, and a
     * UUID may be written in upper or lower case. The resource the parser puts into a reference is of no use here: it
     * ignores the server, and two servers can give one number to two people.
     */
    private static <T extends Resource> List<T> namedBy(
            Reference reference, Resource holder, Bundle bundle, Class<T> kind) {
        IdType id = idIn(reference, kind);
        if (id == null) {
            return List.of();
        }
        String server = id.hasBaseUrl() || !id.hasResourceType() ? null : serverOf(holder, bundle);
        String address = (server == null ? id.toVersionless()
                : new IdType(server, id.getResourceType(), id.getIdPart(), null)).getValue();
        List<Resource> there = bundle.getEntry().stream()
                .filter(entry -> address.equalsIgnoreCase(entry.getFullUrl()))
                .map(Bundle.BundleEntryComponent::getResource).toList();
        if (!there.isEmpty()) {
            return there.stream().filter(kind::isInstance).map(kind::cast).toList();
        }
        boolean choice = onlyOne(resourcesIn(bundle, kind)) == null;
        // The number of a record on another server says nothing when there is a choice.
        return id.hasBaseUrl() && choice ? List.of() : bundle.getEntry().stream()
                .filter(entry -> kind.isInstance(entry.getResource()))
                .filter(entry -> !choice || server == null || serverOf(entry) == null
                        || server.equalsIgnoreCase(serverOf(entry)))
                .map(entry -> kind.cast(entry.getResource()))
                .filter(resource -> extractIdPart(id).equalsIgnoreCase(extractResourceId(resource)))
                .toList();
    }

    /** The server a resource of the message is on, or {@code null} when the address of its entry does not say. */
    private static String serverOf(Resource resource, Bundle bundle) {
        return bundle.getEntry().stream().filter(entry -> entry.getResource() == resource)
                .findFirst().map(EReferralDirectMessagingService::serverOf).orElse(null);
    }

    private static String serverOf(Bundle.BundleEntryComponent entry) {
        IdType address = new IdType(entry.getFullUrl());
        return entry.hasResource() && entry.getResource().fhirType().equals(address.getResourceType())
                ? address.getBaseUrl() : null;
    }

    private static <T extends Resource> List<T> allNamedBy(
            List<Reference> references, Resource holder, Bundle bundle, Class<T> kind) {
        return references.stream().flatMap(reference -> namedBy(reference, holder, bundle, kind).stream()).toList();
    }

    private static <T extends Resource> List<T> resourcesIn(Bundle bundle, Class<T> kind) {
        return bundle.getEntry().stream()
                .map(Bundle.BundleEntryComponent::getResource)
                .filter(kind::isInstance)
                .map(kind::cast)
                .toList();
    }

    /** The resource in a list that holds no other, or {@code null}. A message may hold one twice. */
    private static <T extends Resource> T onlyOne(List<T> resources) {
        return !resources.isEmpty() && resources.stream().allMatch(resources.getFirst()::equalsDeep)
                ? resources.getFirst() : null;
    }

    /** The id a reference gives, or {@code null} when it gives none or names another kind of resource. */
    private static IdType idIn(Reference reference, Class<? extends Resource> kind) {
        IdType id = reference.hasReference() ? new IdType(reference.getReference().trim()) : null;
        return id != null && id.hasIdPart()
                && (id.getResourceType() == null || kind.getSimpleName().equals(id.getResourceType())) ? id : null;
    }

    private boolean isPatientOf(
            EReferralRequest entity, Patient patient, Integer launchDemographicNo, String localEndpoint) {
        Integer chartNo = entity.getDemographicNo();
        Integer namedChartNo = chartNoOnThisServer(patient.getIdElement(), launchDemographicNo, localEndpoint);
        requireChart(chartNo, namedChartNo);
        Demographic chart = demographicDao == null ? null : demographicDao.getDemographicById(chartNo);
        if (chart == null || SmartPrivileges.isMergedChart(demographicMergedDao, chart)) {
            return false;
        }
        String messageHcn = withoutVersionCode(findOntarioHcn(patient));
        if (!messageHcn.isEmpty()) {
            if (isOntarioHealthCardRecord(chart) && messageHcn.equals(normalizeOntarioHcn(chart.getHin()))) {
                return true;
            }
            List<Integer> holders = ontarioCharts(messageHcn).stream()
                    .map(Demographic::getDemographicNo).toList();
            if (!holders.isEmpty()) {
                if (!holders.contains(chartNo)) {
                    throw patientOfAnotherChart();
                }
                return true;
            }
        }
        Patient known = findStoredPatient(entity);
        if (!messageHcn.isEmpty() && known != null && messageHcn.equals(normalizeHcn(findOntarioHcn(known)))) {
            return true;
        }
        if (hasNameAndBirthDateOf(chart, patient)) {
            return messageHcn.isEmpty();
        }
        // The same record number, here or at the partner, proves nothing when the name or birth date is another.
        boolean sameRecord = namedChartNo != null || known != null && extractResourceId(patient) != null
                && extractResourceId(patient).equals(extractResourceId(known));
        if (messageHcn.isEmpty() && sameRecord && namesNobodyElse(patient, chart, known)) {
            return true;
        }
        List<Integer> namesakes = findChartsByNameAndBirthDate(patient);
        if (namesakes.size() == 1 && !namesakes.contains(chartNo)) {
            throw patientOfAnotherChart();
        }
        return false;
    }

    /** Whether the name and birth date a message gives, if any, are those of the chart or of the message before it. */
    private static boolean namesNobodyElse(Patient patient, Demographic chart, Patient known) {
        String birthDate = patient.getBirthDateElement().getValueAsString();
        boolean sameBirthDate = birthDate == null || isBornOnDateOf(chart, patient)
                || known != null && birthDate.equals(known.getBirthDateElement().getValueAsString());
        boolean sameName = !patient.hasName() || isNamed(patient, chart.getLastName(), chart.getFirstName())
                || known != null && known.getName().stream().anyMatch(name ->
                        isNamed(patient, name.getFamily(), name.getGivenAsSingleString())
                                || patient.getName().stream().anyMatch(name::equalsDeep));
        return sameBirthDate && sameName;
    }

    private static void requireChart(Integer chartNo, Integer namedChartNo) {
        if (namedChartNo != null && !namedChartNo.equals(chartNo)) {
            throw patientOfAnotherChart();
        }
    }

    private static EReferralMessageValidationException patientOfAnotherChart() {
        return new EReferralMessageValidationException(
                409, ISSUE_CONFLICT, "PATIENT_MISMATCH",
                "The patient in the message is not the patient of this ServiceRequest");
    }

    /** The patient in the message the referral shows at present, or {@code null}. */
    private static Patient findStoredPatient(EReferralRequest entity) {
        EReferralStoredRequest stored = EReferralStoredRequest.read(entity);
        return patientOf(stored.request(), stored.message());
    }

    private static boolean hasNameAndBirthDateOf(Demographic chart, Patient patient) {
        return isBornOnDateOf(chart, patient) && isNamed(patient, chart.getLastName(), chart.getFirstName());
    }

    private static boolean isBornOnDateOf(Demographic chart, Patient patient) {
        String[] birthDate = splitBirthDate(patient);
        return birthDate != null
                && birthDate[0].equals(chart.getYearOfBirth())
                && birthDate[1].equals(chart.getMonthOfBirth())
                && birthDate[2].equals(chart.getDateOfBirth());
    }

    private static boolean isNamed(Patient patient, String lastName, String firstName) {
        return patient.getName().stream().anyMatch(name -> name.hasFamily()
                && normalizeName(name.getFamily()).equals(normalizeName(lastName))
                && isSameGivenName(name.getGivenAsSingleString(), firstName));
    }

    /** One side may leave the middle names out. */
    private static boolean isSameGivenName(String one, String other) {
        String shorter = normalizeName(one);
        String longer = normalizeName(other);
        if (shorter.length() > longer.length()) {
            return isSameGivenName(other, one);
        }
        return !shorter.isEmpty() && (longer + " ").startsWith(shorter + " ");
    }

    private List<Integer> findChartsByNameAndBirthDate(Patient patient) {
        String[] birthDate = splitBirthDate(patient);
        if (birthDate == null) {
            return List.of();
        }
        return patient.getName().stream()
                .filter(name -> name.hasFamily() && name.hasGiven())
                .flatMap(name -> demographicDao.getDemographicWithLastFirstDOBExact(
                        name.getFamily().trim(), name.getGivenAsSingleString().trim(),
                        birthDate[0], birthDate[1], birthDate[2]).stream())
                .map(Demographic::getDemographicNo)
                .distinct()
                .toList();
    }

    /** Year, month and day as the chart keeps them, or {@code null} unless the message gives the whole date. */
    private static String[] splitBirthDate(Patient patient) {
        String birthDate = patient.getBirthDateElement().getValueAsString();
        return birthDate != null && birthDate.matches("\\d{4}-\\d{2}-\\d{2}") ? birthDate.split("-") : null;
    }

    private static String normalizeName(String name) {
        return name == null ? "" : name.trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
    }

    private void persistBundleQuestionnaireResponses(
            Bundle bundle, EReferralRequest entity, String actor, LocalDateTime now) {
        ServiceRequest sr = EReferralCorrectionLoader.requestIn(bundle, entity.getFhirServiceRequestId());
        for (CheckedAnswers answers : checkBundleQuestionnaireResponses(bundle, entity)) {
            QuestionnaireResponse qr = answers.response();
            EReferralQuestionnaireResponse row = answers.row();
            row.setFhirQrId(answers.id());
            row.setEreferralRequestId(entity.getId());
            row.setQuestionnaireUrl(truncate(
                    qr.hasQuestionnaire() ? qr.getQuestionnaire() : "urn:ontario:eforms:unknown", MAX_URL_LEN));
            row.setStatus(truncate(qr.getStatus().toCode(), MAX_STATUS_LEN));
            row.setAuthoredAt(qr.hasAuthored()
                    ? LocalDateTime.ofInstant(qr.getAuthored().toInstant(), ZoneOffset.UTC)
                    : now);
            QuestionnaireResponse stored = formToStore(qr, sr, bundle).copy();
            Reference originalSubject = stored.hasSubject() ? stored.getSubject().copy() : null;
            SdcQuestionnaireService.stripPartnerContent(stored);
            stored.setId(answers.id());
            if (originalSubject != null && originalSubject.hasReference()
                    && !originalSubject.getReference().startsWith("#")
                    && findPatient(originalSubject, qr, bundle) != patientOf(sr, bundle)) {
                stored.setSubject(originalSubject);
            } else if (entity.getDemographicNo() != null && entity.getDemographicNo() > 0) {
                stored.setSubject(new Reference("Patient/" + entity.getDemographicNo()));
            }
            row.setResponseJson(EReferralMessageBundleBuilder.encode(stored));
            row.setNarrativeHtml(answers.narrative());
            row.setLastUpdateUser(actor);
            row.setLastUpdateDate(now);
            if (row.getId() == null) {
                questionnaireResponseDao.persist(row);
            } else {
                questionnaireResponseDao.merge(row);
            }
        }
    }

    /** The answers to one form, checked, with the row they belong in: the stored one or a new one. */
    private record CheckedAnswers(
            QuestionnaireResponse response, String id, String narrative, EReferralQuestionnaireResponse row) {
    }

    /** Checks the forms of a message without storing them, or refuses the message. */
    private List<CheckedAnswers> checkBundleQuestionnaireResponses(Bundle bundle, EReferralRequest entity) {
        // A form that a message holds twice is stored once, as the last one says.
        Map<String, CheckedAnswers> checked = new LinkedHashMap<>();
        if (entity.getId() == null) {
            return List.of();
        }
        for (Bundle.BundleEntryComponent entry : bundle.getEntry()) {
            if (entry.getResource() instanceof QuestionnaireResponse qr) {
                sdcService.validateResponse(qr);
                if (SdcQuestionnaireService.stripPartnerContent(qr.copy()).isEmpty()) {
                    throw new EReferralMessageValidationException(
                            422, "not-supported", "QR_LOCAL_REFERENCE",
                            "QuestionnaireResponse references to contained resources are not supported");
                }
                String qrId = extractResourceId(qr);
                if (qrId == null || qrId.isBlank()) {
                    qrId = "qr-" + UUID.randomUUID();
                } else if (qrId.length() > MAX_ID_LEN) {
                    throw new EReferralMessageValidationException(
                            422, "too-long", "QR_ID_TOO_LONG", "QuestionnaireResponse.id exceeds 128 characters");
                }
                String narrative = sdcService.renderSafeNarrative(qr, null, Locale.CANADA);
                Optional<EReferralQuestionnaireResponse> existingQr = questionnaireResponseDao.findByFhirQrId(qrId);
                if (existingQr.isPresent()) {
                    EReferralQuestionnaireResponse prior = existingQr.get();
                    if (!Objects.equals(prior.getEreferralRequestId(), entity.getId())) {
                        throw new EReferralMessageValidationException(
                                409, ISSUE_CONFLICT, "QR_PARENT_MISMATCH",
                                "QuestionnaireResponse id is already bound to a different ServiceRequest");
                    }
                    if (prior.getResponseJson() == null) {
                        throw new EReferralMessageValidationException(
                                409, ISSUE_CONFLICT, "QR_REVOKED",
                                "Cannot resurrect an erased QuestionnaireResponse tombstone");
                    }
                }
                checked.put(qrId, new CheckedAnswers(
                        qr, qrId, narrative, existingQr.orElseGet(EReferralQuestionnaireResponse::new)));
            }
        }
        return List.copyOf(checked.values());
    }

    private void syncConsultationRequestExtIfLinked(EReferralRequest entity, LocalDateTime now) {
        if (consultationRequestExtDao == null || entity.getConsultationRequestId() == null) {
            return;
        }
        String key = ConsultationRequestExtKey.EREFERRAL_REF.getKey();
        String existing = consultationRequestExtDao.getConsultationRequestExtsByKey(
                entity.getConsultationRequestId(), key);
        if (existing != null && !existing.isBlank()) {
            return;
        }
        ConsultationRequestExt ext = new ConsultationRequestExt();
        ext.setRequestId(entity.getConsultationRequestId());
        ext.setKey(key);
        ext.setValue(entity.getFhirServiceRequestId());
        ext.setDateCreated(Date.from(now.toInstant(ZoneOffset.UTC)));
        consultationRequestExtDao.persist(ext);
    }

    private void emitRedactedAnalytics(
            EReferralRequest entity, EReferralEventCode eventCode, ServiceRequest sr, boolean converted) {
        if (analyticsService == null || !analyticsService.isEnabled()) {
            return;
        }
        String priority = (sr != null && sr.hasPriority()) ? sr.getPriority().toCode() : null;
        String category = (sr != null && !sr.getCategory().isEmpty() && sr.getCategoryFirstRep().hasCoding())
                ? sr.getCategoryFirstRep().getCodingFirstRep().getCode()
                : null;
        analyticsService.publishRedactedEventIfEnabled(
                entity, eventCode.getCode(), priority, category, null, null, converted);
    }

    private static String validateAndExtractOntarioPatientHcn(Patient patient) {
        String hcn = extractOntarioHcn(patient);
        if (hcn == null && !explainsMissingOntarioHcn(patient)) {
            throw new EReferralMessageValidationException(
                    422, ISSUE_REQUIRED, "MISSING_ONTARIO_HCN",
                    "Patient must include an Ontario HCN identifier, the health number of another province or territory, "
                            + "or the reason for having none");
        }
        return hcn;
    }

    /** The Ontario guide lets the number out when the patient is insured elsewhere or the message says why. */
    private static boolean explainsMissingOntarioHcn(Patient patient) {
        // Every version of the guide has the reason on an identifier, not on the Patient itself.
        return patient.getIdentifier().stream().anyMatch(id -> id.getExtension().stream()
                        .anyMatch(ext -> REASON_FOR_NO_HCN_URLS.contains(ext.getUrl()) && ext.hasValue())
                || id.hasValue() && id.hasSystem() && OTHER_JURISDICTION_HCN_SYSTEM.matcher(id.getSystem()).matches());
    }

    static String findOntarioHcn(Patient patient) {
        for (Identifier id : patient.getIdentifier()) {
            if (EReferralEventCode.ONTARIO_HCN_SYSTEM.equals(id.getSystem())
                    && id.getValue() != null && !id.getValue().isBlank()) {
                return id.getValue().trim();
            }
        }
        return null;
    }

    private static boolean hasResource(Bundle bundle, Class<? extends Resource> resourceType) {
        return bundle.getEntry().stream().anyMatch(entry -> resourceType.isInstance(entry.getResource()));
    }

    private static <T extends Resource> T requireFirstResource(
            Bundle bundle, Class<T> resourceType, String errorCategory) {
        for (Bundle.BundleEntryComponent entry : bundle.getEntry()) {
            if (resourceType.isInstance(entry.getResource())) {
                return resourceType.cast(entry.getResource());
            }
        }
        throw new EReferralMessageValidationException(
                422, ISSUE_REQUIRED, errorCategory,
                "Required resource " + resourceType.getSimpleName() + " missing from message Bundle");
    }

    /** The resource the header names, for example a reply that comes with the question it answers, else the first. */
    private static <T extends Resource> T requireNamedOrFirstResource(
            Bundle bundle, MessageHeader header, Class<T> resourceType, String errorCategory) {
        return allNamedBy(header.getFocus(), header, bundle, resourceType).stream()
                .findFirst().orElseGet(() -> requireFirstResource(bundle, resourceType, errorCategory));
    }

    private static ServiceRequest requireRequestOf(Bundle bundle, MessageHeader header) {
        requireFirstResource(bundle, ServiceRequest.class, ERR_MISSING_SR);
        ServiceRequest request = requestOf(bundle, header);
        if (request == null) {
            throw unclearRequest();
        }
        return request;
    }

    /** Like {@link #requireRequestOf}, for a message that is kept: it is read again later by the id of the referral. */
    private static ServiceRequest requireRequestToKeep(Bundle bundle, MessageHeader header) {
        ServiceRequest request = requireRequestOf(bundle, header);
        String id = extractResourceId(request);
        if (id != null && resourcesIn(bundle, ServiceRequest.class).stream()
                .anyMatch(other -> id.equals(extractResourceId(other)) && !other.equalsDeep(request))) {
            throw new EReferralMessageValidationException(
                    422, "invariant", "AMBIGUOUS_SERVICE_REQUEST_ID",
                    "Two different ServiceRequests in the message have the same id");
        }
        return request;
    }

    private static EReferralMessageValidationException unclearRequest() {
        return new EReferralMessageValidationException(
                422, "invariant", "UNCLEAR_SERVICE_REQUEST",
                "MessageHeader.focus must name the one ServiceRequest of the message that is meant");
    }

    /**
     * The ServiceRequest a message is about: the one its header names, itself or by its Task, else the only one. Another
     * referral can come along, for example the one this one follows from, and be the one of another patient.
     *
     * @return ServiceRequest the request, or {@code null} when the message holds none or does not say which one it means
     */
    private static ServiceRequest requestOf(Bundle bundle, MessageHeader header) {
        List<ServiceRequest> named = requestsNamedBy(header, bundle);
        return onlyOne(named.isEmpty() ? resourcesIn(bundle, ServiceRequest.class) : named);
    }

    /** The ServiceRequests the header of a message names, or else those its Tasks are based on. */
    private static List<ServiceRequest> requestsNamedBy(MessageHeader header, Bundle bundle) {
        List<ServiceRequest> named = allNamedBy(header.getFocus(), header, bundle, ServiceRequest.class);
        return !named.isEmpty() ? named : allNamedBy(header.getFocus(), header, bundle, Task.class).stream()
                .flatMap(task -> allNamedBy(task.getBasedOn(), task, bundle, ServiceRequest.class).stream()).toList();
    }

    private static String requireBoundedResourceId(Resource resource, String errorCategory) {
        String id = extractResourceId(resource);
        if (id == null || id.isBlank()) {
            throw new EReferralMessageValidationException(
                    422, ISSUE_REQUIRED, errorCategory,
                    resource.getClass().getSimpleName() + ".id is required"); // NOSONAR javabugs:S2259 - the callers pass resources they have found in the bundle
        }
        if (id.length() > MAX_ID_LEN) {
            throw new EReferralMessageValidationException(
                    422, "too-long", errorCategory + "_TOO_LONG",
                    resource.getClass().getSimpleName() + ".id exceeds 128 characters");
        }
        return id;
    }

    /**
     * The ids of the ServiceRequests in a message as the sender wrote them. The FHIR parser keeps only what follows
     * the last slash, so that {@code OTHERCLINIC/123} would name the referral {@code 123} of somebody else.
     */
    private static List<String> serviceRequestIdsAsSent(String rawJson) throws JsonProcessingException {
        List<String> ids = new ArrayList<>();
        for (JsonNode entry : JSON.readTree(rawJson).path("entry")) {
            JsonNode resource = entry.path("resource");
            if (!"ServiceRequest".equals(resource.path("resourceType").asText())) {
                continue;
            }
            String id = resource.path("id").asText("");
            if (id.isBlank()) {
                // As the parser does: without an id, the address of the entry names the resource.
                String address = entry.path("fullUrl").asText("");
                id = address.contains(SR_REFERENCE) ? idInServiceRequestReference(address) : address;
            }
            if (id != null && !id.isBlank()) {
                ids.add(withoutUuidPrefix(id));
            }
        }
        return ids;
    }

    static String extractResourceId(Resource resource) {
        return resource == null ? null : extractIdPart(resource.getIdElement());
    }

    static String extractIdPart(IIdType idElement) {
        if (idElement == null || idElement.isEmpty()) {
            return null;
        }
        String id = idElement.getIdPart();
        if (id == null) {
            return null;
        }
        return withoutUuidPrefix(id);
    }

    private static String withoutUuidPrefix(String id) {
        return id.toLowerCase(Locale.ROOT).startsWith(UUID_ADDRESS) ? id.substring(UUID_ADDRESS.length()) : id;
    }

    /** The id of the referral a message is about, or {@code null} when it names none or leaves open which one it means. */
    private static String resolveTargetServiceRequestId(Bundle bundle, MessageHeader header) {
        ServiceRequest request = requestOf(bundle, header);
        if (request == null && hasResource(bundle, ServiceRequest.class)) {
            return null;
        }
        String id = extractResourceId(request);
        if (id != null && !id.isBlank()) {
            return id;
        }
        for (Reference focus : header.getFocus()) {
            String srId = extractServiceRequestRefId(focus);
            if (srId != null) {
                return srId;
            }
        }
        return null;
    }

    /**
     * Resolves the target ServiceRequest id for a {@code revoke-service-request} message.
     * Supports focus-only revocation notices whose {@code MessageHeader.focus} uses an unresolved
     * {@code urn:uuid:<id>} reference when no {@code ServiceRequest} entry is present in the bundle.
     */
    private static String resolveRevokeTargetServiceRequestId(Bundle bundle, MessageHeader header) {
        String srId = resolveTargetServiceRequestId(bundle, header);
        if (srId != null) {
            return srId;
        }
        if (hasResource(bundle, ServiceRequest.class)) {
            return null;
        }
        Set<String> uuidCandidates = new LinkedHashSet<>();
        for (Reference focus : header.getFocus()) {
            if (focus.getResource() != null || !focus.hasReference()) {
                continue;
            }
            String ref = focus.getReference().trim();
            if (!ref.toLowerCase(Locale.ROOT).startsWith(UUID_ADDRESS)
                    || referencesOtherBundleEntry(bundle, ref)) {
                continue;
            }
            String candidate = ref.substring(UUID_ADDRESS.length()).trim();
            if (!candidate.isEmpty() && !candidate.contains("/") && candidate.length() <= MAX_ID_LEN) {
                uuidCandidates.add(candidate);
            }
        }
        return uuidCandidates.size() == 1 ? uuidCandidates.iterator().next() : null;
    }

    private static boolean referencesOtherBundleEntry(Bundle bundle, String ref) {
        if (bundle == null || ref == null) {
            return false;
        }
        for (Bundle.BundleEntryComponent entry : bundle.getEntry()) {
            if (entry.hasFullUrl() && ref.equalsIgnoreCase(entry.getFullUrl().trim())
                    && !(entry.getResource() instanceof ServiceRequest)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The referral a part of a message belongs to: the one its references name, or else the one the message is about.
     * Null when they name one by an id that leads nowhere: the message can hold the referral of another patient.
     */
    private String targetServiceRequestId(
            List<Reference> named, Bundle message, MessageHeader header, CallerAuthorization caller) {
        String target = uniqueServiceRequestId(header.getFocus(), null);
        for (String id : serviceRequestIdsOf(named, message, caller)) {
            if (target != null && !target.equals(id)) {
                throw ambiguousServiceRequest();
            }
            target = id;
        }
        if (target == null && named.stream().anyMatch(EReferralDirectMessagingService::leadsNowhere)) {
            return null;
        }
        String parent = resolveTargetServiceRequestId(message, header);
        if (target != null && parent != null && !target.equals(parent)) {
            throw ambiguousServiceRequest();
        }
        return target == null ? parent : target;
    }

    /** Whether the reference names a resource by its id only, and no entry of the message has that address. */
    private static boolean leadsNowhere(Reference reference) {
        return reference.getResource() == null && reference.hasReference()
                && !withoutUuidPrefix(reference.getReference().trim()).equals(reference.getReference().trim());
    }

    private List<String> serviceRequestIdsOf(List<Reference> references, Bundle message, CallerAuthorization caller) {
        return references.stream()
                .map(reference -> serviceRequestIdOf(reference, message, caller))
                .filter(Objects::nonNull)
                .toList();
    }

    /**
     * The referral a reference names, by address or by the entry of the message that holds it, or null. Samples of
     * guide 1.0.0 name it by {@code urn:uuid:} and its id, while its entry has another address. Such a reference does not
     * say that it means a referral, so the id must be the one of a referral in the message or one the caller may touch.
     */
    private String serviceRequestIdOf(Reference ref, Bundle message, CallerAuthorization caller) {
        if (ref.getResource() instanceof ServiceRequest sr) {
            return extractResourceId(sr);
        }
        String address = ref.hasReference() ? ref.getReference().trim() : "";
        String id = withoutUuidPrefix(address);
        if (ref.getResource() != null || id.equals(address)) {
            return extractServiceRequestRefId(ref);
        }
        return message.getEntry().stream()
                .map(Bundle.BundleEntryComponent::getResource)
                .filter(ServiceRequest.class::isInstance)
                .map(EReferralDirectMessagingService::extractResourceId)
                .filter(id::equalsIgnoreCase)
                .findFirst()
                // Locked at once: a row read without the lock would later be used as it was then.
                .or(() -> requestDao.findByFhirServiceRequestIdForUpdate(id)
                        .filter(found -> isAuthorizedForPatient(caller, found.getDemographicNo()))
                        .map(EReferralRequest::getFhirServiceRequestId))
                .orElse(null);
    }

    private static String extractServiceRequestRefId(Reference ref) {
        if (ref == null || !ref.hasReference()) {
            return null;
        }
        return idInServiceRequestReference(ref.getReference().trim());
    }

    /** The id in a reference, which may name a version of the referral: {@code ServiceRequest/123/_history/4}. */
    private static String idInServiceRequestReference(String reference) {
        int idx = reference.indexOf(SR_REFERENCE);
        if (idx < 0 || reference.length() == idx + SR_REFERENCE.length()) {
            return null;
        }
        String id = reference.substring(idx + SR_REFERENCE.length());
        int version = id.indexOf("/_history");
        return version < 0 ? id : id.substring(0, version);
    }

    private static String extractFirstIdentifier(ServiceRequest sr) {
        List<Identifier> ids = sr.getIdentifier();
        if (ids != null && !ids.isEmpty() && ids.getFirst().hasValue()) {
            return ids.getFirst().getValue();
        }
        return null;
    }

    private static String detectWorkflowKind(ServiceRequest sr) {
        if (sr.hasCategory()) {
            for (var cat : sr.getCategory()) {
                for (var coding : cat.getCoding()) {
                    String c = coding.getCode() != null ? coding.getCode().toLowerCase(Locale.ROOT) : "";
                    if (c.contains("econsult")) {
                        return EReferralRequest.WORKFLOW_ECONSULT;
                    }
                }
            }
        }
        return EReferralRequest.WORKFLOW_EREFERRAL;
    }

    private static boolean isEconsultTask(Task task) {
        for (Coding coding : task.getCode().getCoding()) {
            String code = coding.getCode() != null ? coding.getCode().toLowerCase(Locale.ROOT) : "";
            if (EReferralEventCode.TASK_CODE_ECONSULT.equals(code) || code.contains("econsult")) {
                return true;
            }
        }
        return false;
    }

    private boolean isConvertedToReferral(EReferralRequest entity) {
        return !communicationDao.findNeedsToBeSeen(List.of(entity.getId())).isEmpty()
                || messageLogDao.findByServiceRequestRef(entity.getFhirServiceRequestId()).stream()
                        .anyMatch(row -> row.getMessageHeaderId()
                                .startsWith(EReferralMessageLog.CONVERSION_HEADER_PREFIX));
    }

    /**
     * Returns the extension with the performer's answer, under either published address, or {@code null} when the Task
     * does not answer the question. A Task carrying both addresses counts as "yes" when either says so.
     */
    private static Extension findNeedToBeSeenAnswer(Task task) {
        Extension answer = null;
        for (Extension ext : task.getExtension()) {
            boolean published = EReferralEventCode.NEED_TO_BE_SEEN_EXTENSION_URL.equals(ext.getUrl())
                    || EReferralEventCode.NEED_TO_BE_SEEN_EXTENSION_URL_PAN_CANADIAN.equals(ext.getUrl());
            if (published && ext.getValue() instanceof BooleanType bt && bt.getValue() != null
                    && (answer == null || !isTrue(answer))) {
                answer = ext;
            }
        }
        return answer;
    }

    private static boolean isTrue(Extension ext) {
        return ext.getValue() instanceof BooleanType bt && Boolean.TRUE.equals(bt.getValue());
    }

    /**
     * Finds the chart of the patient a referral is about. The health card number decides: an id in the
     * message is normally the sender's own record number, whatever it looks like.
     */
    private Integer resolveDemographicNo(
            Patient patient, ServiceRequest sr, String ontarioHcn, Integer launchDemographicNo, String localEndpoint) {
        if (demographicDao == null) {
            throw new EReferralMessageValidationException(
                    503, "transient", "PATIENT_LOOKUP_UNAVAILABLE", "Patient verification unavailable");
        }
        String messageHcn = withoutVersionCode(ontarioHcn);
        Integer namedDemo = chartNoOnThisServer(patient.getIdElement(), launchDemographicNo, localEndpoint);
        if (namedDemo == null && sr.hasSubject() && sr.getSubject().hasReference()) {
            namedDemo = chartNoOnThisServer(
                    new IdType(sr.getSubject().getReference().trim()), launchDemographicNo, localEndpoint);
        }
        if (messageHcn.isEmpty()) {
            return requireChartOfPatientWithoutHcn(patient, namedDemo, launchDemographicNo);
        }
        if (namedDemo != null) {
            verifyExplicitDemographicMatchesHcn(namedDemo, messageHcn);
            return namedDemo;
        }
        List<Demographic> matches = ontarioCharts(messageHcn);
        if (matches.isEmpty()) {
            if (launchDemographicNo != null) {
                verifyExplicitDemographicMatchesHcn(launchDemographicNo, messageHcn);
                return launchDemographicNo;
            }
            throw noChartWithHcn();
        }
        if (matches.size() > 1) {
            throw new EReferralMessageValidationException(
                    422, "duplicate", "AMBIGUOUS_ONTARIO_HCN",
                    "Multiple patient records match the supplied Ontario HCN");
        }
        return matches.getFirst().getDemographicNo();
    }

    /**
     * Reads an id as a CARLOS chart number only when CARLOS itself can have given it to the sender: a full
     * address on this server, or the number of the patient from whose chart the sending app was opened.
     */
    private static Integer chartNoOnThisServer(IdType id, Integer launchDemographicNo, String localEndpoint) {
        Integer chartNo = parseChartNo(id);
        if (chartNo == null) {
            return null;
        }
        if (id.hasBaseUrl()) {
            return localEndpoint != null && withoutTrailingSlash(id.getBaseUrl())
                    .equals(withoutTrailingSlash(localEndpoint)) ? chartNo : null;
        }
        return chartNo.equals(launchDemographicNo) ? chartNo : null;
    }

    private List<Demographic> ontarioCharts(String hcn) {
        String digits = normalizeOntarioHcn(hcn);
        if (digits == null) {
            return List.of();
        }
        return demographicDao.findOntarioHealthCardCandidates(digits).stream()
                .filter(chart -> chart != null && chart.getDemographicNo() != null && chart.getDemographicNo() > 0)
                .filter(EReferralDirectMessagingService::isOntarioHealthCardRecord)
                .filter(chart -> digits.equals(normalizeOntarioHcn(chart.getHin())))
                .filter(chart -> !SmartPrivileges.isMergedChart(demographicMergedDao, chart))
                .toList();
    }


    /**
     * Without an Ontario number the name and birth date must confirm the chart: the one the message names, else the
     * one the sending app was opened from, else the only one that fits, unless it holds a number the message lacks.
     */
    private Integer requireChartOfPatientWithoutHcn(Patient patient, Integer namedDemo, Integer launchDemographicNo) {
        Integer known = namedDemo != null ? namedDemo : launchDemographicNo;
        Demographic knownChart = known == null ? null : demographicDao.getDemographicById(known);
        if (knownChart != null && hasNameAndBirthDateOf(knownChart, patient)) {
            return known;
        }
        List<Integer> charts = namedDemo != null ? List.of() : findChartsByNameAndBirthDate(patient);
        if (charts.size() == 1) {
            String chartHcn = normalizeHcn(demographicDao.getDemographicById(charts.getFirst()).getHin());
            if (chartHcn.isEmpty()
                    || patient.getIdentifier().stream().anyMatch(id -> chartHcn.equals(normalizeHcn(id.getValue())))) {
                return charts.getFirst();
            }
        }
        throw new EReferralMessageValidationException(
                422, ISSUE_NOT_FOUND, "PATIENT_NOT_CONFIRMED",
                "Without an Ontario health card number, name and birth date must match exactly one patient chart");
    }

    private static EReferralMessageValidationException noChartWithHcn() {
        return new EReferralMessageValidationException(
                422, ISSUE_NOT_FOUND, "NO_CHART_WITH_ONTARIO_HCN",
                "No patient chart holds the health card number in the message");
    }

    static String normalizeHcn(String hcn) {
        return hcn == null ? "" : hcn.replaceAll("[^0-9A-Za-z]", "").toUpperCase(Locale.ROOT);
    }

    /** The number of the person: the one or two letters after an Ontario number belong to the card and change with it. */
    private static String withoutVersionCode(String hcn) {
        return normalizeHcn(hcn).replaceFirst("^([0-9]{10})[A-Z]{1,2}$", "$1");
    }

    private static String withoutTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private static Task.TaskStatus parseTaskStatusOrDefault(String raw, Task.TaskStatus fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Task.TaskStatus.fromCode(raw.trim().toLowerCase(Locale.ROOT));
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static String truncate(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        return value.length() > maxLen ? value.substring(0, maxLen) : value;
    }

    private void recordAudit(
            String providerNo,
            Integer demographicNo,
            String operation,
            EReferralActorRole actorRole,
            String clientId,
            String outcome,
            String correlationId,
            String errorCategory) {
        if (auditService != null) {
            auditService.record(
                    providerNo,
                    demographicNo,
                    "FHIR_PROCESS_MESSAGE:" + operation,
                    actorRole != null ? actorRole.getWireCode() : null,
                    clientId,
                    outcome,
                    correlationId,
                    errorCategory);
        }
    }

    private static final Pattern ONTARIO_HCN_PATTERN = Pattern.compile("^[0-9]{10}(?:[A-Za-z]{2})?$");

    private DemographicMergedDao demographicMergedDao;

    private CaseManagementManager caseManagementManager;

    private io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao smartPlatformConfigDao;

    @Autowired(required = false)
    public void setDemographicMergedDao(DemographicMergedDao demographicMergedDao) {
        this.demographicMergedDao = demographicMergedDao;
    }

    @Autowired(required = false)
    public void setCaseManagementManager(CaseManagementManager caseManagementManager) {
        this.caseManagementManager = caseManagementManager;
    }

    @Autowired(required = false)
    public void setSmartPlatformConfigDao(
            io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao smartPlatformConfigDao) {
        this.smartPlatformConfigDao = smartPlatformConfigDao;
    }

    private record ParsedMessage(Bundle bundle, MessageHeader header, EReferralEventCode event) {
    }

    private static ParsedMessage parseMessage(String rawJson, int maxPayloadBytes) {
        if (rawJson == null || rawJson.isBlank()) {
            throw new EReferralMessageValidationException(
                    400, ISSUE_REQUIRED, "EMPTY_PAYLOAD", "FHIR message Bundle body is required");
        }
        int byteLen = rawJson.getBytes(StandardCharsets.UTF_8).length;
        if (byteLen > maxPayloadBytes || byteLen > HARD_MAX_PAYLOAD_BYTES) {
            throw new EReferralMessageValidationException(
                    413, "too-long", "PAYLOAD_TOO_LARGE", "FHIR message Bundle exceeds maximum payload limit");
        }

        Bundle bundle;
        try {
            bundle = EReferralMessageBundleBuilder.parseBundle(rawJson);
        } catch (RuntimeException ex) {
            throw new EReferralMessageValidationException(
                    400, "structure", "INVALID_FHIR_BUNDLE", "Payload is not a valid FHIR R4 Bundle");
        }
        if (bundle.getType() != Bundle.BundleType.MESSAGE) {
            throw new EReferralMessageValidationException(
                    400, "invariant", "INVALID_BUNDLE_TYPE", "Bundle.type must be 'message'");
        }
        if (bundle.getEntry().isEmpty()
                || !(bundle.getEntry().getFirst().getResource() instanceof MessageHeader header)) {
            throw new EReferralMessageValidationException(
                    400, "invariant", "MISSING_MESSAGE_HEADER", "First Bundle.entry must be a MessageHeader");
        }
        String messageHeaderId = extractResourceId(header);
        if (messageHeaderId == null || messageHeaderId.isBlank()) {
            throw new EReferralMessageValidationException(
                    400, ISSUE_REQUIRED, "MISSING_MESSAGE_HEADER_ID", "MessageHeader.id is required for idempotency");
        }
        if (messageHeaderId.length() > MAX_ID_LEN) {
            throw new EReferralMessageValidationException(
                    422, "too-long", "MESSAGE_HEADER_ID_TOO_LONG", "MessageHeader.id exceeds 128 characters");
        }
        String rawEventCode = header.hasEventCoding() ? header.getEventCoding().getCode() : null;
        EReferralEventCode eventCode = EReferralEventCode.fromCode(rawEventCode).orElseThrow(() ->
                new EReferralMessageValidationException(
                        422, "code-invalid", "UNSUPPORTED_EVENT_CODE",
                        "Unsupported or missing MessageHeader.eventCoding.code"));
        return new ParsedMessage(bundle, header, eventCode);
    }

    static Optional<String> correctionHeaderId(EReferralRequest request) {
        try {
            return Optional.of(extractResourceId(storedCorrection(request).header()));
        } catch (EReferralMessageValidationException invalid) {
            return Optional.empty();
        }
    }

    private static ParsedMessage storedCorrection(EReferralRequest request) {
        ParsedMessage message;
        try {
            message = parseMessage(request.getPayloadJson(), HARD_MAX_PAYLOAD_BYTES);
        } catch (EReferralMessageValidationException invalid) {
            throw new EReferralMessageValidationException(422, "structure", "INVALID_STORED_MESSAGE",
                    "Stored referral message requires review");
        }
        if (message.event() != EReferralEventCode.NOTIFY_DATA_CORRECTION
                || resourcesIn(message.bundle(), ServiceRequest.class).size() != 1
                || resourcesIn(message.bundle(), Patient.class).size() > 1) {
            throw subjectMismatch();
        }
        validateMessageFocus(message.bundle(), message.header(), EReferralEventCode.BundleFamily.SERVICE_REQUEST);
        ServiceRequest order = requireFirstResource(message.bundle(), ServiceRequest.class, ERR_MISSING_SR);
        if (!requireBoundedResourceId(order, ERR_MISSING_SR_ID).equals(request.getFhirServiceRequestId())) {
            throw subjectMismatch();
        }
        return message;
    }

    public Reference verifiedReconciliationSubject(EReferralRequest request, EReferralConfig config, String headerId) {
        // A worker may have claimed an older notification before a second correction was
        // accepted and reconciled. Check its current row after loading the referral.
        boolean current = messageLogDao.findOutbound(headerId)
                .filter(log -> EReferralMessageLog.OUTCOME_IN_FLIGHT.equals(log.getOutcome())
                        || EReferralMessageLog.OUTCOME_RETRY_PENDING.equals(log.getOutcome()))
                .isPresent();
        if (!current) {
            throw new EReferralMessageValidationException(409, ISSUE_CONFLICT, "RECONCILIATION_SUPERSEDED",
                    "This reconciliation notification is no longer pending");
        }
        Integer chart = request.getDemographicNo();
        if (chart == null || chart <= 0) {
            throw subjectMismatch();
        }
        String hcn = request.getReconciliationHcn();
        if (hcn != null) {
            verifyExplicitDemographicMatchesHcn(chart, hcn);
        } else {
            hcn = verifiedLegacyCorrectionHcn(request, resolveLocalEndpoints(config).resourceBase());
        }
        return new Reference().setType("Patient").setIdentifier(
                new Identifier().setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM).setValue(hcn));
    }

    private String verifiedLegacyCorrectionHcn(EReferralRequest request, String resourceBase) {
        ReferralPatient patient = verifyReferralPatient(storedCorrection(request).bundle(),
                request.getDemographicNo(), resourceBase);
        if (patient.hcn() == null) {
            throw new EReferralMessageValidationException(422, ISSUE_REQUIRED, "MISSING_ONTARIO_HCN",
                    "Reconciliation requires a verified patient identifier from the stored message");
        }
        return patient.hcn();
    }

    private static void rejectIfTerminal(EReferralRequest entity, String message) {
        if (EReferralRequest.isTerminalStatus(entity.getStatus())) {
            throw new EReferralMessageValidationException(
                    409, ISSUE_CONFLICT, "SERVICE_REQUEST_TERMINAL", message);
        }
    }

    private static void rejectRevokedOrErrorServiceRequestStatus(ServiceRequest sr) {
        if (sr == null || !sr.hasStatus()) {
            return;
        }
        if (sr.getStatus() == ServiceRequest.ServiceRequestStatus.REVOKED
                || sr.getStatus() == ServiceRequest.ServiceRequestStatus.ENTEREDINERROR) {
            throw new EReferralMessageValidationException(
                    422, "invariant", "USE_REVOKE_EVENT",
                    "ServiceRequest status revoked or entered-in-error requires revoke-service-request");
        }
    }

    private static void validateMessageFocus(
            Bundle bundle, MessageHeader header, EReferralEventCode.BundleFamily family) {
        Class<? extends Resource> type = switch (family) {
            case SERVICE_REQUEST -> ServiceRequest.class;
            case TASK -> Task.class;
            case APPOINTMENT -> Appointment.class;
            case COMMUNICATION -> Communication.class;
        };
        if (header.getFocus().size() > 1) {
            throw ambiguousServiceRequest();
        }
        // A header can identify one of several related resources returned by the partner.
        // Only an explicit, unambiguous focus may select a particular order or Task.
        if (resourcesIn(bundle, type).size() > 1) {
            if (type == Appointment.class) {
                return;
            }
            if (type == ServiceRequest.class && requestOf(bundle, header) != null) {
                ServiceRequest selected = requestOf(bundle, header);
                if (!resourcesIn(bundle, Patient.class).isEmpty() && selected.hasSubject()
                        && selected.getSubject().hasReference() && findPatient(selected.getSubject(), selected, bundle) == null) {
                    throw ambiguousServiceRequest();
                }
                return;
            }
            if (type == Task.class) {
                // A focused task may carry history from another order. Two primary tasks
                // for the same order would leave the requested transition ambiguous.
                Set<String> orders = new LinkedHashSet<>();
                for (Task task : resourcesIn(bundle, Task.class)) {
                    String order = uniqueServiceRequestId(task.getBasedOn(),
                            task.hasFocus() ? uniqueServiceRequestId(List.of(task.getFocus()), null) : null);
                    if (order == null || !orders.add(order)) {
                        throw new EReferralMessageValidationException(422, "invariant", "AMBIGUOUS_MESSAGE_FOCUS",
                                "Only one primary Task can be processed for each referral");
                    }
                }
            }
            if (resourcesIn(bundle, type).stream().allMatch(Resource::hasId)
                    && allNamedBy(header.getFocus(), header, bundle, type).size() == 1
                    && resourcesIn(bundle, type).stream().map(EReferralDirectMessagingService::extractResourceId)
                            .distinct().count() == resourcesIn(bundle, type).size()) {
                return;
            }
            if (type == ServiceRequest.class) {
                throw unclearRequest();
            }
        }
        Bundle.BundleEntryComponent target = null;
        Bundle.BundleEntryComponent parent = null;
        for (var entry : bundle.getEntry()) {
            if (entry.getResource() instanceof ServiceRequest) {
                parent = entry;
            }
            if (type.isInstance(entry.getResource())) {
                if (target != null) {
                    throw new EReferralMessageValidationException(422, "invariant", "AMBIGUOUS_MESSAGE_FOCUS",
                            "Only one primary resource can be processed per message");
                }
                target = entry;
            }
        }
        if (target == null || !header.hasFocus() || !header.getFocusFirstRep().hasReference()) {
            return; // A revocation can carry just a focus reference.
        }
        String focus = header.getFocusFirstRep().getReference().trim();
        IdType reference = new IdType(focus);
        if (focus.startsWith("urn:uuid:") && focus.equalsIgnoreCase("urn:uuid:" + extractResourceId(target.getResource()))
                || type == Task.class && !allNamedBy(header.getFocus(), header, bundle, Appointment.class).isEmpty()
                || type == ServiceRequest.class && requestsNamedBy(header, bundle).contains(target.getResource())
                || focus.equals(target.getFullUrl()) || (type.getSimpleName().equals(reference.getResourceType())
                && Objects.equals(reference.getIdPart(), extractResourceId(target.getResource())))) {
            return;
        }
        if (type == ServiceRequest.class) {
            throw new EReferralMessageValidationException(422, "invariant", "SERVICE_REQUEST_FOCUS_MISMATCH",
                    "Message focus does not match the ServiceRequest");
        }
        // Legacy follow-ups can focus the parent by its bundle fullUrl, including a URN.
        // resolveTargetServiceRequestId still checks its ID against basedOn / Task.focus.
        boolean parentFocus = parent != null && parent.getResource().hasId() && focus.equals(parent.getFullUrl());
        if (!parentFocus && !"ServiceRequest".equals(reference.getResourceType())) {
            throw new EReferralMessageValidationException(422, "invariant", "MESSAGE_FOCUS_MISMATCH",
                    "Message focus does not match the primary resource");
        }
    }

    private static EReferralMessageValidationException ambiguousServiceRequest() {
        return new EReferralMessageValidationException(422, "invariant", "AMBIGUOUS_SERVICE_REQUEST",
                "Only one referral target can be processed per message");
    }

    private record PatientReferences(String id, String fullUrl, String versionId, String resourceBase) {
        boolean isLocalUrl(String raw, String relative) {
            return resourceBase != null && SmartOriginValidator.sameHttpsResource(
                    resourceBase + (resourceBase.endsWith("/") ? "" : "/") + relative, raw);
        }

        boolean matchesFullUrl(String raw) {
            if (fullUrl == null) {
                return false;
            }
            // Keep URNs and other non-HTTPS bundle identifiers literal.
            return fullUrl.regionMatches(true, 0, "https://", 0, 8)
                    ? SmartOriginValidator.sameHttpsResource(fullUrl, raw) : fullUrl.equals(raw);
        }

        boolean hasPartnerUrl() {
            return fullUrl != null
                    && (fullUrl.regionMatches(true, 0, "https://", 0, 8) || fullUrl.regionMatches(true, 0, "http://", 0, 7))
                    && !isLocalUrl(fullUrl, "Patient/" + id);
        }

        @Override
        public String toString() {
            return "PatientReferences[redacted]";
        }
    }

    private record ReferralPatient(Integer demographicNo, String hcn, PatientReferences references) {
        @Override
        public String toString() {
            return "ReferralPatient[redacted]";
        }
    }

    private static EReferralMessageValidationException subjectMismatch() {
        return new EReferralMessageValidationException(
                422, "invariant", "PATIENT_SUBJECT_MISMATCH", "Subject does not match the referral patient");
    }

    private static ReferralPatient resolveReferralPatient(
            Bundle bundle, ServiceRequest sr, boolean adding, String resourceBase) {
        Patient patient = null;
        String fullUrl = null;
        String orderUrl = null;
        for (var entry : bundle.getEntry()) {
            if (sr != null && entry.getResource() == sr) {
                orderUrl = entry.getFullUrl();
            } else if (entry.getResource() instanceof Patient candidate) {
                if (sr != null && resourcesIn(bundle, Patient.class).size() > 1) {
                    if (patientOf(sr, bundle) == null) {
                        throw subjectMismatch();
                    }
                    if (candidate != patientOf(sr, bundle)) {
                        continue;
                    }
                }
                if (patient != null) {
                    throw subjectMismatch();
                }
                patient = candidate;
                fullUrl = entry.getFullUrl();
            }
        }
        if (adding && patient == null) {
            throw new EReferralMessageValidationException(422, ISSUE_REQUIRED, "MISSING_PATIENT",
                    "Required resource Patient missing from message Bundle");
        }

        String id = extractResourceId(patient);
        String versionId = patient != null && patient.hasMeta() ? patient.getMeta().getVersionId() : null;
        PatientReferences references = new PatientReferences(id, fullUrl, versionId, resourceBase);
        // A numeric ID at a partner's REST URL belongs to its patient namespace. Require
        // a verified Ontario health card just as for any other non-local identifier.
        Integer demographicNo = references.hasPartnerUrl() ? null : parsePatientNumber(id);
        String hcn = patient == null ? null
                : adding ? validateAndExtractOntarioPatientHcn(patient) : extractOntarioHcn(patient);
        if (sr != null && sr.hasSubject()) {
            demographicNo = reconcilePatientReference(sr.getSubject(), orderUrl, demographicNo, references);
            if (!adding || hcn != null) {
                hcn = validateSubjectAndReconcileHcn(sr.getSubject(), hcn);
            }
        }
        if (!adding && hcn == null && (references.hasPartnerUrl() || (patient != null && demographicNo == null))) {
            throw new EReferralMessageValidationException(
                    422, ISSUE_REQUIRED, "MISSING_ONTARIO_HCN", "Patient must include an Ontario HCN identifier");
        }
        return new ReferralPatient(demographicNo, hcn, references);
    }

    private ReferralPatient verifyReferralPatient(Bundle bundle, Integer expectedDemographicNo, String resourceBase) {
        MessageHeader header = (MessageHeader) bundle.getEntryFirstRep().getResource();
        ServiceRequest sr = requestOf(bundle, header);
        return verifyReferralPatient(bundle, sr, expectedDemographicNo, resourceBase);
    }

    private ReferralPatient verifyReferralPatient(
            Bundle bundle, ServiceRequest sr, Integer expectedDemographicNo, String resourceBase) {
        ReferralPatient patient = resolveReferralPatient(bundle, sr, false, resourceBase);
        if (patient.demographicNo() != null && !patient.demographicNo().equals(expectedDemographicNo)) {
            throw subjectMismatch();
        }
        ReferralPatient resolved = verifyRelatedSubjects(bundle, patient, expectedDemographicNo);
        if (resolved.hcn() != null && expectedDemographicNo != null && expectedDemographicNo > 0) {
            verifyExplicitDemographicMatchesHcn(expectedDemographicNo, resolved.hcn());
        }
        return resolved;
    }

    private static Integer reconcilePatientReference(
            Reference subject, String ownerUrl, Integer expected, PatientReferences patient) {
        if (!subject.hasReference()) {
            return expected;
        }
        IdType reference = new IdType(subject.getReference().trim());
        String raw = reference.toVersionless().getValue();
        String relative = "Patient/" + reference.getIdPart();
        // FHIR resolves a relative reference against the containing entry's REST base.
        // A UUID entry has no base. In that case a bundled partner Patient must still
        // match by ID before its health card can be used to select a local chart.
        if (relative.equals(raw) && ownerUrl != null) {
            String ownerBase = new IdType(ownerUrl).getBaseUrl();
            if (ownerBase != null) {
                raw = ownerBase + "/" + relative;
            }
        }
        boolean bundledRelative = patient.id() != null && ("Patient/" + patient.id()).equals(raw);
        boolean local = patient.isLocalUrl(raw, relative) || (relative.equals(raw) && !patient.hasPartnerUrl());
        if (local && "Patient".equals(reference.getResourceType())) {
            Integer number = parsePatientNumber(reference.getIdPart());
            if (number != null) {
                if (expected != null && !expected.equals(number)) {
                    throw subjectMismatch();
                }
                return number;
            }
        }
        boolean bundledUrn = raw != null && raw.startsWith("urn:uuid:")
                && (raw.equalsIgnoreCase(patient.fullUrl()) || patient.id() != null
                        && raw.equalsIgnoreCase("urn:uuid:" + patient.id()));
        if (!bundledUrn && !bundledRelative && !patient.matchesFullUrl(raw)) {
            throw subjectMismatch();
        }
        if (reference.hasVersionIdPart() && (!"Patient".equals(reference.getResourceType())
                || !reference.getVersionIdPart().equals(patient.versionId()))) {
            throw subjectMismatch();
        }
        return expected;
    }

    private static String validateSubjectAndReconcileHcn(Reference subject, String expected) {
        if (subject.hasType() && !"Patient".equals(subject.getType())) {
            throw subjectMismatch();
        }
        if (!subject.hasIdentifier() || !EReferralEventCode.ONTARIO_HCN_SYSTEM.equals(subject.getIdentifier().getSystem())) {
            // An explicit subject needs a resolvable reference or a supported logical identifier.
            if (!subject.hasReference()) {
                throw subjectMismatch();
            }
            return expected;
        }
        String hcn = normalizeOntarioHcn(subject.getIdentifier().getValue());
        if (hcn == null || (expected != null && !expected.equals(hcn))) {
            throw subjectMismatch();
        }
        return hcn;
    }

    private static ReferralPatient verifyRelatedSubjects(Bundle bundle, ReferralPatient primary, Integer target) {
        ReferralPatient patient = primary;
        for (var entry : bundle.getEntry()) {
            Resource resource = entry.getResource();
            if (resource instanceof QuestionnaireResponse qr && qr.hasSubject()) {
                patient = reconcileSubject(qr, entry.getFullUrl(), qr.getSubject(), patient, target);
            } else if (resource instanceof Communication comm && comm.hasSubject()) {
                patient = reconcileSubject(comm, entry.getFullUrl(), comm.getSubject(), patient, target);
            } else if (resource instanceof Task task && task.hasFor()) {
                patient = reconcileSubject(task, entry.getFullUrl(), task.getFor(), patient, target);
            } else if (resource instanceof Appointment appointment) {
                for (var participant : appointment.getParticipant()) {
                    if (participant.hasActor() && isPatientActor(participant.getActor(), appointment, patient)) {
                        patient = reconcileSubject(
                                appointment, entry.getFullUrl(), participant.getActor(), patient, target);
                    }
                }
            }
        }
        return patient;
    }

    private static boolean isPatientActor(Reference actor, Appointment appointment, ReferralPatient patient) {
        if ("Patient".equals(actor.getType()) || (actor.hasIdentifier()
                && EReferralEventCode.ONTARIO_HCN_SYSTEM.equals(actor.getIdentifier().getSystem()))) {
            return true;
        }
        if (!actor.hasReference()) {
            return false;
        }
        String raw = actor.getReference().trim();
        return raw.equals(patient.references().fullUrl()) || "Patient".equals(new IdType(raw).getResourceType())
                || (raw.startsWith("#") && appointment.getContained().stream()
                        .anyMatch(c -> c instanceof Patient && raw.equals("#" + extractResourceId(c))));
    }

    private static ReferralPatient reconcileSubject(
            DomainResource owner, String ownerUrl, Reference subject, ReferralPatient patient, Integer target) {
        String hcn = validateSubjectAndReconcileHcn(subject, patient.hcn());
        if (subject.hasReference() && subject.getReference().startsWith("#")) {
            // A contained id (e.g. #1) is local to its owner, never a chart number.
            Patient contained = owner.getContained().stream()
                    .filter(Patient.class::isInstance).map(Patient.class::cast)
                    .filter(p -> subject.getReference().equals("#" + extractResourceId(p)))
                    .findFirst().orElseThrow(EReferralDirectMessagingService::subjectMismatch);
            String containedHcn = extractOntarioHcn(contained);
            if (containedHcn == null || (hcn != null && !containedHcn.equals(hcn))) {
                throw subjectMismatch();
            }
            hcn = containedHcn;
        } else {
            reconcilePatientReference(subject, ownerUrl, target, patient.references());
        }
        return patient.hcn() == null && hcn != null
                ? new ReferralPatient(patient.demographicNo(), hcn, patient.references()) : patient;
    }

    private static Integer parsePatientNumber(String id) {
        if (id == null || !id.matches("[0-9]+")) {
            return null;
        }
        // Zero and overflowing numeric ids must not fall back to another chart.
        int number = NumberUtils.toInt(id);
        if (number <= 0) {
            throw new EReferralMessageValidationException(
                    422, "value", "INVALID_PATIENT_ID", "Invalid numeric patient identifier");
        }
        return number;
    }

    private static String normalizeOntarioHcn(String value) {
        String compacted = value == null ? "" : value.replaceAll("[\\s-]", "");
        return ONTARIO_HCN_PATTERN.matcher(compacted).matches() ? compacted.substring(0, 10) : null;
    }

    private static String extractOntarioHcn(Patient patient) {
        String found = null;
        for (Identifier id : patient.getIdentifier()) {
            if (EReferralEventCode.ONTARIO_HCN_SYSTEM.equals(id.getSystem())
                    && id.getValue() != null && !id.getValue().isBlank()) {
                String hcn = normalizeOntarioHcn(id.getValue());
                if (hcn == null) {
                    throw new EReferralMessageValidationException(
                            422, "value", "INVALID_ONTARIO_HCN",
                            "Patient Ontario HCN must contain 10 digits with optional 2-letter version code");
                }
                if (found != null && !found.equals(hcn)) {
                    throw subjectMismatch();
                }
                found = hcn;
            }
        }
        return found;
    }

    private static boolean isOntarioHealthCardRecord(Demographic demo) {
        return CanadianIdentifierSystems.forHealthCardType(demo.getHcType())
                .filter(EReferralEventCode.ONTARIO_HCN_SYSTEM::equals).isPresent();
    }

    private boolean isVerifiedCard(Integer chart, String hcn) {
        Demographic person = demographicDao == null ? null : demographicDao.getDemographicById(chart);
        return person != null && !SmartPrivileges.isMergedChart(demographicMergedDao, person)
                && isOntarioHealthCardRecord(person) && hcn.equals(normalizeOntarioHcn(person.getHin()));
    }

    private void verifyExplicitDemographicMatchesHcn(int demographicNo, String ontarioHcn) {
        if (demographicDao == null) {
            throw new EReferralMessageValidationException(
                    503, "transient", "PATIENT_LOOKUP_UNAVAILABLE", "Patient verification unavailable");
        }
        Demographic demo = demographicDao.getDemographicById(demographicNo);
        if (demo == null || SmartPrivileges.isMergedChart(demographicMergedDao, demo)) {
            throw new EReferralMessageValidationException(
                    422, "not-found", "PATIENT_NOT_FOUND",
                    "Target patient demographic record does not exist");
        }
        if (!isOntarioHealthCardRecord(demo) || !ontarioHcn.equals(normalizeOntarioHcn(demo.getHin()))) {
            throw new EReferralMessageValidationException(
                    422, "invariant", "PATIENT_HCN_MISMATCH",
                    "Bundle Patient Ontario HCN does not match target patient chart");
        }
    }

    private static String mapReferralStatusFromTask(
            Task.TaskStatus taskStatus, String currentStatus, boolean needToBeSeen) {
        if (taskStatus == null) {
            return currentStatus;
        }
        // Finishing the eConsult neither completes nor resumes the outstanding referral.
        if (taskStatus == Task.TaskStatus.COMPLETED && needToBeSeen) {
            return "on-hold".equalsIgnoreCase(currentStatus) ? "on-hold" : "active";
        }
        return switch (taskStatus) {
            case COMPLETED -> "completed";
            // Never mark ServiceRequest status="revoked" via Task.status=cancelled; revocation
            // requires revoke-service-request (ServiceRequest.d) and mandatory atomic PHI erasure.
            case CANCELLED -> currentStatus != null && !currentStatus.isBlank() ? currentStatus : "on-hold";
            case REJECTED -> "rejected";
            case ONHOLD -> "on-hold";
            default -> "active";
        };
    }

    private record LocalEndpoints(String messageSource, String resourceBase) {
    }

    private LocalEndpoints resolveLocalEndpoints(EReferralConfig config) {
        String resourceBase = smartPlatformConfigDao == null ? null : smartPlatformConfigDao.findSingleton()
                .map(io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig::getFhirBaseUrl)
                .map(String::trim)
                .filter(url -> !url.isEmpty())
                .orElse(null);
        String source = config.getFhirBaseUrl();
        if (source == null || source.isBlank()) {
            source = resourceBase != null ? resourceBase : "https://carlos.local/fhir/r4";
        }
        return new LocalEndpoints(source.trim(), resourceBase);
    }

    private void recordAuditInTransaction(
            String providerNo,
            Integer demographicNo,
            String operation,
            EReferralActorRole actorRole,
            String clientId,
            String outcome,
            String correlationId,
            String errorCategory) {
        if (auditService != null) {
            auditService.recordInTransaction(
                    providerNo,
                    demographicNo,
                    "FHIR_PROCESS_MESSAGE:" + operation,
                    actorRole != null ? actorRole.getWireCode() : null,
                    clientId,
                    outcome,
                    correlationId,
                    errorCategory);
        }
    }

    private void saveWorkflowStatus(EReferralRequest entity, String actor, LocalDateTime now) {
        boolean terminal = EReferralRequest.isTerminalStatus(entity.getStatus());
        if (terminal) {
            entity.setReconciliationHcn(null);
        }
        entity.setLastUpdateUser(actor);
        entity.setLastUpdateDate(now);
        requestDao.merge(entity);
        if (terminal) {
            messageLogDao.cancelSupersededReconciliations(entity.getFhirServiceRequestId(), actor, now);
        }
    }

    private static String uniqueServiceRequestId(List<Reference> references, String target) {
        for (Reference ref : references) {
            if (!ref.hasReference()) {
                continue;
            }
            IdType id = new IdType(ref.getReference().trim());
            if ("ServiceRequest".equals(id.getResourceType()) && id.hasIdPart()) {
                if (target != null && !target.equals(id.getIdPart())) {
                    throw ambiguousServiceRequest();
                }
                target = id.getIdPart();
            }
        }
        return target;
    }

    private static final Set<String> STATUS_UPDATE_FIELDS = Set.of("id", "meta", "subject", "status");

    private boolean isStatusUpdateForCorrection(Bundle bundle, ServiceRequest update, EReferralRequest entity) {
        if (!update.hasStatus()) {
            return false;
        }
        Bundle pending = parseMessage(entity.getPayloadJson(), HARD_MAX_PAYLOAD_BYTES).bundle();
        for (var entry : bundle.getEntry()) {
            Resource resource = entry.getResource();
            if (resource == update || resource instanceof MessageHeader) {
                continue;
            }
            // A partner may repeat the patient, but answers and other attachments require a new review.
            if (!(resource instanceof Patient) || pending.getEntry().stream()
                    .noneMatch(saved -> resource.equalsDeep(saved.getResource()))) {
                return false;
            }
        }
        ServiceRequest original = requireFirstResource(pending, ServiceRequest.class, ERR_MISSING_SR);
        // The request id and patient binding have already been verified under the row lock.
        for (var field : update.children()) {
            if (!field.hasValues() || STATUS_UPDATE_FIELDS.contains(field.getName())) {
                continue;
            }
            var saved = original.getChildByName(field.getName());
            if (saved == null || !Base.compareDeep(saved.getValues(), field.getValues(), false)) {
                return false;
            }
        }
        return true;
    }
}
