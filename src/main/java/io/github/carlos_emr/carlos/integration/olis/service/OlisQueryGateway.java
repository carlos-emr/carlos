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

import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.consent.OlisConsentOverrideCoordinator;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisCredentialVaultService;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisDecryptedSoapCredentials;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryClient;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryCriteria;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryResult;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryBuilder;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryRequest;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapRequest;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapResponse;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapTransport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Objects;
import java.util.UUID;

/**
 * Unified dual-transport OntarioMD OLIS gateway facade routing clinician-initiated patient queries
 * over Transport A (FHIR R4 via {@link OlisFhirQueryClient} / {@code OneAccessGatewayClient}) and
 * HL7 v2.5.1 ({@code R01.32}) clinician and polling queries over Transport B (Apache CXF 4.1.9 +
 * WSS4J SOAP 1.1 / mTLS via {@link OlisSoapTransport}).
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

    private final OlisFeatureAvailability featureAvailability;
    private final OlisConfigDao configDao;
    private final OlisCredentialVaultService credentialVaultService;
    private final OlisFhirQueryClient fhirQueryClient;
    private final OlisHl7QueryBuilder hl7QueryBuilder;
    private final OlisSoapTransport soapTransport;
    private final OlisAuditLogService auditLogService;
    private final OlisConsentOverrideCoordinator consentOverrideCoordinator;
    private final SecurityInfoManager securityInfoManager;

    /**
     * Constructs the unified dual-transport OLIS gateway.
     *
     * @param featureAvailability        OlisFeatureAvailability Ontario-only guard
     * @param configDao                  OlisConfigDao singleton configuration DAO
     * @param credentialVaultService     OlisCredentialVaultService encrypted vault service
     * @param fhirQueryClient            OlisFhirQueryClient Transport A FHIR R4 client
     * @param hl7QueryBuilder            OlisHl7QueryBuilder HL7 v2.5.1 R01.32 message builder
     * @param soapTransport              OlisSoapTransport Transport B CXF SOAP client
     * @param auditLogService            OlisAuditLogService REQUIRES_NEW audit logger
     * @param consentOverrideCoordinator OlisConsentOverrideCoordinator consent override auditor
     * @param securityInfoManager        SecurityInfoManager RBAC privilege evaluator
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
            SecurityInfoManager securityInfoManager) {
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
     * Executes a Transport B (HL7 v2.5.1 {@code R01.32} SOAP 1.1 + WS-Security + mTLS) query on
     * behalf of an authenticated clinician, auditing both the transaction and any inline consent
     * override.
     *
     * @param loggedInInfo LoggedInInfo authenticated clinician session
     * @param request      OlisHl7QueryRequest validated HL7 v2.5.1 query request
     * @return OlisSoapResponse parsed SOAP/HL7 response
     */
    public OlisSoapResponse executeHl7ClinicianQuery(LoggedInInfo loggedInInfo, OlisHl7QueryRequest request) {
        Objects.requireNonNull(request, "request");
        requireOntarioAvailable();
        requireClinicalLabPrivilege(loggedInInfo, request.getDemographicNo());

        String providerNo = loggedInInfo.getLoggedInProviderNo();
        String submitterName = loggedInInfo.getLoggedInProvider() != null
                ? loggedInInfo.getLoggedInProvider().getFormattedName()
                : providerNo;
        return dispatchHl7Soap(request, providerNo, providerNo, submitterName, "PRACTITIONER");
    }

    /**
     * Executes a Transport B HL7 v2.5.1 polling query ({@code Z04} or {@code Z06}) for the
     * scheduled or manual polling orchestrator.
     *
     * @param request OlisHl7QueryRequest validated {@code Z04}/{@code Z06} polling request
     * @param actor   String operator provider number or {@code SYSTEM}
     * @return OlisSoapResponse parsed SOAP/HL7 response
     */
    public OlisSoapResponse executeSystemPollQuery(OlisHl7QueryRequest request, String actor) {
        Objects.requireNonNull(request, "request");
        requireOntarioAvailable();
        String safeActor = (actor == null || actor.isBlank()) ? "SYSTEM" : actor.trim();
        return dispatchHl7Soap(request, safeActor, request.getRequestingPractitioner(), safeActor, "SYSTEM");
    }

    private OlisSoapResponse dispatchHl7Soap(
            OlisHl7QueryRequest request,
            String actor,
            String requestingPractitioner,
            String submitterFullName,
            String submitterRole) {
        if (request.isConsentOverrideActive() && request.getDemographicNo() == null) {
            throw new io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException(
                    "demographicNo is required when executing an OLIS HL7 query with inline consent override");
        }
        String clientTxId = UUID.randomUUID().toString();
        try (OlisDecryptedSoapCredentials creds = credentialVaultService.loadDecryptedSoapCredentials()) {
            String er7 = hl7QueryBuilder.buildQuery(
                    request,
                    creds.getSendingApplication(),
                    creds.getSendingFacility(),
                    clientTxId);
            OlisSoapRequest soapRequest = new OlisSoapRequest(
                    clientTxId,
                    creds.getHicId() != null ? creds.getHicId() : actor,
                    submitterFullName,
                    submitterRole,
                    creds.getHicName() != null ? creds.getHicName() : creds.getSendingFacility(),
                    er7);

            OlisSoapResponse response = soapTransport.send(soapRequest, creds);
            OlisTransactionLog.Outcome outcome = response.success()
                    ? OlisTransactionLog.Outcome.SUCCESS
                    : OlisTransactionLog.Outcome.SERVER_ERROR;

            OlisTransactionLog txRow = auditLogService.recordTransaction(
                    actor,
                    requestingPractitioner,
                    request.getDemographicNo(),
                    OlisTransactionLog.Transport.HL7_SOAP,
                    request.getProfile().getCode(),
                    outcome,
                    response.httpStatus(),
                    clientTxId,
                    response.serverTransactionId(),
                    null,
                    null,
                    null,
                    request.isConsentOverrideActive(),
                    response.success() ? 1 : 0,
                    response.durationMs(),
                    response.faultCategory(),
                    response.faultCode());

            Long txId = txRow != null ? txRow.getId() : null;
            if (request.isConsentOverrideActive() && request.getDemographicNo() != null) {
                consentOverrideCoordinator.recordHl7InlineOverride(
                        actor,
                        request.getDemographicNo(),
                        request.getConsentBasis(),
                        request.getConsentOverrideReason(),
                        txId);
            }
            return response.withTransactionLogId(txId);
        } catch (OlisTransportException ex) {
            OlisTransactionLog.Outcome outcome = "TIMEOUT".equals(ex.getErrorCategory())
                    ? OlisTransactionLog.Outcome.TIMEOUT
                    : OlisTransactionLog.Outcome.TRANSPORT_ERROR;
            auditLogService.recordTransaction(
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
            throw ex;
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
