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
package io.github.carlos_emr.carlos.integration.ereferral.fhir;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.demographic.data.DemographicIdentitySearch;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralActorRole;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralAppointments;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartScopeParser;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.hl7.fhir.r4.model.Appointment;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.OperationOutcome;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.QuestionnaireResponse;
import org.hl7.fhir.r4.model.Resource;
import org.hl7.fhir.r4.model.ServiceRequest;
import org.hl7.fhir.r4.model.Task;
import org.springframework.transaction.annotation.Transactional;

/**
 * SMART-protected FHIR R4 RESTful read and search service serving all 13 Ontario eReferral–eConsult
 * resource types with strict SMART v2/v1 scope enforcement, patient-context isolation, #3903
 * patient-chart RBAC, bounded pagination, and zero-PHI revoked referral tombstones.
 *
 * @since 2026-12-21
 */
@edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
        value = "IMPROPER_UNICODE",
        justification = "FHIR R4 case-insensitive search token and name prefix comparison using Locale.ROOT")
public class FhirR4RestService {

    /** All 13 supported FHIR R4 resource types exposed by CARLOS POS SMART Server. */
    public static final Set<String> SUPPORTED_TYPES = Set.of(
            "Patient", "ServiceRequest", "Task", "Appointment", "Communication",
            "Questionnaire", "QuestionnaireResponse", "DocumentReference",
            "HealthcareService", "Practitioner", "PractitionerRole",
            "Organization", "Location");

    private static final int DEFAULT_COUNT = 20;
    private static final int MAX_COUNT = 100;
    // More than any clinic has patients: a search that stopped earlier would return its last page for ever.
    private static final int MAX_OFFSET = 999_999;
    private static final int SCAN_BATCH_SIZE = 200;
    private static final int ACCESS_BATCH_SIZE = 500;
    private static final int MAX_UNSCOPED_SCAN = 2_000;
    private static final int MAX_REFERRALS_PER_SEARCH = 500;
    private static final int MAX_ALTERNATIVES = 100;
    private static final String DEFAULT_QUESTIONNAIRE_ID = "q-ontario-ereferral-intake";
    private static final String DEFAULT_QUESTIONNAIRE_URL =
            "http://ehealthontario.ca/fhir/Questionnaire/ontario-ereferral-intake";
    private static final String ERR_INVALID_REQUEST = "invalid_request";
    private static final String ERR_NOT_FOUND = "not_found";
    private static final String ERR_ACCESS_DENIED = "access_denied";
    private static final String ERR_GONE = "gone";
    private static final String ERR_INSUFFICIENT_SCOPE = "insufficient_scope";
    private static final String OUTCOME_SUCCESS = "SUCCESS";
    private static final String OUTCOME_DENIED = "DENIED";
    private static final String PARAM_PATIENT = "patient";
    private static final String PARAM_STATUS = "status";
    private static final String PARAM_IDENTIFIER = "identifier";
    private static final String PARAM_BASED_ON = "based-on";
    private static final String PARAM_ID = "_id";
    private static final String PARAM_COUNT = "_count";
    private static final String PARAM_OFFSET = "_offset";
    /** Stands for all parameters of a page whose search was sent by POST. */
    private static final String PARAM_PAGE = "_page";
    private static final String PARAM_SUBJECT = "subject";
    private static final String PARAM_FAMILY = "family";
    private static final String PARAM_GIVEN = "given";
    private static final String PARAM_BIRTH_DATE = "birthdate";
    private static final String PARAM_FOCUS = "focus";
    private static final String PARAM_CODE = "code";
    private static final Set<String> TOKEN_PARAMETERS = Set.of(PARAM_IDENTIFIER, PARAM_STATUS, PARAM_CODE);
    private static final String TYPE_PATIENT = "Patient";

    /** The record number of the referral, then the id the partner gave the appointment. */
    private static final Pattern APPOINTMENT_ID = Pattern.compile("appt-([1-9][0-9]{0,17})-.+");

    /**
     * The search parameters each type supports. Every name here must be applied by the search of
     * that type, because the self link tells the caller that it was.
     */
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

    private final SmartFeatureAvailability availability;
    private final DemographicDao demographicDao;
    private final ProviderDao providerDao;
    private final DocumentDao documentDao;
    private final CtlDocumentDao ctlDocumentDao;
    private final ClinicDAO clinicDao;
    private final EReferralRequestDao requestDao;
    private final EReferralCommunicationDao communicationDao;
    private final EReferralQuestionnaireResponseDao qrDao;
    private final SecurityInfoManager securityInfoManager;
    private final SmartAuditService auditService;
    private final FhirR4SearchPageService searchPages;

    /** Backward-compatible 9-arg constructor (fails closed on DocumentReference reads without CtlDocumentDao). */
    public FhirR4RestService(
            SmartFeatureAvailability availability,
            DemographicDao demographicDao,
            ProviderDao providerDao,
            DocumentDao documentDao,
            EReferralRequestDao requestDao,
            EReferralCommunicationDao communicationDao,
            EReferralQuestionnaireResponseDao qrDao,
            SecurityInfoManager securityInfoManager,
            SmartAuditService auditService) {
        this(
                availability,
                demographicDao,
                providerDao,
                documentDao,
                null,
                null,
                requestDao,
                communicationDao,
                qrDao,
                securityInfoManager,
                auditService,
                new FhirR4SearchPageService());
    }

    /** Full Spring-wired constructor with {@link CtlDocumentDao} ownership enforcement and {@link ClinicDAO}. */
    public FhirR4RestService(
            SmartFeatureAvailability availability,
            DemographicDao demographicDao,
            ProviderDao providerDao,
            DocumentDao documentDao,
            CtlDocumentDao ctlDocumentDao,
            ClinicDAO clinicDao,
            EReferralRequestDao requestDao,
            EReferralCommunicationDao communicationDao,
            EReferralQuestionnaireResponseDao qrDao,
            SecurityInfoManager securityInfoManager,
            SmartAuditService auditService,
            FhirR4SearchPageService searchPages) {
        this.availability = Objects.requireNonNull(availability, "availability");
        this.demographicDao = demographicDao;
        this.providerDao = providerDao;
        this.documentDao = documentDao;
        this.ctlDocumentDao = ctlDocumentDao;
        this.clinicDao = clinicDao;
        this.requestDao = Objects.requireNonNull(requestDao, "requestDao");
        this.communicationDao = communicationDao;
        this.qrDao = qrDao;
        this.securityInfoManager = securityInfoManager;
        this.auditService = auditService;
        this.searchPages = Objects.requireNonNull(searchPages, "searchPages");
    }

    /**
     * Reads a single FHIR R4 resource ({@code GET /fhir/r4/{ResourceType}/{id}}).
     */
    @Transactional(readOnly = true)
    public Resource readResource(
            SmartAuthorizationService.SmartPrincipal principal,
            String resourceType,
            String resourceId,
            String correlationId) {
        requireOntarioAndType(resourceType);
        String operation = "FHIR_READ:" + resourceType;
        try {
            ScopeContext scopeCtx = evaluateScope(principal, resourceType, 'r');
            enforceUserRight(principal, scopeCtx, resourceType);
            if (!isResourceId(resourceId)) {
                throw new SmartProtocolException(400, ERR_INVALID_REQUEST, "Invalid FHIR resource id");
            }
            LocatedRecord located = locate(resourceType, resourceId);
            if (holdsPatientRecords(resourceType)) {
                enforcePatientAccess(principal, scopeCtx, located.demographicNo());
            }
            Resource result = located.resource().get();
            recordAudit(principal, patientsOf(located.demographicNo()), operation, OUTCOME_SUCCESS, correlationId, null);
            return result;
        } catch (SmartProtocolException refusal) {
            if (refusal.getHttpStatus() == 403) {
                recordAudit(principal, patientsOf(findOwner(resourceType, resourceId)), operation, OUTCOME_DENIED,
                        correlationId, refusal.getErrorCode());
            }
            throw refusal;
        }
    }

    /**
     * A record an id leads to: the patient it belongs to, or null for a record of the clinic, and what makes the
     * resource once access has been checked.
     */
    private record LocatedRecord(Integer demographicNo, Supplier<Resource> resource) {
    }

    private LocatedRecord locate(String resourceType, String resourceId) {
        return switch (resourceType) {
            case TYPE_PATIENT -> locatePatient(resourceId);
            case "Practitioner" -> new LocatedRecord(null, () -> readPractitioner(resourceId));
            case "PractitionerRole" -> new LocatedRecord(null, () -> readPractitionerRole(resourceId));
            case "ServiceRequest" -> locateServiceRequest(resourceId);
            case "Task" -> locateTask(resourceId);
            case "Appointment" -> locateAppointment(resourceId);
            case "Communication" -> locateCommunication(resourceId);
            case "Questionnaire" -> new LocatedRecord(null, () -> readQuestionnaire(resourceId));
            case "QuestionnaireResponse" -> locateQuestionnaireResponse(resourceId);
            case "DocumentReference" -> locateDocumentReference(resourceId);
            case "Organization" -> new LocatedRecord(null, () -> readOrganization(resourceId));
            case "Location" -> new LocatedRecord(null, () -> readLocation(resourceId));
            case "HealthcareService" -> new LocatedRecord(null, () -> readHealthcareService(resourceId));
            default -> throw new SmartProtocolException(404, ERR_NOT_FOUND, "Resource not found");
        };
    }

    /** The patient a refused read was about, or null when the id leads to nobody. Only the audit learns this. */
    private Integer findOwner(String resourceType, String resourceId) {
        try {
            return isResourceId(resourceId) ? locate(resourceType, resourceId).demographicNo() : null;
        } catch (SmartProtocolException notFound) {
            return null;
        }
    }

    private static boolean holdsPatientRecords(String resourceType) {
        return TYPE_PATIENT.equals(resourceType) || SEARCH_PARAMETERS.get(resourceType).contains(PARAM_PATIENT);
    }

    private static Set<Integer> patientsOf(Integer demographicNo) {
        return demographicNo == null ? Set.of() : Set.of(demographicNo);
    }

    /**
     * Searches FHIR R4 resources ({@code GET /fhir/r4/{ResourceType}}).
     */
    @Transactional(readOnly = true)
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
     * URLs or access logs. Its {@code next} link holds a key that stands for them, see
     * {@link FhirR4SearchPageService}; the answer to that link is formed like the first one.
     *
     * <p>The answer always tells which criteria were used, as FHIR R4 search 3.1.1.6 requires: a GET
     * in its {@code self} link, a POST in an {@code OperationOutcome} entry. An unknown parameter is
     * ignored and named in neither. A search that names no patient is limited to the patient of the
     * launch, and says so. A patient value that cannot be read, or a modifier on a supported
     * parameter, is refused with 400: another patient's records must never stand in for the ones
     * the caller asked for.</p>
     */
    @Transactional(readOnly = true)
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
        requireOntarioAndType(resourceType);
        String base = (fhirBaseUrl != null && !fhirBaseUrl.isBlank()) ? fhirBaseUrl : "https://carlos.local/fhir/r4";
        try {
            return searchAllowedResources(principal, resourceType, params, base, correlationId, postSearch);
        } catch (SmartProtocolException refusal) {
            if (refusal.getHttpStatus() == 403) {
                Set<Integer> askedFor = refusal instanceof PatientRefusal ofOne ? patientsOf(ofOne.demographicNo())
                        : params == null ? Set.of() : patientsNamedBy(resourceType, params, base);
                recordAudit(principal, askedFor, "FHIR_SEARCH:" + resourceType, OUTCOME_DENIED, correlationId,
                        refusal.getErrorCode());
            }
            throw refusal;
        }
    }

    private Bundle searchAllowedResources(
            SmartAuthorizationService.SmartPrincipal principal,
            String resourceType,
            Map<String, String> params,
            String base,
            String correlationId,
            boolean postSearch) {
        ScopeContext scopeCtx = evaluateScope(principal, resourceType, 's');
        enforceUserRight(principal, scopeCtx, resourceType);
        String pageKey = params == null ? null : params.get(PARAM_PAGE);
        Map<String, String> sent = params == null ? Map.of()
                : pageKey == null ? params : openPage(principal, resourceType, params);
        int count = parseBoundedInt(sent.get(PARAM_COUNT), DEFAULT_COUNT, 1, MAX_COUNT);
        int offset = parseBoundedInt(sent.get(PARAM_OFFSET), 0, 0, MAX_OFFSET);

        Map<String, String> criteria = readSupportedCriteria(resourceType, sent);
        boolean ignoredSome = sent.keySet().stream().anyMatch(name -> name != null
                && !criteria.containsKey(name) && !PARAM_COUNT.equals(name) && !PARAM_OFFSET.equals(name));
        String launchPatientCriterion = limitToLaunchPatient(principal, scopeCtx, resourceType, criteria);
        Set<Integer> patients = readNamedPatients(criteria, base);
        for (Integer patient : patients) {
            enforcePatientAccess(principal, scopeCtx, patient);
        }
        Integer targetDemo = patients.isEmpty() ? null : patients.iterator().next();

        // All criteria must hold, and no record belongs to two patients.
        SearchPage searchPage = patients.size() > 1 ? new SearchPage(List.of(), 0) : switch (resourceType) {
            case TYPE_PATIENT -> searchPatientsPage(principal, scopeCtx, criteria, count, offset);
            case "ServiceRequest" ->
                    searchServiceRequestsPage(principal, scopeCtx, targetDemo, criteria, count, offset);
            case "Task" -> searchTasksPage(principal, scopeCtx, targetDemo, criteria, count, offset);
            case "Appointment" ->
                    slicePage(searchAppointments(principal, scopeCtx, targetDemo, criteria), offset, count);
            case "Communication" ->
                    slicePage(searchCommunications(principal, scopeCtx, targetDemo, criteria), offset, count);
            case "Questionnaire" -> slicePage(ofTheClinic(searchQuestionnaires(criteria)), offset, count);
            case "QuestionnaireResponse" ->
                    slicePage(searchQuestionnaireResponses(principal, scopeCtx, targetDemo, criteria), offset, count);
            case "DocumentReference" ->
                    slicePage(searchDocumentReferences(principal, scopeCtx, targetDemo, criteria), offset, count);
            case "Practitioner" -> slicePage(ofTheClinic(searchPractitioners(criteria)), offset, count);
            case "PractitionerRole" -> slicePage(ofTheClinic(searchPractitionerRoles(criteria)), offset, count);
            case "Organization" -> slicePage(ofTheClinic(searchOrganizations(criteria)), offset, count);
            case "Location" -> slicePage(ofTheClinic(searchLocations(criteria)), offset, count);
            case "HealthcareService" -> slicePage(ofTheClinic(searchHealthcareServices(criteria)), offset, count);
            default -> new SearchPage(List.of(), 0);
        };

        int total = searchPage.total();
        List<FoundRecord> page = searchPage.entries();
        int nextOffset = offset + page.size();

        Bundle bundle = new Bundle();
        bundle.setType(Bundle.BundleType.SEARCHSET);
        bundle.setTotal(total);
        // Never place POST _search form parameters (potential PHI such as HIN/DOB/name) into URLs.
        boolean sentByPost = postSearch || pageKey != null;
        boolean hasNext = !page.isEmpty() && nextOffset < total;
        if (sentByPost) {
            bundle.addLink().setRelation("self").setUrl(postSearch
                    ? base + "/" + resourceType + "/_search" : buildPageLink(base, resourceType, pageKey));
            if (hasNext) {
                Map<String, String> following = new TreeMap<>();
                // The names of ignored parameters are enough to say again that some were ignored.
                sent.forEach((name, value) -> following.put(name, criteria.containsKey(name) ? value : ""));
                following.put(PARAM_COUNT, String.valueOf(count));
                following.put(PARAM_OFFSET, String.valueOf(nextOffset));
                bundle.addLink().setRelation("next").setUrl(buildPageLink(
                        base, resourceType, searchPages.keep(principal, resourceType, following)));
            }
        } else {
            bundle.addLink().setRelation("self")
                    .setUrl(buildSearchLink(base, resourceType, criteria, count, offset));
            if (hasNext) {
                bundle.addLink().setRelation("next")
                        .setUrl(buildSearchLink(base, resourceType, criteria, count, nextOffset));
            }
        }
        for (FoundRecord found : page) {
            Resource res = found.resource();
            String fullUrl = base + "/" + res.fhirType() + "/" + res.getIdElement().getIdPart();
            bundle.addEntry().setFullUrl(fullUrl).setResource(res)
                    .getSearch().setMode(Bundle.SearchEntryMode.MATCH);
        }
        if (sentByPost) {
            bundle.addEntry().setResource(describeCriteria(criteria, launchPatientCriterion, ignoredSome))
                    .getSearch().setMode(Bundle.SearchEntryMode.OUTCOME);
        }

        Set<Integer> disclosed = page.stream().map(FoundRecord::demographicNo).filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (disclosed.isEmpty()) {
            disclosed = patientsNamedBy(resourceType, criteria, base);
        }
        String operation = "FHIR_SEARCH:" + resourceType;
        recordAudit(principal, disclosed, operation, OUTCOME_SUCCESS, correlationId, null);
        if (!scopeCtx.withheld().isEmpty()) {
            recordAudit(principal, scopeCtx.withheld(), operation, OUTCOME_DENIED, correlationId, ERR_ACCESS_DENIED);
        }
        return bundle;
    }

    /** The patients whose number a search names, to tell the audit whose records were asked for. */
    private static Set<Integer> patientsNamedBy(String resourceType, Map<String, String> params, String base) {
        try {
            Map<String, String> criteria = readSupportedCriteria(resourceType, params);
            if (!TYPE_PATIENT.equals(resourceType)) {
                return readNamedPatients(criteria, base);
            }
            List<String> ids = Objects.requireNonNullElse(alternativesOf(criteria, PARAM_ID), List.of());
            return ids.stream().map(FhirR4RestService::parsePositiveInt).filter(number -> number > 0)
                    .collect(Collectors.toCollection(LinkedHashSet::new));
        } catch (SmartProtocolException unreadable) {
            return Set.of();
        }
    }

    /** A resource and the patient whose record it is, or null for a record of the clinic. */
    private record FoundRecord(Integer demographicNo, Resource resource) {
    }

    private record SearchPage(List<FoundRecord> entries, int total) {
    }

    private static List<FoundRecord> ofTheClinic(List<Resource> resources) {
        return resources.stream().map(resource -> new FoundRecord(null, resource)).toList();
    }

    private static SearchPage slicePage(List<FoundRecord> matches, int offset, int count) {
        int total = matches.size();
        int fromIdx = Math.min(offset, total);
        int toIdx = Math.min(fromIdx + count, total);
        return new SearchPage(matches.subList(fromIdx, toIdx), total);
    }

    /** The parameters a page key stands for. Nothing can be added to them, so nothing is silently left out. */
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

    private static String buildSearchLink(
            String base, String resourceType, Map<String, String> criteria, int count, int offset) {
        StringBuilder url = new StringBuilder(base).append('/').append(resourceType).append('?');
        for (Map.Entry<String, String> entry : criteria.entrySet()) {
            url.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8))
                    .append('=')
                    .append(URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8))
                    .append('&');
        }
        url.append("_count=").append(count).append("&_offset=").append(offset);
        return url.toString();
    }

    /**
     * States the criteria of a POST search, whose self link must stay free of them. The values the
     * caller sent are left out, because an application may log this text.
     */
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

    /**
     * Picks the criteria this type supports, in the order of the self link. Empty and unknown
     * parameters are left out. A supported parameter with a modifier or a chain asks for something
     * else than the plain parameter, so it is refused and not ignored.
     */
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
            requireReadableValues(name, criteria.get(name));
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

    /** The alternatives of a criterion, or null when the search does not name it. */
    private static List<String> alternativesOf(Map<String, String> criteria, String name) {
        String value = criteria.get(name);
        return value == null ? null : FhirR4SearchValues.alternatives(value);
    }

    /** The ids in a criterion that takes an id or a reference, or null when the search does not name it. */
    private static List<String> referencedIds(Map<String, String> criteria, String name) {
        List<String> references = alternativesOf(criteria, name);
        return references == null ? null : references.stream()
                .map(reference -> reference.substring(reference.lastIndexOf('/') + 1)).distinct().toList();
    }

    private static Set<String> codesOf(Map<String, String> criteria, String name, String system) {
        String value = criteria.get(name);
        return value == null ? null : FhirR4SearchValues.codes(value, system);
    }

    /**
     * Adds the patient of the launch to a search that does not say whose records it wants, and to
     * every search of a token that is bound to that patient.
     *
     * @return String the criterion that was added, or null when the criteria are the caller's own
     */
    private static String limitToLaunchPatient(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            String resourceType,
            Map<String, String> criteria) {
        boolean ofPatients = TYPE_PATIENT.equals(resourceType);
        String patientCriterion = ofPatients ? PARAM_ID : PARAM_PATIENT;
        if (!SEARCH_PARAMETERS.get(resourceType).contains(patientCriterion)) {
            return null;
        }
        if (scopeCtx.patientScopedOnly()) {
            int boundPatient = requireBoundPatient(principal);
            if (criteria.containsKey(patientCriterion) || criteria.containsKey(PARAM_SUBJECT)) {
                return null;
            }
            criteria.put(patientCriterion, String.valueOf(boundPatient));
            return patientCriterion;
        }
        Set<String> ownTarget = ofPatients
                ? Set.of(PARAM_ID, PARAM_IDENTIFIER, PARAM_FAMILY)
                : Set.of(PARAM_ID, PARAM_PATIENT, PARAM_SUBJECT);
        if (principal.demographicNo() == null || principal.demographicNo() <= 0
                || criteria.keySet().stream().anyMatch(ownTarget::contains)) {
            return null;
        }
        criteria.put(patientCriterion, String.valueOf(principal.demographicNo()));
        return patientCriterion;
    }

    /** The patients named by {@code patient} and {@code subject}; two when they contradict each other. */
    private static Set<Integer> readNamedPatients(Map<String, String> criteria, String base) {
        Set<Integer> patients = new LinkedHashSet<>();
        for (String name : List.of(PARAM_PATIENT, PARAM_SUBJECT)) {
            if (criteria.containsKey(name)) {
                patients.add(readPatientReference(name, criteria.get(name), base));
            }
        }
        return patients;
    }

    /** Reads {@code 2}, {@code Patient/2} or the full address of that patient on this server. */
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

    private LocatedRecord locatePatient(String id) {
        int demoNo = parsePositiveInt(id);
        if (demoNo <= 0) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "Patient not found");
        }
        return new LocatedRecord(demoNo, () -> {
            Demographic demo = demographicDao != null ? demographicDao.getDemographicById(demoNo) : null;
            if (demo == null) {
                throw new SmartProtocolException(404, ERR_NOT_FOUND, "Patient not found");
            }
            return FhirR4RestResourceMapper.toFhirPatient(demo);
        });
    }

    private Resource readPractitioner(String id) {
        Provider provider = providerDao != null ? providerDao.getProvider(id) : null;
        if (provider == null) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "Practitioner not found");
        }
        return FhirR4RestResourceMapper.toFhirPractitioner(provider);
    }

    private Resource readPractitionerRole(String id) {
        String provNo = id.startsWith("pr-") ? id.substring(3) : id;
        Provider provider = providerDao != null ? providerDao.getProvider(provNo) : null;
        if (provider == null) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "PractitionerRole not found");
        }
        return FhirR4RestResourceMapper.toFhirPractitionerRole(provider);
    }

    private LocatedRecord locateServiceRequest(String id) {
        EReferralRequest req = requestDao.findByFhirServiceRequestId(id)
                .orElseThrow(() -> new SmartProtocolException(404, ERR_NOT_FOUND, "ServiceRequest not found"));
        return new LocatedRecord(req.getDemographicNo(), () -> {
            if (req.isRevoked()) {
                throw new SmartProtocolException(410, ERR_GONE, "ServiceRequest was revoked and PHI erased");
            }
            return FhirR4RestResourceMapper.toFhirServiceRequest(req);
        });
    }

    private LocatedRecord locateTask(String id) {
        String srId = id.startsWith("task-") ? id.substring("task-".length()) : id;
        EReferralRequest req = requestDao.findByFhirServiceRequestId(srId)
                .orElseThrow(() -> new SmartProtocolException(404, ERR_NOT_FOUND, "Task not found"));
        return new LocatedRecord(req.getDemographicNo(), () -> {
            if (req.isRevoked()) {
                throw new SmartProtocolException(410, ERR_GONE, "Task refers to a revoked ServiceRequest");
            }
            return FhirR4RestResourceMapper.toFhirTask(req);
        });
    }

    private LocatedRecord locateAppointment(String id) {
        EReferralRequest req = findReferralOfAppointment(id)
                .orElseThrow(() -> new SmartProtocolException(404, ERR_NOT_FOUND, "Appointment not found"));
        Resource found = appointmentsOf(req).filter(appt -> id.equals(appt.getIdElement().getIdPart())).findFirst()
                .orElseThrow(() -> new SmartProtocolException(404, ERR_NOT_FOUND, "Appointment not found"));
        return new LocatedRecord(req.getDemographicNo(), () -> found);
    }

    /** Reads the referral from an id that {@link FhirR4RestResourceMapper#toFhirAppointment} gave. */
    private Optional<EReferralRequest> findReferralOfAppointment(String appointmentId) {
        Matcher id = APPOINTMENT_ID.matcher(appointmentId);
        return id.matches() ? Optional.ofNullable(requestDao.find(Long.valueOf(id.group(1)))) : Optional.empty();
    }

    /** The referrals behind the ids of a search that this caller may see. Several ids can belong to one referral. */
    private List<EReferralRequest> eachAllowedOnce(
            SmartAuthorizationService.SmartPrincipal principal, ScopeContext scopeCtx, Stream<EReferralRequest> named) {
        Map<Long, EReferralRequest> byId = new LinkedHashMap<>();
        named.filter(Objects::nonNull).forEach(referral -> byId.putIfAbsent(referral.getId(), referral));
        return byId.values().stream()
                .filter(referral -> isNamedPatientAllowed(principal, scopeCtx, referral.getDemographicNo())).toList();
    }

    /** The appointments a partner reported for this referral. The status of a referral never stands for one. */
    private static Stream<Appointment> appointmentsOf(EReferralRequest req) {
        return req.isRevoked() ? Stream.empty() : EReferralAppointments.read(req.getAppointmentsJson()).stream()
                .map(stored -> FhirR4RestResourceMapper.toFhirAppointment(stored, req));
    }

    private LocatedRecord locateCommunication(String id) {
        if (communicationDao == null) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "Communication not found");
        }
        EReferralCommunication comm = communicationDao.findByFhirCommunicationId(id)
                .orElseThrow(() -> new SmartProtocolException(404, ERR_NOT_FOUND, "Communication not found"));
        EReferralRequest parent = requestDao.find(comm.getEreferralRequestId());
        if (parent == null) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "Communication parent ServiceRequest not found");
        }
        return new LocatedRecord(parent.getDemographicNo(), () -> {
            if (parent.isRevoked() || comm.isPayloadRedacted()) {
                throw new SmartProtocolException(410, ERR_GONE, "Communication was redacted on revocation");
            }
            return FhirR4RestResourceMapper.toFhirCommunication(comm, parent);
        });
    }

    private Resource readQuestionnaire(String id) {
        if (DEFAULT_QUESTIONNAIRE_ID.equals(id)) {
            return FhirR4RestResourceMapper.toFhirQuestionnaire(
                    DEFAULT_QUESTIONNAIRE_ID, DEFAULT_QUESTIONNAIRE_URL, "Ontario eReferral Intake Questionnaire");
        }
        throw new SmartProtocolException(404, ERR_NOT_FOUND, "Questionnaire not found");
    }

    private LocatedRecord locateQuestionnaireResponse(String id) {
        if (qrDao == null) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "QuestionnaireResponse not found");
        }
        EReferralQuestionnaireResponse row = qrDao.findByFhirQrId(id)
                .orElseThrow(() -> new SmartProtocolException(404, ERR_NOT_FOUND, "QuestionnaireResponse not found"));
        EReferralRequest parent = requestDao.find(row.getEreferralRequestId());
        if (parent == null) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "QuestionnaireResponse parent ServiceRequest not found");
        }
        return new LocatedRecord(parent.getDemographicNo(), () -> {
            if (parent.isRevoked() || row.getResponseJson() == null) {
                throw new SmartProtocolException(410, ERR_GONE, "QuestionnaireResponse erased on revocation");
            }
            return FhirR4RestResourceMapper.toFhirQuestionnaireResponse(row, parent);
        });
    }

    private LocatedRecord locateDocumentReference(String id) {
        int docNo = parsePositiveInt(id);
        if (docNo <= 0 || documentDao == null || ctlDocumentDao == null) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "DocumentReference not found");
        }
        Document doc = documentDao.getDocument(String.valueOf(docNo));
        if (doc == null || doc.getStatus() == 'D') {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "DocumentReference not found");
        }
        List<CtlDocument> links = ctlDocumentDao.findByDocumentNoAndModule(docNo, "demographic");
        Integer owningDemo = resolveSingleDocumentOwner(links);
        if (owningDemo == null || owningDemo <= 0) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "DocumentReference not linked to a single patient");
        }
        return new LocatedRecord(owningDemo, () -> FhirR4RestResourceMapper.toFhirDocumentReference(doc, owningDemo));
    }

    private Resource readOrganization(String id) {
        if (!FhirR4RestResourceMapper.LOCAL_ORGANIZATION_ID.equals(id)) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "Organization not found");
        }
        Clinic clinic = clinicDao != null ? clinicDao.getClinic() : null;
        return FhirR4RestResourceMapper.toFhirOrganization(clinic);
    }

    private Resource readLocation(String id) {
        if (!FhirR4RestResourceMapper.LOCAL_LOCATION_ID.equals(id)) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "Location not found");
        }
        Clinic clinic = clinicDao != null ? clinicDao.getClinic() : null;
        return FhirR4RestResourceMapper.toFhirLocation(clinic);
    }

    private Resource readHealthcareService(String id) {
        if (!FhirR4RestResourceMapper.LOCAL_HEALTHCARE_SERVICE_ID.equals(id)) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "HealthcareService not found");
        }
        Clinic clinic = clinicDao != null ? clinicDao.getClinic() : null;
        return FhirR4RestResourceMapper.toFhirHealthcareService(clinic);
    }

    private static Integer resolveSingleDocumentOwner(List<CtlDocument> links) {
        if (links == null || links.isEmpty()) {
            return null;
        }
        Integer resolved = null;
        for (CtlDocument link : links) {
            if (link == null || link.getId() == null) {
                continue;
            }
            Integer modId = link.getId().getModuleId();
            if (modId == null || modId <= 0) {
                continue;
            }
            if (resolved == null) {
                resolved = modId;
            } else if (!resolved.equals(modId)) {
                return null;
            }
        }
        return resolved;
    }

    private SearchPage searchPatientsPage(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            Map<String, String> params,
            int count,
            int offset) {
        if (demographicDao == null) {
            return new SearchPage(List.of(), 0);
        }
        Set<Integer> named = findNamedPatients(principal, scopeCtx, params);
        String birthDates = params.get(PARAM_BIRTH_DATE);
        DemographicIdentitySearch identity = new DemographicIdentitySearch(
                named,
                Objects.requireNonNullElse(alternativesOf(params, PARAM_FAMILY), List.of()),
                Objects.requireNonNullElse(alternativesOf(params, PARAM_GIVEN), List.of()),
                birthDates == null ? List.of() : FhirR4SearchValues.birthDates(birthDates));
        List<Integer> found;
        if (!identity.asksNothing()) {
            found = demographicDao.findNumbersByIdentity(identity);
        } else {
            found = named == null ? List.of() : List.copyOf(named);
        }
        // Named patients were checked when they were found.
        List<Integer> allowed = named != null ? found : allowedPatients(principal, scopeCtx, found);
        int from = Math.min(offset, allowed.size());
        int to = Math.min(from + count, allowed.size());
        List<FoundRecord> page = allowed.subList(from, to).stream()
                .map(demographicDao::getDemographicById)
                .filter(Objects::nonNull)
                .map(demographic -> new FoundRecord(
                        demographic.getDemographicNo(), FhirR4RestResourceMapper.toFhirPatient(demographic)))
                .toList();
        return new SearchPage(page, allowed.size());
    }

    /**
     * The patients a search names by id or by health card number, as far as the caller may see them. An id the caller
     * may not see is refused, as when it is read.
     *
     * @return Set the demographic numbers in the order found, or null when the search names no patient this way
     */
    private Set<Integer> findNamedPatients(
            SmartAuthorizationService.SmartPrincipal principal, ScopeContext scopeCtx, Map<String, String> params) {
        List<String> ids = alternativesOf(params, PARAM_ID);
        List<FhirR4SearchValues.Token> healthNumbers =
                params.containsKey(PARAM_IDENTIFIER) ? FhirR4SearchValues.tokens(params.get(PARAM_IDENTIFIER)) : null;
        if (ids == null && healthNumbers == null) {
            return null;
        }
        List<Demographic> candidates = new ArrayList<>();
        if (ids != null) {
            for (String id : ids) {
                int demographicNo = parsePositiveInt(id);
                if (demographicNo > 0 && id.equals(String.valueOf(demographicNo))) {
                    enforcePatientAccess(principal, scopeCtx, demographicNo);
                    candidates.add(demographicDao.getDemographicById(demographicNo));
                }
            }
        } else {
            // A number may be typed with spaces or dashes, and a chart may hold it that way.
            healthNumbers.stream().map(FhirR4SearchValues.Token::value)
                    .flatMap(number -> Stream.of(number, toPlainHealthNumber(number))).distinct()
                    .forEach(number -> candidates.addAll(demographicDao.searchByHealthCard(number)));
        }
        return candidates.stream()
                .filter(Objects::nonNull)
                .filter(patient -> healthNumbers == null
                        || matchesIdentifier(healthNumbers, FhirR4RestResourceMapper.toFhirPatient(patient)))
                .filter(patient -> ids != null
                        || isNamedPatientAllowed(principal, scopeCtx, patient.getDemographicNo()))
                .map(Demographic::getDemographicNo)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /** Asks for many Patients at once what {@link #isPatientAllowed} asks for one. They need the chart alone. */
    private List<Integer> allowedPatients(
            SmartAuthorizationService.SmartPrincipal principal, ScopeContext scopeCtx, List<Integer> patients) {
        if (scopeCtx.patientScopedOnly() || isBackendService(principal, scopeCtx)
                || securityInfoManager == null || principal.providerNo() == null) {
            return patients.stream().filter(patient -> isPatientAllowed(principal, scopeCtx, patient)).toList();
        }
        List<Integer> allowed = new ArrayList<>();
        for (int from = 0; from < patients.size(); from += ACCESS_BATCH_SIZE) {
            List<Integer> batch = patients.subList(from, Math.min(from + ACCESS_BATCH_SIZE, patients.size()));
            allowed.addAll(SmartPrivileges.withPatientChartAccess(
                    securityInfoManager, toLoggedInInfo(principal), batch));
        }
        return allowed;
    }

    /**
     * Compares FHIR tokens with the identifiers that are returned: {@code system|value} needs that
     * system, {@code |value} an identifier without one, and {@code value} alone matches in any system.
     */
    private static boolean matchesIdentifier(List<FhirR4SearchValues.Token> tokens, Patient patient) {
        return patient.getIdentifier().stream().anyMatch(identifier -> tokens.stream().anyMatch(token ->
                toPlainHealthNumber(token.value()).equals(identifier.getValue())
                        && (token.system() == null
                                || token.system().equals(Objects.requireNonNullElse(identifier.getSystem(), "")))));
    }

    private static String toPlainHealthNumber(String number) {
        return number.replaceAll("[^0-9A-Za-z]", "");
    }

    private SearchPage searchServiceRequestsPage(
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

    private SearchPage searchTasksPage(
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

    private static Function<EReferralRequest, FoundRecord> ofPatient(Function<EReferralRequest, Resource> mapper) {
        return req -> new FoundRecord(req.getDemographicNo(), mapper.apply(req));
    }

    /** The stored workflows whose Task is returned with one of these codes. */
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

    /** The referrals with these ids, without the revoked ones and those that are not for this caller. */
    private Stream<EReferralRequest> findNamedReferrals(
            List<String> serviceRequestIds,
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx) {
        // The database compares ids without regard to case; FHIR ids are case-sensitive.
        return serviceRequestIds.stream()
                .flatMap(id -> requestDao.findByFhirServiceRequestId(id).stream()
                        .filter(req -> id.equals(req.getFhirServiceRequestId())))
                .filter(req -> !req.isRevoked())
                .filter(req -> isNamedPatientAllowed(principal, scopeCtx, req.getDemographicNo()));
    }

    private SearchPage searchActiveReferralsPage(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            EReferralRequestCriteria wanted,
            int count,
            int offset,
            Function<EReferralRequest, FoundRecord> mapper) {
        if (wanted.demographicNo() != null) {
            if (!isPatientAllowed(principal, scopeCtx, wanted.demographicNo())) {
                return new SearchPage(List.of(), 0);
            }
            return directSqlActiveReferralsPage(wanted, count, offset, mapper);
        }
        if (isBackendService(principal, scopeCtx)) {
            return directSqlActiveReferralsPage(wanted, count, offset, mapper);
        }

        // Bounded batch scan for user-scoped queries without patient filter: avoids unbounded
        // maxResults=0 while computing exact authorized totals without leaking denied-patient counts.
        List<EReferralRequest> authorized = new ArrayList<>();
        int scanned = 0;
        while (scanned < MAX_UNSCOPED_SCAN) {
            List<EReferralRequest> batch = requestDao.searchActive(wanted, scanned, SCAN_BATCH_SIZE);
            if (batch == null || batch.isEmpty()) {
                break;
            }
            for (EReferralRequest req : batch) {
                if (req != null && !req.isRevoked()
                        && isPatientAllowed(principal, scopeCtx, req.getDemographicNo())) {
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
        return new SearchPage(authorized.subList(from, to).stream().map(mapper).toList(), authorized.size());
    }

    private SearchPage directSqlActiveReferralsPage(
            EReferralRequestCriteria wanted,
            int count,
            int offset,
            Function<EReferralRequest, FoundRecord> mapper) {
        long totalLong = requestDao.countActive(wanted);
        int total = (int) Math.min(Integer.MAX_VALUE, Math.max(0L, totalLong));
        if (total == 0 || offset >= total) {
            return new SearchPage(List.of(), total);
        }
        List<EReferralRequest> rows = requestDao.searchActive(wanted, offset, count);
        List<FoundRecord> out = new ArrayList<>();
        if (rows != null) {
            for (EReferralRequest req : rows) {
                if (req != null && !req.isRevoked()) {
                    out.add(mapper.apply(req));
                }
            }
        }
        return new SearchPage(out, total);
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
                batch = requestDao.searchActive(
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
                            .map(comm -> requestDao.find(comm.getEreferralRequestId())));
        } else if (targetDemo != null) {
            parents = requestDao.searchActive(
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
        if (qrDao == null) {
            return List.of();
        }
        List<String> ids = alternativesOf(params, PARAM_ID);
        List<EReferralRequest> parents;
        if (ids != null) {
            parents = eachAllowedOnce(principal, scopeCtx,
                    ids.stream().map(qrDao::findByFhirQrId).flatMap(Optional::stream)
                            .map(row -> requestDao.find(row.getEreferralRequestId())));
        } else if (targetDemo != null) {
            parents = requestDao.searchActive(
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
                    if (questionnaires != null && !questionnaires.contains(row.getQuestionnaireUrl())) {
                        continue;
                    }
                    QuestionnaireResponse response =
                            FhirR4RestResourceMapper.toFhirQuestionnaireResponse(row, parent);
                    if (statuses == null
                            || (response.hasStatus() && statuses.contains(response.getStatus().toCode()))) {
                        out.add(new FoundRecord(parent.getDemographicNo(), response));
                    }
                }
            }
        }
        return out;
    }

    private List<FoundRecord> searchDocumentReferences(
            SmartAuthorizationService.SmartPrincipal principal,
            ScopeContext scopeCtx,
            Integer targetDemo,
            Map<String, String> params) {
        if (documentDao == null) {
            return List.of();
        }
        List<String> ids = alternativesOf(params, PARAM_ID);
        if (ids != null) {
            return ids.stream().flatMap(id -> findNamedDocument(principal, scopeCtx, targetDemo, id).stream()).toList();
        }
        if (targetDemo == null) {
            return List.of();
        }
        List<Document> docs = documentDao.findByDemographicAndDoctype(targetDemo, DocumentDao.DocumentType.ECONSULT);
        List<FoundRecord> out = new ArrayList<>();
        if (docs != null) {
            for (Document doc : docs) {
                if (doc != null && doc.getStatus() != 'D') {
                    out.add(new FoundRecord(
                            targetDemo, FhirR4RestResourceMapper.toFhirDocumentReference(doc, targetDemo)));
                }
            }
        }
        return out;
    }

    /** What a read of this document returns, or nothing where the read would be refused. */
    private List<FoundRecord> findNamedDocument(
            SmartAuthorizationService.SmartPrincipal principal, ScopeContext scopeCtx, Integer targetDemo, String id) {
        LocatedRecord located;
        try {
            located = locateDocumentReference(id);
        } catch (SmartProtocolException notFound) {
            return List.of();
        }
        Integer owner = located.demographicNo();
        if (!isNamedPatientAllowed(principal, scopeCtx, owner) || (targetDemo != null && !targetDemo.equals(owner))) {
            return List.of();
        }
        Resource found = located.resource().get();
        return id.equals(found.getIdElement().getIdPart()) ? List.of(new FoundRecord(owner, found)) : List.of();
    }

    private List<Resource> searchQuestionnaires(Map<String, String> params) {
        List<String> urls = alternativesOf(params, "url");
        List<String> ids = alternativesOf(params, PARAM_ID);
        Map<String, Resource> byId = new LinkedHashMap<>();
        if ((ids == null || ids.contains(DEFAULT_QUESTIONNAIRE_ID))
                && (urls == null || urls.contains(DEFAULT_QUESTIONNAIRE_URL))) {
            byId.put(DEFAULT_QUESTIONNAIRE_ID, FhirR4RestResourceMapper.toFhirQuestionnaire(
                    DEFAULT_QUESTIONNAIRE_ID, DEFAULT_QUESTIONNAIRE_URL, "Ontario eReferral Intake Questionnaire"));
        }
        return new ArrayList<>(byId.values());
    }

    private List<Resource> searchOrganizations(Map<String, String> params) {
        List<String> ids = alternativesOf(params, PARAM_ID);
        if (ids != null && !ids.contains(FhirR4RestResourceMapper.LOCAL_ORGANIZATION_ID)) {
            return List.of();
        }
        Clinic clinic = clinicDao != null ? clinicDao.getClinic() : null;
        return List.of(FhirR4RestResourceMapper.toFhirOrganization(clinic));
    }

    private List<Resource> searchLocations(Map<String, String> params) {
        List<String> ids = alternativesOf(params, PARAM_ID);
        if (ids != null && !ids.contains(FhirR4RestResourceMapper.LOCAL_LOCATION_ID)) {
            return List.of();
        }
        Clinic clinic = clinicDao != null ? clinicDao.getClinic() : null;
        return List.of(FhirR4RestResourceMapper.toFhirLocation(clinic));
    }

    private List<Resource> searchHealthcareServices(Map<String, String> params) {
        List<String> ids = alternativesOf(params, PARAM_ID);
        if (ids != null && !ids.contains(FhirR4RestResourceMapper.LOCAL_HEALTHCARE_SERVICE_ID)) {
            return List.of();
        }
        Clinic clinic = clinicDao != null ? clinicDao.getClinic() : null;
        return List.of(FhirR4RestResourceMapper.toFhirHealthcareService(clinic));
    }

    private List<Resource> searchPractitioners(Map<String, String> params) {
        if (providerDao == null) {
            return List.of();
        }
        List<String> ids = alternativesOf(params, PARAM_ID);
        return ids == null ? List.of() : ids.stream().map(providerDao::getProvider).filter(Objects::nonNull)
                .map(provider -> (Resource) FhirR4RestResourceMapper.toFhirPractitioner(provider)).toList();
    }

    private List<Resource> searchPractitionerRoles(Map<String, String> params) {
        if (providerDao == null) {
            return List.of();
        }
        List<String> practitioners = referencedIds(params, "practitioner");
        List<String> ids = alternativesOf(params, PARAM_ID);
        if (practitioners == null && ids == null) {
            return List.of();
        }
        List<String> providerNos = practitioners != null ? practitioners
                : ids.stream().map(id -> id.replaceFirst("^pr-", "")).distinct().toList();
        return providerNos.stream().map(providerDao::getProvider).filter(Objects::nonNull)
                .map(provider -> (Resource) FhirR4RestResourceMapper.toFhirPractitionerRole(provider))
                .filter(role -> ids == null || ids.contains(role.getIdElement().getIdPart()))
                .toList();
    }

    /**
     * What the scopes of one request allow.
     *
     * @param resourceType String the type the request asks for
     * @param withheld     Set collects the patients whose record the request named but may not see, for the audit
     */
    private record ScopeContext(
            String resourceType,
            boolean patientAllowed,
            boolean userAllowed,
            boolean systemAllowed,
            Set<Integer> withheld) {
        boolean patientScopedOnly() {
            return patientAllowed && !userAllowed && !systemAllowed;
        }

        boolean systemOnly() {
            return systemAllowed && !patientAllowed && !userAllowed;
        }
    }

    private ScopeContext evaluateScope(
            SmartAuthorizationService.SmartPrincipal principal, String resourceType, char permission) {
        if (principal == null || principal.grantedScopes() == null || principal.grantedScopes().isBlank()) {
            throw new SmartProtocolException(403, ERR_INSUFFICIENT_SCOPE, "SMART resource scope required");
        }
        List<SmartScopeParser.ParsedScope> scopes = SmartScopeParser.parse(principal.grantedScopes());
        boolean patientOk = scopes.stream().anyMatch(s ->
                PARAM_PATIENT.equals(s.context()) && s.allows(resourceType, permission));
        boolean userOk = scopes.stream().anyMatch(s ->
                "user".equals(s.context()) && s.allows(resourceType, permission));
        boolean systemOk = scopes.stream().anyMatch(s ->
                "system".equals(s.context()) && s.allows(resourceType, permission));
        if (!patientOk && !userOk && !systemOk) {
            throw new SmartProtocolException(
                    403, ERR_INSUFFICIENT_SCOPE, "Token lacks required SMART scope for " + resourceType);
        }
        return new ScopeContext(resourceType, patientOk, userOk, systemOk, new LinkedHashSet<>());
    }

    /** A backend service has no user behind it. What it may read is settled by its scopes alone. */
    private void enforceUserRight(
            SmartAuthorizationService.SmartPrincipal principal, ScopeContext scopeCtx, String resourceType) {
        if (isBackendService(principal, scopeCtx)) {
            return;
        }
        if (securityInfoManager == null || !SmartPrivileges.mayReadResourceType(
                securityInfoManager, toLoggedInInfo(principal), resourceType, null)) {
            throw new SmartProtocolException(
                    403, ERR_ACCESS_DENIED, "The user of this application may not read " + resourceType);
        }
    }

    private static boolean isBackendService(
            SmartAuthorizationService.SmartPrincipal principal, ScopeContext scopeCtx) {
        return scopeCtx.systemOnly() && (principal.providerNo() == null || principal.providerNo().isBlank());
    }

    private void enforcePatientAccess(
            SmartAuthorizationService.SmartPrincipal principal, ScopeContext scopeCtx, Integer demographicNo) {
        if (demographicNo == null || demographicNo <= 0) {
            throw new SmartProtocolException(403, ERR_ACCESS_DENIED, "Valid patient context is required");
        }
        if (scopeCtx.patientScopedOnly() && requireBoundPatient(principal) != demographicNo) {
            throw new PatientRefusal(demographicNo, "Patient-scoped token cannot read another patient");
        }
        if (!isBackendService(principal, scopeCtx) && !isUserAuthorized(principal, scopeCtx, demographicNo)) {
            throw new PatientRefusal(demographicNo, "Clinician may not read these records of the patient");
        }
    }

    /** Refuses the record of one patient, whom the audit has to name. */
    private static final class PatientRefusal extends SmartProtocolException {

        private static final long serialVersionUID = 1L;
        private final int demographicNo;

        PatientRefusal(int demographicNo, String description) {
            super(403, ERR_ACCESS_DENIED, description);
            this.demographicNo = demographicNo;
        }

        int demographicNo() {
            return demographicNo;
        }
    }

    /** Asks whether a record the request named may be shown, and remembers for the audit when it may not. */
    private boolean isNamedPatientAllowed(
            SmartAuthorizationService.SmartPrincipal principal, ScopeContext scopeCtx, Integer demographicNo) {
        boolean allowed = isPatientAllowed(principal, scopeCtx, demographicNo);
        if (!allowed && demographicNo != null) {
            scopeCtx.withheld().add(demographicNo);
        }
        return allowed;
    }

    private boolean isPatientAllowed(
            SmartAuthorizationService.SmartPrincipal principal, ScopeContext scopeCtx, Integer demographicNo) {
        if (demographicNo == null || demographicNo <= 0) {
            return false;
        }
        if (scopeCtx.patientScopedOnly()) {
            return Objects.equals(principal.demographicNo(), demographicNo)
                    && isUserAuthorized(principal, scopeCtx, demographicNo);
        }
        if (isBackendService(principal, scopeCtx)) {
            return true;
        }
        return isUserAuthorized(principal, scopeCtx, demographicNo);
    }

    /** Asks for the chart of the patient and for the right to the records of the requested type in it. */
    private boolean isUserAuthorized(
            SmartAuthorizationService.SmartPrincipal principal, ScopeContext scopeCtx, int demographicNo) {
        if (securityInfoManager == null
                || principal == null
                || principal.providerNo() == null
                || principal.providerNo().isBlank()) {
            return false;
        }
        LoggedInInfo user = toLoggedInInfo(principal);
        return SmartPrivileges.hasPatientChartAccess(securityInfoManager, user, demographicNo)
                && SmartPrivileges.mayReadResourceType(
                        securityInfoManager, user, scopeCtx.resourceType(), demographicNo);
    }

    private static LoggedInInfo toLoggedInInfo(SmartAuthorizationService.SmartPrincipal principal) {
        LoggedInInfo user = new LoggedInInfo();
        Provider provider = new Provider();
        provider.setProviderNo(principal.providerNo());
        user.setLoggedInProvider(provider);
        return user;
    }

    private static int requireBoundPatient(SmartAuthorizationService.SmartPrincipal principal) {
        if (principal.demographicNo() == null || principal.demographicNo() <= 0) {
            throw new SmartProtocolException(403, ERR_ACCESS_DENIED, "Patient launch context missing");
        }
        return principal.demographicNo();
    }

    private void requireOntarioAndType(String resourceType) {
        if (!availability.isOntarioBillingRegion()) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "FHIR R4 API disabled outside Ontario");
        }
        if (resourceType == null || !SUPPORTED_TYPES.contains(resourceType)) {
            throw new SmartProtocolException(404, ERR_NOT_FOUND, "Unsupported FHIR R4 resource type");
        }
    }

    private void recordAudit(
            SmartAuthorizationService.SmartPrincipal principal,
            Set<Integer> patients,
            String operation,
            String outcome,
            String correlationId,
            String errorCategory) {
        if (auditService != null && principal != null) {
            auditService.recordForEachPatient(
                    principal.providerNo(),
                    patients,
                    operation,
                    EReferralActorRole.POS_SMART_SERVER.getWireCode(),
                    principal.clientId(),
                    outcome,
                    correlationId,
                    errorCategory);
        }
    }

    private static boolean isResourceId(String raw) {
        return raw != null && raw.matches("^[A-Za-z0-9._-]{1,128}$");
    }

    private static int parsePositiveInt(String raw) {
        if (raw == null || raw.isBlank() || !raw.trim().matches("^[0-9]{1,9}$")) {
            return -1;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    private static int parseBoundedInt(String raw, int fallback, int min, int max) {
        if (raw == null || raw.isBlank() || !raw.trim().matches("^[0-9]{1,6}$")) {
            return fallback;
        }
        int parsed = Integer.parseInt(raw.trim());
        return Math.max(min, Math.min(parsed, max));
    }
}
