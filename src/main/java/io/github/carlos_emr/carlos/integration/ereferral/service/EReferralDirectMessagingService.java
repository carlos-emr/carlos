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

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestExtDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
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
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.apache.commons.lang3.math.NumberUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hl7.fhir.r4.model.Appointment;
import org.hl7.fhir.r4.model.BooleanType;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.Communication;
import org.hl7.fhir.r4.model.Extension;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.DomainResource;
import org.hl7.fhir.r4.model.IdType;
import org.hl7.fhir.r4.model.MessageHeader;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.QuestionnaireResponse;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.Resource;
import org.hl7.fhir.r4.model.ServiceRequest;
import org.hl7.fhir.r4.model.Task;
import org.springframework.beans.factory.annotation.Autowired;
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
 *   <li>Mandatory atomic PHI erasure via {@link EReferralRevocationService} on
 *       {@code revoke-service-request}.</li>
 *   <li>eReferral ↔ eConsult conversion via {@code need-to-be-seen} Task extension.</li>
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
    private static final String ERR_SR_NOT_FOUND = "SERVICE_REQUEST_NOT_FOUND";
    private static final String MSG_SR_NOT_FOUND = "Referenced ServiceRequest not found";
    private static final String ACK_PREFIX = "ack-";
    private static final Pattern ONTARIO_HCN_PATTERN = Pattern.compile("^[0-9]{10}(?:[A-Za-z]{2})?$");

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
            boolean systemOnly,
            String clientId,
            String providerNo,
            Integer boundDemographicNo) {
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
    private DemographicMergedDao demographicMergedDao;
    private CaseManagementManager caseManagementManager;
    private io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao smartPlatformConfigDao;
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
     * Injects {@link DemographicDao} for resolving inbound Ontario HCN identifiers to CARLOS
     * demographic records and cross-checking explicit patient IDs against stored HCNs.
     *
     * @param demographicDao DemographicDao patient lookup DAO
     */
    public void setDemographicDao(DemographicDao demographicDao) {
        this.demographicDao = demographicDao;
    }

    /** Injects {@link DemographicMergedDao} to exclude merged child charts from HCN matching and writes. */
    @Autowired(required = false)
    public void setDemographicMergedDao(DemographicMergedDao demographicMergedDao) {
        this.demographicMergedDao = demographicMergedDao;
    }

    /** Injects {@link CaseManagementManager} for CAISI program-domain enforcement when enabled. */
    @Autowired(required = false)
    public void setCaseManagementManager(CaseManagementManager caseManagementManager) {
        this.caseManagementManager = caseManagementManager;
    }

    /**
     * Injects the shared {@code SmartPlatformConfigDao} so local endpoint resolution falls back
     * to {@code fhir_smart_config.fhir_base_url} when {@code ereferral_config.fhir_base_url} is blank.
     *
     * @param smartPlatformConfigDao SmartPlatformConfigDao optional shared platform config DAO
     */
    @Autowired(required = false)
    public void setSmartPlatformConfigDao(
            io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao smartPlatformConfigDao) {
        this.smartPlatformConfigDao = smartPlatformConfigDao;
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
     * per-event CRUDS scopes, {@code patient/*} isolation, #3903 patient-chart privilege checks,
     * and {@code _ereferral w} / {@code _con w} clinical write authorization.
     */
    @Transactional
    public ProcessMessageResult processInboundMessage(
            String rawJson,
            SmartAuthorizationService.SmartPrincipal principal,
            String correlationId) {
        if (principal == null || principal.grantedScopes() == null || principal.grantedScopes().isBlank()) {
            throw new EReferralMessageValidationException(
                    403, ISSUE_FORBIDDEN, "INSUFFICIENT_SCOPE", "SMART principal and write scope required");
        }
        return processInboundInternal(rawJson, principal, null, correlationId);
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
                false, false, true, clientId, actorProviderNo, defaultDemographicNo);
        return processInboundInternal(rawJson, null, caller, correlationId);
    }

    private ProcessMessageResult processInboundInternal(
            String rawJson,
            SmartAuthorizationService.SmartPrincipal principal,
            CallerAuthorization trustedCaller,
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

        CallerAuthorization caller = principal != null
                ? buildCallerAuthorizationForEvent(principal, eventCode, corr)
                : trustedCaller;

        String localEndpoint = resolveLocalEndpoint(configOpt.get());
        String senderEndpoint = header.hasSource() ? header.getSource().getEndpoint() : null;

        // Idempotency deduplication by MessageHeader.id (strictly inbound + matching eventCode,
        // authorized against target patient before disclosing priorSrId).
        Optional<EReferralMessageLog> existingLog = messageLogDao.findByMessageHeaderId(messageHeaderId);
        if (existingLog.isPresent()) {
            EReferralMessageLog priorLog = existingLog.get();
            if (!EReferralMessageLog.DIRECTION_INBOUND.equals(priorLog.getDirection())
                    || !eventCode.getCode().equals(priorLog.getEventCode())) {
                throw new EReferralMessageValidationException(
                        409, ISSUE_CONFLICT, "MESSAGE_HEADER_ID_CONFLICT",
                        "MessageHeader.id was already used for a different direction or event");
            }
            String priorSrId = priorLog.getServiceRequestRef();
            Integer replayDemoNo = caller.boundDemographicNo();
            if (caller.enforced()) {
                if (priorSrId == null || priorSrId.isBlank()) {
                    recordAudit(caller.providerNo(), null, eventCode.getCode(),
                            eventCode.getReceiverRole(), caller.clientId(), "DENIED", corr, "REPLAY_TARGET_MISSING");
                    throw new EReferralMessageValidationException(
                            404, ISSUE_NOT_FOUND, ERR_SR_NOT_FOUND, MSG_SR_NOT_FOUND);
                }
                EReferralRequest priorReq = requestDao.findByFhirServiceRequestId(priorSrId).orElseThrow(() -> {
                    recordAudit(caller.providerNo(), null, eventCode.getCode(),
                            eventCode.getReceiverRole(), caller.clientId(), "DENIED", corr, "REPLAY_TARGET_MISSING");
                    return new EReferralMessageValidationException(
                            404, ISSUE_NOT_FOUND, ERR_SR_NOT_FOUND, MSG_SR_NOT_FOUND);
                });
                authorizeOpaqueTargetForPatient(caller, priorReq.getDemographicNo(), eventCode, corr);
                replayDemoNo = priorReq.getDemographicNo();
            }
            Task.TaskStatus ackStatus = eventCode == EReferralEventCode.REVOKE_SERVICE_REQUEST
                    ? Task.TaskStatus.CANCELLED
                    : Task.TaskStatus.RECEIVED;
            Bundle ack = EReferralMessageBundleBuilder.buildTaskBundle(
                    EReferralEventCode.NOTIFY_ADD_PROCESS_REQUEST,
                    ACK_PREFIX + UUID.randomUUID(),
                    messageHeaderId,
                    localEndpoint,
                    senderEndpoint,
                    priorSrId,
                    ackStatus,
                    EReferralRequest.WORKFLOW_EREFERRAL,
                    "Idempotent replay acknowledged",
                    false);
            recordAuditInTransaction(caller.providerNo(), replayDemoNo, eventCode.getCode(),
                    eventCode.getReceiverRole(), caller.clientId(), "IDEMPOTENT_REPLAY", corr, null);
            return new ProcessMessageResult(
                    200, EReferralMessageBundleBuilder.encode(ack),
                    messageHeaderId, eventCode.getCode(), priorSrId, true);
        }

        LocalDateTime now = LocalDateTime.now(clock.withZone(ZoneOffset.UTC));
        String actor = truncate(
                (caller.providerNo() == null || caller.providerNo().isBlank()) ? "system" : caller.providerNo().trim(),
                MAX_ACTOR_LEN);

        validateMessageFocus(bundle, header, eventCode.getBundleFamily());
        DispatchOutcome outcome = switch (eventCode) {
            case ADD_SERVICE_REQUEST -> handleAddServiceRequest(
                    bundle, header, rawJson, localEndpoint, senderEndpoint, actor, caller, eventCode, corr, now);
            case NOTIFY_UPDATE_SERVICE_REQUEST -> handleUpdateServiceRequest(
                    bundle, header, rawJson, localEndpoint, senderEndpoint, actor, caller, eventCode, corr, now);
            case NOTIFY_DATA_CORRECTION -> handleDataCorrection(
                    bundle, header, rawJson, localEndpoint, senderEndpoint, actor, caller, eventCode, corr, now);
            case REVOKE_SERVICE_REQUEST -> handleRevokeServiceRequest(
                    bundle, header, localEndpoint, senderEndpoint, actor, caller, eventCode, corr);
            case NOTIFY_ADD_SERVICE_RECORD, NOTIFY_UPDATE_SERVICE_RECORD -> handleServiceRecordRouting(
                    bundle, header, eventCode, localEndpoint, senderEndpoint, actor, caller, corr, now);
            case NOTIFY_ADD_PROCESS_REQUEST, NOTIFY_UPDATE_PROCESS_REQUEST -> handleProcessRequestTask(
                    bundle, header, eventCode, localEndpoint, senderEndpoint, actor, caller, corr, now);
            case NOTIFY_ADD_APPOINTMENT -> handleAddAppointment(
                    bundle, header, localEndpoint, senderEndpoint, actor, caller, eventCode, corr, now);
            case SEND_COMMUNICATION_FROM_REQUESTER, SEND_COMMUNICATION_FROM_PROVIDER -> handleCommunication(
                    bundle, header, eventCode, localEndpoint, senderEndpoint, actor, caller, corr, now);
        };

        EReferralMessageLog log = new EReferralMessageLog();
        log.setMessageHeaderId(messageHeaderId);
        log.setEventCode(eventCode.getCode());
        log.setDirection(EReferralMessageLog.DIRECTION_INBOUND);
        log.setServiceRequestRef(truncate(outcome.serviceRequestId(), MAX_ID_LEN));
        log.setCorrelationId(corr);
        log.setHttpStatus(200);
        log.setOutcome(EReferralMessageLog.OUTCOME_PROCESSED);
        log.setRetryCount(0);
        log.setDeadLettered(false);
        log.setCreatedAt(now);
        log.setLastUpdateUser(actor);
        log.setLastUpdateDate(now);
        messageLogDao.persist(log);

        recordAuditInTransaction(actor, outcome.demographicNo(), eventCode.getCode(),
                eventCode.getReceiverRole(), caller.clientId(), "SUCCESS", corr, null);
        LOG.info("Processed inbound FHIR eReferral event [event={}, correlationId={}]", eventCode.getCode(), corr);

        return new ProcessMessageResult(
                200,
                EReferralMessageBundleBuilder.encode(outcome.responseBundle()),
                messageHeaderId,
                eventCode.getCode(),
                outcome.serviceRequestId(),
                false);
    }

    private record DispatchOutcome(Bundle responseBundle, String serviceRequestId, Integer demographicNo) {
    }

    private DispatchOutcome handleAddServiceRequest(
            Bundle bundle,
            MessageHeader header,
            String rawJson,
            String localEndpoint,
            String senderEndpoint,
            String actor,
            CallerAuthorization caller,
            EReferralEventCode eventCode,
            String corr,
            LocalDateTime now) {
        ServiceRequest sr = requireFirstResource(bundle, ServiceRequest.class, ERR_MISSING_SR);
        rejectRevokedOrErrorServiceRequestStatus(sr);
        ReferralPatient patient = resolveReferralPatient(bundle, sr, true);

        String srId = requireBoundedResourceId(sr, ERR_MISSING_SR_ID);
        String workflowKind = detectWorkflowKind(sr);
        Integer targetDemo = resolveAndAuthorizeAddPatient(patient, caller, eventCode, corr);
        verifyRelatedSubjects(bundle, patient, targetDemo);

        Optional<EReferralRequest> existingOpt = requestDao.findByFhirServiceRequestId(srId);
        if (existingOpt.isPresent()) {
            EReferralRequest existing = existingOpt.get();
            authorizeOpaqueTargetForPatient(caller, existing.getDemographicNo(), eventCode, corr);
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
            // Idempotent duplicate add-service-request: preserve existing state and avoid duplicate extensions.
            Bundle idempotentAck = EReferralMessageBundleBuilder.buildTaskBundle(
                    EReferralEventCode.NOTIFY_ADD_PROCESS_REQUEST,
                    ACK_PREFIX + UUID.randomUUID(),
                    extractResourceId(header),
                    localEndpoint,
                    senderEndpoint,
                    srId,
                    parseTaskStatusOrDefault(existing.getTaskStatus(), Task.TaskStatus.RECEIVED),
                    existing.getWorkflowKind(),
                    "ServiceRequest already recorded",
                    false);
            return new DispatchOutcome(idempotentAck, srId, existing.getDemographicNo());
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
        entity.setPayloadJson(rawJson);
        entity.setLastUpdateUser(actor);
        entity.setLastUpdateDate(now);
        requestDao.persist(entity);

        persistBundleQuestionnaireResponses(bundle, entity, actor, now);
        syncConsultationRequestExtIfLinked(entity, now);
        emitRedactedAnalytics(entity, EReferralEventCode.ADD_SERVICE_REQUEST, sr, false);

        Bundle response = EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_ADD_PROCESS_REQUEST,
                ACK_PREFIX + UUID.randomUUID(),
                extractResourceId(header),
                localEndpoint,
                senderEndpoint,
                srId,
                Task.TaskStatus.RECEIVED,
                workflowKind,
                "ServiceRequest accepted",
                false);
        return new DispatchOutcome(response, srId, targetDemo);
    }

    private DispatchOutcome handleUpdateServiceRequest(
            Bundle bundle,
            MessageHeader header,
            String rawJson,
            String localEndpoint,
            String senderEndpoint,
            String actor,
            CallerAuthorization caller,
            EReferralEventCode eventCode,
            String corr,
            LocalDateTime now) {
        ServiceRequest sr = requireFirstResource(bundle, ServiceRequest.class, ERR_MISSING_SR);
        rejectRevokedOrErrorServiceRequestStatus(sr);
        String srId = requireBoundedResourceId(sr, ERR_MISSING_SR_ID);
        EReferralRequest entity = requestDao.findByFhirServiceRequestIdForUpdate(srId).orElseThrow(() ->
                new EReferralMessageValidationException(
                        404, ISSUE_NOT_FOUND, ERR_SR_NOT_FOUND, MSG_SR_NOT_FOUND));
        authorizeOpaqueTargetForPatient(caller, entity.getDemographicNo(), eventCode, corr);
        rejectIfRevoked(entity, "Cannot update a revoked ServiceRequest");
        rejectIfTerminal(entity, "Cannot update a terminal ServiceRequest");
        verifyReferralPatient(bundle, entity.getDemographicNo());

        // Apply authoritative Source updates without clobbering RMS Target taskStatus history.
        entity.setPayloadJson(rawJson);
        if (sr.hasStatus()) {
            entity.setStatus(truncate(sr.getStatus().toCode(), MAX_STATUS_LEN));
        }
        entity.setLastUpdateUser(actor);
        entity.setLastUpdateDate(now);
        requestDao.merge(entity);

        persistBundleQuestionnaireResponses(bundle, entity, actor, now);
        emitRedactedAnalytics(entity, EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, sr, false);

        Bundle response = EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST,
                ACK_PREFIX + UUID.randomUUID(),
                extractResourceId(header),
                localEndpoint,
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
            String localEndpoint,
            String senderEndpoint,
            String actor,
            CallerAuthorization caller,
            EReferralEventCode eventCode,
            String corr,
            LocalDateTime now) {
        ServiceRequest sr = requireFirstResource(bundle, ServiceRequest.class, ERR_MISSING_SR);
        rejectRevokedOrErrorServiceRequestStatus(sr);
        String srId = requireBoundedResourceId(sr, ERR_MISSING_SR_ID);
        EReferralRequest entity = requestDao.findByFhirServiceRequestIdForUpdate(srId).orElseThrow(() ->
                new EReferralMessageValidationException(
                        404, ISSUE_NOT_FOUND, ERR_SR_NOT_FOUND, MSG_SR_NOT_FOUND));
        authorizeOpaqueTargetForPatient(caller, entity.getDemographicNo(), eventCode, corr);
        rejectIfRevoked(entity, "Cannot apply data correction to a revoked ServiceRequest");
        rejectIfTerminal(entity, "Cannot apply data correction to a terminal ServiceRequest");
        verifyReferralPatient(bundle, entity.getDemographicNo());

        // Record pending data-correction payload & review flag without auto-overwriting patient chart demographics.
        entity.setPayloadJson(rawJson);
        entity.setStatus("data-correction-pending");
        entity.setLastUpdateUser(actor);
        entity.setLastUpdateDate(now);
        requestDao.merge(entity);
        persistBundleQuestionnaireResponses(bundle, entity, actor, now);

        Bundle response = EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST,
                ACK_PREFIX + UUID.randomUUID(),
                extractResourceId(header),
                localEndpoint,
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
            String localEndpoint,
            String senderEndpoint,
            String actor,
            CallerAuthorization caller,
            EReferralEventCode eventCode,
            String correlationId) {
        String srId = resolveTargetServiceRequestId(bundle, header, List.of());
        if (srId == null || srId.isBlank()) {
            throw new EReferralMessageValidationException(
                    422, ISSUE_REQUIRED, ERR_MISSING_SR,
                    "revoke-service-request requires a ServiceRequest resource or focus reference");
        }
        Optional<EReferralRequest> before = requestDao.findByFhirServiceRequestIdForUpdate(srId);
        if (before.isPresent()) {
            authorizeOpaqueTargetForPatient(caller, before.get().getDemographicNo(), eventCode, correlationId);
        } else if (caller.enforced()) {
            throw new EReferralMessageValidationException(
                    404, ISSUE_NOT_FOUND, ERR_SR_NOT_FOUND, MSG_SR_NOT_FOUND);
        }
        Integer demographicNo = before.map(EReferralRequest::getDemographicNo).orElse(null);
        String workflowKind = before.map(EReferralRequest::getWorkflowKind)
                .orElse(EReferralRequest.WORKFLOW_EREFERRAL);

        if (before.isPresent()) {
            verifyReferralPatient(bundle, demographicNo);
        }
        revocationService.revokeAndErasePhi(srId, actor, caller.clientId(), correlationId);

        Bundle response = EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST,
                ACK_PREFIX + UUID.randomUUID(),
                extractResourceId(header),
                localEndpoint,
                senderEndpoint,
                srId,
                Task.TaskStatus.CANCELLED,
                workflowKind,
                "ServiceRequest revoked and PHI erased",
                false);
        return new DispatchOutcome(response, srId, demographicNo);
    }

    private DispatchOutcome handleServiceRecordRouting(
            Bundle bundle,
            MessageHeader header,
            EReferralEventCode eventCode,
            String localEndpoint,
            String senderEndpoint,
            String actor,
            CallerAuthorization caller,
            String corr,
            LocalDateTime now) {
        ServiceRequest sr = requireFirstResource(bundle, ServiceRequest.class, ERR_MISSING_SR);
        rejectRevokedOrErrorServiceRequestStatus(sr);
        String routingSrId = requireBoundedResourceId(sr, ERR_MISSING_SR_ID);
        String originSrId = extractOriginServiceRequestId(sr, routingSrId);

        EReferralRequest entity = requestDao.findByFhirServiceRequestIdForUpdate(originSrId)
                .or(() -> requestDao.findByFhirServiceRequestIdForUpdate(routingSrId))
                .orElseThrow(() -> new EReferralMessageValidationException(
                        404, ISSUE_NOT_FOUND, ERR_SR_NOT_FOUND,
                        "Originating ServiceRequest not found for Central Intake routing"));
        authorizeOpaqueTargetForPatient(caller, entity.getDemographicNo(), eventCode, corr);
        rejectIfRevoked(entity, "Cannot route a revoked ServiceRequest");
        rejectIfTerminal(entity, "Cannot route a terminal ServiceRequest");
        verifyReferralPatient(bundle, entity.getDemographicNo());

        entity.setCentralIntakeRoutingId(truncate(routingSrId, MAX_ID_LEN));
        if (sr.hasStatus()) {
            entity.setStatus(truncate(sr.getStatus().toCode(), MAX_STATUS_LEN));
        }
        entity.setLastUpdateUser(actor);
        entity.setLastUpdateDate(now);
        requestDao.merge(entity);
        emitRedactedAnalytics(entity, eventCode, sr, false);

        Bundle response = EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST,
                ACK_PREFIX + UUID.randomUUID(),
                extractResourceId(header),
                localEndpoint,
                senderEndpoint,
                entity.getFhirServiceRequestId(),
                parseTaskStatusOrDefault(entity.getTaskStatus(), Task.TaskStatus.INPROGRESS),
                entity.getWorkflowKind(),
                "Central Intake service record recorded",
                false);
        return new DispatchOutcome(response, entity.getFhirServiceRequestId(), entity.getDemographicNo());
    }

    private DispatchOutcome handleProcessRequestTask(
            Bundle bundle,
            MessageHeader header,
            EReferralEventCode eventCode,
            String localEndpoint,
            String senderEndpoint,
            String actor,
            CallerAuthorization caller,
            String corr,
            LocalDateTime now) {
        Task task = requireFirstResource(bundle, Task.class, "MISSING_TASK");
        if (task.getStatus() == null) {
            throw new EReferralMessageValidationException(
                    422, ISSUE_REQUIRED, "MISSING_TASK_STATUS", "Task.status is required");
        }
        String srId = resolveTargetServiceRequestId(bundle, header, List.of(task.getFocus()));
        if (srId == null || srId.isBlank()) {
            throw new EReferralMessageValidationException(
                    422, ISSUE_REQUIRED, "MISSING_TASK_FOCUS", "Task.focus must reference a ServiceRequest");
        }

        EReferralRequest entity = requestDao.findByFhirServiceRequestIdForUpdate(srId).orElseThrow(() ->
                new EReferralMessageValidationException(
                        404, ISSUE_NOT_FOUND, ERR_SR_NOT_FOUND, MSG_SR_NOT_FOUND));
        authorizeOpaqueTargetForPatient(caller, entity.getDemographicNo(), eventCode, corr);
        rejectIfRevoked(entity, "Cannot update Task for a revoked ServiceRequest");
        rejectIfTerminal(entity, "Cannot update Task for a terminal ServiceRequest");
        verifyReferralPatient(bundle, entity.getDemographicNo());

        entity.setTaskStatus(truncate(task.getStatus().toCode(), MAX_STATUS_LEN));
        if (task.hasCode() && task.getCode().hasCoding()) {
            String codeVal = task.getCode().getCodingFirstRep().getCode();
            if (codeVal != null && codeVal.toLowerCase(Locale.ROOT).contains("econsult")) {
                entity.setWorkflowKind(EReferralRequest.WORKFLOW_ECONSULT);
            }
        }
        boolean needToBeSeen = hasNeedToBeSeenTrue(task);
        boolean convertedFromEconsult = false;
        if (needToBeSeen && EReferralRequest.WORKFLOW_ECONSULT.equals(entity.getWorkflowKind())) {
            entity.setWorkflowKind(EReferralRequest.WORKFLOW_EREFERRAL);
            convertedFromEconsult = true;
        }
        entity.setStatus(truncate(mapReferralStatusFromTask(task.getStatus(), entity.getStatus()), MAX_STATUS_LEN));
        entity.setLastUpdateUser(actor);
        entity.setLastUpdateDate(now);
        requestDao.merge(entity);

        emitRedactedAnalytics(entity, eventCode, null, convertedFromEconsult);

        Bundle response = EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST,
                ACK_PREFIX + UUID.randomUUID(),
                extractResourceId(header),
                localEndpoint,
                senderEndpoint,
                srId,
                task.getStatus(),
                entity.getWorkflowKind(),
                convertedFromEconsult ? "Converted eConsult to eReferral" : "Task status recorded",
                needToBeSeen);
        return new DispatchOutcome(response, srId, entity.getDemographicNo());
    }

    private DispatchOutcome handleAddAppointment(
            Bundle bundle,
            MessageHeader header,
            String localEndpoint,
            String senderEndpoint,
            String actor,
            CallerAuthorization caller,
            EReferralEventCode eventCode,
            String corr,
            LocalDateTime now) {
        Appointment appt = requireFirstResource(bundle, Appointment.class, "MISSING_APPOINTMENT");
        String srId = resolveTargetServiceRequestId(bundle, header, appt.getBasedOn());
        if (srId == null || srId.isBlank()) {
            throw new EReferralMessageValidationException(
                    422, ISSUE_REQUIRED, "MISSING_APPOINTMENT_BASED_ON",
                    "Appointment.basedOn must reference a ServiceRequest");
        }
        // Serialize child writes and PHI erasure on the same parent row.
        EReferralRequest entity = requestDao.findByFhirServiceRequestIdForUpdate(srId).orElseThrow(() ->
                new EReferralMessageValidationException(
                        404, ISSUE_NOT_FOUND, ERR_SR_NOT_FOUND, MSG_SR_NOT_FOUND));
        authorizeOpaqueTargetForPatient(caller, entity.getDemographicNo(), eventCode, corr);
        rejectIfRevoked(entity, "Cannot attach Appointment to a revoked ServiceRequest");
        rejectIfTerminal(entity, "Cannot attach Appointment to a terminal ServiceRequest");
        verifyReferralPatient(bundle, entity.getDemographicNo());

        // Preserve ServiceRequest.status (e.g. "active") rather than overwriting it with Appointment.status.
        entity.setLastUpdateUser(actor);
        entity.setLastUpdateDate(now);
        requestDao.merge(entity);

        if (consultationRequestDao != null && entity.getConsultationRequestId() != null && appt.hasStart()) {
            ConsultationRequest consult = consultationRequestDao.find(entity.getConsultationRequestId());
            if (consult != null) {
                Date start = appt.getStart();
                consult.setAppointmentDate(start);
                consult.setAppointmentTime(start);
                consultationRequestDao.merge(consult);
            }
        }

        emitRedactedAnalytics(entity, EReferralEventCode.NOTIFY_ADD_APPOINTMENT, null, false);

        Bundle response = EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST,
                ACK_PREFIX + UUID.randomUUID(),
                extractResourceId(header),
                localEndpoint,
                senderEndpoint,
                srId,
                parseTaskStatusOrDefault(entity.getTaskStatus(), Task.TaskStatus.ACCEPTED),
                entity.getWorkflowKind(),
                "Appointment recorded",
                false);
        return new DispatchOutcome(response, srId, entity.getDemographicNo());
    }

    private DispatchOutcome handleCommunication(
            Bundle bundle,
            MessageHeader header,
            EReferralEventCode eventCode,
            String localEndpoint,
            String senderEndpoint,
            String actor,
            CallerAuthorization caller,
            String corr,
            LocalDateTime now) {
        Communication comm = requireFirstResource(bundle, Communication.class, "MISSING_COMMUNICATION");
        String commId = requireBoundedResourceId(comm, "MISSING_COMMUNICATION_ID");
        String srId = resolveTargetServiceRequestId(bundle, header, comm.getBasedOn());
        if (srId == null || srId.isBlank()) {
            throw new EReferralMessageValidationException(
                    422, ISSUE_REQUIRED, "MISSING_COMMUNICATION_BASED_ON",
                    "Communication.basedOn must reference a ServiceRequest");
        }
        // Serialize child writes and PHI erasure on the same parent row.
        EReferralRequest entity = requestDao.findByFhirServiceRequestIdForUpdate(srId).orElseThrow(() ->
                new EReferralMessageValidationException(
                        404, ISSUE_NOT_FOUND, ERR_SR_NOT_FOUND, MSG_SR_NOT_FOUND));
        authorizeOpaqueTargetForPatient(caller, entity.getDemographicNo(), eventCode, corr);
        rejectIfRevoked(entity, "Cannot attach Communication to revoked ServiceRequest");
        verifyReferralPatient(bundle, entity.getDemographicNo());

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
            if (prior.isPayloadRedacted()) {
                throw new EReferralMessageValidationException(
                        409, ISSUE_CONFLICT, "COMMUNICATION_REDACTED",
                        "Cannot resurrect a redacted Communication tombstone");
            }
            // Communication.c is strictly create-only; never overwrite existing inbound or clinician OUTBOUND records.
            throw new EReferralMessageValidationException(
                    409, ISSUE_CONFLICT, "COMMUNICATION_ALREADY_EXISTS",
                    "Communication id already exists and cannot be overwritten");
        }
        EReferralCommunication row = new EReferralCommunication();
        row.setFhirCommunicationId(commId);
        row.setEreferralRequestId(expectedParentId);
        row.setDirection(EReferralMessageLog.DIRECTION_INBOUND);
        row.setSenderRole(eventCode == EReferralEventCode.SEND_COMMUNICATION_FROM_PROVIDER
                ? "PROVIDER" : "REQUESTER");
        row.setSentAt(comm.hasSent()
                ? LocalDateTime.ofInstant(comm.getSent().toInstant(), ZoneOffset.UTC)
                : now);
        row.setPayloadRedacted(false);
        row.setMessageText(msgText.isEmpty() ? null : msgText.toString());
        row.setLastUpdateUser(actor);
        row.setLastUpdateDate(now);
        communicationDao.persist(row);

        Bundle response = EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST,
                ACK_PREFIX + UUID.randomUUID(),
                extractResourceId(header),
                localEndpoint,
                senderEndpoint,
                srId,
                parseTaskStatusOrDefault(entity.getTaskStatus(), Task.TaskStatus.INPROGRESS),
                entity.getWorkflowKind(),
                "Communication recorded",
                false);
        return new DispatchOutcome(response, srId, entity.getDemographicNo());
    }

    private CallerAuthorization buildCallerAuthorizationForEvent(
            SmartAuthorizationService.SmartPrincipal principal, EReferralEventCode eventCode, String corr) {
        if (principal == null || principal.grantedScopes() == null || principal.grantedScopes().isBlank()) {
            recordAudit(principal != null ? principal.providerNo() : null,
                    principal != null ? principal.demographicNo() : null,
                    eventCode.getCode(), eventCode.getReceiverRole(),
                    principal != null ? principal.clientId() : null, "DENIED", corr, "INSUFFICIENT_SCOPE");
            throw new EReferralMessageValidationException(
                    403, ISSUE_FORBIDDEN, "INSUFFICIENT_SCOPE", "SMART principal and write scope required");
        }
        List<SmartScopeParser.ParsedScope> parsed = SmartScopeParser.parse(principal.grantedScopes());
        boolean patientWrite = hasEventWriteInContext(parsed, "patient", eventCode);
        boolean userWrite = hasEventWriteInContext(parsed, "user", eventCode);
        if (!patientWrite && !userWrite) {
            recordAudit(principal.providerNo(), principal.demographicNo(), eventCode.getCode(),
                    eventCode.getReceiverRole(), principal.clientId(), "DENIED", corr, "INSUFFICIENT_SCOPE");
            throw new EReferralMessageValidationException(
                    403, ISSUE_FORBIDDEN, "INSUFFICIENT_SCOPE",
                    "SMART scope lacks required write permission for " + eventCode.getCode());
        }
        boolean patientScopedOnly = patientWrite && !userWrite;
        return new CallerAuthorization(
                true,
                patientScopedOnly,
                false,
                principal.clientId(),
                principal.providerNo(),
                principal.demographicNo());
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

    private void authorizeCallerForPatient(
            CallerAuthorization caller,
            Integer targetDemographicNo,
            EReferralEventCode eventCode,
            String corr) {
        if (!caller.enforced()) {
            return;
        }
        if (targetDemographicNo == null || targetDemographicNo <= 0) {
            recordAudit(caller.providerNo(), null, eventCode.getCode(),
                    eventCode.getReceiverRole(), caller.clientId(), "DENIED", corr, "PATIENT_CONTEXT_REQUIRED");
            throw new EReferralMessageValidationException(
                    403, ISSUE_FORBIDDEN, "PATIENT_CONTEXT_REQUIRED",
                    "Target patient demographic context is required");
        }
        if (caller.patientScopedOnly()) {
            if (caller.boundDemographicNo() == null || !caller.boundDemographicNo().equals(targetDemographicNo)) {
                recordAudit(caller.providerNo(), targetDemographicNo, eventCode.getCode(),
                        eventCode.getReceiverRole(), caller.clientId(), "DENIED", corr, "CROSS_PATIENT_ACCESS_DENIED");
                throw new EReferralMessageValidationException(
                        403, ISSUE_FORBIDDEN, "CROSS_PATIENT_ACCESS_DENIED",
                        "Patient-scoped SMART token cannot modify another patient's referral");
            }
            if (!isClinicianChartAuthorized(caller.providerNo(), targetDemographicNo)) {
                recordAudit(caller.providerNo(), targetDemographicNo, eventCode.getCode(),
                        eventCode.getReceiverRole(), caller.clientId(), "DENIED", corr, "CHART_ACCESS_DENIED");
                throw new EReferralMessageValidationException(
                        403, ISSUE_FORBIDDEN, "CHART_ACCESS_DENIED",
                        "Clinician lacks chart or eReferral write authorization for target patient");
            }
            return;
        }
        if (!isClinicianChartAuthorized(caller.providerNo(), targetDemographicNo)) {
            recordAudit(caller.providerNo(), targetDemographicNo, eventCode.getCode(),
                    eventCode.getReceiverRole(), caller.clientId(), "DENIED", corr, "CHART_ACCESS_DENIED");
            throw new EReferralMessageValidationException(
                    403, ISSUE_FORBIDDEN, "CHART_ACCESS_DENIED",
                    "Clinician lacks chart or eReferral write authorization for target patient");
        }
    }

    /**
     * Anti-oracle authorization check for opaque-ID mutations and idempotent replays: records the
     * exact denial category in {@code fhir_smart_audit_log} and throws uniform {@code 404} so
     * unauthorized callers cannot distinguish nonexistent, cross-patient, locked-out, or revoked
     * {@code ServiceRequest} IDs.
     */
    private void authorizeOpaqueTargetForPatient(
            CallerAuthorization caller,
            Integer targetDemographicNo,
            EReferralEventCode eventCode,
            String corr) {
        if (!caller.enforced()) {
            return;
        }
        if (targetDemographicNo == null || targetDemographicNo <= 0) {
            recordAudit(caller.providerNo(), null, eventCode.getCode(),
                    eventCode.getReceiverRole(), caller.clientId(), "DENIED", corr, "PATIENT_CONTEXT_REQUIRED");
            throw new EReferralMessageValidationException(
                    404, ISSUE_NOT_FOUND, ERR_SR_NOT_FOUND, MSG_SR_NOT_FOUND);
        }
        if (caller.patientScopedOnly()
                && (caller.boundDemographicNo() == null || !caller.boundDemographicNo().equals(targetDemographicNo))) {
            recordAudit(caller.providerNo(), targetDemographicNo, eventCode.getCode(),
                    eventCode.getReceiverRole(), caller.clientId(), "DENIED", corr, "CROSS_PATIENT_ACCESS_DENIED");
            throw new EReferralMessageValidationException(
                    404, ISSUE_NOT_FOUND, ERR_SR_NOT_FOUND, MSG_SR_NOT_FOUND);
        }
        if (!isClinicianChartAuthorized(caller.providerNo(), targetDemographicNo)) {
            recordAudit(caller.providerNo(), targetDemographicNo, eventCode.getCode(),
                    eventCode.getReceiverRole(), caller.clientId(), "DENIED", corr, "CHART_ACCESS_DENIED");
            throw new EReferralMessageValidationException(
                    404, ISSUE_NOT_FOUND, ERR_SR_NOT_FOUND, MSG_SR_NOT_FOUND);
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

    private static void rejectIfTerminal(EReferralRequest entity, String message) {
        String status = entity.getStatus();
        if (status == null) {
            return;
        }
        String normalized = status.trim().toLowerCase(Locale.ROOT);
        if ("completed".equals(normalized) || "rejected".equals(normalized)
                || EReferralRequest.STATUS_REVOKED.equalsIgnoreCase(normalized)
                || "entered-in-error".equals(normalized)) {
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
        Bundle.BundleEntryComponent target = null;
        int requests = 0;
        for (var entry : bundle.getEntry()) {
            if (entry.getResource() instanceof ServiceRequest && ++requests > 1) {
                throw ambiguousServiceRequest();
            }
            if (type.isInstance(entry.getResource())) {
                if (target != null) {
                    throw new EReferralMessageValidationException(422, "invariant", "AMBIGUOUS_MESSAGE_FOCUS",
                            "Only one primary resource can be processed per message");
                }
                target = entry;
            }
        }
        if (header.getFocus().size() > 1) {
            throw ambiguousServiceRequest();
        }
        if (target == null || !header.hasFocus() || !header.getFocusFirstRep().hasReference()) {
            return; // A revocation can carry just a focus reference.
        }
        String focus = header.getFocusFirstRep().getReference().trim();
        IdType reference = new IdType(focus);
        if (focus.equals(target.getFullUrl()) || (type.getSimpleName().equals(reference.getResourceType())
                && Objects.equals(reference.getIdPart(), extractResourceId(target.getResource())))) {
            return;
        }
        if (type == ServiceRequest.class) {
            throw new EReferralMessageValidationException(422, "invariant", "SERVICE_REQUEST_FOCUS_MISMATCH",
                    "Message focus does not match the ServiceRequest");
        }
        // Older follow-ups focus the parent. resolveTargetServiceRequestId checks it against basedOn / Task.focus.
        if (!"ServiceRequest".equals(reference.getResourceType())) {
            throw new EReferralMessageValidationException(422, "invariant", "MESSAGE_FOCUS_MISMATCH",
                    "Message focus does not match the primary resource");
        }
    }

    private static EReferralMessageValidationException ambiguousServiceRequest() {
        return new EReferralMessageValidationException(422, "invariant", "AMBIGUOUS_SERVICE_REQUEST",
                "Only one referral target can be processed per message");
    }

    private record ReferralPatient(Integer demographicNo, String hcn, String id, String fullUrl) {
        @Override
        public String toString() {
            return "ReferralPatient[redacted]";
        }
    }

    private static EReferralMessageValidationException subjectMismatch() {
        return new EReferralMessageValidationException(
                422, "invariant", "PATIENT_SUBJECT_MISMATCH", "Subject does not match the referral patient");
    }

    // We persist the entire message on one chart. Never pick a patient by entry order.
    private static ReferralPatient resolveReferralPatient(Bundle bundle, ServiceRequest sr, boolean adding) {
        Patient patient = null;
        String fullUrl = null;
        for (var entry : bundle.getEntry()) {
            if (entry.getResource() instanceof Patient candidate) {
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
        Integer demographicNo = parsePatientNumber(id);
        String hcn = patient == null ? null : extractOntarioHcn(patient);
        if (sr != null && sr.hasSubject()) {
            demographicNo = reconcilePatientReference(sr.getSubject(), demographicNo, id, fullUrl);
            if (!adding || hcn != null) {
                hcn = reconcileSubjectHcn(sr.getSubject(), hcn);
            }
        }
        if (hcn == null && (adding || (patient != null && demographicNo == null))) {
            throw new EReferralMessageValidationException(
                    422, ISSUE_REQUIRED, "MISSING_ONTARIO_HCN", "Patient must include an Ontario HCN identifier");
        }
        return new ReferralPatient(demographicNo, hcn, id, fullUrl);
    }

    private void verifyReferralPatient(Bundle bundle, Integer expectedDemographicNo) {
        ServiceRequest sr = bundle.getEntry().stream().map(Bundle.BundleEntryComponent::getResource)
                .filter(ServiceRequest.class::isInstance).map(ServiceRequest.class::cast).findFirst().orElse(null);
        ReferralPatient patient = resolveReferralPatient(bundle, sr, false);
        if (patient.demographicNo() != null && !patient.demographicNo().equals(expectedDemographicNo)) {
            throw subjectMismatch();
        }
        verifyRelatedSubjects(bundle, patient, expectedDemographicNo);
        if (patient.hcn() != null && expectedDemographicNo != null && expectedDemographicNo > 0) {
            verifyExplicitDemographicMatchesHcn(expectedDemographicNo, patient.hcn());
        }
    }

    private static Integer reconcilePatientReference(
            Reference subject, Integer expected, String id, String fullUrl) {
        if (!subject.hasReference()) {
            return expected;
        }
        String raw = subject.getReference().trim();
        IdType reference = new IdType(raw);
        Integer number = "Patient".equals(reference.getResourceType())
                ? parsePatientNumber(reference.getIdPart()) : null;
        if (number != null) {
            if (expected != null && !expected.equals(number)) {
                throw subjectMismatch();
            }
            return number;
        }
        if (!raw.equals(fullUrl) && (id == null || !raw.equals("Patient/" + id))) {
            throw subjectMismatch();
        }
        return expected;
    }

    private static String reconcileSubjectHcn(Reference subject, String expected) {
        if (!subject.hasIdentifier() || !EReferralEventCode.ONTARIO_HCN_SYSTEM.equals(subject.getIdentifier().getSystem())) {
            return expected;
        }
        String hcn = normalizeOntarioHcn(subject.getIdentifier().getValue());
        if (hcn == null || (expected != null && !expected.equals(hcn))) {
            throw subjectMismatch();
        }
        return hcn;
    }

    // Resolve patient references before storing a message, changing status or rebinding a questionnaire.
    private void verifyRelatedSubjects(Bundle bundle, ReferralPatient patient, Integer target) {
        for (var entry : bundle.getEntry()) {
            Resource resource = entry.getResource();
            if (resource instanceof QuestionnaireResponse qr && qr.hasSubject()) {
                verifyPatientSubject(qr, qr.getSubject(), patient, target);
            } else if (resource instanceof Communication comm && comm.hasSubject()) {
                verifyPatientSubject(comm, comm.getSubject(), patient, target);
            } else if (resource instanceof Task task && task.hasFor()) {
                verifyPatientSubject(task, task.getFor(), patient, target);
            } else if (resource instanceof Appointment appointment) {
                for (var participant : appointment.getParticipant()) {
                    if (participant.hasActor() && isPatientActor(participant.getActor(), appointment, patient)) {
                        verifyPatientSubject(appointment, participant.getActor(), patient, target);
                    }
                }
            }
        }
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
        return raw.equals(patient.fullUrl()) || "Patient".equals(new IdType(raw).getResourceType())
                || (raw.startsWith("#") && appointment.getContained().stream()
                        .anyMatch(c -> c instanceof Patient && raw.equals("#" + extractResourceId(c))));
    }

    private void verifyPatientSubject(DomainResource owner, Reference subject, ReferralPatient patient, Integer target) {
        String hcn = reconcileSubjectHcn(subject, patient.hcn());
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
            reconcilePatientReference(subject, target, patient.id(), patient.fullUrl());
        }
        if (patient.hcn() == null && hcn != null && target != null) {
            verifyExplicitDemographicMatchesHcn(target, hcn);
        }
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

    private void persistBundleQuestionnaireResponses(
            Bundle bundle, EReferralRequest entity, String actor, LocalDateTime now) {
        if (entity.getId() == null) {
            return;
        }
        for (Bundle.BundleEntryComponent entry : bundle.getEntry()) {
            if (entry.getResource() instanceof QuestionnaireResponse qr) {
                sdcService.validateResponse(qr);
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
                if (SdcQuestionnaireService.stripPartnerContent(qr).isEmpty()) {
                    throw new EReferralMessageValidationException(
                            422, "not-supported", "QR_LOCAL_REFERENCE",
                            "QuestionnaireResponse references to contained resources are not supported");
                }
                // Rebind id and subject to the authoritative referral for reads and audit attribution.
                qr.setId(qrId);
                if (entity.getDemographicNo() != null && entity.getDemographicNo() > 0) {
                    qr.setSubject(new Reference("Patient/" + entity.getDemographicNo()));
                }

                EReferralQuestionnaireResponse row = existingQr.orElseGet(EReferralQuestionnaireResponse::new);
                row.setFhirQrId(qrId);
                row.setEreferralRequestId(entity.getId());
                row.setQuestionnaireUrl(truncate(
                        qr.hasQuestionnaire() ? qr.getQuestionnaire() : "urn:ontario:eforms:unknown", MAX_URL_LEN));
                row.setStatus(truncate(qr.getStatus().toCode(), MAX_STATUS_LEN));
                row.setAuthoredAt(qr.hasAuthored()
                        ? LocalDateTime.ofInstant(qr.getAuthored().toInstant(), ZoneOffset.UTC)
                        : now);
                row.setResponseJson(EReferralMessageBundleBuilder.encode(qr));
                row.setNarrativeHtml(narrative);
                row.setLastUpdateUser(actor);
                row.setLastUpdateDate(now);
                if (row.getId() == null) {
                    questionnaireResponseDao.persist(row);
                } else {
                    questionnaireResponseDao.merge(row);
                }
            }
        }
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

    private static String requireBoundedResourceId(Resource resource, String errorCategory) {
        String id = extractResourceId(resource);
        if (id == null || id.isBlank()) {
            throw new EReferralMessageValidationException(
                    422, ISSUE_REQUIRED, errorCategory,
                    resource.getClass().getSimpleName() + ".id is required");
        }
        if (id.length() > MAX_ID_LEN) {
            throw new EReferralMessageValidationException(
                    422, "too-long", errorCategory + "_TOO_LONG",
                    resource.getClass().getSimpleName() + ".id exceeds 128 characters");
        }
        return id;
    }

    private static String extractResourceId(Resource resource) {
        if (resource == null || resource.getIdElement() == null || resource.getIdElement().isEmpty()) {
            return null;
        }
        String id = resource.getIdElement().getIdPart();
        if (id == null) {
            return null;
        }
        if (id.toLowerCase(Locale.ROOT).startsWith("urn:uuid:")) {
            return id.substring("urn:uuid:".length());
        }
        return id;
    }

    private static String resolveTargetServiceRequestId(
            Bundle bundle, MessageHeader header, List<Reference> parents) {
        String target = uniqueServiceRequestId(parents, null);
        target = uniqueServiceRequestId(header.getFocus(), target);
        for (var entry : bundle.getEntry()) {
            if (entry.getResource() instanceof ServiceRequest sr && sr.hasId()) {
                String id = extractResourceId(sr);
                if (target != null && !target.equals(id)) {
                    throw ambiguousServiceRequest();
                }
                target = id;
            }
        }
        return target;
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

    private static String extractOriginServiceRequestId(ServiceRequest sr, String fallback) {
        String origin = uniqueServiceRequestId(sr.getBasedOn(), null);
        return origin != null ? origin : fallback;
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

    private static boolean hasNeedToBeSeenTrue(Task task) {
        Extension ext = task.getExtensionByUrl(EReferralEventCode.NEED_TO_BE_SEEN_EXTENSION_URL);
        return ext != null && ext.getValue() instanceof BooleanType bt && Boolean.TRUE.equals(bt.getValue());
    }

    /**
     * Resolves and authorizes the target patient for {@code add-service-request} strictly in
     * authorize-before-lookup order so unauthorized callers cannot probe patient existence or
     * confirm Ontario HCNs across charts, and ensures fallback contexts always cross-check HCN.
     */
    private Integer resolveAndAuthorizeAddPatient(
            ReferralPatient patient,
            CallerAuthorization caller,
            EReferralEventCode eventCode,
            String corr) {
        Integer chosenExplicit = patient.demographicNo();
        String ontarioHcn = patient.hcn();

        // 1. patient/* tokens are strictly bound to their launch patient: authorize first and never
        // run clinic-wide HCN lookups or probe other numeric patient IDs.
        if (caller.enforced() && caller.patientScopedOnly()) {
            Integer boundDemo = caller.boundDemographicNo();
            if (chosenExplicit != null && (boundDemo == null || !boundDemo.equals(chosenExplicit))) {
                recordAudit(caller.providerNo(), chosenExplicit, eventCode.getCode(),
                        eventCode.getReceiverRole(), caller.clientId(), "DENIED", corr, "CROSS_PATIENT_ACCESS_DENIED");
                throw new EReferralMessageValidationException(
                        403, ISSUE_FORBIDDEN, "CROSS_PATIENT_ACCESS_DENIED",
                        "Patient-scoped SMART token cannot modify another patient's referral");
            }
            authorizeCallerForPatient(caller, boundDemo, eventCode, corr);
            verifyExplicitDemographicMatchesHcn(boundDemo, ontarioHcn);
            return boundDemo;
        }

        // 2. Explicit numeric Patient/subject ID: authorize BEFORE touching DemographicDao!
        if (chosenExplicit != null) {
            authorizeCallerForPatient(caller, chosenExplicit, eventCode, corr);
            verifyExplicitDemographicMatchesHcn(chosenExplicit, ontarioHcn);
            return chosenExplicit;
        }

        // 3. Non-numeric bundle Patient (e.g. urn:uuid:...): match Ontario non-merged charts
        // filtered to authorized patients so HCN lookup never leaks unauthorized charts.
        if (demographicDao != null) {
            List<Demographic> matches = demographicDao.findOntarioHealthCardCandidates(ontarioHcn);
            List<Demographic> eligible = new ArrayList<>();
            if (matches != null) {
                for (Demographic candidate : matches) {
                    if (candidate == null || candidate.getDemographicNo() == null || candidate.getDemographicNo() <= 0) {
                        continue;
                    }
                    if (!isOntarioHealthCardRecord(candidate) || !ontarioHcn.equals(normalizeOntarioHcn(candidate.getHin()))
                            || SmartPrivileges.isMergedChart(demographicMergedDao, candidate)) {
                        continue;
                    }
                    if (caller.enforced() && !isClinicianChartAuthorized(caller.providerNo(), candidate.getDemographicNo())) {
                        continue;
                    }
                    eligible.add(candidate);
                }
            }
            if (eligible.size() == 1) {
                return eligible.getFirst().getDemographicNo();
            }
            if (eligible.size() > 1) {
                throw new EReferralMessageValidationException(
                        422, "duplicate", "AMBIGUOUS_ONTARIO_HCN",
                        "Multiple patient records match the supplied Ontario HCN");
            }
        }

        // 4. Fallback to launch/default demographic ONLY after authorizing AND cross-checking HCN.
        Integer fallbackDemo = caller.boundDemographicNo();
        if (fallbackDemo != null && fallbackDemo > 0) {
            authorizeCallerForPatient(caller, fallbackDemo, eventCode, corr);
            verifyExplicitDemographicMatchesHcn(fallbackDemo, ontarioHcn);
            return fallbackDemo;
        }
        if (caller.enforced()) {
            recordAudit(caller.providerNo(), null, eventCode.getCode(),
                    eventCode.getReceiverRole(), caller.clientId(), "DENIED", corr, "PATIENT_NOT_FOUND");
            throw new EReferralMessageValidationException(
                    422, "not-found", "PATIENT_NOT_FOUND",
                    "Target patient demographic record does not exist");
        }
        return 0;
    }

    private static boolean isOntarioHealthCardRecord(Demographic demo) {
        String hcType = demo.getHcType();
        return hcType != null && "ON".equalsIgnoreCase(hcType.trim());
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

    private static String mapReferralStatusFromTask(Task.TaskStatus taskStatus, String currentStatus) {
        if (taskStatus == null) {
            return currentStatus;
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

    private String resolveLocalEndpoint(EReferralConfig config) {
        if (config.getFhirBaseUrl() != null && !config.getFhirBaseUrl().isBlank()) {
            return config.getFhirBaseUrl().trim();
        }
        if (smartPlatformConfigDao != null) {
            String shared = smartPlatformConfigDao.findSingleton()
                    .map(io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig::getFhirBaseUrl)
                    .filter(url -> url != null && !url.isBlank())
                    .map(String::trim)
                    .orElse(null);
            if (shared != null) {
                return shared;
            }
        }
        return "https://carlos.local/fhir/r4";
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
}
