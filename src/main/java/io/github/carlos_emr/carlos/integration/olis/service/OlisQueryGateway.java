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
package io.github.carlos_emr.carlos.integration.olis.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.consent.OlisConsentOverrideCoordinator;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisCredentialVaultService;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisDecryptedSoapCredentials;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryClient;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryCriteria;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryResult;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7InitiatingPerson;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryBuilder;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryProfile;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryRequest;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7RequestingHic;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConsentOverrideLog;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConsentOverrideLog.Hl7Result;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser.OlisHl7ParseResult;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ConsentWarning;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisParseException;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisPolledPageParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisPolledPageParser.PolledPage;
import io.github.carlos_emr.carlos.integration.olis.service.OlisHl7SearchResult.Completion;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisFailureCause;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapRequest;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapResponse;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapTransport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.apache.logging.log4j.Logger;

/**
 * Unified dual-transport OntarioMD OLIS gateway facade routing clinician-initiated patient queries
 * over Transport A (FHIR R4 via {@link OlisFhirQueryClient} / {@code OneAccessGatewayClient}) and
 * HL7 v2.3.1 clinician and polling queries over Transport B (SOAP 1.1 / mTLS via
 * {@link OlisSoapTransport}).
 *
 * <p>Every dispatched query is guarded by {@link OlisFeatureAvailability}, enforces RBAC
 * privileges fail-closed before outbound I/O, records a {@code REQUIRES_NEW} PHIPA audit row in
 * {@code olis_transaction_log}, and records any HL7 inline consent override in
 * {@code olis_consent_override_log}.</p>
 *
 * @since 2026-12-20
 */
public class OlisQueryGateway {

    /** Query profile token stored in {@code olis_transaction_log} for FHIR R4 queries. */
    public static final String FHIR_QUERY_PROFILE = "FHIR_DIAGNOSTIC_REPORT";

    /** So many parts of 100 orders one search asks for; the FHIR search has the same limit. */
    static final int MAX_PARTS = 20;

    /** After this time OLIS may have forgotten the rest of a long answer (R01.33, rule 30119). */
    static final Duration CONTINUATION_LIFETIME = Duration.ofMinutes(10);

    private static final String PARSE_ERROR = "PARSE_ERROR";
    private static final Logger LOGGER = MiscUtils.getLogger();

    private final OlisFeatureAvailability featureAvailability;
    private final OlisConfigDao configDao;
    private final OlisCredentialVaultService credentialVaultService;
    private final OlisFhirQueryClient fhirQueryClient;
    private final OlisHl7QueryBuilder hl7QueryBuilder;
    private final OlisSoapTransport soapTransport;
    private final OlisAuditLogService auditLogService;
    private final OlisConsentOverrideCoordinator consentOverrideCoordinator;
    private final SecurityInfoManager securityInfoManager;
    private final ProviderDao providerDao;
    private final OlisHl7v251ResponseParser hl7ResponseParser;
    private final OlisPolledPageParser polledPageParser;
    private final Clock clock;

    /**
     * Constructs the unified dual-transport OLIS gateway.
     *
     * @param featureAvailability        OlisFeatureAvailability Ontario-only guard
     * @param configDao                  OlisConfigDao singleton configuration DAO
     * @param credentialVaultService     OlisCredentialVaultService encrypted vault service
     * @param fhirQueryClient            OlisFhirQueryClient Transport A FHIR R4 client
     * @param hl7QueryBuilder            OlisHl7QueryBuilder HL7 query message builder
     * @param soapTransport              OlisSoapTransport Transport B CXF SOAP client
     * @param auditLogService            OlisAuditLogService REQUIRES_NEW audit logger
     * @param consentOverrideCoordinator OlisConsentOverrideCoordinator consent override auditor
     * @param securityInfoManager        SecurityInfoManager RBAC privilege evaluator
     * @param providerDao                ProviderDao names and licences for the requesting custodian
     * @param hl7ResponseParser          OlisHl7v251ResponseParser reads what OLIS answered
     * @param clock                      Clock UTC clock
     */
    public OlisQueryGateway(
            OlisFeatureAvailability featureAvailability,
            OlisConfigDao configDao,
            OlisCredentialVaultService credentialVaultService,
            OlisFhirQueryClient fhirQueryClient,
            OlisHl7QueryBuilder hl7QueryBuilder,
            OlisSoapTransport soapTransport,
            OlisAuditLogService auditLogService,
            OlisConsentOverrideCoordinator consentOverrideCoordinator,
            SecurityInfoManager securityInfoManager,
            ProviderDao providerDao,
            OlisHl7v251ResponseParser hl7ResponseParser,
            Clock clock) {
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.credentialVaultService = Objects.requireNonNull(credentialVaultService, "credentialVaultService");
        this.fhirQueryClient = Objects.requireNonNull(fhirQueryClient, "fhirQueryClient");
        this.hl7QueryBuilder = Objects.requireNonNull(hl7QueryBuilder, "hl7QueryBuilder");
        this.soapTransport = Objects.requireNonNull(soapTransport, "soapTransport");
        this.auditLogService = Objects.requireNonNull(auditLogService, "auditLogService");
        this.consentOverrideCoordinator = Objects.requireNonNull(
                consentOverrideCoordinator, "consentOverrideCoordinator");
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.providerDao = Objects.requireNonNull(providerDao, "providerDao");
        this.hl7ResponseParser = Objects.requireNonNull(hl7ResponseParser, "hl7ResponseParser");
        this.polledPageParser = new OlisPolledPageParser(hl7ResponseParser);
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Executes a Transport A (FHIR R4 {@code GET /DiagnosticReport}) patient query and persists
     * a {@code REQUIRES_NEW} audit record.
     *
     * @param httpRequest  HttpServletRequest authenticated clinician servlet request
     * @param loggedInInfo LoggedInInfo authenticated clinician session
     * @param criteria     OlisFhirQueryCriteria validated query parameters
     * @param targetOrigin String optional canonical HTTPS gateway origin override
     * @return OlisFhirQueryResult deduplicated reports, consent flags, and correlation headers
     */
    public OlisFhirQueryResult executeFhirPatientQuery(
            HttpServletRequest httpRequest,
            LoggedInInfo loggedInInfo,
            OlisFhirQueryCriteria criteria,
            String targetOrigin) {
        Objects.requireNonNull(criteria, "criteria");
        requireOntarioAvailable();
        requireClinicalLabPrivilege(loggedInInfo, criteria.getDemographicNo());

        OlisConfig config = configDao.findSingleton().orElse(null);
        if (config == null || !config.isEnabled() || !config.isFhirEnabled()) {
            throw new OlisTransportException(
                    "OLIS_DISABLED", "FHIR_DISABLED", "OLIS FHIR R4 transport is disabled");
        }

        OlisFhirQueryResult result = fhirQueryClient.executeQuery(
                httpRequest,
                loggedInInfo,
                criteria,
                config.getFhirServiceCode(),
                config.getFhirEndpointPath(),
                targetOrigin);

        OlisTransactionLog txRow = auditLogService.recordTransaction(
                loggedInInfo.getLoggedInProviderNo(),
                criteria.getDemographicNo(),
                OlisTransactionLog.Transport.FHIR_R4,
                FHIR_QUERY_PROFILE,
                result.outcome(),
                result.httpStatus(),
                result.xRequestId(),
                result.xCorrelationId(),
                result.xGtwyTxId(),
                result.xLobTxId(),
                result.consentDetection().primaryBlockCode(),
                criteria.isConsentOverrideUsed(),
                result.diagnosticReports().size(),
                result.durationMs(),
                result.errorCategory(),
                result.diagnosticCode());

        return result.withTransactionLogId(txRow != null ? txRow.getId() : null);
    }

    /**
     * Executes a Transport B (HL7 v2.3.1 over SOAP 1.1 with mTLS) query on behalf of an
     * authenticated clinician, auditing both the transaction and any inline consent override.
     *
     * <p>The requesting custodian is the clinician when the provider record holds a licence that OLIS knows, and
     * otherwise the organization of the OLIS settings. The clinician is always named as the person who asks.</p>
     *
     * <p>OLIS sends a long answer in parts; all of them are fetched, up to {@link #MAX_PARTS}. Each part is a
     * transaction of its own, but a consent override is recorded once for the search.</p>
     *
     * @param loggedInInfo LoggedInInfo authenticated clinician session
     * @param request      OlisHl7QueryRequest validated HL7 query request
     * @return OlisHl7SearchResult what OLIS answered; its errors are part of the result
     * @throws OlisTransportException when OLIS did not answer at all
     */
    public OlisHl7SearchResult executeHl7ClinicianQuery(LoggedInInfo loggedInInfo, OlisHl7QueryRequest request) {
        Objects.requireNonNull(request, "request");
        requireOntarioAvailable();
        requireClinicalLabPrivilege(loggedInInfo, request.getDemographicNo());

        String providerNo = loggedInInfo.getLoggedInProviderNo();
        Provider operator = loggedInInfo.getLoggedInProvider();
        OlisConsentOverrideLog override = null;
        if (request.isConsentOverrideActive()) {
            if (request.getDemographicNo() == null) {
                throw new OlisValidationException(
                        "demographicNo is required when executing an OLIS HL7 query with inline consent override");
            }
            override = consentOverrideCoordinator.recordHl7InlineOverride(providerNo, request.getDemographicNo(),
                    request.getConsentBasis(), request.getConsentOverrideReason());
        }
        Exchange part = dispatchHl7Soap(request, providerNo, providerNo, operator, override, true);
        Long transactionLogId = part.response().transactionLogId();
        boolean overrideAccepted = override != null && part.answer().overrideResult() == Hl7Result.HL7_ACCEPTED;
        Instant forgotten = clock.instant().plus(CONTINUATION_LIFETIME);
        Map<String, OlisNormalizedReport> reports = new LinkedHashMap<>();
        Map<String, ConsentWarning> warnings = new LinkedHashMap<>();
        Set<String> pointers = new HashSet<>();
        while (true) {
            OlisHl7ParseResult reply = part.reply();
            if (!part.answer().accepted()) {
                return new OlisHl7SearchResult(Completion.STOPPED, List.copyOf(reports.values()),
                        List.copyOf(warnings.values()), overrideAccepted, part.answer().errorCategory(),
                        reply == null ? List.of() : OlisHl7Answer.errorsOf(reply), transactionLogId);
            }
            reply.reports().forEach(report -> reports.putIfAbsent(report.contentFingerprint(), report));
            reply.consentWarnings().forEach(warning -> warnings.putIfAbsent(warning.code(), warning));
            String pointer = reply.continuationPointer();
            boolean complete = pointer == null || pointer.isBlank();
            if (complete || !pointers.add(pointer) || pointers.size() == MAX_PARTS
                    || !clock.instant().isBefore(forgotten)) {
                return new OlisHl7SearchResult(complete ? Completion.COMPLETE : Completion.SHORTENED,
                        List.copyOf(reports.values()), List.copyOf(warnings.values()), overrideAccepted, null,
                        List.of(), transactionLogId);
            }
            try {
                part = dispatchHl7Soap(request.continuedAt(pointer), providerNo, providerNo, operator, null, true);
            } catch (OlisTransportException ex) {
                return new OlisHl7SearchResult(Completion.STOPPED, List.copyOf(reports.values()),
                        List.copyOf(warnings.values()), overrideAccepted, ex.getErrorCategory(), List.of(),
                        transactionLogId);
            }
        }
    }

    /**
     * Ends the clinician's own override for a patient in OLIS, after the clinician refused it in CARLOS. OLIS takes
     * a withdrawal only as part of a query; the results of that query are not used.
     *
     * @param loggedInInfo LoggedInInfo authenticated clinician session
     * @param request      OlisHl7QueryRequest query that withdraws the override
     * @param refusal      OlisConsentOverrideLog record of the refusal; it gets the result
     * @return boolean {@code true} when OLIS confirmed the withdrawal
     */
    public boolean withdrawHl7Override(
            LoggedInInfo loggedInInfo, OlisHl7QueryRequest request, OlisConsentOverrideLog refusal) {
        requireOntarioAvailable();
        requireClinicalLabPrivilege(loggedInInfo, request.getDemographicNo());
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        recordResult(refusal, Hl7Result.HL7_UNKNOWN, null);
        try {
            return dispatchHl7Soap(request, providerNo, providerNo, loggedInInfo.getLoggedInProvider(), refusal, false)
                    .answer().overrideResult() == Hl7Result.HL7_ACCEPTED;
        } catch (RuntimeException ex) {
            // The refusal itself is on record and counts in CARLOS, so this is not a failure of the decision.
            LOGGER.warn("OLIS did not confirm the end of a consent override: {}", ex.getClass().getSimpleName());
            return false;
        }
    }

    /**
     * Executes a Transport B HL7 polling query ({@code Z04} or {@code Z06}) for the
     * scheduled or manual polling orchestrator.
     *
     * <p>A scheduled poll asks on behalf of the provider of the request, whom it names to OLIS as the person who
     * asks; a poll that a person starts names that person.</p>
     *
     * @param request OlisHl7QueryRequest validated {@code Z04}/{@code Z06} polling request
     * @param actor   String operator provider number or {@code SYSTEM}
     * @return OlisSoapResponse parsed SOAP/HL7 response
     */
    public OlisSoapResponse executeSystemPollQuery(OlisHl7QueryRequest request, String actor) {
        Objects.requireNonNull(request, "request");
        requireOntarioAvailable();
        String safeActor = (actor == null || actor.isBlank()) ? "SYSTEM" : actor.trim();
        try {
            return dispatchHl7Soap(request, safeActor, request.getRequestingPractitioner(),
                    providerDao.getProvider(safeActor), null, false).response();
        } catch (OlisValidationException ex) {
            throw new OlisTransportException(
                    OlisFailureCause.QUERY_INCOMPLETE, "QUERY_NOT_SENT", ex.getMessage(), ex);
        }
    }

    private OlisHl7RequestingHic requestingHic(
            OlisHl7QueryRequest request, Provider clinician, OlisDecryptedSoapCredentials creds) {
        OlisHl7QueryProfile profile = request.getProfile();
        if (profile == OlisHl7QueryProfile.Z04) {
            Provider practitioner = subjectOf(request);
            if (practitioner == null) {
                throw new OlisValidationException("OLIS needs the name of the practitioner whose results are asked for;"
                        + " no provider record matches the polling target");
            }
            return OlisHl7RequestingHic.practitioner(
                    request.getPractitionerLicenseNumber(), request.getPractitionerLicenseType(),
                    practitioner.getLastName(), practitioner.getFirstName(), null);
        }
        if (profile != OlisHl7QueryProfile.Z01 && profile != OlisHl7QueryProfile.Z02) {
            return null;
        }
        if (clinician != null && hasText(clinician.getPractitionerNo()) && hasText(clinician.getLastName())
                && !OlisHl7RequestingHic.publishedLicenceType(clinician.getPractitionerNoType()).isEmpty()) {
            return OlisHl7RequestingHic.practitioner(
                    clinician.getPractitionerNo(), clinician.getPractitionerNoType(),
                    clinician.getLastName(), clinician.getFirstName(), null);
        }
        // An override lies between the patient and the custodian who gave it, so only the clinician can end it.
        if (!request.isConsentOverrideWithdrawn()
                && OlisHl7RequestingHic.isOrganizationIdentifier(creds.getHicId()) && hasText(creds.getHicName())) {
            return OlisHl7RequestingHic.organization(creds.getHicId(), creds.getHicName());
        }
        throw new OlisValidationException("OLIS needs a requesting custodian: enter the licence number and type in your"
                + " provider record, or the organization's OLIS identifier and name in the OLIS settings");
    }

    private OlisHl7InitiatingPerson initiatingPerson(OlisHl7QueryRequest request, Provider operator) {
        Provider person = operator != null ? operator : subjectOf(request);
        if (person == null) {
            throw new OlisValidationException("OLIS needs the name of the person for whom it is asked");
        }
        String firstName = hasText(person.getFirstName()) ? person.getFirstName().trim() + " " : "";
        return new OlisHl7InitiatingPerson(
                person.getProviderNo(), firstName + Objects.toString(person.getLastName(), ""));
    }

    /** The provider for whom an automatic query asks; the licence number settles it when no provider is given. */
    private Provider subjectOf(OlisHl7QueryRequest request) {
        if (request.getProviderNo() != null) {
            return providerDao.getProvider(request.getProviderNo());
        }
        return request.getPractitionerLicenseNumber() != null
                ? providerDao.getProviderByPractitionerNo(request.getPractitionerLicenseNumber())
                : null;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    /**
     * Sends one query message and writes its row of the transaction log.
     *
     * @param override       OlisConsentOverrideLog record of an override, or of its refusal, that gets its result; or
     *                       {@code null}
     * @param everythingRead boolean whether an answer counts as unreadable when one of its orders is
     */
    private Exchange dispatchHl7Soap(
            OlisHl7QueryRequest request,
            String actor,
            String requestingPractitioner,
            Provider operator,
            OlisConsentOverrideLog override,
            boolean everythingRead) {
        String clientTxId = UUID.randomUUID().toString();
        boolean sending = false;
        try (OlisDecryptedSoapCredentials creds = credentialVaultService.loadDecryptedSoapCredentials()) {
            String er7 = hl7QueryBuilder.buildQuery(
                    request,
                    creds.getSendingApplication(),
                    creds.getSendingFacility(),
                    clientTxId,
                    requestingHic(request, operator, creds),
                    initiatingPerson(request, operator));
            OlisSoapRequest soapRequest = new OlisSoapRequest(clientTxId, er7);

            sending = true;
            OlisSoapResponse response = soapTransport.send(soapRequest, creds);
            Exchange exchange = read(response, everythingRead, request.isConsentOverrideWithdrawn());
            OlisHl7Answer answer = exchange.answer();

            OlisTransactionLog txRow = auditLogService.recordTransaction(
                    actor,
                    requestingPractitioner,
                    request.getDemographicNo(),
                    OlisTransactionLog.Transport.HL7_SOAP,
                    request.getProfile().getCode(),
                    answer.outcome(),
                    response.httpStatus(),
                    clientTxId,
                    response.serverTransactionId(),
                    null,
                    null,
                    answer.consentBlockCode(),
                    request.isConsentOverrideActive(),
                    exchange.orders(),
                    response.durationMs(),
                    answer.errorCategory(),
                    answer.diagnosticCode());

            Long txId = txRow != null ? txRow.getId() : null;
            recordResult(override, answer.overrideResult(), txId);
            return new Exchange(response.withTransactionLogId(txId), answer, exchange.reply(), exchange.orders());
        } catch (OlisTransportException ex) {
            OlisTransactionLog.Outcome outcome = "TIMEOUT".equals(ex.getErrorCategory())
                    ? OlisTransactionLog.Outcome.TIMEOUT
                    : OlisTransactionLog.Outcome.TRANSPORT_ERROR;
            OlisTransactionLog txRow = auditLogService.recordTransaction(
                    actor,
                    requestingPractitioner,
                    request.getDemographicNo(),
                    OlisTransactionLog.Transport.HL7_SOAP,
                    request.getProfile().getCode(),
                    outcome,
                    null,
                    clientTxId,
                    null,
                    null,
                    null,
                    null,
                    request.isConsentOverrideActive(),
                    0,
                    0L,
                    ex.getErrorCategory(),
                    ex.getDiagnosticCode());
            recordResult(override,
                    OlisFailureCause.mayHaveReachedOlis(ex) ? Hl7Result.HL7_UNKNOWN : Hl7Result.HL7_NOT_SENT,
                    txRow != null ? txRow.getId() : null);
            throw ex;
        } catch (RuntimeException ex) {
            // The transport refuses an unusable address with a validation error, before it sends anything.
            if (!sending || ex instanceof OlisValidationException) {
                recordResult(override, Hl7Result.HL7_NOT_SENT, null);
            }
            throw ex;
        }
    }

    /**
     * One query message and its answer.
     *
     * @param reply  OlisHl7ParseResult what could be read, or {@code null} for an answer that cannot be used
     * @param orders int orders in the answer, those that cannot be read included
     */
    private record Exchange(OlisSoapResponse response, OlisHl7Answer answer, OlisHl7ParseResult reply, int orders) {
    }

    /**
     * Reads an answer for the transaction log and the search page. A poll reads it again for the inbox and decides for
     * itself; an answer that cannot be read must not keep the query out of the log.
     */
    private Exchange read(OlisSoapResponse response, boolean everythingRead, boolean withdrawal) {
        if (!response.success()) {
            return unusable(response, response.faultCategory(), response.faultCode());
        }
        try {
            PolledPage page = everythingRead
                    ? new PolledPage(hl7ResponseParser.parse(response.hl7ResponsePayload()), List.of())
                    : polledPageParser.parse(response.hl7ResponsePayload());
            return new Exchange(response, OlisHl7Answer.of(page.readable(), withdrawal), page.readable(),
                    page.readable().reports().size() + page.unreadable().size());
        } catch (OlisParseException ex) {
            return unusable(response, PARSE_ERROR, ex.getErrorCode());
        } catch (RuntimeException ex) {
            LOGGER.warn("OLIS answer could not be read: {}", ex.getClass().getSimpleName());
            return unusable(response, PARSE_ERROR, ex.getClass().getSimpleName());
        }
    }

    private static Exchange unusable(OlisSoapResponse response, String category, String code) {
        return new Exchange(response, OlisHl7Answer.unusable(category, code), null, 0);
    }

    private void recordResult(OlisConsentOverrideLog override, Hl7Result result, Long transactionLogId) {
        if (override != null) {
            consentOverrideCoordinator.recordHl7Result(override, result, transactionLogId);
        }
    }

    private void requireOntarioAvailable() {
        if (!featureAvailability.isAvailable()) {
            throw new OlisTransportException(
                    "NON_ONTARIO_REGION", "OLIS_UNAVAILABLE", "OLIS is available only on Ontario deployments");
        }
    }

    private void requireClinicalLabPrivilege(LoggedInInfo loggedInInfo, Integer demographicNo) {
        OlisPrivileges.requireClinicalAccess(securityInfoManager, loggedInInfo, "r", demographicNo);
    }
}
