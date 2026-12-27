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
import java.util.HashSet;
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
    private static final Set<String> PATIENT_SEARCH_PARAMS = Set.of(
            PARAM_ID, PARAM_IDENTIFIER, "family", "given", "birthdate", "_count", "_offset", "_format", "_pretty");
    private static final Set<String> DOCUMENT_REFERENCE_SEARCH_PARAMS = Set.of(
            PARAM_PATIENT, DOCUMENT_CURSOR, "_count", "_offset", "_format", "_pretty");
    private static final Set<String> SERVICE_REQUEST_SEARCH_PARAMS = Set.of(
            PARAM_PATIENT, PARAM_STATUS, PARAM_IDENTIFIER, "_count", "_offset", "_format", "_pretty");
    private static final Set<String> TASK_SEARCH_PARAMS = Set.of(
            PARAM_PATIENT, "focus", PARAM_STATUS, "code", "_count", "_offset", "_format", "_pretty");
    private static final Set<String> APPOINTMENT_SEARCH_PARAMS = Set.of(
            PARAM_PATIENT, PARAM_BASED_ON, PARAM_STATUS, "_count", "_offset", "_format", "_pretty");
    private static final Set<String> COMMUNICATION_SEARCH_PARAMS = Set.of(
            PARAM_PATIENT, PARAM_BASED_ON, "_count", "_offset", "_format", "_pretty");
    private static final Set<String> QUESTIONNAIRE_SEARCH_PARAMS = Set.of(
            PARAM_ID, "url", "_count", "_offset", "_format", "_pretty");
    private static final Set<String> QUESTIONNAIRE_RESPONSE_SEARCH_PARAMS = Set.of(
            PARAM_PATIENT, "questionnaire", PARAM_STATUS, "_count", "_offset", "_format", "_pretty");
    private static final Set<String> PRACTITIONER_SEARCH_PARAMS = Set.of(
            PARAM_ID, "_count", "_offset", "_format", "_pretty");
    private static final Set<String> PRACTITIONER_ROLE_SEARCH_PARAMS = Set.of(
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
                Map<String, String> safeParams = params != null ? params : Map.of();
                validateSupportedSearchParams(resourceType, safeParams);
                DocumentCursor cursor = resolveDocumentCursor(principal, resourceType, safeParams);
                int count = cursor == null ? parseBoundedInt(safeParams.get("_count"), DEFAULT_COUNT, 1, MAX_COUNT)
                        : cursor.count();
                boolean providerDirectory = "Practitioner".equals(resourceType) || "PractitionerRole".equals(resourceType);
                int offset = cursor == null ? parseSearchOffset(safeParams.get("_offset"), providerDirectory)
                        : cursor.remainingOffset();

                SearchPage searchPage = switch (resourceType) {
                    case "Patient" -> searchPatientsPage(
                            principal, scopeCtx, safeParams, offset, count, op, correlationId, pendingAudits);
                    case "ServiceRequest" -> searchServiceRequestsPage(
                            principal, scopeCtx, safeParams, count, offset, op, correlationId, pendingAudits);
                    case "Task" -> searchTasksPage(
                            principal, scopeCtx, safeParams, count, offset, op, correlationId, pendingAudits);
                    case "Appointment" -> searchAppointmentsPage(
                            principal, scopeCtx, safeParams, offset, count, op, correlationId, pendingAudits);
                    case "Communication" -> searchCommunicationsPage(
                            principal, scopeCtx, safeParams, offset, count, op, correlationId, pendingAudits);
                    case "Questionnaire" -> slicePage(searchQuestionnaires(safeParams), offset, count, false);
                    case "QuestionnaireResponse" -> searchQuestionnaireResponsesPage(
                            principal, scopeCtx, safeParams, offset, count, op, correlationId, pendingAudits);
                    case "DocumentReference" -> searchDocumentReferencesPage(
                            principal, scopeCtx, safeParams, cursor, offset, count, op, correlationId, pendingAudits);
                    case "Practitioner", "PractitionerRole" -> {
                        boolean roles = "PractitionerRole".equals(resourceType);
                        int before = pendingAudits.size();
                        List<Provider> providers = searchProviders(
                                principal, scopeCtx, safeParams, op, correlationId, roles, pendingAudits);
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
                String base = (fhirBaseUrl != null && !fhirBaseUrl.isBlank())
                        ? fhirBaseUrl : "https://carlos.local/fhir/r4";
                if (postSearch) {
                    // POST form fields can include HIN, DOB or name. Never echo them into links.
                    bundle.addLink().setRelation("self").setUrl(base + "/" + resourceType + "/_search");
                } else if (cursor != null) {
                    bundle.addLink().setRelation("self").setUrl(documentLink(base, safeParams.get(DOCUMENT_CURSOR)));
                } else {
                    bundle.addLink().setRelation("self")
                            .setUrl(buildSearchLink(base, resourceType, safeParams, count, offset));
                }
                if (searchPage.nextCursor() != null) {
                    bundle.addLink().setRelation("next").setUrl(documentLink(base, searchPage.nextCursor()));
                } else if (!page.isEmpty() && searchPage.hasMore()
                        && (providerDirectory || nextOffset <= MAX_OFFSET)) {
                    if (!postSearch) {
                        bundle.addLink().setRelation("next")
                                .setUrl(buildSearchLink(base, resourceType, safeParams, count, nextOffset));
                    } else if (providerDirectory) {
                        // Only an unfiltered directory can have multiple matches. Never copy form values into links.
                        bundle.addLink().setRelation("next")
                                .setUrl(buildSearchLink(base, resourceType, Map.of(), count, nextOffset));
                    }
                }
                Set<Integer> accessedPatients = new LinkedHashSet<>();
                for (Resource res : page) {
                    String fullUrl = base + "/" + res.fhirType() + "/" + res.getIdElement().getIdPart();
                    bundle.addEntry().setFullUrl(fullUrl).setResource(res);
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
                    if (!searchPage.denialAudited()) {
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
                return bundle;
            });
        } finally {
            flushAudits(pendingAudits);
        }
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
        if (!isUserChartAuthorized(principal, demoNo)) {
            queueAudit(pendingAudits, principal, demoNo, op, OUTCOME_DENIED, correlationId, "CHART_ACCESS_DENIED");
            // Uniform 404 eliminates 403-vs-404 #3903 lockout, CAISI, and existence oracles on patient IDs.
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "Patient not found");
        }
        Demographic demo = demographicDao != null ? demographicDao.getDemographicById(demoNo) : null;
        if (demo == null || isMergedDemographic(demo)) {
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
        String srId = id.startsWith("appt-") ? id.substring("appt-".length()) : id;
        EReferralRequest req = reqDao.findByFhirServiceRequestId(srId)
                .orElseThrow(() -> new SmartProtocolException(404, ERR_NOT_FOUND, "Appointment not found"));
        authorizeOpaqueIdReferralRead(
                principal, scopeCtx, req.getDemographicNo(), "Appointment", correlationId, pendingAudits);
        if (req.isRevoked()) {
            queueAudit(pendingAudits, principal, req.getDemographicNo(), "FHIR_READ:Appointment",
                    OUTCOME_GONE, correlationId, "REVOKED_GONE");
            throw new SmartProtocolException(410, ERR_GONE, "Appointment refers to a revoked ServiceRequest");
        }
        return new ReadOutcome(FhirR4RestResourceMapper.toFhirAppointment(req), req.getDemographicNo());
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
        String denialReason = evaluateDocumentAuthorization(principal, scopeCtx, doc, ownership.allOwners());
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
        Set<Integer> liveOwners = new LinkedHashSet<>();
        Set<Integer> allOwners = new LinkedHashSet<>();
        List<CtlDocument> links = ctlDocumentDao.findByDocumentNoAndModule(docNo, "demographic");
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
        List<PatientLabRouting> routes = patientLabRoutingDao.findByLabNoAndLabType(docNo, "DOC");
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
     * Evaluates CARLOS's complete stored-document authorization pipeline:
     * {@code _edoc r} (global + per-patient), {@code _demographic r} + #3903 patient lockout +
     * CAISI program domain + merged-chart exclusion for every linked/DOC-routed patient,
     * {@code Document.restrictToProgram}, and active inbox queue visibility ({@code _queue.<id> r}).
     *
     * @return {@code null} when authorized, or a non-PHI refusal category token when denied
     */
    private String evaluateDocumentAuthorization(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            Document doc,
            Set<Integer> linkedPatients) {
        if (linkedPatients == null || linkedPatients.isEmpty()) {
            return "DOCUMENT_UNLINKED";
        }
        if (scopeCtx.patientScopedOnly()) {
            Integer boundDemo = principal != null ? principal.demographicNo() : null;
            if (boundDemo == null || boundDemo <= 0) {
                return "PATIENT_CONTEXT_MISSING";
            }
            if (linkedPatients.size() != 1 || !linkedPatients.contains(boundDemo)) {
                return "CROSS_PATIENT_ACCESS_DENIED";
            }
        }
        LoggedInInfo syntheticInfo = buildSyntheticLoggedInInfo(principal);
        if (securityInfoManager == null || syntheticInfo == null) {
            return "CLINICIAN_CONTEXT_MISSING";
        }
        if (!securityInfoManager.hasPrivilege(syntheticInfo, SmartPrivileges.EDOC, "r", (String) null)) {
            return "EDOC_PRIVILEGE_DENIED";
        }
        for (Integer ownerDemo : linkedPatients) {
            if (!isUserChartAuthorized(principal, ownerDemo)) {
                return "CHART_ACCESS_DENIED";
            }
            if (!securityInfoManager.hasPrivilege(syntheticInfo, SmartPrivileges.EDOC, "r", String.valueOf(ownerDemo))) {
                return "EDOC_PATIENT_PRIVILEGE_DENIED";
            }
        }
        if (!isDocumentProgramAuthorized(syntheticInfo, principal.providerNo(), doc)) {
            return "DOCUMENT_PROGRAM_DENIED";
        }
        if (!isDocumentQueueAuthorized(syntheticInfo, doc.getDocumentNo())) {
            return "DOCUMENT_QUEUE_DENIED";
        }
        return null;
    }

    private boolean isDocumentProgramAuthorized(LoggedInInfo syntheticInfo, String providerNo, Document doc) {
        Integer programId = doc.getProgramId();
        if (!Boolean.TRUE.equals(doc.isRestrictToProgram()) || programId == null || programId == -1) {
            return true;
        }
        if (programManager2 == null || providerNo == null || providerNo.isBlank()) {
            return false;
        }
        List<ProgramProvider> domain = programManager2.getProgramDomain(syntheticInfo, providerNo);
        return domain != null && domain.stream().anyMatch(link ->
                link != null && link.getProgramId() != null
                        && programId.longValue() == link.getProgramId().longValue());
    }

    private boolean isDocumentQueueAuthorized(LoggedInInfo syntheticInfo, Integer docNo) {
        if (queueDocumentLinkDao == null || docNo == null || docNo <= 0) {
            return false;
        }
        List<QueueDocumentLink> queues = queueDocumentLinkDao.getQueueFromDocument(docNo);
        if (queues == null || queues.isEmpty()) {
            return true;
        }
        boolean hasActiveQueue = false;
        for (QueueDocumentLink link : queues) {
            if (link == null || !"A".equals(link.getStatus())) {
                continue;
            }
            hasActiveQueue = true;
            if (link.getQueueId() == Queue.DEFAULT_QUEUE_ID
                    || securityInfoManager.hasPrivilege(
                            syntheticInfo, "_queue." + link.getQueueId(), SecurityInfoManager.READ, (String) null)) {
                return true;
            }
        }
        return !hasActiveQueue;
    }

    private record PatientCandidateLoad(List<Demographic> candidates, boolean truncated) {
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
        if (demographicDao == null) {
            return new SearchPage(List.of(), 0, Set.of(), false);
        }
        Integer filterId = null;
        if (params.containsKey(PARAM_ID)) {
            String rawId = Objects.toString(params.get(PARAM_ID), "").trim();
            Integer requested = parsePositiveIntOrNull(rawId);
            if (requested == null || !requested.toString().equals(rawId)) {
                return new SearchPage(List.of(), 0, Set.of(), false);
            }
            filterId = requested;
        }
        Integer boundDemo = null;
        if (scopeCtx.patientScopedOnly()) {
            boundDemo = requireBoundPatient(principal, op, correlationId, pendingAudits);
            if (filterId != null && !filterId.equals(boundDemo)) {
                queueAudit(pendingAudits, principal, filterId, op, OUTCOME_DENIED, correlationId,
                        "CROSS_PATIENT_ACCESS_DENIED");
                return emptyDeniedPage();
            }
            if (!isUserChartAuthorized(principal, boundDemo)) {
                queueAudit(pendingAudits, principal, boundDemo, op, OUTCOME_DENIED, correlationId,
                        "CHART_ACCESS_DENIED");
                return emptyDeniedPage();
            }
        } else {
            LoggedInInfo syntheticInfo = buildSyntheticLoggedInInfo(principal);
            if (securityInfoManager == null || syntheticInfo == null
                    || !securityInfoManager.hasPrivilege(syntheticInfo, SmartPrivileges.DEMOGRAPHIC, "r", (String) null)) {
                queueAudit(pendingAudits, principal, null, op, OUTCOME_DENIED, correlationId, "CHART_ACCESS_DENIED");
                throw new SmartProtocolException(403, ERR_ACCESS_DENIED, "Clinician lacks demographic read privilege");
            }
            if (filterId != null && !isUserChartAuthorized(principal, filterId)) {
                queueAudit(pendingAudits, principal, filterId, op, OUTCOME_DENIED, correlationId,
                        "CHART_ACCESS_DENIED");
                return emptyDeniedPage();
            }
        }
        PatientCandidateLoad loaded = loadPatientCandidates(principal, boundDemo, filterId, params);
        String identifier = params.get(PARAM_IDENTIFIER);
        String filterHin = extractPatientHinValue(identifier);
        int separator = identifier == null ? -1 : identifier.indexOf('|');
        String system = separator < 0 ? null : identifier.substring(0, separator).trim();
        String filterFamily = normalize(params.get("family"));
        String filterGiven = normalize(params.get("given"));
        String filterBirthdate = normalize(params.get("birthdate"));

        boolean targetedLookup = filterId != null || (identifier != null && !identifier.isBlank());
        List<Resource> out = new ArrayList<>();
        Set<Integer> deniedTargetedPatients = new LinkedHashSet<>();
        for (Demographic demo : loaded.candidates()) {
            if (demo == null || isMergedDemographic(demo)) {
                continue;
            }
            if (filterId != null && !Objects.equals(filterId, demo.getDemographicNo())) {
                continue;
            }
            if (!matchesPatientIdentifierSystem(demo, system, filterHin)
                    || !matchesPatientFilters(demo, filterHin, filterFamily, filterGiven, filterBirthdate)) {
                continue;
            }
            if (!isPatientAllowed(principal, scopeCtx, demo.getDemographicNo())) {
                if (targetedLookup && demo.getDemographicNo() != null && demo.getDemographicNo() > 0) {
                    deniedTargetedPatients.add(demo.getDemographicNo());
                }
                continue;
            }
            out.add(ClinicalResourceMapper.toFhirPatient(demo));
        }
        if (out.isEmpty() && !deniedTargetedPatients.isEmpty()) {
            for (Integer deniedDemo : deniedTargetedPatients) {
                queueAudit(pendingAudits, principal, deniedDemo, op, OUTCOME_DENIED, correlationId,
                        "CHART_ACCESS_DENIED");
            }
            return emptyDeniedPage();
        }
        return slicePage(out, offset, count, loaded.truncated());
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
        if (mappedSystem.isEmpty()) {
            // Unmapped/blank hc_type identifiers are omitted from ClinicalResourceMapper.toFhirPatient().
            return false;
        }
        return system == null || system.equals(mappedSystem.get());
    }

    private PatientCandidateLoad loadPatientCandidates(
            SmartAuthorizationService.SmartPrincipal principal,
            Integer boundDemo,
            Integer filterId,
            Map<String, String> params) {
        Integer target = boundDemo != null ? boundDemo : filterId;
        if (target != null) {
            Demographic patient = demographicDao.getDemographicById(target);
            if (patient != null && !isMergedDemographic(patient)) {
                return new PatientCandidateLoad(List.of(patient), false);
            }
            return new PatientCandidateLoad(List.of(), false);
        }
        List<Demographic> candidates = new ArrayList<>();
        String identifier = params.get(PARAM_IDENTIFIER);
        String family = params.get("family");
        if (identifier != null && !identifier.isBlank()) {
            String hin = extractPatientHinValue(identifier);
            if (hin != null) {
                List<Demographic> byHin = demographicDao.searchByNormalizedHealthCard(hin);
                if (byHin != null) {
                    candidates.addAll(byHin);
                }
            }
            return new PatientCandidateLoad(candidates, false);
        }
        if (family != null && !family.isBlank()) {
            String trimmedFamily = family.trim();
            if (containsDisallowedLikeWildcard(trimmedFamily)) {
                throw new SmartProtocolException(400, "invalid_request", "Invalid family search parameter");
            }
            // Program-domain authorization below also admits patients without an admission.
            // Scan deterministically by demographic_no in bounded pages so multi-program clinics
            // are not starved by an arbitrary 50-row cap before given/birthdate/domain filtering.
            int scanned = 0;
            boolean truncated = false;
            while (scanned < MAX_UNSCOPED_SCAN) {
                List<Demographic> batch = demographicDao.searchDemographicByName(
                        trimmedFamily, SCAN_BATCH_SIZE, scanned, "demographic_no", null, true);
                if (batch == null || batch.isEmpty()) {
                    break;
                }
                candidates.addAll(batch);
                scanned += batch.size();
                if (batch.size() < SCAN_BATCH_SIZE) {
                    break;
                }
                if (scanned >= MAX_UNSCOPED_SCAN) {
                    truncated = true;
                }
            }
            return new PatientCandidateLoad(candidates, truncated);
        }
        if (principal != null && principal.demographicNo() != null && principal.demographicNo() > 0) {
            Demographic d = demographicDao.getDemographicById(principal.demographicNo());
            if (d != null && !isMergedDemographic(d)) {
                candidates.add(d);
            }
        }
        return new PatientCandidateLoad(candidates, false);
    }

    private static boolean containsDisallowedLikeWildcard(String value) {
        return value.indexOf('%') >= 0
                || value.indexOf('_') >= 0
                || value.indexOf('!') >= 0
                || value.indexOf(',') >= 0;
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

    private SearchPage searchServiceRequestsPage(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            Map<String, String> params,
            int count,
            int offset,
            String op,
            String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        EReferralRequestDao reqDao = resolveRequestDao();
        if (reqDao == null) {
            return new SearchPage(List.of(), 0, Set.of(), false);
        }
        String filterIdentifier = extractIdentifierValue(params.get(PARAM_IDENTIFIER));
        Integer targetDemo = resolveSearchPatientFilter(
                principal, scopeCtx, params.get(PARAM_PATIENT), filterIdentifier == null,
                op, correlationId, pendingAudits);
        enforceGlobalEReferralSearchPrivilege(principal, op, correlationId, pendingAudits);
        if (targetDemo != null && !authorizeTargetPatientEReferralSearch(
                principal, targetDemo, op, correlationId, pendingAudits)) {
            return emptyDeniedPage();
        }
        String filterStatus = normalize(params.get(PARAM_STATUS));
        return searchActiveReferralsPage(
                reqDao, principal, scopeCtx, targetDemo, filterStatus, null, null, filterIdentifier,
                count, offset, op, correlationId, pendingAudits, FhirR4RestResourceMapper::toFhirServiceRequest);
    }

    private SearchPage searchTasksPage(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            Map<String, String> params,
            int count,
            int offset,
            String op,
            String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        EReferralRequestDao reqDao = resolveRequestDao();
        if (reqDao == null) {
            return new SearchPage(List.of(), 0, Set.of(), false);
        }
        String focusRef = params.get("focus");
        boolean hasFocus = focusRef != null && !focusRef.isBlank();
        Integer targetDemo = resolveSearchPatientFilter(
                principal, scopeCtx, params.get(PARAM_PATIENT), !hasFocus, op, correlationId, pendingAudits);
        enforceGlobalEReferralSearchPrivilege(principal, op, correlationId, pendingAudits);
        if (targetDemo != null && !authorizeTargetPatientEReferralSearch(
                principal, targetDemo, op, correlationId, pendingAudits)) {
            return emptyDeniedPage();
        }
        String filterStatus = normalize(params.get(PARAM_STATUS));
        String filterCode = normalize(params.get("code"));
        if (hasFocus) {
            String srId = parseServiceRequestRefId(focusRef);
            if (srId == null) {
                return new SearchPage(List.of(), 0, Set.of(), false);
            }
            List<EReferralRequest> rows = reqDao.findByFhirServiceRequestId(srId).map(List::of).orElse(List.of());
            List<Resource> out = new ArrayList<>();
            boolean deniedTarget = false;
            for (EReferralRequest req : rows) {
                if (req.isRevoked()
                        || (targetDemo != null && !Objects.equals(targetDemo, req.getDemographicNo()))) {
                    continue;
                }
                if (!isUserEReferralReadAuthorized(principal, scopeCtx, req.getDemographicNo())) {
                    recordTargetedReferralDenial(principal, req.getDemographicNo(), op, correlationId, pendingAudits);
                    deniedTarget = true;
                    continue;
                }
                if (filterStatus != null && (req.getTaskStatus() == null
                        || !req.getTaskStatus().toLowerCase(Locale.ROOT).equals(filterStatus))) {
                    continue;
                }
                if (filterCode != null && (req.getWorkflowKind() == null
                        || !req.getWorkflowKind().toLowerCase(Locale.ROOT).equals(filterCode))) {
                    continue;
                }
                out.add(FhirR4RestResourceMapper.toFhirTask(req));
            }
            if (out.isEmpty() && deniedTarget) {
                return emptyDeniedPage();
            }
            return slicePage(out, offset, count, false);
        }
        return searchActiveReferralsPage(
                reqDao, principal, scopeCtx, targetDemo, null, filterStatus, filterCode, null,
                count, offset, op, correlationId, pendingAudits, FhirR4RestResourceMapper::toFhirTask);
    }

    private SearchPage searchActiveReferralsPage(
            EReferralRequestDao reqDao,
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            Integer targetDemo,
            String status,
            String taskStatus,
            String workflowKind,
            String identifier,
            int count,
            int offset,
            String op,
            String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits,
            java.util.function.Function<EReferralRequest, Resource> mapper) {
        if (targetDemo != null) {
            if (!isUserEReferralReadAuthorized(principal, scopeCtx, targetDemo)) {
                return new SearchPage(List.of(), 0, Set.of(), false);
            }
            return directSqlActiveReferralsPage(
                    reqDao, targetDemo, status, taskStatus, workflowKind, identifier, count, offset, mapper);
        }

        // Bounded batch scan for user-scoped queries without patient filter: avoids unbounded
        // maxResults=0 and omits Bundle.total if the scan cap is reached.
        List<Resource> authorized = new ArrayList<>();
        Set<Integer> deniedIdentifierPatients = new LinkedHashSet<>();
        int scanned = 0;
        boolean truncated = false;
        while (scanned < MAX_UNSCOPED_SCAN) {
            List<EReferralRequest> batch = reqDao.searchActive(
                    null, status, taskStatus, workflowKind, identifier, scanned, SCAN_BATCH_SIZE);
            if (batch == null || batch.isEmpty()) {
                break;
            }
            for (EReferralRequest req : batch) {
                if (req == null || req.isRevoked()) {
                    continue;
                }
                if (isUserEReferralReadAuthorized(principal, scopeCtx, req.getDemographicNo())) {
                    authorized.add(mapper.apply(req));
                } else if (identifier != null && req.getDemographicNo() != null && req.getDemographicNo() > 0) {
                    deniedIdentifierPatients.add(req.getDemographicNo());
                }
            }
            scanned += batch.size();
            if (batch.size() < SCAN_BATCH_SIZE) {
                break;
            }
            if (scanned >= MAX_UNSCOPED_SCAN) {
                truncated = true;
            }
        }
        if (authorized.isEmpty() && !deniedIdentifierPatients.isEmpty()) {
            for (Integer deniedDemo : deniedIdentifierPatients) {
                recordTargetedReferralDenial(principal, deniedDemo, op, correlationId, pendingAudits);
            }
            return emptyDeniedPage();
        }
        return slicePage(authorized, offset, count, truncated);
    }

    private SearchPage directSqlActiveReferralsPage(
            EReferralRequestDao reqDao,
            Integer targetDemo,
            String status,
            String taskStatus,
            String workflowKind,
            String identifier,
            int count,
            int offset,
            java.util.function.Function<EReferralRequest, Resource> mapper) {
        long totalLong = reqDao.countActive(targetDemo, status, taskStatus, workflowKind, identifier);
        int total = (int) Math.min(Integer.MAX_VALUE, Math.max(0L, totalLong));
        Set<Integer> matchedPatients = (total > 0 && targetDemo != null && targetDemo > 0)
                ? Set.of(targetDemo) : Set.of();
        if (total == 0 || offset >= total) {
            return new SearchPage(List.of(), total, matchedPatients, false);
        }
        List<EReferralRequest> rows = reqDao.searchActive(
                targetDemo, status, taskStatus, workflowKind, identifier, offset, count);
        List<Resource> out = new ArrayList<>();
        if (rows != null) {
            for (EReferralRequest req : rows) {
                if (req != null && !req.isRevoked()) {
                    out.add(mapper.apply(req));
                }
            }
        }
        boolean hasMore = (offset + out.size()) < total;
        return new SearchPage(out, total, matchedPatients, false, null, hasMore);
    }

    private SearchPage searchCommunicationsPage(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            Map<String, String> params,
            int offset,
            int count,
            String op,
            String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        EReferralCommunicationDao commDao = resolveCommunicationDao();
        EReferralRequestDao reqDao = resolveRequestDao();
        if (commDao == null || reqDao == null) {
            return new SearchPage(List.of(), 0, Set.of(), false);
        }
        String basedOn = params.get(PARAM_BASED_ON);
        boolean hasBasedOn = basedOn != null && !basedOn.isBlank();
        Integer targetDemo = resolveSearchPatientFilter(
                principal, scopeCtx, params.get(PARAM_PATIENT), !hasBasedOn, op, correlationId, pendingAudits);
        enforceGlobalEReferralSearchPrivilege(principal, op, correlationId, pendingAudits);
        if (targetDemo != null && !authorizeTargetPatientEReferralSearch(
                principal, targetDemo, op, correlationId, pendingAudits)) {
            return emptyDeniedPage();
        }
        List<EReferralRequest> parents;
        boolean truncated = false;
        if (hasBasedOn) {
            String srId = parseServiceRequestRefId(basedOn);
            parents = srId == null
                    ? List.of()
                    : reqDao.findByFhirServiceRequestId(srId).map(List::of).orElse(List.of());
        } else if (targetDemo != null) {
            parents = reqDao.searchActive(targetDemo, null, null, null, null, 0, MAX_REFERRALS_PER_SEARCH);
            truncated = parents != null && parents.size() >= MAX_REFERRALS_PER_SEARCH;
        } else {
            parents = List.of();
        }

        List<Resource> out = new ArrayList<>();
        boolean deniedTarget = false;
        if (parents != null) {
            for (EReferralRequest parent : parents) {
                if (parent.isRevoked()
                        || (targetDemo != null && !Objects.equals(targetDemo, parent.getDemographicNo()))) {
                    continue;
                }
                if (!isUserEReferralReadAuthorized(principal, scopeCtx, parent.getDemographicNo())) {
                    if (hasBasedOn) {
                        recordTargetedReferralDenial(
                                principal, parent.getDemographicNo(), op, correlationId, pendingAudits);
                        deniedTarget = true;
                    }
                    continue;
                }
                for (EReferralCommunication comm : commDao.findByEReferralRequestId(parent.getId())) {
                    if (!comm.isPayloadRedacted()) {
                        out.add(FhirR4RestResourceMapper.toFhirCommunication(comm, parent));
                    }
                }
            }
        }
        if (out.isEmpty() && deniedTarget) {
            return emptyDeniedPage();
        }
        return slicePage(out, offset, count, truncated);
    }

    private SearchPage searchQuestionnaireResponsesPage(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            Map<String, String> params,
            int offset,
            int count,
            String op,
            String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        EReferralQuestionnaireResponseDao resolvedQrDao = resolveQrDao();
        EReferralRequestDao reqDao = resolveRequestDao();
        if (resolvedQrDao == null || reqDao == null) {
            return new SearchPage(List.of(), 0, Set.of(), false);
        }
        Integer targetDemo = resolveSearchPatientFilter(
                principal, scopeCtx, params.get(PARAM_PATIENT), true, op, correlationId, pendingAudits);
        enforceGlobalEReferralSearchPrivilege(principal, op, correlationId, pendingAudits);
        if (targetDemo != null && !authorizeTargetPatientEReferralSearch(
                principal, targetDemo, op, correlationId, pendingAudits)) {
            return emptyDeniedPage();
        }
        List<EReferralRequest> parents = targetDemo != null
                ? reqDao.searchActive(targetDemo, null, null, null, null, 0, MAX_REFERRALS_PER_SEARCH)
                : List.of();
        boolean truncated = parents != null && parents.size() >= MAX_REFERRALS_PER_SEARCH;
        String filterQuestionnaire = params.get("questionnaire");
        String filterStatus = normalize(params.get(PARAM_STATUS));

        List<Resource> out = new ArrayList<>();
        if (parents != null) {
            for (EReferralRequest parent : parents) {
                if (parent.isRevoked()
                        || !isUserEReferralReadAuthorized(principal, scopeCtx, parent.getDemographicNo())) {
                    continue;
                }
                for (EReferralQuestionnaireResponse row : resolvedQrDao.findByEReferralRequestId(parent.getId())) {
                    if (row.getResponseJson() == null) {
                        continue;
                    }
                    if (filterQuestionnaire != null && !filterQuestionnaire.isBlank()
                            && !filterQuestionnaire.equals(row.getQuestionnaireUrl())) {
                        continue;
                    }
                    if (filterStatus != null && (row.getStatus() == null
                            || !row.getStatus().toLowerCase(Locale.ROOT).equals(filterStatus))) {
                        continue;
                    }
                    out.add(FhirR4RestResourceMapper.toFhirQuestionnaireResponse(row, parent));
                }
            }
        }
        return slicePage(out, offset, count, truncated);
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
        Integer targetDemo = resolveSearchPatientFilter(
                principal, scopeCtx, patient, true, op, correlationId, pendingAudits);
        LoggedInInfo syntheticInfo = buildSyntheticLoggedInInfo(principal);
        if (securityInfoManager == null || syntheticInfo == null
                || !securityInfoManager.hasPrivilege(syntheticInfo, SmartPrivileges.EDOC, "r", (String) null)) {
            queueAudit(pendingAudits, principal, null, op, OUTCOME_DENIED, correlationId, "EDOC_PRIVILEGE_DENIED");
            throw new SmartProtocolException(403, ERR_ACCESS_DENIED, "Clinician lacks document read privilege");
        }
        if (targetDemo == null || targetDemo <= 0) {
            return new SearchPage(List.of(), 0, Set.of(), false);
        }
        // Per-patient lockout / CAISI / per-patient _edoc denials return an empty 200 Bundle while
        // auditing DENIED server-side, eliminating 403-vs-200 patient existence and lockout oracles.
        if (!isUserChartAuthorized(principal, targetDemo)) {
            queueAudit(pendingAudits, principal, targetDemo, op, OUTCOME_DENIED, correlationId, "CHART_ACCESS_DENIED");
            return emptyDeniedPage();
        }
        if (!securityInfoManager.hasPrivilege(syntheticInfo, SmartPrivileges.EDOC, "r", String.valueOf(targetDemo))) {
            queueAudit(pendingAudits, principal, targetDemo, op, OUTCOME_DENIED, correlationId,
                    "EDOC_PATIENT_PRIVILEGE_DENIED");
            return emptyDeniedPage();
        }
        if (documentDao == null || ctlDocumentDao == null
                || patientLabRoutingDao == null || queueDocumentLinkDao == null) {
            return new SearchPage(List.of(), 0, Set.of(), false);
        }
        Map<Integer, Boolean> patientAuthCache = new HashMap<>();
        patientAuthCache.put(targetDemo, Boolean.TRUE);
        Map<Integer, Boolean> queuePrivilegeCache = new HashMap<>();
        Set<Long> providerProgramIds = null;
        boolean programDomainLoaded = false;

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
                Map<Integer, List<CtlDocument>> ctlByDoc = groupCtlLinks(
                        ctlDocumentDao.findDemographicLinksByDocumentNos(candidateDocNos));
                Map<Integer, List<PatientLabRouting>> routesByDoc = groupLabRoutes(
                        patientLabRoutingDao.findDocRoutesByDocumentNos(candidateDocNos));
                Map<Integer, List<QueueDocumentLink>> queuesByDoc = groupQueueLinks(
                        queueDocumentLinkDao.findQueueLinksByDocumentIds(candidateDocNos));

                for (Document doc : candidates) {
                    int docNo = doc.getDocumentNo();
                    DocumentOwnership ownership = buildDocumentOwnership(
                            ctlByDoc.get(docNo), routesByDoc.get(docNo));
                    if (ownership.liveOwners().size() != 1 || !ownership.liveOwners().contains(targetDemo)) {
                        continue;
                    }
                    if (!isBatchDocumentAuthorized(
                            principal, scopeCtx, syntheticInfo, doc, ownership.allOwners(),
                            queuesByDoc.get(docNo), patientAuthCache, queuePrivilegeCache,
                            providerProgramIds, programDomainLoaded)) {
                        if (!programDomainLoaded && requiresProgramDomainCheck(doc)) {
                            providerProgramIds = loadProviderProgramIds(syntheticInfo, principal.providerNo());
                            programDomainLoaded = true;
                            if (!isBatchDocumentAuthorized(
                                    principal, scopeCtx, syntheticInfo, doc, ownership.allOwners(),
                                    queuesByDoc.get(docNo), patientAuthCache, queuePrivilegeCache,
                                    providerProgramIds, true)) {
                                continue;
                            }
                        } else {
                            continue;
                        }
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

    private static DocumentOwnership buildDocumentOwnership(
            List<CtlDocument> links, List<PatientLabRouting> routes) {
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

    private static boolean requiresProgramDomainCheck(Document doc) {
        Integer programId = doc.getProgramId();
        return Boolean.TRUE.equals(doc.isRestrictToProgram()) && programId != null && programId != -1;
    }

    private Set<Long> loadProviderProgramIds(LoggedInInfo syntheticInfo, String providerNo) {
        if (programManager2 == null || providerNo == null || providerNo.isBlank()) {
            return Set.of();
        }
        List<ProgramProvider> domain = programManager2.getProgramDomain(syntheticInfo, providerNo);
        if (domain == null || domain.isEmpty()) {
            return Set.of();
        }
        Set<Long> ids = new HashSet<>();
        for (ProgramProvider link : domain) {
            if (link != null && link.getProgramId() != null) {
                ids.add(link.getProgramId());
            }
        }
        return ids;
    }

    private boolean isBatchDocumentAuthorized(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            LoggedInInfo syntheticInfo,
            Document doc,
            Set<Integer> linkedPatients,
            List<QueueDocumentLink> queues,
            Map<Integer, Boolean> patientAuthCache,
            Map<Integer, Boolean> queuePrivilegeCache,
            Set<Long> providerProgramIds,
            boolean programDomainLoaded) {
        if (linkedPatients == null || linkedPatients.isEmpty()) {
            return false;
        }
        if (scopeCtx.patientScopedOnly()) {
            Integer boundDemo = principal != null ? principal.demographicNo() : null;
            if (boundDemo == null || boundDemo <= 0
                    || linkedPatients.size() != 1 || !linkedPatients.contains(boundDemo)) {
                return false;
            }
        }
        for (Integer ownerDemo : linkedPatients) {
            boolean allowed = patientAuthCache.computeIfAbsent(ownerDemo, demo ->
                    isUserChartAuthorized(principal, demo)
                            && securityInfoManager.hasPrivilege(
                                    syntheticInfo, SmartPrivileges.EDOC, "r", String.valueOf(demo)));
            if (!allowed) {
                return false;
            }
        }
        if (requiresProgramDomainCheck(doc)) {
            if (!programDomainLoaded || providerProgramIds == null
                    || !providerProgramIds.contains(doc.getProgramId().longValue())) {
                return false;
            }
        }
        if (queues == null || queues.isEmpty()) {
            return true;
        }
        boolean hasActiveQueue = false;
        for (QueueDocumentLink link : queues) {
            if (link == null || !"A".equals(link.getStatus())) {
                continue;
            }
            hasActiveQueue = true;
            int queueId = link.getQueueId();
            if (queueId == Queue.DEFAULT_QUEUE_ID
                    || queuePrivilegeCache.computeIfAbsent(queueId, qid ->
                            securityInfoManager.hasPrivilege(
                                    syntheticInfo, "_queue." + qid, SecurityInfoManager.READ, (String) null))) {
                return true;
            }
        }
        return !hasActiveQueue;
    }

    private SearchPage searchAppointmentsPage(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            Map<String, String> params,
            int offset,
            int count,
            String op,
            String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        EReferralRequestDao reqDao = resolveRequestDao();
        if (reqDao == null) {
            return new SearchPage(List.of(), 0, Set.of(), false);
        }
        String basedOn = params.get(PARAM_BASED_ON);
        boolean hasBasedOn = basedOn != null && !basedOn.isBlank();
        Integer targetDemo = resolveSearchPatientFilter(
                principal, scopeCtx, params.get(PARAM_PATIENT), !hasBasedOn, op, correlationId, pendingAudits);
        enforceGlobalEReferralSearchPrivilege(principal, op, correlationId, pendingAudits);
        if (targetDemo != null && !authorizeTargetPatientEReferralSearch(
                principal, targetDemo, op, correlationId, pendingAudits)) {
            return emptyDeniedPage();
        }
        List<EReferralRequest> rows;
        boolean truncated = false;
        if (hasBasedOn) {
            String srId = parseServiceRequestRefId(basedOn);
            rows = srId == null
                    ? List.of()
                    : reqDao.findByFhirServiceRequestId(srId).map(List::of).orElse(List.of());
        } else {
            rows = reqDao.searchActive(targetDemo, null, null, null, null, 0, MAX_REFERRALS_PER_SEARCH);
            truncated = rows != null && rows.size() >= MAX_REFERRALS_PER_SEARCH;
        }
        String filterStatus = normalize(params.get(PARAM_STATUS));
        List<Resource> out = new ArrayList<>();
        boolean deniedTarget = false;
        if (rows != null) {
            for (EReferralRequest req : rows) {
                if (req.isRevoked()
                        || (targetDemo != null && !Objects.equals(targetDemo, req.getDemographicNo()))) {
                    continue;
                }
                if (!isUserEReferralReadAuthorized(principal, scopeCtx, req.getDemographicNo())) {
                    if (hasBasedOn) {
                        recordTargetedReferralDenial(
                                principal, req.getDemographicNo(), op, correlationId, pendingAudits);
                        deniedTarget = true;
                    }
                    continue;
                }
                var appt = FhirR4RestResourceMapper.toFhirAppointment(req);
                if (filterStatus != null && (appt.getStatus() == null
                        || !appt.getStatus().toCode().toLowerCase(Locale.ROOT).equals(filterStatus))) {
                    continue;
                }
                out.add(appt);
            }
        }
        if (out.isEmpty() && deniedTarget) {
            return emptyDeniedPage();
        }
        return slicePage(out, offset, count, truncated);
    }

    private void recordTargetedReferralDenial(
            SmartAuthorizationService.SmartPrincipal principal,
            Integer demographicNo,
            String op,
            String correlationId,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        String reason = (demographicNo == null || demographicNo <= 0 || !isUserChartAuthorized(principal, demographicNo))
                ? "CHART_ACCESS_DENIED"
                : "EREFERRAL_PRIVILEGE_DENIED";
        queueAudit(pendingAudits, principal, demographicNo, op, OUTCOME_DENIED, correlationId, reason);
    }

    private static String parseServiceRequestRefId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        int slash = trimmed.lastIndexOf('/');
        if (slash >= 0) {
            String prefix = trimmed.substring(0, slash);
            if (!"ServiceRequest".equals(prefix) && !prefix.endsWith("/ServiceRequest")) {
                return null;
            }
            trimmed = trimmed.substring(slash + 1);
        }
        return trimmed.matches(ID_REGEX) ? trimmed : null;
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
        String id = params.get(PARAM_ID);
        if (id != null && !id.isBlank() && !ClinicalResourceMapper.LOCAL_ORGANIZATION_ID.equals(id.trim())) {
            return List.of();
        }
        Clinic clinic = clinicDao != null ? clinicDao.getClinic() : null;
        return List.of(ClinicalResourceMapper.toFhirOrganization(clinic));
    }

    private List<Resource> searchLocations(Map<String, String> params) {
        String id = params.get(PARAM_ID);
        if (id != null && !id.isBlank() && !ClinicalResourceMapper.LOCAL_LOCATION_ID.equals(id.trim())) {
            return List.of();
        }
        Clinic clinic = clinicDao != null ? clinicDao.getClinic() : null;
        return List.of(ClinicalResourceMapper.toFhirLocation(clinic));
    }

    private List<Resource> searchHealthcareServices(Map<String, String> params) {
        String id = params.get(PARAM_ID);
        if (id != null && !id.isBlank() && !FhirR4RestResourceMapper.LOCAL_HEALTHCARE_SERVICE_ID.equals(id.trim())) {
            return List.of();
        }
        Clinic clinic = clinicDao != null ? clinicDao.getClinic() : null;
        return List.of(FhirR4RestResourceMapper.toFhirHealthcareService(clinic));
    }

    private List<Provider> searchProviders(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            Map<String, String> params,
            String op,
            String correlationId,
            boolean roles,
            List<SmartAuditService.AuditEntry> pendingAudits) {
        if (providerDao == null) {
            return List.of();
        }
        String selector = roles ? "practitioner" : PARAM_ID;
        Set<String> supported = Set.of(selector, "_count", "_offset", "_format", "_pretty");
        if (!supported.containsAll(params.keySet())) {
            throw new SmartProtocolException(400, "invalid_request", "Unsupported practitioner search parameter");
        }
        if (!params.containsKey(selector)) {
            return activeDirectory(principal, scopeCtx, op, correlationId, pendingAudits);
        }
        String id = Objects.toString(params.get(selector), "").trim();
        if (roles && id.contains("/")) {
            int slash = id.lastIndexOf('/');
            String prefix = id.substring(0, slash);
            if (!"Practitioner".equals(prefix) && !prefix.endsWith("/Practitioner")) {
                return List.of();
            }
            id = id.substring(slash + 1);
        }
        if (!isClinicalProviderId(id)) {
            return List.of();
        }
        Provider provider = providerDao.getProvider(id);
        return provider != null && isPractitionerAllowed(principal, scopeCtx, provider, op, correlationId, pendingAudits)
                ? List.of(provider) : List.of();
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
            if (!isUserChartAuthorized(principal, patientId)) {
                queueAudit(pendingAudits, principal, patientId, op, OUTCOME_DENIED, correlationId, "CHART_ACCESS_DENIED");
                return List.of();
            }
            Set<String> ids = new LinkedHashSet<>();
            ids.add(principal.providerNo());
            Demographic patient = demographicDao != null ? demographicDao.getDemographicById(patientId) : null;
            if (patient != null && !isMergedDemographic(patient)) {
                ids.add(patient.getProviderNo());
            }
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

    private record ScopeContext(boolean patientAllowed, boolean userAllowed) {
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
        return new ScopeContext(patientOk, userOk);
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
        if (!isUserChartAuthorized(principal, demographicNo)) {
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
        if (!isUserChartAuthorized(principal, targetDemo)) {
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
            if (boundDemo == null || boundDemo <= 0 || !isUserChartAuthorized(principal, boundDemo)) {
                queueAudit(pendingAudits, principal, boundDemo, op, OUTCOME_DENIED, correlationId,
                        "CHART_ACCESS_DENIED");
                return false;
            }
            String requestedProvNo = provider.getProviderNo();
            if (requestedProvNo.equals(principal.providerNo())) {
                return true;
            }
            Demographic boundPatient = demographicDao != null ? demographicDao.getDemographicById(boundDemo) : null;
            if (boundPatient != null && !isMergedDemographic(boundPatient)
                    && requestedProvNo.equals(boundPatient.getProviderNo())) {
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
        if (!isPatientAllowed(principal, scopeCtx, demographicNo)) {
            return false;
        }
        LoggedInInfo syntheticInfo = buildSyntheticLoggedInInfo(principal);
        return SmartPrivileges.hasEReferralReadAccess(securityInfoManager, syntheticInfo, demographicNo);
    }

    private boolean isPatientAllowed(
            SmartAuthorizationService.SmartPrincipal principal, ScopeContext scopeCtx, Integer demographicNo) {
        if (demographicNo == null || demographicNo <= 0) {
            return false;
        }
        if (scopeCtx.patientScopedOnly()) {
            return principal != null
                    && Objects.equals(principal.demographicNo(), demographicNo)
                    && isUserChartAuthorized(principal, demographicNo);
        }
        return isUserChartAuthorized(principal, demographicNo);
    }

    private boolean isUserChartAuthorized(SmartAuthorizationService.SmartPrincipal principal, int demographicNo) {
        LoggedInInfo syntheticInfo = buildSyntheticLoggedInInfo(principal);
        if (securityInfoManager == null || syntheticInfo == null) {
            return false;
        }
        if (SmartPrivileges.isMergedChart(demographicMergedDao, demographicNo)) {
            return false;
        }
        if (!SmartPrivileges.hasPatientChartAccess(securityInfoManager, syntheticInfo, demographicNo)) {
            return false;
        }
        return SmartPrivileges.isInProgramDomain(caseManagementManager, principal.providerNo(), demographicNo);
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

    private boolean isMergedDemographic(Demographic demo) {
        return SmartPrivileges.isMergedChart(demographicMergedDao, demo);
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

    private static String extractIdentifierValue(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        int pipe = trimmed.indexOf('|');
        String val = pipe >= 0 ? trimmed.substring(pipe + 1) : trimmed;
        String digits = val.replaceAll("[^0-9A-Za-z._-]", "");
        return digits.isEmpty() ? null : digits;
    }

    private static String extractPatientHinValue(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        int pipe = trimmed.indexOf('|');
        String val = pipe >= 0 ? trimmed.substring(pipe + 1) : trimmed;
        String normalized = val.replaceAll("[^0-9A-Za-z]", "");
        if (normalized.isEmpty() && !val.isBlank()) {
            throw new SmartProtocolException(400, "invalid_request", "Invalid patient identifier");
        }
        return normalized.isEmpty() ? null : normalized;
    }

    private static boolean matchesBirthDate(Demographic demo, String expectedIsoDate) {
        return ClinicalResourceMapper.parseStrictBirthDate(demo)
                .map(dob -> expectedIsoDate.equals(dob.toString()))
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
        if (raw == null || raw.isBlank() || !raw.trim().matches("^[0-9]{1,9}$")) {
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
