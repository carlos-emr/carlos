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
package io.github.carlos_emr.carlos.integration.fhir.r4;

import io.github.carlos_emr.carlos.demographic.data.DemographicIdentitySearch;
import org.hl7.fhir.r4.model.OperationOutcome;
import java.util.stream.Stream;
import java.util.regex.Pattern;
import java.util.regex.Matcher;
import java.util.function.Function;
import java.util.Optional;
import java.time.DateTimeException;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralAppointments;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria;
import io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4ReferralStatuses;
import io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4SearchPageService;
import io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4SearchValues;
import ca.uhn.fhir.rest.param.ParameterUtil;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Queue;
import io.github.carlos_emr.carlos.commn.model.QueueDocumentLink;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4RestResourceMapper;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralActorRole;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartOriginValidator;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartScopeParser;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.apache.commons.lang3.math.NumberUtils;
import org.hl7.fhir.r4.model.Appointment;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.Communication;
import org.hl7.fhir.r4.model.DocumentReference;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.QuestionnaireResponse;
import org.hl7.fhir.r4.model.Resource;
import org.hl7.fhir.r4.model.ServiceRequest;
import org.hl7.fhir.r4.model.Task;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * SMART-protected FHIR R4 RESTful read and search service serving common and Ontario eReferral
 * resource types with strict SMART v2/v1 scope enforcement, patient-context isolation, #3903
 * patient-chart RBAC, canonical stored-document authorization, bounded pagination, and zero-PHI
 * revoked referral tombstones.
 *
 * @since 2026-12-21
 */
@edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
        value = "IMPROPER_UNICODE",
        justification = "FHIR R4 case-insensitive search token and name prefix comparison using Locale.ROOT")
public class FhirR4RestService {

    private static final int DEFAULT_COUNT = 20;
    private static final int MAX_COUNT = 100;
    private static final int MAX_OFFSET = 10_000;
    private static final int SCAN_BATCH_SIZE = 200;
    private static final int MAX_UNSCOPED_SCAN = 2_000;
    private static final int MAX_DOCUMENT_SCAN_PER_REQUEST = 4_000;
    private static final String DOCUMENT_CURSOR = "_cursor";

    // Keep the chart and the last inspected document (possibly inaccessible) out of links.
    private record DocumentCursor(SmartAuthorizationService.SmartPrincipal principal,
            int patient, int beforeDocument, int remainingOffset, int count) {
        @Override
        public String toString() {
            return "DocumentCursor[redacted]";
        }
    }

    private final Cache<String, DocumentCursor> documentCursors = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(Duration.ofMinutes(5))
            .build();
    private static final int MAX_REFERRALS_PER_SEARCH = 500;
    private static final String DEFAULT_QUESTIONNAIRE_ID = "q-ontario-ereferral-intake";
    private static final String DEFAULT_QUESTIONNAIRE_URL =
            "http://ehealthontario.ca/fhir/Questionnaire/ontario-ereferral-intake";
    private static final String ERR_NOT_FOUND = "not_found";
    private static final String ERR_ACCESS_DENIED = "access_denied";
    private static final String ERR_GONE = "gone";
    private static final String ERR_INSUFFICIENT_SCOPE = "insufficient_scope";
    private static final String OUTCOME_SUCCESS = "SUCCESS";
    private static final String OUTCOME_DENIED = "DENIED";
    private static final String OUTCOME_GONE = "GONE";
    private static final String OUTCOME_NOT_FOUND = "NOT_FOUND";
    private static final String PARAM_PATIENT = "patient";
    private static final String PARAM_STATUS = "status";
    private static final String PARAM_IDENTIFIER = "identifier";
    private static final String PARAM_BASED_ON = "based-on";
    private static final String PARAM_ID = "_id";
    private static final String ID_REGEX = "^[A-Za-z0-9._-]{1,128}$";
    private static final int MAX_ALTERNATIVES = 100;
    private static final String ERR_INVALID_REQUEST = "invalid_request";
    private static final String PARAM_COUNT = "_count";
    private static final String PARAM_OFFSET = "_offset";
    private static final String PARAM_PAGE = "_page";
    private static final String PARAM_SUBJECT = "subject";
    private static final String PARAM_FAMILY = "family";
    private static final String PARAM_GIVEN = "given";
    private static final String PARAM_BIRTH_DATE = "birthdate";
    private static final String PARAM_FOCUS = "focus";
    private static final String PARAM_CODE = "code";
    private static final Set<String> TOKEN_PARAMETERS = Set.of(PARAM_IDENTIFIER, PARAM_STATUS, PARAM_CODE);
    private static final String TYPE_PATIENT = "Patient";
    private static final Pattern APPOINTMENT_ID = Pattern.compile("appt-([1-9][0-9]{0,17})-.+");
    private static final Map<String, Set<String>> SEARCH_PARAMETERS = Map.ofEntries(
            Map.entry(TYPE_PATIENT, Set.of(PARAM_ID, PARAM_IDENTIFIER, PARAM_FAMILY, PARAM_GIVEN, PARAM_BIRTH_DATE)),
            Map.entry("ServiceRequest",
                    Set.of(PARAM_ID, PARAM_PATIENT, PARAM_SUBJECT, PARAM_STATUS, PARAM_IDENTIFIER)),
            Map.entry("Task", Set.of(PARAM_ID, PARAM_PATIENT, PARAM_SUBJECT, PARAM_FOCUS, PARAM_STATUS, PARAM_CODE)),
            Map.entry("Appointment", Set.of(PARAM_ID, PARAM_PATIENT, PARAM_BASED_ON, PARAM_STATUS)),
            Map.entry("Communication", Set.of(PARAM_ID, PARAM_PATIENT, PARAM_SUBJECT, PARAM_BASED_ON)),
            Map.entry("Questionnaire", Set.of(PARAM_ID, "url")),
            Map.entry("QuestionnaireResponse",
                    Set.of(PARAM_ID, PARAM_PATIENT, PARAM_SUBJECT, "questionnaire", PARAM_STATUS)),
            Map.entry("DocumentReference", Set.of(PARAM_ID, PARAM_PATIENT, PARAM_SUBJECT)),
            Map.entry("HealthcareService", Set.of(PARAM_ID)),
            Map.entry("Practitioner", Set.of(PARAM_ID)),
            Map.entry("PractitionerRole", Set.of(PARAM_ID, "practitioner")),
            Map.entry("Organization", Set.of(PARAM_ID)),
            Map.entry("Location", Set.of(PARAM_ID)));

    private final FhirR4SearchPageService searchPages = new FhirR4SearchPageService();

    private static final Set<String> PATIENT_SEARCH_PARAMS = Set.of(
            PARAM_ID, PARAM_IDENTIFIER, "family", "given", "birthdate", "_count", "_offset", "_format", "_pretty");
    private static final Set<String> DOCUMENT_REFERENCE_SEARCH_PARAMS = Set.of(PARAM_ID,
            PARAM_PATIENT, DOCUMENT_CURSOR, "_count", "_offset", "_format", "_pretty");
    private static final Set<String> SERVICE_REQUEST_SEARCH_PARAMS = Set.of(PARAM_ID, PARAM_SUBJECT,
            PARAM_PATIENT, PARAM_STATUS, PARAM_IDENTIFIER, "_count", "_offset", "_format", "_pretty");
    private static final Set<String> TASK_SEARCH_PARAMS = Set.of(PARAM_ID, PARAM_SUBJECT,
            PARAM_PATIENT, "focus", PARAM_STATUS, "code", "_count", "_offset", "_format", "_pretty");
    private static final Set<String> APPOINTMENT_SEARCH_PARAMS = Set.of(PARAM_ID,
            PARAM_PATIENT, PARAM_BASED_ON, PARAM_STATUS, "_count", "_offset", "_format", "_pretty");
    private static final Set<String> COMMUNICATION_SEARCH_PARAMS = Set.of(PARAM_ID, PARAM_SUBJECT,
            PARAM_PATIENT, PARAM_BASED_ON, "_count", "_offset", "_format", "_pretty");
    private static final Set<String> QUESTIONNAIRE_SEARCH_PARAMS = Set.of(
            PARAM_ID, "url", "_count", "_offset", "_format", "_pretty");
    private static final Set<String> QUESTIONNAIRE_RESPONSE_SEARCH_PARAMS = Set.of(PARAM_ID, PARAM_SUBJECT,
            PARAM_PATIENT, "questionnaire", PARAM_STATUS, "_count", "_offset", "_format", "_pretty");
    private static final Set<String> PRACTITIONER_SEARCH_PARAMS = Set.of(
            PARAM_ID, "_count", "_offset", "_format", "_pretty");
    private static final Set<String> PRACTITIONER_ROLE_SEARCH_PARAMS = Set.of(PARAM_ID,
            "practitioner", "_count", "_offset", "_format", "_pretty");
    private static final Set<String> SINGLETON_DIRECTORY_SEARCH_PARAMS = Set.of(
            PARAM_ID, "_count", "_offset", "_format", "_pretty");

    private final FhirR4ResourcePolicy policy;
    private final DemographicDao demographicDao;
    private final ProviderDao providerDao;
    private final DocumentDao documentDao;
    private final CtlDocumentDao ctlDocumentDao;
    private final ClinicDAO clinicDao;
    private final EReferralRequestDao directRequestDao;
    private final EReferralCommunicationDao directCommunicationDao;
    private final EReferralQuestionnaireResponseDao directQrDao;
    private final SecurityInfoManager securityInfoManager;
    private final SmartAuditService auditService;

    private ObjectProvider<EReferralRequestDao> requestDaoProvider;
    private ObjectProvider<EReferralCommunicationDao> communicationDaoProvider;
    private ObjectProvider<EReferralQuestionnaireResponseDao> qrDaoProvider;
    private PatientLabRoutingDao patientLabRoutingDao;
    private QueueDocumentLinkDao queueDocumentLinkDao;
    private ProgramManager2 programManager2;
    private CaseManagementManager caseManagementManager;
    private DemographicMergedDao demographicMergedDao;
    private PlatformTransactionManager transactionManager;

    /**
     * Province-independent Spring constructor avoiding eager instantiation of Ontario eReferral
     * DAOs on non-Ontario deployments. Ontario DAOs are resolved lazily via {@link ObjectProvider}.
     */
    public FhirR4RestService(
            FhirR4ResourcePolicy policy,
            DemographicDao demographicDao,
            ProviderDao providerDao,
            DocumentDao documentDao,
            CtlDocumentDao ctlDocumentDao,
            ClinicDAO clinicDao,
            SecurityInfoManager securityInfoManager,
            SmartAuditService auditService) {
        this.policy = Objects.requireNonNull(policy, "policy");
        this.demographicDao = demographicDao;
        this.providerDao = providerDao;
        this.documentDao = documentDao;
        this.ctlDocumentDao = ctlDocumentDao;
        this.clinicDao = clinicDao;
        this.directRequestDao = null;
        this.directCommunicationDao = null;
        this.directQrDao = null;
        this.securityInfoManager = securityInfoManager;
        this.auditService = auditService;
    }

    /** Backward-compatible 9-arg constructor (fails closed on DocumentReference reads without CtlDocumentDao). */
    public FhirR4RestService(
            FhirR4ResourcePolicy policy,
            DemographicDao demographicDao,
            ProviderDao providerDao,
            DocumentDao documentDao,
            EReferralRequestDao requestDao,
            EReferralCommunicationDao communicationDao,
            EReferralQuestionnaireResponseDao qrDao,
            SecurityInfoManager securityInfoManager,
            SmartAuditService auditService) {
        this(
                policy,
                demographicDao,
                providerDao,
                documentDao,
                null,
                null,
                requestDao,
                communicationDao,
                qrDao,
                securityInfoManager,
                auditService);
    }

    /** Direct 11-arg constructor with explicit Ontario eReferral DAOs (for tests or Ontario wiring). */
    public FhirR4RestService(
            FhirR4ResourcePolicy policy,
            DemographicDao demographicDao,
            ProviderDao providerDao,
            DocumentDao documentDao,
            CtlDocumentDao ctlDocumentDao,
            ClinicDAO clinicDao,
            EReferralRequestDao requestDao,
            EReferralCommunicationDao communicationDao,
            EReferralQuestionnaireResponseDao qrDao,
            SecurityInfoManager securityInfoManager,
            SmartAuditService auditService) {
        this.policy = Objects.requireNonNull(policy, "policy");
        this.demographicDao = demographicDao;
        this.providerDao = providerDao;
        this.documentDao = documentDao;
        this.ctlDocumentDao = ctlDocumentDao;
        this.clinicDao = clinicDao;
        this.directRequestDao = Objects.requireNonNull(requestDao, "requestDao");
        this.directCommunicationDao = communicationDao;
        this.directQrDao = qrDao;
        this.securityInfoManager = securityInfoManager;
        this.auditService = auditService;
    }

    /** Injects lazy provider for Ontario {@link EReferralRequestDao}. */
    @Autowired(required = false)
    public void setRequestDaoProvider(ObjectProvider<EReferralRequestDao> requestDaoProvider) {
        this.requestDaoProvider = requestDaoProvider;
    }

    /** Injects lazy provider for Ontario {@link EReferralCommunicationDao}. */
    @Autowired(required = false)
    public void setCommunicationDaoProvider(ObjectProvider<EReferralCommunicationDao> communicationDaoProvider) {
        this.communicationDaoProvider = communicationDaoProvider;
    }

    /** Injects lazy provider for Ontario {@link EReferralQuestionnaireResponseDao}. */
    @Autowired(required = false)
    public void setQrDaoProvider(ObjectProvider<EReferralQuestionnaireResponseDao> qrDaoProvider) {
        this.qrDaoProvider = qrDaoProvider;
    }

    /** Injects {@link PatientLabRoutingDao} for DOC-routed patient ownership checks. */
    @Autowired(required = false)
    public void setPatientLabRoutingDao(PatientLabRoutingDao patientLabRoutingDao) {
        this.patientLabRoutingDao = patientLabRoutingDao;
    }

    /** Injects {@link QueueDocumentLinkDao} for active inbox queue authorization on documents. */
    @Autowired(required = false)
    public void setQueueDocumentLinkDao(QueueDocumentLinkDao queueDocumentLinkDao) {
        this.queueDocumentLinkDao = queueDocumentLinkDao;
    }

    /** Injects {@link ProgramManager2} for {@code Document.restrictToProgram} domain checks. */
    @Autowired(required = false)
    public void setProgramManager2(ProgramManager2 programManager2) {
        this.programManager2 = programManager2;
    }

    /** Injects {@link CaseManagementManager} for CAISI program-domain enforcement when enabled. */
    @Autowired(required = false)
    public void setCaseManagementManager(CaseManagementManager caseManagementManager) {
        this.caseManagementManager = caseManagementManager;
    }

    /** Injects {@link DemographicMergedDao} for canonical merged-chart lockout/isolation checks. */
    @Autowired(required = false)
    public void setDemographicMergedDao(DemographicMergedDao demographicMergedDao) {
        this.demographicMergedDao = demographicMergedDao;
    }

    /** Injects {@link PlatformTransactionManager} so read-only queries close before audit writes open. */
    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transactionManager = transactionManager;
    }

    private EReferralRequestDao resolveRequestDao() {
        if (!policy.isOntario()) {
            return null;
        }
        return directRequestDao != null
                ? directRequestDao
                : (requestDaoProvider != null ? requestDaoProvider.getIfAvailable() : null);
    }

    private EReferralCommunicationDao resolveCommunicationDao() {
        if (!policy.isOntario()) {
            return null;
        }
        return directCommunicationDao != null
                ? directCommunicationDao
                : (communicationDaoProvider != null ? communicationDaoProvider.getIfAvailable() : null);
    }

    private EReferralQuestionnaireResponseDao resolveQrDao() {
        if (!policy.isOntario()) {
            return null;
        }
        return directQrDao != null
                ? directQrDao
                : (qrDaoProvider != null ? qrDaoProvider.getIfAvailable() : null);
    }

    public boolean supports(String resourceType) {
        return policy.supports(resourceType);
    }

    private record ReadOutcome(Resource resource, Integer auditedDemographicNo) {
    }

    private record DocumentOwnership(Set<Integer> liveOwners, Set<Integer> allOwners) {
    }

    /**
     * Reads a single FHIR R4 resource ({@code GET /fhir/r4/{ResourceType}/{id}}).
     *
     * <p>Deliberately non-{@code @Transactional}: DB reads execute in a short read-only transaction
     * and PHIPA audit rows persist strictly after that connection is released, preventing nested
     * {@code REQUIRES_NEW} JDBC pool exhaustion.</p>
     */
    public Resource readResource(
            SmartAuthorizationService.SmartPrincipal principal,
            String resourceType,
            String resourceId,
            String correlationId) {
        requireSupportedType(resourceType);
        String op = "FHIR_READ:" + resourceType;
        List<SmartAuditService.AuditEntry> pendingAudits = new ArrayList<>();
        try {
            ReadOutcome outcome = executeReadOnly(() -> {
                ScopeContext scopeCtx = evaluateScope(principal, resourceType, 'r', op, correlationId, pendingAudits);
                if (resourceId == null || resourceId.isBlank() || !resourceId.matches(ID_REGEX)) {
                    throw new SmartProtocolException(400, "invalid_request", "Invalid FHIR resource id");
                }
                return switch (resourceType) {
                    case "Patient" -> readPatient(principal, scopeCtx, resourceId, correlationId, pendingAudits);
                    case "Practitioner" -> new ReadOutcome(
                            readPractitioner(principal, scopeCtx, resourceId, correlationId, pendingAudits), null);
                    case "PractitionerRole" -> new ReadOutcome(
                            readPractitionerRole(principal, scopeCtx, resourceId, correlationId, pendingAudits), null);
                    case "ServiceRequest" ->
                            readServiceRequest(principal, scopeCtx, resourceId, correlationId, pendingAudits);
                    case "Task" -> readTask(principal, scopeCtx, resourceId, correlationId, pendingAudits);
                    case "Appointment" -> readAppointment(principal, scopeCtx, resourceId, correlationId, pendingAudits);
                    case "Communication" ->
                            readCommunication(principal, scopeCtx, resourceId, correlationId, pendingAudits);
                    case "Questionnaire" -> new ReadOutcome(readQuestionnaire(resourceId), null);
                    case "QuestionnaireResponse" ->
                            readQuestionnaireResponse(principal, scopeCtx, resourceId, correlationId, pendingAudits);
                    case "DocumentReference" ->
                            readDocumentReference(principal, scopeCtx, resourceId, correlationId, pendingAudits);
                    case "Organization" -> new ReadOutcome(readOrganization(resourceId), null);
                    case "Location" -> new ReadOutcome(readLocation(resourceId), null);
                    case "HealthcareService" -> new ReadOutcome(readHealthcareService(resourceId), null);
                    default -> throw new SmartProtocolException(404, ERR_NOT_FOUND, "Resource not found");
                };
            });
            queueAudit(pendingAudits, principal, outcome.auditedDemographicNo(), op, OUTCOME_SUCCESS, correlationId, null);
            return outcome.resource();
        } catch (SmartProtocolException ex) {
            if (pendingAudits.isEmpty() && ex.getHttpStatus() == 404) {
                Integer probedDemo = "Patient".equals(resourceType) ? parsePositiveIntOrNull(resourceId) : null;
                queueAudit(pendingAudits, principal, probedDemo, op, OUTCOME_NOT_FOUND, correlationId, "NOT_FOUND");
            }
            throw ex;
        } finally {
            flushAudits(pendingAudits);
        }
    }

    /**
     * Searches FHIR R4 resources ({@code GET /fhir/r4/{ResourceType}}).
     */
    public Bundle searchResources(
            SmartAuthorizationService.SmartPrincipal principal,
            String resourceType,
            Map<String, String> params,
            String fhirBaseUrl,
            String correlationId) {
        return searchResourcesInternal(principal, resourceType, params, fhirBaseUrl, correlationId, false);
    }

    /**
     * Searches FHIR R4 resources ({@code GET /fhir/r4/{ResourceType}} or
     * {@code POST /fhir/r4/{ResourceType}/_search}). When {@code postSearch} is {@code true},
     * form parameters are never echoed into {@code self} or {@code next} URLs so PHI never enters
     * URLs or access logs.
     */
    public Bundle searchResources(
            SmartAuthorizationService.SmartPrincipal principal,
            String resourceType,
            Map<String, String> params,
            String fhirBaseUrl,
            String correlationId,
            boolean postSearch) {
        return searchResourcesInternal(principal, resourceType, params, fhirBaseUrl, correlationId, postSearch);
    }

    private Bundle searchResourcesInternal(
            SmartAuthorizationService.SmartPrincipal principal,
            String resourceType,
            Map<String, String> params,
            String fhirBaseUrl,
            String correlationId,
            boolean postSearch) {
        requireSupportedType(resourceType);
        String op = "FHIR_SEARCH:" + resourceType;
        List<SmartAuditService.AuditEntry> pendingAudits = new ArrayList<>();
        try {
            return executeReadOnly(() -> {
                ScopeContext scopeCtx = evaluateScope(principal, resourceType, 's', op, correlationId, pendingAudits);
                String pageKey = params == null ? null : params.get(PARAM_PAGE);
                Map<String, String> sent = params == null ? Map.of()
                        : pageKey == null ? params : openPage(principal, resourceType, params);
                validateSupportedSearchParams(resourceType, sent);
                Map<String, String> safeParams = new TreeMap<>(sent);
                Map<String, String> criteria = readSupportedCriteria(resourceType, sent);
                String launchCriterion = sent.containsKey(DOCUMENT_CURSOR) ? null : limitToLaunchPatient(
                        principal, scopeCtx, resourceType, criteria, op, correlationId, pendingAudits);
                if (launchCriterion != null) {
                    safeParams.put(launchCriterion, criteria.get(launchCriterion));
                }
                DocumentCursor cursor = resolveDocumentCursor(principal, resourceType, safeParams);
                int count = cursor == null ? parseBoundedInt(safeParams.get("_count"), DEFAULT_COUNT, 1, MAX_COUNT)
                        : cursor.count();
                boolean providerDirectory = "Practitioner".equals(resourceType) || "PractitionerRole".equals(resourceType);
                boolean inMemoryPage = providerDirectory || TYPE_PATIENT.equals(resourceType);
                int offset = cursor == null ? parseSearchOffset(safeParams.get("_offset"), inMemoryPage)
                        : cursor.remainingOffset();

                String base = (fhirBaseUrl != null && !fhirBaseUrl.isBlank())
                        ? fhirBaseUrl : "https://carlos.local/fhir/r4";
                SearchPage searchPage = switch (resourceType) {
                    case "Patient" -> searchPatientsPage(
                            principal, scopeCtx, criteria, offset, count, op, correlationId, pendingAudits);
                    case "ServiceRequest", "Task", "Appointment", "Communication", "QuestionnaireResponse" ->
                            searchReferrals(principal, scopeCtx, resourceType, criteria, base,
                                    count, offset, op, correlationId, pendingAudits);
                    case "Questionnaire" -> slicePage(searchQuestionnaires(safeParams), offset, count, false);
                    case "DocumentReference" -> searchDocumentReferencesPage(
                            principal, scopeCtx, safeParams, cursor, offset, count, op, correlationId, pendingAudits);
                    case "Practitioner", "PractitionerRole" -> {
                        boolean roles = "PractitionerRole".equals(resourceType);
                        int before = pendingAudits.size();
                        List<Provider> providers = searchProviders(
                                principal, scopeCtx, safeParams, base, op, correlationId, roles, pendingAudits);
                        if (providers.isEmpty() && pendingAudits.size() > before) {
                            yield emptyDeniedPage();
                        }
                        yield providerPage(providers, roles, offset, count);
                    }
                    case "Organization" -> slicePage(searchOrganizations(safeParams), offset, count, false);
                    case "Location" -> slicePage(searchLocations(safeParams), offset, count, false);
                    case "HealthcareService" -> slicePage(searchHealthcareServices(safeParams), offset, count, false);
                    default -> new SearchPage(List.of(), 0, Set.of(), false);
                };

                int total = searchPage.total();
                List<Resource> page = searchPage.entries();
                int nextOffset = offset + page.size();

                Bundle bundle = new Bundle();
                bundle.setType(Bundle.BundleType.SEARCHSET);
                if (total >= 0) {
                    bundle.setTotal(total);
                }
                if (postSearch) {
                    // POST form fields can include HIN, DOB or name. Never echo them into links.
                    bundle.addLink().setRelation("self").setUrl(base + "/" + resourceType + "/_search");
                } else if (pageKey != null) {
                    bundle.addLink().setRelation("self").setUrl(buildPageLink(base, resourceType, pageKey));
                } else if (cursor != null) {
                    bundle.addLink().setRelation("self").setUrl(documentLink(base, safeParams.get(DOCUMENT_CURSOR)));
                } else {
                    bundle.addLink().setRelation("self")
                            .setUrl(buildSearchLink(base, resourceType, safeParams, count, offset));
                }
                if (searchPage.nextCursor() != null) {
                    bundle.addLink().setRelation("next").setUrl(documentLink(base, searchPage.nextCursor()));
                } else if (!page.isEmpty() && searchPage.hasMore()
                        && (inMemoryPage || nextOffset <= MAX_OFFSET)) {
                    if (postSearch || pageKey != null) {
                        Map<String, String> following = new TreeMap<>(sent);
                        following.put(PARAM_COUNT, String.valueOf(count));
                        following.put(PARAM_OFFSET, String.valueOf(nextOffset));
                        bundle.addLink().setRelation("next").setUrl(buildPageLink(
                                base, resourceType, searchPages.keep(principal, resourceType, following)));
                    } else {
                        bundle.addLink().setRelation("next")
                                .setUrl(buildSearchLink(base, resourceType, safeParams, count, nextOffset));
                    }
                }
                for (Integer denied : scopeCtx.withheld()) {
                    if (scopeCtx.patientScopedOnly() && !Objects.equals(denied, principal.demographicNo())) {
                        queueAudit(pendingAudits, principal, denied, op, OUTCOME_DENIED,
                                correlationId, "CROSS_PATIENT_ACCESS_DENIED");
                    } else {
                        recordTargetedReferralDenial(principal, denied, op, correlationId, pendingAudits);
                    }
                }
                Set<Integer> accessedPatients = new LinkedHashSet<>();
                for (Resource res : page) {
                    String fullUrl = base + "/" + res.fhirType() + "/" + res.getIdElement().getIdPart();
                    bundle.addEntry().setFullUrl(fullUrl).setResource(res)
                            .getSearch().setMode(Bundle.SearchEntryMode.MATCH);
                    Integer patientId = extractAccessedPatientId(res);
                    if (patientId != null && patientId > 0) {
                        accessedPatients.add(patientId);
                    }
                }
                if (accessedPatients.isEmpty() && (total > 0 || (total < 0 && !searchPage.matchedPatientIds().isEmpty()))
                        && searchPage.matchedPatientIds() != null) {
                    // Out-of-range _offset >= total still discloses matched patients.
                    accessedPatients.addAll(searchPage.matchedPatientIds());
                }

                if (accessedPatients.isEmpty()) {
                    if (!searchPage.denialAudited() && scopeCtx.withheld().isEmpty()) {
                        Integer fallbackDemo = cursor == null ? null : cursor.patient();
                        if (fallbackDemo == null && isPatientScopedResourceType(resourceType)) {
                            fallbackDemo = parsePatientRefIdOrNull(safeParams.get(PARAM_PATIENT));
                            if (fallbackDemo == null && scopeCtx.patientScopedOnly() && principal != null
                                    && principal.demographicNo() != null && principal.demographicNo() > 0) {
                                fallbackDemo = principal.demographicNo();
                            }
                        }
                        queueAudit(pendingAudits, principal, fallbackDemo, op, OUTCOME_SUCCESS, correlationId, null);
                    }
                } else {
                    for (Integer accessedDemo : accessedPatients) {
                        queueAudit(pendingAudits, principal, accessedDemo, op, OUTCOME_SUCCESS, correlationId, null);
                    }
                }
                if ((postSearch || pageKey != null) && !providerDirectory && !"DocumentReference".equals(resourceType)) {
                    bundle.addEntry().setResource(describeCriteria(criteria, launchCriterion, false))
                            .getSearch().setMode(Bundle.SearchEntryMode.OUTCOME);
                }
                return bundle;
            });
        } finally {
            flushAudits(pendingAudits);
        }
    }

    private String limitToLaunchPatient(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            String resourceType,
            Map<String, String> criteria,
            String op, String correlationId, List<SmartAuditService.AuditEntry> pendingAudits) {
        boolean ofPatients = TYPE_PATIENT.equals(resourceType);
        String patientCriterion = ofPatients ? PARAM_ID : PARAM_PATIENT;
        if (!SEARCH_PARAMETERS.get(resourceType).contains(patientCriterion)) {
            return null;
        }
        if (scopeCtx.patientScopedOnly()) {
            int boundPatient = requireBoundPatient(principal, op, correlationId, pendingAudits);
            if (criteria.containsKey(patientCriterion) || criteria.containsKey(PARAM_SUBJECT)) {
                return null;
            }
            criteria.put(patientCriterion, String.valueOf(boundPatient));
            return patientCriterion;
        }
        Set<String> ownTarget = ofPatients
                ? Set.of(PARAM_ID, PARAM_IDENTIFIER, PARAM_FAMILY, PARAM_GIVEN, PARAM_BIRTH_DATE)
                : Set.of(PARAM_ID, PARAM_PATIENT, PARAM_SUBJECT, PARAM_IDENTIFIER, PARAM_BASED_ON, PARAM_FOCUS);
        if (principal.demographicNo() == null || principal.demographicNo() <= 0
                || criteria.keySet().stream().anyMatch(ownTarget::contains)) {
            return null;
        }
        criteria.put(patientCriterion, String.valueOf(principal.demographicNo()));
        return patientCriterion;
    }

    private static void validateSupportedSearchParams(String resourceType, Map<String, String> params) {
        if (params == null || params.isEmpty()) {
            return;
        }
        Set<String> allowed = switch (resourceType) {
            case "Patient" -> PATIENT_SEARCH_PARAMS;
            case "DocumentReference" -> DOCUMENT_REFERENCE_SEARCH_PARAMS;
            case "ServiceRequest" -> SERVICE_REQUEST_SEARCH_PARAMS;
            case "Task" -> TASK_SEARCH_PARAMS;
            case "Appointment" -> APPOINTMENT_SEARCH_PARAMS;
            case "Communication" -> COMMUNICATION_SEARCH_PARAMS;
            case "Questionnaire" -> QUESTIONNAIRE_SEARCH_PARAMS;
            case "QuestionnaireResponse" -> QUESTIONNAIRE_RESPONSE_SEARCH_PARAMS;
            case "Practitioner" -> PRACTITIONER_SEARCH_PARAMS;
            case "PractitionerRole" -> PRACTITIONER_ROLE_SEARCH_PARAMS;
            case "Organization", "Location", "HealthcareService" -> SINGLETON_DIRECTORY_SEARCH_PARAMS;
            default -> Set.of();
        };
        if (!allowed.containsAll(params.keySet())) {
            throw new SmartProtocolException(400, "invalid_request", "Unsupported search parameter");
        }
    }

    private <T> T executeReadOnly(Supplier<T> action) {
        if (transactionManager == null) {
            return action.get();
        }
        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        txTemplate.setReadOnly(true);
        return txTemplate.execute(status -> action.get());
    }

    private record SearchPage(
            List<Resource> entries,
            int total,
            Set<Integer> matchedPatientIds,
            boolean denialAudited,
            String nextCursor,
            boolean hasMore) {
        private SearchPage(List<Resource> entries, int total, Set<Integer> matchedPatientIds, boolean denialAudited) {
            this(entries, total, matchedPatientIds, denialAudited, null, false);
        }

        private SearchPage(
                List<Resource> entries, int total, Set<Integer> matchedPatientIds, boolean denialAudited,
                String nextCursor) {
            this(entries, total, matchedPatientIds, denialAudited, nextCursor, nextCursor != null);
        }
    }

    private static SearchPage emptyDeniedPage() {
        return new SearchPage(List.of(), 0, Set.of(), true);
    }

    private static SearchPage slicePage(List<Resource> matches, int offset, int count, boolean truncated) {
        int collected = matches.size();
        Set<Integer> matchedPatients = new LinkedHashSet<>();
        for (Resource res : matches) {
            Integer patientId = extractAccessedPatientId(res);
            if (patientId != null && patientId > 0) {
                matchedPatients.add(patientId);
            }
        }
        int fromIdx = Math.min(offset, collected);
        int toIdx = Math.min(fromIdx + count, collected);
        int reportedTotal = truncated ? -1 : collected;
        boolean hasMore = toIdx < collected;
        return new SearchPage(matches.subList(fromIdx, toIdx), reportedTotal, matchedPatients, false, null, hasMore);
    }

    private static String buildSearchLink(
            String base, String resourceType, Map<String, String> params, int count, int offset) {
        StringBuilder url = new StringBuilder(base).append('/').append(resourceType).append('?');
        Map<String, String> sorted = new TreeMap<>();
        if (params != null) {
            for (Map.Entry<String, String> entry : params.entrySet()) {
                String key = entry.getKey();
                String val = entry.getValue();
                if (key == null || key.isBlank() || val == null || val.isBlank()
                        || "_count".equals(key) || "_offset".equals(key)) {
                    continue;
                }
                sorted.put(key, val);
            }
        }
        for (Map.Entry<String, String> entry : sorted.entrySet()) {
            url.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8))
                    .append('=')
                    .append(URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8))
                    .append('&');
        }
        url.append("_count=").append(count).append("&_offset=").append(offset);
        return url.toString();
    }

    private ReadOutcome readPatient(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            String id,
            String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        int demoNo = parsePositiveInt(id);
        if (demoNo <= 0) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "Patient not found");
        }
        String op = "FHIR_READ:Patient";
        if (scopeCtx.patientScopedOnly()) {
            int boundDemo = requireBoundPatient(principal, op, correlationId, pendingAudits);
            if (!Objects.equals(boundDemo, demoNo)) {
                queueAudit(pendingAudits, principal, demoNo, op, OUTCOME_DENIED, correlationId,
                        "CROSS_PATIENT_ACCESS_DENIED");
                throw new SmartProtocolException(
                        403, ERR_ACCESS_DENIED, "Patient-scoped token cannot read another patient");
            }
        }
        Demographic demo = authorizedChart(principal, demoNo);
        if (demo == null) {
            queueAudit(pendingAudits, principal, demoNo, op, OUTCOME_DENIED, correlationId, "CHART_ACCESS_DENIED");
            // Uniform 404 eliminates 403-vs-404 #3903 lockout, CAISI, and existence oracles on patient IDs.
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "Patient not found");
        }
        return new ReadOutcome(ClinicalResourceMapper.toFhirPatient(demo), demoNo);
    }

    private Resource readPractitioner(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            String id,
            String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        if (id == null || id.startsWith("-")) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "Practitioner not found");
        }
        Provider provider = providerDao != null ? providerDao.getProvider(id) : null;
        if (provider == null || !isPractitionerAllowed(
                principal, scopeCtx, provider, "FHIR_READ:Practitioner", correlationId, pendingAudits)) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "Practitioner not found");
        }
        return ClinicalResourceMapper.toFhirPractitioner(provider, policy.isOntario());
    }

    private Resource readPractitionerRole(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            String id,
            String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        String provNo = id.startsWith("pr-") ? id.substring(3) : id;
        if (provNo.isBlank() || provNo.startsWith("-")) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "PractitionerRole not found");
        }
        Provider provider = providerDao != null ? providerDao.getProvider(provNo) : null;
        if (provider == null || !isPractitionerAllowed(
                principal, scopeCtx, provider, "FHIR_READ:PractitionerRole", correlationId, pendingAudits)) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "PractitionerRole not found");
        }
        return ClinicalResourceMapper.toFhirPractitionerRole(provider);
    }

    private ReadOutcome readServiceRequest(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            String id,
            String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        EReferralRequestDao reqDao = resolveRequestDao();
        if (reqDao == null) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "ServiceRequest not found");
        }
        EReferralRequest req = reqDao.findByFhirServiceRequestId(id)
                .orElseThrow(() -> new SmartProtocolException(404, ERR_NOT_FOUND, "ServiceRequest not found"));
        authorizeOpaqueIdReferralRead(
                principal, scopeCtx, req.getDemographicNo(), "ServiceRequest", correlationId, pendingAudits);
        if (req.isRevoked()) {
            queueAudit(pendingAudits, principal, req.getDemographicNo(), "FHIR_READ:ServiceRequest",
                    OUTCOME_GONE, correlationId, "REVOKED_GONE");
            throw new SmartProtocolException(410, ERR_GONE, "ServiceRequest was revoked and PHI erased");
        }
        return new ReadOutcome(FhirR4RestResourceMapper.toFhirServiceRequest(req), req.getDemographicNo());
    }

    private ReadOutcome readTask(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            String id,
            String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        EReferralRequestDao reqDao = resolveRequestDao();
        if (reqDao == null) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "Task not found");
        }
        String srId = id.startsWith("task-") ? id.substring("task-".length()) : id;
        EReferralRequest req = reqDao.findByFhirServiceRequestId(srId)
                .orElseThrow(() -> new SmartProtocolException(404, ERR_NOT_FOUND, "Task not found"));
        authorizeOpaqueIdReferralRead(
                principal, scopeCtx, req.getDemographicNo(), "Task", correlationId, pendingAudits);
        if (req.isRevoked()) {
            queueAudit(pendingAudits, principal, req.getDemographicNo(), "FHIR_READ:Task",
                    OUTCOME_GONE, correlationId, "REVOKED_GONE");
            throw new SmartProtocolException(410, ERR_GONE, "Task refers to a revoked ServiceRequest");
        }
        return new ReadOutcome(FhirR4RestResourceMapper.toFhirTask(req), req.getDemographicNo());
    }

    private ReadOutcome readAppointment(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            String id,
            String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        EReferralRequestDao reqDao = resolveRequestDao();
        if (reqDao == null) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "Appointment not found");
        }
        EReferralRequest req = findReferralOfAppointment(id)
                .orElseThrow(() -> new SmartProtocolException(404, ERR_NOT_FOUND, "Appointment not found"));
        authorizeOpaqueIdReferralRead(
                principal, scopeCtx, req.getDemographicNo(), "Appointment", correlationId, pendingAudits);
        if (req.isRevoked()) {
            queueAudit(pendingAudits, principal, req.getDemographicNo(), "FHIR_READ:Appointment",
                    OUTCOME_GONE, correlationId, "REVOKED_GONE");
            throw new SmartProtocolException(410, ERR_GONE, "Appointment refers to a revoked ServiceRequest");
        }
        Appointment appointment = appointmentsOf(req)
                .filter(candidate -> id.equals(candidate.getIdElement().getIdPart())).findFirst()
                .orElseThrow(() -> new SmartProtocolException(404, ERR_NOT_FOUND, "Appointment not found"));
        return new ReadOutcome(appointment, req.getDemographicNo());
    }

    private ReadOutcome readCommunication(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            String id,
            String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        EReferralCommunicationDao commDao = resolveCommunicationDao();
        EReferralRequestDao reqDao = resolveRequestDao();
        if (commDao == null || reqDao == null) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "Communication not found");
        }
        EReferralCommunication comm = commDao.findByFhirCommunicationId(id)
                .orElseThrow(() -> new SmartProtocolException(404, ERR_NOT_FOUND, "Communication not found"));
        EReferralRequest parent = reqDao.find(comm.getEreferralRequestId());
        if (parent == null) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "Communication not found");
        }
        authorizeOpaqueIdReferralRead(
                principal, scopeCtx, parent.getDemographicNo(), "Communication", correlationId, pendingAudits);
        if (parent.isRevoked() || comm.isPayloadRedacted()) {
            queueAudit(pendingAudits, principal, parent.getDemographicNo(), "FHIR_READ:Communication",
                    OUTCOME_GONE, correlationId, "REVOKED_GONE");
            throw new SmartProtocolException(410, ERR_GONE, "Communication was redacted on revocation");
        }
        return new ReadOutcome(FhirR4RestResourceMapper.toFhirCommunication(comm, parent), parent.getDemographicNo());
    }

    private Resource readQuestionnaire(String id) {
        if (DEFAULT_QUESTIONNAIRE_ID.equals(id)) {
            return FhirR4RestResourceMapper.toFhirQuestionnaire(
                    DEFAULT_QUESTIONNAIRE_ID, DEFAULT_QUESTIONNAIRE_URL, "Ontario eReferral Intake Questionnaire");
        }
        throw new SmartProtocolException(404, ERR_NOT_FOUND, "Questionnaire not found");
    }

    private ReadOutcome readQuestionnaireResponse(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            String id,
            String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        EReferralQuestionnaireResponseDao resolvedQrDao = resolveQrDao();
        EReferralRequestDao reqDao = resolveRequestDao();
        if (resolvedQrDao == null || reqDao == null) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "QuestionnaireResponse not found");
        }
        EReferralQuestionnaireResponse row = resolvedQrDao.findByFhirQrId(id)
                .orElseThrow(() -> new SmartProtocolException(404, ERR_NOT_FOUND, "QuestionnaireResponse not found"));
        EReferralRequest parent = reqDao.find(row.getEreferralRequestId());
        if (parent == null) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "QuestionnaireResponse not found");
        }
        authorizeOpaqueIdReferralRead(
                principal, scopeCtx, parent.getDemographicNo(), "QuestionnaireResponse", correlationId, pendingAudits);
        if (parent.isRevoked() || row.getResponseJson() == null) {
            queueAudit(pendingAudits, principal, parent.getDemographicNo(), "FHIR_READ:QuestionnaireResponse",
                    OUTCOME_GONE, correlationId, "REVOKED_GONE");
            throw new SmartProtocolException(410, ERR_GONE, "QuestionnaireResponse erased on revocation");
        }
        return new ReadOutcome(
                FhirR4RestResourceMapper.toFhirQuestionnaireResponse(row, parent), parent.getDemographicNo());
    }

    private ReadOutcome readDocumentReference(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            String id,
            String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        int docNo = parsePositiveInt(id);
        if (docNo <= 0 || documentDao == null || ctlDocumentDao == null) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "DocumentReference not found");
        }
        Document doc = documentDao.getDocument(String.valueOf(docNo));
        if (isDocumentDeleted(doc)) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "DocumentReference not found");
        }
        DocumentOwnership ownership = resolveDocumentOwnership(docNo);
        if (ownership.liveOwners().size() != 1) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "DocumentReference not found");
        }
        Integer owningDemo = ownership.liveOwners().iterator().next();
        var access = new DocumentAccess(principal, scopeCtx);
        String denialReason = access.denialReason(doc, ownership.allOwners(),
                () -> queueDocumentLinkDao.getQueueFromDocument(docNo));
        if (denialReason != null) {
            queueAudit(pendingAudits, principal, owningDemo, "FHIR_READ:DocumentReference",
                    OUTCOME_DENIED, correlationId, denialReason);
            // Uniform 404 eliminates cross-patient / lockout / RBAC existence oracles on sequential doc IDs.
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "DocumentReference not found");
        }
        return new ReadOutcome(ClinicalResourceMapper.toFhirDocumentReference(doc, owningDemo), owningDemo);
    }

    private Resource readOrganization(String id) {
        if (!ClinicalResourceMapper.LOCAL_ORGANIZATION_ID.equals(id)) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "Organization not found");
        }
        Clinic clinic = clinicDao != null ? clinicDao.getClinic() : null;
        return ClinicalResourceMapper.toFhirOrganization(clinic);
    }

    private Resource readLocation(String id) {
        if (!ClinicalResourceMapper.LOCAL_LOCATION_ID.equals(id)) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "Location not found");
        }
        Clinic clinic = clinicDao != null ? clinicDao.getClinic() : null;
        return ClinicalResourceMapper.toFhirLocation(clinic);
    }

    private Resource readHealthcareService(String id) {
        if (!FhirR4RestResourceMapper.LOCAL_HEALTHCARE_SERVICE_ID.equals(id)) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "HealthcareService not found");
        }
        Clinic clinic = clinicDao != null ? clinicDao.getClinic() : null;
        return FhirR4RestResourceMapper.toFhirHealthcareService(clinic);
    }

    private static boolean isDocumentDeleted(Document doc) {
        return doc == null || Character.toUpperCase(doc.getStatus()) == 'D';
    }

    /**
     * Resolves both live and historical ({@code status = 'D'}) patient ownership links across
     * {@code ctl_document} and {@code patientLabRouting(DOC)}, failing closed if either link DAO
     * is unavailable so multi-patient or soft-deleted locked-chart links can never be bypassed.
     */
    private DocumentOwnership resolveDocumentOwnership(int docNo) {
        if (ctlDocumentDao == null || patientLabRoutingDao == null) {
            return new DocumentOwnership(Set.of(), Set.of());
        }
        return documentOwnership(ctlDocumentDao.findByDocumentNoAndModule(docNo, "demographic"),
                patientLabRoutingDao.findByLabNoAndLabType(docNo, "DOC"));
    }

    private static DocumentOwnership documentOwnership(List<CtlDocument> links, List<PatientLabRouting> routes) {
        Set<Integer> liveOwners = new LinkedHashSet<>();
        Set<Integer> allOwners = new LinkedHashSet<>();
        if (links != null) {
            for (CtlDocument link : links) {
                if (link == null || link.getId() == null) {
                    continue;
                }
                Integer modId = link.getId().getModuleId();
                if (modId == null || modId <= 0) {
                    continue;
                }
                allOwners.add(modId);
                String status = link.getStatus();
                if (status == null || !"D".equalsIgnoreCase(status.trim())) {
                    liveOwners.add(modId);
                }
            }
        }
        if (routes != null) {
            for (PatientLabRouting route : routes) {
                if (route != null && route.getDemographicNo() != null && route.getDemographicNo() > 0) {
                    liveOwners.add(route.getDemographicNo());
                    allOwners.add(route.getDemographicNo());
                }
            }
        }
        return new DocumentOwnership(liveOwners, allOwners);
    }

    /**
     * Shares the stored-document checks between reads and searches. Access decisions live only
     * for this read transaction. Each cursor request starts with a fresh clinician and chart check.
     */
    private final class DocumentAccess {
        private final SmartAuthorizationService.SmartPrincipal principal;
        private final ScopeContext scope;
        private final LoggedInInfo clinician;
        private final Map<Integer, String> ownerDenials = new HashMap<>();
        private final Map<Integer, Boolean> queueAccess = new HashMap<>();
        private Set<Long> programIds;
        private boolean globalRead;

        private DocumentAccess(SmartAuthorizationService.SmartPrincipal principal, ScopeContext scope) {
            this.principal = principal;
            this.scope = scope;
            this.clinician = buildSyntheticLoggedInInfo(principal);
        }

        private String globalDenial() {
            if (securityInfoManager == null || clinician == null) {
                return "CLINICIAN_CONTEXT_MISSING";
            }
            if (!globalRead) {
                globalRead = securityInfoManager.hasPrivilege(clinician, SmartPrivileges.EDOC, "r", (String) null);
            }
            return globalRead ? null : "EDOC_PRIVILEGE_DENIED";
        }

        private String ownerDenial(Integer patient) {
            // A null value records a successful chart and per-patient document check.
            if (!ownerDenials.containsKey(patient)) {
                String denial = null;
                if (authorizedChart(principal, patient) == null) {
                    denial = "CHART_ACCESS_DENIED";
                } else if (!securityInfoManager.hasPrivilege(
                        clinician, SmartPrivileges.EDOC, "r", patient.toString())) {
                    denial = "EDOC_PATIENT_PRIVILEGE_DENIED";
                }
                ownerDenials.put(patient, denial);
            }
            return ownerDenials.get(patient);
        }

        private String denialReason(
                Document doc, Set<Integer> linkedPatients, Supplier<List<QueueDocumentLink>> queues) {
            if (linkedPatients == null || linkedPatients.isEmpty()) {
                return "DOCUMENT_UNLINKED";
            }
            if (scope.patientScopedOnly()) {
                Integer boundDemo = principal != null ? principal.demographicNo() : null;
                if (boundDemo == null || boundDemo <= 0) {
                    return "PATIENT_CONTEXT_MISSING";
                }
                if (linkedPatients.size() != 1 || !linkedPatients.contains(boundDemo)) {
                    return "CROSS_PATIENT_ACCESS_DENIED";
                }
            }
            String denial = globalDenial();
            if (denial != null) {
                return denial;
            }
            for (Integer owner : linkedPatients) {
                denial = ownerDenial(owner);
                if (denial != null) {
                    return denial;
                }
            }
            if (!programAuthorized(doc)) {
                return "DOCUMENT_PROGRAM_DENIED";
            }
            if (queueDocumentLinkDao == null || doc.getDocumentNo() == null || doc.getDocumentNo() <= 0
                    || !queueAuthorized(queues.get())) {
                return "DOCUMENT_QUEUE_DENIED";
            }
            return null;
        }

        private boolean programAuthorized(Document doc) {
            Integer programId = doc.getProgramId();
            if (!Boolean.TRUE.equals(doc.isRestrictToProgram()) || programId == null || programId == -1) {
                return true;
            }
            if (programManager2 == null || principal.providerNo() == null || principal.providerNo().isBlank()) {
                return false;
            }
            if (programIds == null) {
                List<ProgramProvider> domain = programManager2.getProgramDomain(clinician, principal.providerNo());
                programIds = domain == null ? Set.of() : domain.stream()
                        .filter(Objects::nonNull).map(ProgramProvider::getProgramId)
                        .filter(Objects::nonNull).collect(Collectors.toSet());
            }
            return programIds.contains(programId.longValue());
        }

        private boolean queueAuthorized(List<QueueDocumentLink> queues) {
            if (queues == null || queues.isEmpty()) {
                return true;
            }
            boolean hasActiveQueue = false;
            for (QueueDocumentLink link : queues) {
                if (link == null || !"A".equals(link.getStatus())) {
                    continue;
                }
                hasActiveQueue = true;
                int id = link.getQueueId();
                if (id == Queue.DEFAULT_QUEUE_ID || queueAccess.computeIfAbsent(id, queueId ->
                        securityInfoManager.hasPrivilege(clinician, "_queue." + queueId, SecurityInfoManager.READ,
                                (String) null))) {
                    return true;
                }
            }
            return !hasActiveQueue;
        }
    }


    private SearchPage searchPatientsPage(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            Map<String, String> params,
            int offset,
            int count,
            String op,
            String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        if (demographicDao == null || demographicMergedDao == null) {
            return new SearchPage(List.of(), 0, Set.of(), false);
        }
        List<String> ids = alternativesOf(params, PARAM_ID);
        List<IdentifierToken> identifiers = identifiers(params.get(PARAM_IDENTIFIER));
        Set<Integer> requested = null;
        if (ids != null) {
            requested = new LinkedHashSet<>();
            for (String id : ids) {
                Integer number = parsePositiveIntOrNull(id);
                if (number != null && id.equals(number.toString())) {
                    requested.add(number);
                }
            }
        }
        LoggedInInfo clinician = buildSyntheticLoggedInInfo(principal);
        if (scopeCtx.patientScopedOnly()) {
            Integer bound = requireBoundPatient(principal, op, correlationId, pendingAudits);
            if (requested != null && !requested.contains(bound)) {
                for (Integer patient : requested) {
                    queueAudit(pendingAudits, principal, patient, op, OUTCOME_DENIED, correlationId,
                            "CROSS_PATIENT_ACCESS_DENIED");
                }
                return emptyDeniedPage();
            }
            requested = Set.of(bound);
        } else if (securityInfoManager == null || clinician == null
                || !securityInfoManager.hasPrivilege(clinician, SmartPrivileges.DEMOGRAPHIC, "r", (String) null)) {
            queueAudit(pendingAudits, principal, null, op, OUTCOME_DENIED, correlationId, "CHART_ACCESS_DENIED");
            throw new SmartProtocolException(403, ERR_ACCESS_DENIED, "Clinician lacks demographic read privilege");
        }

        List<String> families = Objects.requireNonNullElse(alternativesOf(params, PARAM_FAMILY), List.of());
        List<String> given = Objects.requireNonNullElse(alternativesOf(params, PARAM_GIVEN), List.of());
        // DemographicIdentitySearch binds escaped literal prefixes, including '%' and '_'.
        String date = params.get(PARAM_BIRTH_DATE);
        boolean identifierLookup = !identifiers.isEmpty();
        boolean boundedBySystem = identifiers.stream().anyMatch(token -> token.healthCardValue() == null);
        if (boundedBySystem && requested == null && families.isEmpty()) {
            throw new SmartProtocolException(400, ERR_INVALID_REQUEST,
                    "A system-only patient identifier requires family or _id");
        }

        List<Demographic> candidates = new ArrayList<>();
        boolean truncated = false;
        boolean targeted = requested != null;
        if (requested != null) {
            for (Integer id : requested) {
                Demographic chart = authorizedChart(principal, id);
                if (chart == null || !id.equals(chart.getDemographicNo())) {
                    queueAudit(pendingAudits, principal, id, op, OUTCOME_DENIED, correlationId, "CHART_ACCESS_DENIED");
                    continue;
                }
                candidates.add(chart);
            }
        } else if (identifierLookup && !boundedBySystem) {
            Set<Integer> seen = new LinkedHashSet<>();
            for (IdentifierToken token : identifiers) {
                for (Demographic patient : demographicDao.searchByNormalizedHealthCard(token.healthCardValue())) {
                    if (patient != null && patient.getDemographicNo() != null && seen.add(patient.getDemographicNo())) {
                        candidates.add(patient);
                    }
                }
            }
        } else if (!families.isEmpty() || !given.isEmpty() || date != null) {
            DemographicIdentitySearch search = new DemographicIdentitySearch(null, families, given,
                    date == null ? List.of() : FhirR4SearchValues.birthDates(date));
            List<Integer> numbers = demographicDao.findNumbersByIdentity(search);
            for (int start = 0; start < numbers.size(); start += SCAN_BATCH_SIZE) {
                List<Integer> batch = numbers.subList(start, Math.min(start + SCAN_BATCH_SIZE, numbers.size()));
                Map<Integer, Demographic> charts = new HashMap<>();
                for (Demographic chart : demographicDao.getDemographics(batch)) {
                    charts.put(chart.getDemographicNo(), chart);
                }
                // Keep the DAO's identity ordering across batches and subsequent permission filtering.
                batch.stream().map(charts::get).filter(Objects::nonNull).forEach(candidates::add);
            }
        } else if (principal.demographicNo() != null && principal.demographicNo() > 0) {
            Demographic chart = authorizedChart(principal, principal.demographicNo());
            if (chart != null) {
                candidates.add(chart);
                targeted = true;
            }
        }

        candidates.removeIf(patient -> patient.getDemographicNo() == null || patient.getDemographicNo() <= 0
                || identifierLookup && identifiers.stream().noneMatch(token ->
                        matchesPatientIdentifierSystem(patient, token.system(), token.healthCardValue())
                        && matchesPatientFilters(patient, token.healthCardValue(), null, null, null))
                || !families.isEmpty() && families.stream().noneMatch(value ->
                        matchesPatientFilters(patient, null, normalize(value), null, null))
                || !given.isEmpty() && given.stream().noneMatch(value ->
                        matchesPatientFilters(patient, null, null, normalize(value), null))
                || date != null && FhirR4SearchValues.alternatives(date).stream().noneMatch(value ->
                        matchesBirthDate(patient, value.replaceFirst("^eq", ""))));
        List<Resource> page = new ArrayList<>();
        Set<Integer> matchedPatients = new LinkedHashSet<>();
        Set<Integer> deniedTargetedPatients = new LinkedHashSet<>();
        int total = 0;
        for (int start = 0; start < candidates.size(); start += SCAN_BATCH_SIZE) {
            List<Demographic> batch = candidates.subList(start, Math.min(start + SCAN_BATCH_SIZE, candidates.size()));
            // Bound and explicit-ID searches already checked their single chart before filtering.
            Set<Integer> readable = targeted ? batch.stream().map(Demographic::getDemographicNo).collect(Collectors.toSet())
                    : readablePatientIds(clinician, batch);
            for (Demographic demo : batch) {
                Integer id = demo.getDemographicNo();
                if (!readable.contains(id)) {
                    if (identifierLookup) {
                        deniedTargetedPatients.add(id);
                    }
                    continue;
                }
                matchedPatients.add(id);
                if (total >= offset && page.size() < count) {
                    page.add(ClinicalResourceMapper.toFhirPatient(demo));
                }
                total++;
            }
        }
        if (total == 0 && targeted && pendingAudits.stream().anyMatch(entry ->
                OUTCOME_DENIED.equals(entry.outcome()))) {
            return emptyDeniedPage();
        }
        if (!deniedTargetedPatients.isEmpty()) {
            for (Integer deniedDemo : deniedTargetedPatients) {
                queueAudit(pendingAudits, principal, deniedDemo, op, OUTCOME_DENIED, correlationId,
                        "CHART_ACCESS_DENIED");
            }
            if (total == 0) {
                return emptyDeniedPage();
            }
        }
        return new SearchPage(page, truncated ? -1 : total, matchedPatients, false, null,
                offset + page.size() < total);
    }

    /** Load merge links and privilege rows once per batch while applying the chart rules to each patient. */
    private Set<Integer> readablePatientIds(LoggedInInfo clinician, List<Demographic> batch) {
        List<Integer> ids = batch.stream()
                .filter(d -> !SmartPrivileges.hasMergedStatus(d))
                .map(Demographic::getDemographicNo)
                .toList();
        if (ids.isEmpty()) {
            return Set.of();
        }
        Set<Integer> current = new LinkedHashSet<>(ids);
        demographicMergedDao.findCurrentByDemographicNos(ids)
                .forEach(link -> current.remove(link.getDemographicNo()));
        if (current.isEmpty()) {
            return Set.of();
        }
        List<String> objects = new ArrayList<>();
        objects.add(SmartPrivileges.DEMOGRAPHIC);
        for (Integer id : current) {
            objects.add(SmartPrivileges.DEMOGRAPHIC + "$" + id);
            objects.add("_eChart$" + id);
        }
        SecurityInfoManager.PrivilegeSnapshot access = securityInfoManager.readOnlySnapshot(clinician, objects);
        Set<Integer> readable = new LinkedHashSet<>();
        for (Integer id : current) {
            if (access.hasPrivilege(SmartPrivileges.DEMOGRAPHIC, "r", id.toString())
                    && access.isAllowedAccessToPatientRecord(id)
                    && SmartPrivileges.isInProgramDomain(caseManagementManager, clinician.getLoggedInProviderNo(), id)) {
                readable.add(id);
            }
        }
        return readable;
    }

    private static boolean matchesPatientIdentifierSystem(Demographic demo, String system, String filterHin) {
        if (system == null && filterHin == null) {
            return true;
        }
        String hin = demo.getHin() == null ? "" : demo.getHin().replaceAll("[^0-9A-Za-z]", "");
        if (hin.isEmpty()) {
            return false;
        }
        var mappedSystem = CanadianIdentifierSystems.forHealthCardType(demo.getHcType());
        if (system == null) {
            return true;
        }
        if (mappedSystem.isEmpty()) {
            // A leading pipe matches only an identifier without a system.
            return system.isEmpty();
        }
        return system.equals(mappedSystem.get());
    }

    private static List<IdentifierToken> identifiers(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        List<IdentifierToken> identifiers = new ArrayList<>();
        int comma;
        do {
            comma = ParameterUtil.nonEscapedIndexOf(raw, ',');
            String next = comma < 0 ? raw : raw.substring(0, comma);
            if (next.isBlank() || identifiers.size() == MAX_ALTERNATIVES) {
                throw new SmartProtocolException(400, ERR_INVALID_REQUEST, "Invalid patient identifier list");
            }
            IdentifierToken token = IdentifierToken.parse(next);
            identifiers.add(token);
            raw = raw.substring(comma + 1);
        } while (comma >= 0);
        return identifiers;
    }



    private static boolean matchesPatientFilters(
            Demographic demo,
            String filterHin,
            String filterFamily,
            String filterGiven,
            String filterBirthdate) {
        if (filterHin != null && (demo.getHin() == null
                || !demo.getHin().replaceAll("[^0-9A-Za-z]", "").equalsIgnoreCase(filterHin))) {
            return false;
        }
        if (filterFamily != null && (demo.getLastName() == null
                || !demo.getLastName().toLowerCase(Locale.ROOT).startsWith(filterFamily))) {
            return false;
        }
        if (filterGiven != null && (demo.getFirstName() == null
                || !demo.getFirstName().toLowerCase(Locale.ROOT).startsWith(filterGiven))) {
            return false;
        }
        return filterBirthdate == null || matchesBirthDate(demo, filterBirthdate);
    }

    private record FoundRecord(Integer demographicNo, Resource resource) {
    }

    private Map<String, String> openPage(
            SmartAuthorizationService.SmartPrincipal principal, String resourceType, Map<String, String> params) {
        if (!readSupportedCriteria(resourceType, params).isEmpty()) {
            throw new SmartProtocolException(400, ERR_INVALID_REQUEST, "The link to a page takes no search parameter");
        }
        return searchPages.find(principal, resourceType, params.get(PARAM_PAGE))
                .orElseThrow(() -> new SmartProtocolException(410, ERR_GONE,
                        "The link to this page is no longer valid. Repeat the search"));
    }

    private static String buildPageLink(String base, String resourceType, String pageKey) {
        return base + "/" + resourceType + "?" + PARAM_PAGE + "=" + URLEncoder.encode(pageKey, StandardCharsets.UTF_8);
    }

    private static OperationOutcome describeCriteria(
            Map<String, String> criteria, String launchPatientCriterion, boolean ignoredSome) {
        StringBuilder text = new StringBuilder("Criteria used: ")
                .append(criteria.isEmpty() ? "none" : String.join(", ", criteria.keySet())).append('.');
        if (launchPatientCriterion != null) {
            text.append(" The search was limited to the patient of the launch: ")
                    .append(launchPatientCriterion).append('=')
                    .append(criteria.get(launchPatientCriterion)).append('.');
        }
        if (ignoredSome) {
            text.append(" Other parameters were ignored.");
        }
        OperationOutcome outcome = new OperationOutcome();
        outcome.addIssue()
                .setSeverity(OperationOutcome.IssueSeverity.INFORMATION)
                .setCode(OperationOutcome.IssueType.INFORMATIONAL)
                .setDiagnostics(text.toString());
        return outcome;
    }

    private static Map<String, String> readSupportedCriteria(String resourceType, Map<String, String> sent) {
        Set<String> supported = SEARCH_PARAMETERS.get(resourceType);
        Map<String, String> criteria = new TreeMap<>();
        for (Map.Entry<String, String> entry : sent.entrySet()) {
            String name = entry.getKey();
            if (name == null || entry.getValue() == null || entry.getValue().isBlank()) {
                continue;
            }
            String plainName = name.split("[:.]", 2)[0];
            if (!supported.contains(plainName)) {
                continue;
            }
            if (!plainName.equals(name)) {
                throw new SmartProtocolException(400, ERR_INVALID_REQUEST,
                        "No modifier or chain is supported on search parameter " + plainName);
            }
            criteria.put(name, entry.getValue().trim());
        }
        for (String name : criteria.keySet()) {
            if (!TYPE_PATIENT.equals(resourceType) || !PARAM_IDENTIFIER.equals(name)) {
                requireReadableValues(name, criteria.get(name));
            }
        }
        return criteria;
    }

    private static void requireReadableValues(String name, String value) {
        // In a token such as "system|" only the system is given, which is no value to compare.
        int values = TOKEN_PARAMETERS.contains(name)
                ? FhirR4SearchValues.tokens(value).size() : FhirR4SearchValues.alternatives(value).size();
        if (values == 0) {
            throw new SmartProtocolException(400, ERR_INVALID_REQUEST, "Search parameter " + name + " has no value");
        }
        if (values > MAX_ALTERNATIVES) {
            throw new SmartProtocolException(400, ERR_INVALID_REQUEST,
                    "Search parameter " + name + " has more than " + MAX_ALTERNATIVES + " values");
        }
        if (PARAM_ID.equals(name)
                && !FhirR4SearchValues.alternatives(value).stream().allMatch(FhirR4RestService::isResourceId)) {
            throw new SmartProtocolException(400, ERR_INVALID_REQUEST, "Search parameter _id takes resource ids only");
        }
        if (PARAM_BIRTH_DATE.equals(name)) {
            try {
                FhirR4SearchValues.birthDates(value);
            } catch (DateTimeException notADate) {
                throw new SmartProtocolException(400, ERR_INVALID_REQUEST,
                        "Search parameter birthdate takes a year, a month or a day, without a prefix such as ge");
            }
        }
    }

    private static List<String> alternativesOf(Map<String, String> criteria, String name) {
        String value = criteria.get(name);
        return value == null ? null : FhirR4SearchValues.alternatives(value);
    }

    private static List<String> referencedIds(Map<String, String> criteria, String name) {
        List<String> references = alternativesOf(criteria, name);
        return references == null ? null : references.stream()
                .map(reference -> reference.substring(reference.lastIndexOf('/') + 1)).distinct().toList();
    }

    private static Set<String> codesOf(Map<String, String> criteria, String name, String system) {
        String value = criteria.get(name);
        return value == null ? null : FhirR4SearchValues.codes(value, system);
    }

    private static Set<Integer> readNamedPatients(Map<String, String> criteria, String base) {
        Set<Integer> patients = new LinkedHashSet<>();
        for (String name : List.of(PARAM_PATIENT, PARAM_SUBJECT)) {
            if (criteria.containsKey(name)) {
                patients.add(readPatientReference(name, criteria.get(name), base));
            }
        }
        return patients;
    }

    private static int readPatientReference(String name, String value, String base) {
        String ownPatients = base + "/" + TYPE_PATIENT + "/";
        String id = value;
        if (value.startsWith(ownPatients)) {
            id = value.substring(ownPatients.length());
        } else if (value.startsWith(TYPE_PATIENT + "/")) {
            id = value.substring(TYPE_PATIENT.length() + 1);
        }
        int demographicNo = parsePositiveInt(id);
        if (demographicNo <= 0) {
            throw new SmartProtocolException(400, ERR_INVALID_REQUEST,
                    "Search parameter " + name + " must be the id or the reference of one Patient on this server");
        }
        return demographicNo;
    }

    private static boolean isResourceId(String raw) {
        return raw != null && raw.matches("^[A-Za-z0-9._-]{1,128}$");
    }

    private Optional<EReferralRequest> findReferralOfAppointment(String appointmentId) {
        Matcher id = APPOINTMENT_ID.matcher(appointmentId);
        return id.matches() ? Optional.ofNullable(resolveRequestDao().find(Long.valueOf(id.group(1)))) : Optional.empty();
    }

    private List<EReferralRequest> eachAllowedOnce(
            SmartAuthorizationService.SmartPrincipal principal, ScopeContext scopeCtx, Stream<EReferralRequest> named) {
        Map<Long, EReferralRequest> byId = new LinkedHashMap<>();
        named.filter(Objects::nonNull).forEach(referral -> byId.putIfAbsent(referral.getId(), referral));
        return byId.values().stream()
                .filter(referral -> isNamedPatientAllowed(principal, scopeCtx, referral.getDemographicNo())).toList();
    }

    private static Stream<Appointment> appointmentsOf(EReferralRequest req) {
        return req.isRevoked() ? Stream.empty() : EReferralAppointments.read(req.getAppointmentsJson()).stream()
                .map(stored -> FhirR4RestResourceMapper.toFhirAppointment(stored, req));
    }

    private boolean isNamedPatientAllowed(
            SmartAuthorizationService.SmartPrincipal principal, ScopeContext scopeCtx, Integer demographicNo) {
        boolean allowed = isPatientAllowed(principal, scopeCtx, demographicNo);
        if (!allowed && demographicNo != null) {
            scopeCtx.withheld().add(demographicNo);
        }
        return allowed;
    }

    private static Function<EReferralRequest, FoundRecord> ofPatient(Function<EReferralRequest, Resource> mapper) {
        return req -> new FoundRecord(req.getDemographicNo(), mapper.apply(req));
    }

    private static Set<String> storedWorkflows(Set<String> codes) {
        Set<String> workflows = new LinkedHashSet<>();
        if (codes.contains(EReferralEventCode.TASK_CODE_EREFERRAL)) {
            workflows.add(EReferralRequest.WORKFLOW_EREFERRAL);
        }
        if (codes.contains(EReferralEventCode.TASK_CODE_ECONSULT)) {
            workflows.add(EReferralRequest.WORKFLOW_ECONSULT);
        }
        return workflows;
    }

    private Stream<EReferralRequest> findNamedReferrals(
            List<String> serviceRequestIds,
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx) {
        // The database compares ids without regard to case; FHIR ids are case-sensitive.
        return serviceRequestIds.stream()
                .flatMap(id -> resolveRequestDao().findByFhirServiceRequestId(id).stream()
                        .filter(req -> id.equals(req.getFhirServiceRequestId())))
                .filter(req -> !req.isRevoked())
                .filter(req -> isNamedPatientAllowed(principal, scopeCtx, req.getDemographicNo()));
    }


    private boolean isPatientAllowed(
            SmartAuthorizationService.SmartPrincipal principal, ScopeContext scopeCtx, Integer demographicNo) {
        return isUserEReferralReadAuthorized(principal, scopeCtx, demographicNo);
    }

    private SearchPage searchReferrals(
            SmartAuthorizationService.SmartPrincipal principal, ScopeContext scopeCtx, String type,
            Map<String, String> criteria, String base, int count, int offset, String op,
            String correlationId, List<SmartAuditService.AuditEntry> pendingAudits) {
        enforceGlobalEReferralSearchPrivilege(principal, op, correlationId, pendingAudits);
        if (resolveRequestDao() == null) {
            return new SearchPage(List.of(), 0, Set.of(), false);
        }
        Set<Integer> patients = readNamedPatients(criteria, base);
        if (patients.size() > 1) {
            if (scopeCtx.patientScopedOnly()) {
                throw new SmartProtocolException(403, ERR_ACCESS_DENIED, "Conflicting patient references");
            }
            return new SearchPage(List.of(), 0, Set.of(), false);
        }
        boolean named = criteria.containsKey(PARAM_ID) || criteria.containsKey(PARAM_IDENTIFIER)
                || criteria.containsKey(PARAM_FOCUS) || criteria.containsKey(PARAM_BASED_ON);
        Integer target = resolveSearchPatientFilter(principal, scopeCtx,
                patients.isEmpty() ? null : patients.iterator().next().toString(), !named, op, correlationId, pendingAudits);
        if (target != null && !authorizeTargetPatientEReferralSearch(principal, target, op, correlationId, pendingAudits)) {
            return emptyDeniedPage();
        }
        for (String name : List.of(PARAM_FOCUS, PARAM_BASED_ON)) {
            List<String> refs = alternativesOf(criteria, name);
            if (refs != null) {
                List<String> local = refs.stream()
                        .map(ref -> localReferenceId(ref, "ServiceRequest", base))
                        .filter(Objects::nonNull).toList();
                if (local.isEmpty()) {
                    return new SearchPage(List.of(), 0, Set.of(), false);
                }
                criteria.put(name, String.join(",", local));
            }
        }
        if (criteria.containsKey(PARAM_IDENTIFIER)) {
            for (IdentifierToken token : identifiers(criteria.get(PARAM_IDENTIFIER))) {
                token.referralValue(target != null);
            }
        }
        ReferralPage matches = switch (type) {
            case "ServiceRequest" -> searchServiceRequestsPage(principal, scopeCtx, target, criteria, count, offset);
            case "Task" -> searchTasksPage(principal, scopeCtx, target, criteria, count, offset);
            case "Appointment" -> slicePage(searchAppointments(principal, scopeCtx, target, criteria), offset, count);
            case "Communication" -> slicePage(searchCommunications(principal, scopeCtx, target, criteria), offset, count);
            case "QuestionnaireResponse" ->
                    slicePage(searchQuestionnaireResponses(principal, scopeCtx, target, criteria), offset, count);
            default -> throw new SmartProtocolException(400, ERR_INVALID_REQUEST, "Unsupported resource type");
        };
        return new SearchPage(matches.entries().stream().map(FoundRecord::resource).toList(),
                matches.total(), matches.entries().stream().map(FoundRecord::demographicNo)
                        .collect(Collectors.toCollection(LinkedHashSet::new)), false, null,
                offset + matches.entries().size() < matches.total());
    }

    private record ReferralPage(List<FoundRecord> entries, int total) {
    }

    private static ReferralPage slicePage(List<FoundRecord> matches, int offset, int count) {
        int total = matches.size();
        int fromIdx = Math.min(offset, total);
        int toIdx = Math.min(fromIdx + count, total);
        return new ReferralPage(matches.subList(fromIdx, toIdx), total);
    }

    private ReferralPage searchServiceRequestsPage(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            Integer targetDemo,
            Map<String, String> params,
            int count,
            int offset) {
        Set<String> statuses =
                codesOf(params, PARAM_STATUS, ServiceRequest.ServiceRequestStatus.ACTIVE.getSystem());
        String identifiers = params.get(PARAM_IDENTIFIER);
        EReferralRequestCriteria wanted = new EReferralRequestCriteria(
                targetDemo,
                statuses == null ? null : FhirR4ReferralStatuses.storedForServiceRequest(statuses, false),
                statuses == null ? null : FhirR4ReferralStatuses.storedForServiceRequest(statuses, true),
                null,
                null,
                // The identifier of a referral has no system, so what a caller sends as one is not compared.
                identifiers == null ? null : FhirR4SearchValues.tokens(identifiers).stream()
                        .map(FhirR4SearchValues.Token::value).collect(Collectors.toUnmodifiableSet()));
        List<String> ids = alternativesOf(params, PARAM_ID);
        if (ids != null) {
            return slicePage(findNamedReferrals(ids, principal, scopeCtx)
                    .filter(wanted::matches)
                    .map(ofPatient(FhirR4RestResourceMapper::toFhirServiceRequest)).toList(),
                    offset, count);
        }
        return searchActiveReferralsPage(
                principal, scopeCtx, wanted, count, offset, ofPatient(FhirR4RestResourceMapper::toFhirServiceRequest));
    }

    private ReferralPage searchTasksPage(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            Integer targetDemo,
            Map<String, String> params,
            int count,
            int offset) {
        Set<String> statuses = codesOf(params, PARAM_STATUS, Task.TaskStatus.REQUESTED.getSystem());
        Set<String> codes = codesOf(params, PARAM_CODE, EReferralEventCode.TASK_CODE_SYSTEM);
        EReferralRequestCriteria wanted = new EReferralRequestCriteria(
                targetDemo,
                null,
                null,
                statuses == null ? null : FhirR4ReferralStatuses.storedForTask(statuses),
                codes == null ? null : storedWorkflows(codes),
                null);
        List<String> focusIds = referencedIds(params, PARAM_FOCUS);
        List<String> ids = alternativesOf(params, PARAM_ID);
        if (focusIds != null || ids != null) {
            // The id of a Task is the id of its referral behind a prefix, so both name one referral.
            List<String> referralIds = focusIds != null ? focusIds
                    : ids.stream().map(id -> id.replaceFirst("^task-", "")).distinct().toList();
            return slicePage(findNamedReferrals(referralIds, principal, scopeCtx)
                    .filter(req -> ids == null || ids.contains("task-" + req.getFhirServiceRequestId()))
                    .filter(wanted::matches)
                    .map(ofPatient(FhirR4RestResourceMapper::toFhirTask)).toList(),
                    offset, count);
        }
        return searchActiveReferralsPage(
                principal, scopeCtx, wanted, count, offset, ofPatient(FhirR4RestResourceMapper::toFhirTask));
    }

    private ReferralPage searchActiveReferralsPage(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            EReferralRequestCriteria wanted,
            int count,
            int offset,
            Function<EReferralRequest, FoundRecord> mapper) {
        if (wanted.demographicNo() != null) {
            if (!isPatientAllowed(principal, scopeCtx, wanted.demographicNo())) {
                return new ReferralPage(List.of(), 0);
            }
            return directSqlActiveReferralsPage(wanted, count, offset, mapper);
        }

        // Bounded batch scan for user-scoped queries without patient filter: avoids unbounded
        // maxResults=0 while computing exact authorized totals without leaking denied-patient counts.
        List<EReferralRequest> authorized = new ArrayList<>();
        int scanned = 0;
        while (scanned < MAX_UNSCOPED_SCAN) {
            List<EReferralRequest> batch = resolveRequestDao().searchActive(wanted, scanned, SCAN_BATCH_SIZE);
            if (batch == null || batch.isEmpty()) {
                break;
            }
            for (EReferralRequest req : batch) {
                if (req != null && !req.isRevoked()
                        && (wanted.identifiers() == null ? isPatientAllowed(principal, scopeCtx, req.getDemographicNo())
                            : isNamedPatientAllowed(principal, scopeCtx, req.getDemographicNo()))) {
                    authorized.add(req);
                }
            }
            if (batch.size() < SCAN_BATCH_SIZE) {
                break;
            }
            scanned += batch.size();
        }
        // Only the rows of this page are turned into resources, because that reads their stored message.
        int from = Math.min(offset, authorized.size());
        int to = Math.min(from + count, authorized.size());
        return new ReferralPage(authorized.subList(from, to).stream().map(mapper).toList(), authorized.size());
    }

    private ReferralPage directSqlActiveReferralsPage(
            EReferralRequestCriteria wanted,
            int count,
            int offset,
            Function<EReferralRequest, FoundRecord> mapper) {
        long totalLong = resolveRequestDao().countActive(wanted);
        int total = (int) Math.min(Integer.MAX_VALUE, Math.max(0L, totalLong));
        if (total == 0 || offset >= total) {
            return new ReferralPage(List.of(), total);
        }
        List<EReferralRequest> rows = resolveRequestDao().searchActive(wanted, offset, count);
        List<FoundRecord> out = new ArrayList<>();
        if (rows != null) {
            for (EReferralRequest req : rows) {
                if (req != null && !req.isRevoked()) {
                    out.add(mapper.apply(req));
                }
            }
        }
        return new ReferralPage(out, total);
    }

    private List<FoundRecord> searchAppointments(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            Integer targetDemo,
            Map<String, String> params) {
        List<String> ids = alternativesOf(params, PARAM_ID);
        List<String> basedOn = referencedIds(params, PARAM_BASED_ON);
        List<EReferralRequest> referrals = new ArrayList<>();
        if (basedOn != null) {
            referrals.addAll(findNamedReferrals(basedOn, principal, scopeCtx).toList());
        } else if (ids != null) {
            referrals.addAll(eachAllowedOnce(principal, scopeCtx,
                    ids.stream().map(this::findReferralOfAppointment).flatMap(Optional::stream)));
        } else {
            List<EReferralRequest> batch;
            do {
                batch = resolveRequestDao().searchActive(
                        EReferralRequestCriteria.ofPatient(targetDemo), referrals.size(), SCAN_BATCH_SIZE);
                referrals.addAll(batch);
            } while (batch.size() == SCAN_BATCH_SIZE && referrals.size() < MAX_UNSCOPED_SCAN);
        }
        Set<String> statuses = codesOf(params, PARAM_STATUS, Appointment.AppointmentStatus.BOOKED.getSystem());
        return referrals.stream()
                .filter(req -> req.getAppointmentsJson() != null)
                .filter(req -> targetDemo == null || targetDemo.equals(req.getDemographicNo()))
                .filter(req -> isPatientAllowed(principal, scopeCtx, req.getDemographicNo()))
                .flatMap(req -> appointmentsOf(req)
                        .filter(appt -> ids == null || ids.contains(appt.getIdElement().getIdPart()))
                        .filter(appt -> statuses == null || statuses.contains(appt.getStatus().toCode()))
                        .map(appt -> new FoundRecord(req.getDemographicNo(), appt)))
                .toList();
    }

    private List<FoundRecord> searchCommunications(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            Integer targetDemo,
            Map<String, String> params) {
        var communicationDao = resolveCommunicationDao();
        if (communicationDao == null) {
            return List.of();
        }
        List<String> ids = alternativesOf(params, PARAM_ID);
        List<String> basedOn = referencedIds(params, PARAM_BASED_ON);
        List<EReferralRequest> parents;
        if (basedOn != null) {
            parents = findNamedReferrals(basedOn, principal, scopeCtx).toList();
        } else if (ids != null) {
            parents = eachAllowedOnce(principal, scopeCtx,
                    ids.stream().map(communicationDao::findByFhirCommunicationId).flatMap(Optional::stream)
                            .map(comm -> resolveRequestDao().find(comm.getEreferralRequestId())));
        } else if (targetDemo != null) {
            parents = resolveRequestDao().searchActive(
                    EReferralRequestCriteria.ofPatient(targetDemo), 0, MAX_REFERRALS_PER_SEARCH);
        } else {
            parents = List.of();
        }

        List<FoundRecord> out = new ArrayList<>();
        if (parents != null) {
            for (EReferralRequest parent : parents) {
                if (parent.isRevoked()
                        || (targetDemo != null && !Objects.equals(targetDemo, parent.getDemographicNo()))
                        || !isPatientAllowed(principal, scopeCtx, parent.getDemographicNo())) {
                    continue;
                }
                for (EReferralCommunication comm : communicationDao.findByEReferralRequestId(parent.getId())) {
                    if (!comm.isPayloadRedacted() && (ids == null || ids.contains(comm.getFhirCommunicationId()))) {
                        out.add(new FoundRecord(parent.getDemographicNo(),
                                FhirR4RestResourceMapper.toFhirCommunication(comm, parent)));
                    }
                }
            }
        }
        return out;
    }

    private List<FoundRecord> searchQuestionnaireResponses(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            Integer targetDemo,
            Map<String, String> params) {
        var qrDao = resolveQrDao();
        if (qrDao == null) {
            return List.of();
        }
        List<String> ids = alternativesOf(params, PARAM_ID);
        List<EReferralRequest> parents;
        if (ids != null) {
            parents = eachAllowedOnce(principal, scopeCtx,
                    ids.stream().map(qrDao::findByFhirQrId).flatMap(Optional::stream)
                            .map(row -> resolveRequestDao().find(row.getEreferralRequestId())));
        } else if (targetDemo != null) {
            parents = resolveRequestDao().searchActive(
                    EReferralRequestCriteria.ofPatient(targetDemo), 0, MAX_REFERRALS_PER_SEARCH);
        } else {
            parents = List.of();
        }
        List<String> questionnaires = alternativesOf(params, "questionnaire");
        Set<String> statuses =
                codesOf(params, PARAM_STATUS, QuestionnaireResponse.QuestionnaireResponseStatus.COMPLETED.getSystem());

        List<FoundRecord> out = new ArrayList<>();
        if (parents != null) {
            for (EReferralRequest parent : parents) {
                if (parent.isRevoked()
                        || (targetDemo != null && !Objects.equals(targetDemo, parent.getDemographicNo()))
                        || !isPatientAllowed(principal, scopeCtx, parent.getDemographicNo())) {
                    continue;
                }
                for (EReferralQuestionnaireResponse row : qrDao.findByEReferralRequestId(parent.getId())) {
                    if (row.getResponseJson() == null || (ids != null && !ids.contains(row.getFhirQrId()))) {
                        continue;
                    }
                    QuestionnaireResponse response =
                            FhirR4RestResourceMapper.toFhirQuestionnaireResponse(row, parent);
                    if (questionnaires != null && (!response.hasQuestionnaire()
                            || !questionnaires.contains(response.getQuestionnaire()))) {
                        continue;
                    }
                    if (statuses == null
                            || (response.hasStatus() && statuses.contains(response.getStatus().toCode()))) {
                        out.add(new FoundRecord(parent.getDemographicNo(), response));
                    }
                }
            }
        }
        return out;
    }

    private static String documentLink(String base, String cursor) {
        return base + "/DocumentReference?" + DOCUMENT_CURSOR + "=" + cursor;
    }

    private DocumentCursor resolveDocumentCursor(SmartAuthorizationService.SmartPrincipal principal,
            String resourceType, Map<String, String> params) {
        if (!params.containsKey(DOCUMENT_CURSOR)) {
            return null;
        }
        String handle = params.get(DOCUMENT_CURSOR);
        DocumentCursor cursor = handle == null ? null : documentCursors.getIfPresent(handle);
        if (cursor == null || !"DocumentReference".equals(resourceType) || params.size() != 1
                || !cursor.principal().equals(principal)) {
            throw new SmartProtocolException(400, "invalid_request", "Invalid or expired document cursor");
        }
        return cursor;
    }

    private SearchPage documentContinuation(List<Resource> entries, DocumentCursor cursor) {
        String handle = UUID.randomUUID().toString();
        documentCursors.put(handle, cursor);
        return new SearchPage(entries, -1, Set.of(cursor.patient()), false, handle);
    }

    private SearchPage searchDocumentsById(
            SmartAuthorizationService.SmartPrincipal principal, ScopeContext scopeCtx, List<String> ids,
            Integer patient, int offset, int count, String op, String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        List<Resource> documents = new ArrayList<>();
        Set<Integer> patients = new LinkedHashSet<>();
        Set<Integer> denied = new LinkedHashSet<>();
        DocumentAccess access = new DocumentAccess(principal, scopeCtx);
        for (String id : new LinkedHashSet<>(ids)) {
            Integer number = parsePositiveIntOrNull(id);
            if (number == null || !id.equals(number.toString()) || documentDao == null) {
                continue;
            }
            Document doc = documentDao.getDocument(id);
            if (isDocumentDeleted(doc)) {
                continue;
            }
            DocumentOwnership owners = resolveDocumentOwnership(number);
            if (owners.liveOwners().size() != 1) {
                continue;
            }
            Integer owner = owners.liveOwners().iterator().next();
            if (patient != null && !patient.equals(owner)) {
                continue;
            }
            String denial = access.denialReason(doc, owners.allOwners(),
                    () -> queueDocumentLinkDao.getQueueFromDocument(number));
            if (denial != null) {
                if (denied.add(owner)) {
                    queueAudit(pendingAudits, principal, owner, op, OUTCOME_DENIED, correlationId, denial);
                }
                continue;
            }
            documents.add(ClinicalResourceMapper.toFhirDocumentReference(doc, owner));
            patients.add(owner);
        }
        int start = Math.min(offset, documents.size());
        int end = Math.min(start + count, documents.size());
        return new SearchPage(documents.subList(start, end), documents.size(), patients,
                !denied.isEmpty(), null, end < documents.size());
    }

    private SearchPage searchDocumentReferencesPage(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            Map<String, String> params,
            DocumentCursor cursor,
            int offset,
            int count,
            String op,
            String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        String patient = cursor == null ? params.get(PARAM_PATIENT) : String.valueOf(cursor.patient());
        List<String> ids = alternativesOf(params, PARAM_ID);
        Integer targetDemo = resolveSearchPatientFilter(
                principal, scopeCtx, patient, ids == null, op, correlationId, pendingAudits);
        var access = new DocumentAccess(principal, scopeCtx);
        if (access.globalDenial() != null) {
            queueAudit(pendingAudits, principal, null, op, OUTCOME_DENIED, correlationId, "EDOC_PRIVILEGE_DENIED");
            throw new SmartProtocolException(403, ERR_ACCESS_DENIED, "Clinician lacks document read privilege");
        }
        if (ids != null) {
            return searchDocumentsById(principal, scopeCtx, ids, targetDemo, offset, count, op,
                    correlationId, pendingAudits);
        }
        if (targetDemo == null || targetDemo <= 0) {
            return new SearchPage(List.of(), 0, Set.of(), false);
        }
        // Per-patient lockout / CAISI / per-patient _edoc denials return an empty 200 Bundle while
        // auditing DENIED server-side, eliminating 403-vs-200 patient existence and lockout oracles.
        String denial = access.ownerDenial(targetDemo);
        if (denial != null) {
            queueAudit(pendingAudits, principal, targetDemo, op, OUTCOME_DENIED, correlationId, denial);
            return emptyDeniedPage();
        }
        if (documentDao == null || ctlDocumentDao == null
                || patientLabRoutingDao == null || queueDocumentLinkDao == null) {
            return new SearchPage(List.of(), 0, Set.of(), false);
        }
        List<Resource> out = new ArrayList<>();
        Integer beforeDocNo = cursor == null ? null : cursor.beforeDocument();
        int matches = 0;
        int scanned = 0;
        int lastReturned = 0;
        // Cap per-request scan strictly and batch-load ownership/queue metadata once per 200-doc chunk.
        int budget = Math.min(MAX_UNSCOPED_SCAN + offset, MAX_DOCUMENT_SCAN_PER_REQUEST);
        while (scanned < budget) {
            List<Document> batch = documentDao.findActiveByDemographicId(targetDemo, beforeDocNo, SCAN_BATCH_SIZE);
            if (batch == null || batch.isEmpty()) {
                break;
            }
            List<Document> candidates = new ArrayList<>(batch.size());
            List<Integer> candidateDocNos = new ArrayList<>(batch.size());
            Integer lowestDocNo = null;
            for (Document doc : batch) {
                if (doc == null || doc.getDocumentNo() == null || doc.getDocumentNo() <= 0
                        || (beforeDocNo != null && doc.getDocumentNo() >= beforeDocNo)) {
                    continue;
                }
                int docNo = doc.getDocumentNo();
                lowestDocNo = lowestDocNo == null ? docNo : Math.min(lowestDocNo, docNo);
                if (isDocumentDeleted(doc)) {
                    continue;
                }
                candidates.add(doc);
                candidateDocNos.add(docNo);
            }
            if (!candidateDocNos.isEmpty()) {
                // The candidate query filters deleted links, but authorization also checks historical owners.
                Map<Integer, List<CtlDocument>> ctlByDoc = groupCtlLinks(
                        ctlDocumentDao.findDemographicLinksByDocumentNos(candidateDocNos));
                Map<Integer, List<PatientLabRouting>> routesByDoc = groupLabRoutes(
                        patientLabRoutingDao.findDocRoutesByDocumentNos(candidateDocNos));
                Map<Integer, List<QueueDocumentLink>> queuesByDoc = groupQueueLinks(
                        queueDocumentLinkDao.findQueueLinksByDocumentIds(candidateDocNos));

                for (Document doc : candidates) {
                    int docNo = doc.getDocumentNo();
                    DocumentOwnership ownership = documentOwnership(ctlByDoc.get(docNo), routesByDoc.get(docNo));
                    if (ownership.liveOwners().size() != 1 || !ownership.liveOwners().contains(targetDemo)
                            || access.denialReason(doc, ownership.allOwners(), () -> queuesByDoc.get(docNo)) != null) {
                        continue;
                    }
                    if (++matches <= offset) {
                        continue;
                    }
                    if (out.size() == count) {
                        // The extra match belongs on the next page, even within a partially read batch.
                        return documentContinuation(
                                out, new DocumentCursor(principal, targetDemo, lastReturned, 0, count));
                    }
                    out.add(ClinicalResourceMapper.toFhirDocumentReference(doc, targetDemo));
                    lastReturned = docNo;
                }
            }
            if (batch.size() < SCAN_BATCH_SIZE || lowestDocNo == null) {
                break;
            }
            scanned += batch.size();
            beforeDocNo = lowestDocNo;
            if (scanned >= budget) {
                return documentContinuation(out, new DocumentCursor(
                        principal, targetDemo, lowestDocNo, Math.max(0, offset - matches), count));
            }
        }
        // A cursor omits earlier results, so it cannot tell us the exact search total.
        int total = cursor == null ? matches : -1;
        return new SearchPage(out, total, matches > 0 ? Set.of(targetDemo) : Set.of(), false);
    }

    private static Map<Integer, List<CtlDocument>> groupCtlLinks(List<CtlDocument> links) {
        if (links == null || links.isEmpty()) {
            return Map.of();
        }
        Map<Integer, List<CtlDocument>> byDoc = new HashMap<>();
        for (CtlDocument link : links) {
            if (link == null || link.getId() == null || link.getId().getDocumentNo() == null) {
                continue;
            }
            byDoc.computeIfAbsent(link.getId().getDocumentNo(), ignored -> new ArrayList<>()).add(link);
        }
        return byDoc;
    }

    private static Map<Integer, List<PatientLabRouting>> groupLabRoutes(List<PatientLabRouting> routes) {
        if (routes == null || routes.isEmpty()) {
            return Map.of();
        }
        Map<Integer, List<PatientLabRouting>> byDoc = new HashMap<>();
        for (PatientLabRouting route : routes) {
            if (route == null || route.getLabNo() <= 0) {
                continue;
            }
            byDoc.computeIfAbsent(route.getLabNo(), ignored -> new ArrayList<>()).add(route);
        }
        return byDoc;
    }

    private static Map<Integer, List<QueueDocumentLink>> groupQueueLinks(List<QueueDocumentLink> links) {
        if (links == null || links.isEmpty()) {
            return Map.of();
        }
        Map<Integer, List<QueueDocumentLink>> byDoc = new HashMap<>();
        for (QueueDocumentLink link : links) {
            if (link == null || link.getDocId() <= 0) {
                continue;
            }
            byDoc.computeIfAbsent(link.getDocId(), ignored -> new ArrayList<>()).add(link);
        }
        return byDoc;
    }

    private void recordTargetedReferralDenial(
            SmartAuthorizationService.SmartPrincipal principal,
            Integer demographicNo,
            String op,
            String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        String reason = authorizedChart(principal, demographicNo) == null
                ? "CHART_ACCESS_DENIED"
                : "EREFERRAL_PRIVILEGE_DENIED";
        queueAudit(pendingAudits, principal, demographicNo, op, OUTCOME_DENIED, correlationId, reason);
    }



    /** A bare ID or relative reference is local. Absolute references must name this FHIR base. */
    private static String localReferenceId(String reference, String type, String fhirBaseUrl) {
        String raw = reference.trim();
        int slash = raw.lastIndexOf('/');
        String id = raw.substring(slash + 1);
        if (!id.matches(ID_REGEX)) {
            return null;
        }
        String relative = type + "/" + id;
        if (slash < 0 || raw.equals(relative)) {
            return id;
        }
        String absolute = fhirBaseUrl + (fhirBaseUrl.endsWith("/") ? "" : "/") + relative;
        return SmartOriginValidator.sameHttpsResource(absolute, raw) ? id : null;
    }

    private List<Resource> searchQuestionnaires(Map<String, String> params) {
        String filterUrl = params.get("url");
        String filterId = params.get(PARAM_ID);
        Map<String, Resource> byId = new LinkedHashMap<>();
        if ((filterId == null || filterId.isBlank() || DEFAULT_QUESTIONNAIRE_ID.equals(filterId.trim()))
                && (filterUrl == null || filterUrl.isBlank() || DEFAULT_QUESTIONNAIRE_URL.equals(filterUrl.trim()))) {
            byId.put(DEFAULT_QUESTIONNAIRE_ID, FhirR4RestResourceMapper.toFhirQuestionnaire(
                    DEFAULT_QUESTIONNAIRE_ID, DEFAULT_QUESTIONNAIRE_URL, "Ontario eReferral Intake Questionnaire"));
        }
        return new ArrayList<>(byId.values());
    }

    private List<Resource> searchOrganizations(Map<String, String> params) {
        List<String> ids = alternativesOf(params, PARAM_ID);
        if (ids != null && !ids.contains(ClinicalResourceMapper.LOCAL_ORGANIZATION_ID)) {
            return List.of();
        }
        Clinic clinic = clinicDao != null ? clinicDao.getClinic() : null;
        return List.of(ClinicalResourceMapper.toFhirOrganization(clinic));
    }

    private List<Resource> searchLocations(Map<String, String> params) {
        List<String> ids = alternativesOf(params, PARAM_ID);
        if (ids != null && !ids.contains(ClinicalResourceMapper.LOCAL_LOCATION_ID)) {
            return List.of();
        }
        Clinic clinic = clinicDao != null ? clinicDao.getClinic() : null;
        return List.of(ClinicalResourceMapper.toFhirLocation(clinic));
    }

    private List<Resource> searchHealthcareServices(Map<String, String> params) {
        List<String> ids = alternativesOf(params, PARAM_ID);
        if (ids != null && !ids.contains(FhirR4RestResourceMapper.LOCAL_HEALTHCARE_SERVICE_ID)) {
            return List.of();
        }
        Clinic clinic = clinicDao != null ? clinicDao.getClinic() : null;
        return List.of(FhirR4RestResourceMapper.toFhirHealthcareService(clinic));
    }

    private List<Provider> searchProviders(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            Map<String, String> params,
            String fhirBaseUrl,
            String op,
            String correlationId,
            boolean roles,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        if (providerDao == null) {
            return List.of();
        }
        List<String> ids = alternativesOf(params, PARAM_ID);
        List<String> practitioners = roles ? alternativesOf(params, "practitioner") : null;
        if (ids == null && practitioners == null) {
            return activeDirectory(principal, scopeCtx, op, correlationId, pendingAudits);
        }
        Set<String> selected = new LinkedHashSet<>();
        if (ids != null) {
            for (String id : ids) {
                if (!roles || id.startsWith("pr-")) {
                    selected.add(roles ? id.substring(3) : id);
                }
            }
        }
        if (practitioners != null) {
            Set<String> named = practitioners.stream()
                    .map(value -> localReferenceId(value, "Practitioner", fhirBaseUrl))
                    .filter(Objects::nonNull).collect(Collectors.toCollection(LinkedHashSet::new));
            if (ids == null) {
                selected.addAll(named);
            } else {
                selected.retainAll(named);
            }
        }
        return selected.stream().filter(FhirR4RestService::isClinicalProviderId)
                .map(providerDao::getProvider).filter(Objects::nonNull)
                .filter(provider -> isPractitionerAllowed(principal, scopeCtx, provider, op, correlationId, pendingAudits))
                .toList();
    }

    private SearchPage providerPage(List<Provider> providers, boolean roles, int offset, int count) {
        int start = Math.min(offset, providers.size());
        List<Resource> entries = new ArrayList<>();
        int end = start + Math.min(count, providers.size() - start);
        for (Provider provider : providers.subList(start, end)) {
            entries.add(roles ? ClinicalResourceMapper.toFhirPractitionerRole(provider)
                    : ClinicalResourceMapper.toFhirPractitioner(provider, policy.isOntario()));
        }
        return new SearchPage(entries, providers.size(), Set.of(), false, null, end < providers.size());
    }

    private static boolean isClinicalProviderId(String id) {
        return id != null && !id.startsWith("-") && id.matches(ID_REGEX);
    }

    // Restrict candidates before computing the total or applying page offsets.
    private List<Provider> activeDirectory(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            String op,
            String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        if (scopeCtx.patientScopedOnly()) {
            int patientId = requireBoundPatient(principal, op, correlationId, pendingAudits);
            Demographic patient = authorizedChart(principal, patientId);
            if (patient == null) {
                queueAudit(pendingAudits, principal, patientId, op, OUTCOME_DENIED, correlationId, "CHART_ACCESS_DENIED");
                return List.of();
            }
            Set<String> ids = new LinkedHashSet<>();
            ids.add(principal.providerNo());
            ids.add(patient.getProviderNo());
            return ids.stream().filter(FhirR4RestService::isClinicalProviderId)
                    .map(providerDao::getProvider)
                    .filter(ClinicalResourceMapper::isProviderActive)
                    .toList();
        }
        LoggedInInfo staff = buildSyntheticLoggedInInfo(principal);
        if (staff == null || securityInfoManager == null
                || !securityInfoManager.hasPrivilege(staff, SmartPrivileges.DEMOGRAPHIC, "r", (String) null)) {
            queueAudit(pendingAudits, principal, null, op, OUTCOME_DENIED, correlationId, "PRACTITIONER_ACCESS_DENIED");
            return List.of();
        }
        return providerDao.getActiveProviders(true).stream()
                .filter(provider -> isClinicalProviderId(provider.getProviderNo()))
                .sorted(Comparator.comparing(Provider::getProviderNo))
                .toList();
    }

    private record ScopeContext(boolean patientAllowed, boolean userAllowed, Set<Integer> withheld) {
        boolean patientScopedOnly() {
            return patientAllowed && !userAllowed;
        }
    }

    private ScopeContext evaluateScope(
            SmartAuthorizationService.SmartPrincipal principal,
            String resourceType,
            char permission,
            String op,
            String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        if (principal == null || principal.grantedScopes() == null || principal.grantedScopes().isBlank()) {
            queueAudit(pendingAudits, principal, null, op, OUTCOME_DENIED, correlationId, "INSUFFICIENT_SCOPE");
            throw new SmartProtocolException(403, ERR_INSUFFICIENT_SCOPE, "SMART resource scope required");
        }
        List<SmartScopeParser.ParsedScope> scopes = SmartScopeParser.parse(principal.grantedScopes());
        boolean patientOk = scopes.stream().anyMatch(s ->
                PARAM_PATIENT.equals(s.context()) && s.allows(resourceType, permission));
        boolean userOk = scopes.stream().anyMatch(s ->
                "user".equals(s.context()) && s.allows(resourceType, permission));
        if (!patientOk && !userOk) {
            queueAudit(pendingAudits, principal, null, op, OUTCOME_DENIED, correlationId, "INSUFFICIENT_SCOPE");
            throw new SmartProtocolException(
                    403, ERR_INSUFFICIENT_SCOPE, "Token lacks required SMART scope for " + resourceType);
        }
        return new ScopeContext(patientOk, userOk, new LinkedHashSet<>());
    }

    private Integer resolveSearchPatientFilter(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            String rawPatientParam,
            boolean defaultToLaunchPatient,
            String op,
            String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        int requestedDemo = parsePatientRefId(rawPatientParam);
        if (rawPatientParam != null && !rawPatientParam.isBlank() && requestedDemo <= 0) {
            queueAudit(pendingAudits, principal, null, op, OUTCOME_DENIED, correlationId, "INVALID_PATIENT_PARAM");
            throw new SmartProtocolException(400, "invalid_request", "Invalid patient search parameter");
        }
        if (scopeCtx.patientScopedOnly()) {
            int boundDemo = requireBoundPatient(principal, op, correlationId, pendingAudits);
            if (requestedDemo > 0 && requestedDemo != boundDemo) {
                queueAudit(pendingAudits, principal, requestedDemo, op, OUTCOME_DENIED, correlationId,
                        "CROSS_PATIENT_ACCESS_DENIED");
                throw new SmartProtocolException(
                        403, ERR_ACCESS_DENIED, "Patient-scoped token cannot access another patient");
            }
            return boundDemo;
        }
        if (requestedDemo > 0) {
            return requestedDemo;
        }
        return defaultToLaunchPatient
                && principal != null && principal.demographicNo() != null && principal.demographicNo() > 0
                ? principal.demographicNo() : null;
    }

    /**
     * Authorizes opaque-ID Ontario referral resource reads and returns a uniform {@code 404}
     * on patient-compartment, chart-lockout, or referral-privilege denials while recording the
     * true denial reason server-side in {@code fhir_smart_audit_log}.
     */
    private void authorizeOpaqueIdReferralRead(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            Integer demographicNo,
            String resourceType,
            String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        String op = "FHIR_READ:" + resourceType;
        if (demographicNo == null || demographicNo <= 0) {
            queueAudit(pendingAudits, principal, null, op, OUTCOME_DENIED, correlationId, "PATIENT_CONTEXT_MISSING");
            throw new SmartProtocolException(404, ERR_NOT_FOUND, resourceType + " not found");
        }
        if (scopeCtx.patientScopedOnly()) {
            Integer boundDemo = principal != null ? principal.demographicNo() : null;
            if (boundDemo == null || boundDemo <= 0 || !Objects.equals(boundDemo, demographicNo)) {
                queueAudit(pendingAudits, principal, demographicNo, op, OUTCOME_DENIED, correlationId,
                        "CROSS_PATIENT_ACCESS_DENIED");
                throw new SmartProtocolException(404, ERR_NOT_FOUND, resourceType + " not found");
            }
        }
        if (authorizedChart(principal, demographicNo) == null) {
            queueAudit(pendingAudits, principal, demographicNo, op, OUTCOME_DENIED, correlationId,
                    "CHART_ACCESS_DENIED");
            throw new SmartProtocolException(404, ERR_NOT_FOUND, resourceType + " not found");
        }
        LoggedInInfo syntheticInfo = buildSyntheticLoggedInInfo(principal);
        if (!SmartPrivileges.hasEReferralReadAccess(securityInfoManager, syntheticInfo, demographicNo)) {
            queueAudit(pendingAudits, principal, demographicNo, op, OUTCOME_DENIED, correlationId,
                    "EREFERRAL_PRIVILEGE_DENIED");
            throw new SmartProtocolException(404, ERR_NOT_FOUND, resourceType + " not found");
        }
    }

    private void enforceGlobalEReferralSearchPrivilege(
            SmartAuthorizationService.SmartPrincipal principal,
            String op,
            String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        LoggedInInfo syntheticInfo = buildSyntheticLoggedInInfo(principal);
        if (securityInfoManager == null || syntheticInfo == null
                || (!securityInfoManager.hasPrivilege(syntheticInfo, SmartPrivileges.EREFERRAL_CLINICAL, "r", (String) null)
                        && !securityInfoManager.hasPrivilege(syntheticInfo, SmartPrivileges.CON, "r", (String) null))) {
            queueAudit(pendingAudits, principal, null, op, OUTCOME_DENIED, correlationId,
                    "EREFERRAL_PRIVILEGE_DENIED");
            throw new SmartProtocolException(403, ERR_ACCESS_DENIED, "Clinician lacks eReferral read privilege");
        }
    }

    private boolean authorizeTargetPatientEReferralSearch(
            SmartAuthorizationService.SmartPrincipal principal,
            Integer targetDemo,
            String op,
            String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        if (authorizedChart(principal, targetDemo) == null) {
            queueAudit(pendingAudits, principal, targetDemo, op, OUTCOME_DENIED, correlationId, "CHART_ACCESS_DENIED");
            return false;
        }
        LoggedInInfo syntheticInfo = buildSyntheticLoggedInInfo(principal);
        if (!SmartPrivileges.hasEReferralReadAccess(securityInfoManager, syntheticInfo, targetDemo)) {
            queueAudit(pendingAudits, principal, targetDemo, op, OUTCOME_DENIED, correlationId,
                    "EREFERRAL_PRIVILEGE_DENIED");
            return false;
        }
        return true;
    }

    private boolean isPractitionerAllowed(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            Provider provider,
            String op,
            String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        if (provider == null || provider.getProviderNo() == null
                || provider.getProviderNo().isBlank() || provider.getProviderNo().startsWith("-")) {
            return false;
        }
        LoggedInInfo syntheticInfo = buildSyntheticLoggedInInfo(principal);
        if (securityInfoManager == null || syntheticInfo == null) {
            queueAudit(pendingAudits, principal, null, op, OUTCOME_DENIED, correlationId, "CLINICIAN_CONTEXT_MISSING");
            return false;
        }
        if (scopeCtx.patientScopedOnly()) {
            if (!ClinicalResourceMapper.isProviderActive(provider)) {
                queueAudit(pendingAudits, principal, principal.demographicNo(), op, OUTCOME_DENIED, correlationId,
                        "PRACTITIONER_INACTIVE_DENIED");
                return false;
            }
            Integer boundDemo = principal.demographicNo();
            Demographic boundPatient = authorizedChart(principal, boundDemo);
            if (boundPatient == null) {
                queueAudit(pendingAudits, principal, boundDemo, op, OUTCOME_DENIED, correlationId,
                        "CHART_ACCESS_DENIED");
                return false;
            }
            String requestedProvNo = provider.getProviderNo();
            if (requestedProvNo.equals(principal.providerNo())) {
                return true;
            }
            if (requestedProvNo.equals(boundPatient.getProviderNo())) {
                return true;
            }
            queueAudit(pendingAudits, principal, boundDemo, op, OUTCOME_DENIED, correlationId,
                    "PRACTITIONER_COMPARTMENT_DENIED");
            return false;
        }
        if (!securityInfoManager.hasPrivilege(syntheticInfo, SmartPrivileges.DEMOGRAPHIC, "r", (String) null)) {
            queueAudit(pendingAudits, principal, null, op, OUTCOME_DENIED, correlationId, "PRACTITIONER_ACCESS_DENIED");
            return false;
        }
        return true;
    }

    private boolean isUserEReferralReadAuthorized(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            Integer demographicNo) {
        if (!isInPatientScope(principal, scopeCtx, demographicNo) || authorizedChart(principal, demographicNo) == null) {
            return false;
        }
        LoggedInInfo syntheticInfo = buildSyntheticLoggedInInfo(principal);
        return SmartPrivileges.hasEReferralReadAccess(securityInfoManager, syntheticInfo, demographicNo);
    }

    private static boolean isInPatientScope(
            SmartAuthorizationService.SmartPrincipal principal, ScopeContext scopeCtx, Integer demographicNo) {
        return demographicNo != null && demographicNo > 0 && (!scopeCtx.patientScopedOnly()
                || (principal != null && Objects.equals(principal.demographicNo(), demographicNo)));
    }

    private Demographic authorizedChart(SmartAuthorizationService.SmartPrincipal principal, Integer demographicNo) {
        if (!hasChartPrivileges(principal, demographicNo)) {
            return null;
        }
        return SmartPrivileges.findCurrentChart(demographicDao, demographicMergedDao, demographicNo);
    }

    private boolean hasChartPrivileges(SmartAuthorizationService.SmartPrincipal principal, Integer demographicNo) {
        LoggedInInfo syntheticInfo = buildSyntheticLoggedInInfo(principal);
        return syntheticInfo != null
                && SmartPrivileges.hasPatientChartAccess(securityInfoManager, syntheticInfo, demographicNo)
                && SmartPrivileges.isInProgramDomain(caseManagementManager, principal.providerNo(), demographicNo);
    }

    private static LoggedInInfo buildSyntheticLoggedInInfo(SmartAuthorizationService.SmartPrincipal principal) {
        if (principal == null || principal.providerNo() == null || principal.providerNo().isBlank()) {
            return null;
        }
        LoggedInInfo syntheticInfo = new LoggedInInfo();
        Provider p = new Provider();
        p.setProviderNo(principal.providerNo());
        syntheticInfo.setLoggedInProvider(p);
        return syntheticInfo;
    }

    private int requireBoundPatient(
            SmartAuthorizationService.SmartPrincipal principal,
            String op,
            String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        if (principal == null || principal.demographicNo() == null || principal.demographicNo() <= 0) {
            queueAudit(pendingAudits, principal, null, op, OUTCOME_DENIED, correlationId, "PATIENT_CONTEXT_MISSING");
            throw new SmartProtocolException(403, ERR_ACCESS_DENIED, "Patient launch context missing");
        }
        return principal.demographicNo();
    }

    private void requireSupportedType(String resourceType) {
        if (!policy.supports(resourceType)) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "Unsupported FHIR R4 resource type");
        }
    }

    private static Integer extractAccessedPatientId(Resource res) {
        if (res instanceof Patient p) {
            int id = parsePositiveInt(p.getIdElement().getIdPart());
            return id > 0 ? id : null;
        }
        if (res instanceof DocumentReference dr && dr.hasSubject()) {
            return parsePatientRefIdOrNull(dr.getSubject().getReference());
        }
        if (res instanceof ServiceRequest sr && sr.hasSubject()) {
            return parsePatientRefIdOrNull(sr.getSubject().getReference());
        }
        if (res instanceof Task t && t.hasFor()) {
            return parsePatientRefIdOrNull(t.getFor().getReference());
        }
        if (res instanceof Communication c && c.hasSubject()) {
            return parsePatientRefIdOrNull(c.getSubject().getReference());
        }
        if (res instanceof QuestionnaireResponse qr && qr.hasSubject()) {
            return parsePatientRefIdOrNull(qr.getSubject().getReference());
        }
        if (res instanceof Appointment appt && appt.hasParticipant()) {
            for (Appointment.AppointmentParticipantComponent participant : appt.getParticipant()) {
                if (participant.hasActor() && participant.getActor().hasReference()) {
                    String ref = participant.getActor().getReference();
                    if (ref != null && ref.startsWith("Patient/")) {
                        return parsePatientRefIdOrNull(ref);
                    }
                }
            }
        }
        return null;
    }

    private static boolean isPatientScopedResourceType(String resourceType) {
        return switch (resourceType) {
            case "Patient", "DocumentReference", "ServiceRequest", "Task",
                 "Appointment", "Communication", "QuestionnaireResponse" -> true;
            default -> false;
        };
    }

    private static Integer parsePatientRefIdOrNull(String raw) {
        int id = parsePatientRefId(raw);
        return id > 0 ? id : null;
    }

    private static Integer parsePositiveIntOrNull(String raw) {
        int id = parsePositiveInt(raw);
        return id > 0 ? id : null;
    }

    private void queueAudit(
            List<SmartAuditService.AuditEntry> pendingAudits,
            SmartAuthorizationService.SmartPrincipal principal,
            Integer auditedDemographicNo,
            String operation,
            String outcome,
            String correlationId,
            String errorCategory) {
        if (auditService != null && principal != null) {
            pendingAudits.add(new SmartAuditService.AuditEntry(
                    principal.providerNo(),
                    auditedDemographicNo,
                    operation,
                    EReferralActorRole.POS_SMART_SERVER.getWireCode(),
                    principal.clientId(),
                    outcome,
                    correlationId,
                    errorCategory));
        }
    }

    private void flushAudits(List<SmartAuditService.AuditEntry> pendingAudits) {
        if (auditService == null || pendingAudits == null || pendingAudits.isEmpty()) {
            return;
        }
        if (pendingAudits.size() == 1) {
            SmartAuditService.AuditEntry entry = pendingAudits.get(0);
            auditService.record(
                    entry.providerNo(),
                    entry.demographicNo(),
                    entry.operation(),
                    entry.actorRole(),
                    entry.clientId(),
                    entry.outcome(),
                    entry.correlationId(),
                    entry.errorCategory());
            return;
        }
        auditService.recordBatch(pendingAudits);
    }

    /** Parse the single FHIR token before applying resource-specific identifier rules. */
    private record IdentifierToken(String system, String value) {
        static IdentifierToken parse(String raw) {
            if (raw == null || raw.isBlank()) {
                return new IdentifierToken(null, null);
            }
            int pipe = ParameterUtil.nonEscapedIndexOf(raw, '|');
            String system = pipe < 0 ? null : ParameterUtil.unescape(raw.substring(0, pipe).trim());
            String value = raw.substring(pipe + 1);
            if (ParameterUtil.nonEscapedIndexOf(raw, ',') >= 0 || ParameterUtil.nonEscapedIndexOf(value, '|') >= 0
                    || (value.isBlank() && (system == null || system.isEmpty()))) {
                throw new SmartProtocolException(400, "invalid_request", "Expected a single identifier token");
            }
            return new IdentifierToken(system, ParameterUtil.unescape(value));
        }

        String healthCardValue() {
            if (value == null || value.isBlank()) {
                return null;
            }
            String normalized = value.replaceAll("[^0-9A-Za-z]", "");
            if (normalized.isEmpty()) {
                throw new SmartProtocolException(400, "invalid_request", "Invalid patient identifier");
            }
            return normalized;
        }

        String referralValue(boolean patientBound) {
            // Only the placer value is stored. Keep the legacy patient-bound lookup, but never
            // use a qualifier we cannot check to select a referral across multiple charts.
            if (system != null && !system.isEmpty() && !patientBound) {
                throw new SmartProtocolException(400, "invalid_request",
                        "System-qualified ServiceRequest identifiers require a patient filter");
            }
            if (value != null && value.isBlank()) {
                throw new SmartProtocolException(400, "invalid_request", "Expected a ServiceRequest identifier value");
            }
            return value;
        }

        @Override
        public String toString() {
            return "IdentifierToken[redacted]";
        }
    }

    private static boolean matchesBirthDate(Demographic demo, String expectedIsoDate) {
        return ClinicalResourceMapper.parseStrictBirthDate(demo)
                .map(dob -> dob.toString().startsWith(expectedIsoDate))
                .orElse(false);
    }

    private static int parsePatientRefId(String raw) {
        if (raw == null || raw.isBlank()) {
            return -1;
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("Patient/")) {
            trimmed = trimmed.substring("Patient/".length());
        }
        return parsePositiveInt(trimmed);
    }

    private static int parsePositiveInt(String raw) {
        if (raw == null || raw.isBlank() || !raw.trim().matches("^[0-9]{1,10}$")) {
            return -1;
        }
        try {
            int parsed = Integer.parseInt(raw.trim());
            return parsed > 0 ? parsed : -1;
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    private static int parseSearchOffset(String raw, boolean providerDirectory) {
        if (providerDirectory) {
            // The directory is paged in memory. Accept every offset its next links can emit.
            return Math.max(0, NumberUtils.toInt(Objects.toString(raw, "").trim()));
        }
        return parseBoundedInt(raw, 0, 0, MAX_OFFSET);
    }

    private static int parseBoundedInt(String raw, int fallback, int min, int max) {
        if (raw == null || raw.isBlank() || !raw.trim().matches("^[0-9]{1,6}$")) {
            return fallback;
        }
        int parsed = Integer.parseInt(raw.trim());
        return Math.max(min, Math.min(parsed, max));
    }

    private static String normalize(String raw) {
        return (raw == null || raw.isBlank()) ? null : raw.trim().toLowerCase(Locale.ROOT);
    }
}
