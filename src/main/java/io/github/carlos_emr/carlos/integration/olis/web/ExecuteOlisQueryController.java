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
package io.github.carlos_emr.carlos.integration.olis.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.cms.support.OntarioHealthCards;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.consent.OlisConsentOverrideCoordinator;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryCriteria;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryResult;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryBuilder;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryProfile;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryRequest;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7RequestingHic;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisInboxIngestionService;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisObservationTime;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisPatientIdentity;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisPatientResolver;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConsentOverrideLog;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.olis.nomenclature.OlisNomenclatureLoaderService;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirBundleParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ConsentWarning;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ObservationRecord;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PatientSnapshot;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PractitionerInfo;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.TestRequestRecord;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisParseException;
import io.github.carlos_emr.carlos.integration.olis.service.OlisHl7SearchResult;
import io.github.carlos_emr.carlos.integration.olis.service.OlisHl7SearchResult.Completion;
import io.github.carlos_emr.carlos.integration.olis.service.OlisQueryGateway;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisFailureCause;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.hl7.fhir.r4.model.Bundle;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code POST olis/query}: dispatches a clinician OLIS FHIR R4 or HL7 query via
 * {@link OlisQueryGateway}, normalizes results into redacted response DTOs (never exposing
 * {@code rawHl7Message}), binds an opaque server-side {@code resultHandle} in the session for
 * import/PDF, surfaces {@code 320}/{@code 920} consent warnings, and enforces chart HIN binding.
 * Any transport but FHIR is refused before anything is sent or logged while
 * {@link OlisFeatureAvailability#isHl7TransportOffered()} says that HL7 is not offered.
 *
 * @since 2026-12-20
 */
@PageController
public class ExecuteOlisQueryController extends PageSupport {

    private static final long serialVersionUID = 1L;
    private static final Logger LOGGER = MiscUtils.getLogger();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OlisFeatureAvailability featureAvailability;
    private final ObjectProvider<OlisConfigDao> configDao;
    private final transient DemographicDao demographicDao;
    private final ObjectProvider<OlisQueryGateway> queryGateway;
    private final ObjectProvider<OlisFhirBundleParser> fhirBundleParser;
    private final ObjectProvider<OlisConsentOverrideCoordinator> consentCoordinator;
    private final ObjectProvider<OlisNomenclatureLoaderService> nomenclatureService;
    private final ObjectProvider<OlisInboxIngestionService> ingestionService;
    private final ObjectProvider<OlisPatientResolver> patientResolver;

    /**
     * Constructs the OLIS query execution action.
     *
     * @param securityInfoManager SecurityInfoManager RBAC privilege evaluator
     * @param featureAvailability OlisFeatureAvailability Ontario-region guard
     * @param configDao           OlisConfigDao singleton OLIS configuration DAO
     * @param demographicDao      DemographicDao patient chart DAO
     * @param queryGateway        OlisQueryGateway dual-transport OLIS query gateway
     * @param fhirBundleParser    OlisFhirBundleParser FHIR R4 bundle parser
     * @param consentCoordinator  OlisConsentOverrideCoordinator PCOI/CMS consent coordinator
     * @param nomenclatureService OlisNomenclatureLoaderService the clinic's copy of the provincial code lists
     * @param ingestionService    OlisInboxIngestionService knows the reports that the laboratory sent itself
     * @param patientResolver     OlisPatientResolver checks the issuer on merged charts
     */
    public ExecuteOlisQueryController(
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            ObjectProvider<OlisConfigDao> configDao,
            DemographicDao demographicDao,
            ObjectProvider<OlisQueryGateway> queryGateway,
            ObjectProvider<OlisFhirBundleParser> fhirBundleParser,
            ObjectProvider<OlisConsentOverrideCoordinator> consentCoordinator,
            ObjectProvider<OlisNomenclatureLoaderService> nomenclatureService,
            ObjectProvider<OlisInboxIngestionService> ingestionService,
            ObjectProvider<OlisPatientResolver> patientResolver) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.demographicDao = Objects.requireNonNull(demographicDao, "demographicDao");
        this.queryGateway = Objects.requireNonNull(queryGateway, "queryGateway");
        this.fhirBundleParser = Objects.requireNonNull(fhirBundleParser, "fhirBundleParser");
        this.consentCoordinator = Objects.requireNonNull(consentCoordinator, "consentCoordinator");
        this.nomenclatureService = Objects.requireNonNull(nomenclatureService, "nomenclatureService");
        this.ingestionService = Objects.requireNonNull(ingestionService, "ingestionService");
        this.patientResolver = Objects.requireNonNull(patientResolver, "patientResolver");
    }

    /**
     * Executes a POST-only OLIS FHIR R4 or HL7 query and writes a redacted JSON response.
     *
     * @return String {@link #NONE}
     * @throws IOException if writing the JSON response fails
     */
    @RequestMapping(path = "/olis/query", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        Integer demographicNo = OlisWebReplies.parsePositiveInt(request.getParameter("demographicNo"));
        OlisPrivileges.requireClinicalAccess(securityInfoManager, loggedInInfo, "r", demographicNo);
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            OlisWebReplies.sendError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!featureAvailability.isAvailable()) {
            OlisWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        OlisConfig config = configDao.getObject().findSingleton().orElse(null);
        if (config == null || !config.isEnabled()) {
            OlisWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        String rawTransport = request.getParameter("transport");
        String transport = rawTransport == null ? "" : rawTransport.trim().toUpperCase(Locale.ROOT);
        boolean useHl7 = "HL7_SOAP".equals(transport) && featureAvailability.isHl7TransportOffered();
        if (!useHl7 && !transport.isEmpty() && !"FHIR_R4".equals(transport)) {
            Map<String, Object> refused = new LinkedHashMap<>();
            refused.put("ok", false);
            refused.put("errorCode", "TRANSPORT_NOT_OFFERED");
            refused.put("message", LocaleUtils.getMessage(request, "olis.search.transport.notOffered"));
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST, refused);
            return NONE;
        }

        try {
            if (useHl7) {
                executeHl7Query(request, response, loggedInInfo, demographicNo);
            } else {
                executeFhirQuery(request, response, loggedInInfo, demographicNo);
            }
        } catch (SecurityException refused) {
            throw refused;
        } catch (OlisValidationException | OlisParseException invalid) {
            Map<String, Object> err = new LinkedHashMap<>();
            err.put("ok", false);
            err.put("errorCode", "VALIDATION_ERROR");
            err.put("message", invalid.getMessage());
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST, err);
        } catch (OlisTransportException transportErr) {
            LOGGER.warn("OLIS query transport error: category={}", transportErr.getErrorCategory());
            Map<String, Object> err = new LinkedHashMap<>();
            err.put("ok", false);
            err.put("errorCode", transportErr.getErrorCategory());
            err.put("message", "OLIS query could not be completed due to a transport error.");
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_GATEWAY, err);
        }
        return NONE;
    }

    private void executeFhirQuery(
            HttpServletRequest request,
            HttpServletResponse response,
            LoggedInInfo loggedInInfo,
            Integer demographicNo) throws IOException {
        if (demographicNo == null) {
            throw new OlisValidationException("demographicNo is required for OLIS FHIR query");
        }
        Demographic patient = demographicDao.getDemographicById(demographicNo);
        String hin = resolveVerifiedHin(request, patient);
        LocalDate dob = resolveVerifiedBirthDate(request, patient);
        boolean requestedOverride = Boolean.parseBoolean(request.getParameter("consentOverride"));

        if (requestedOverride && !consentCoordinator.getObject().hasVerifiedActiveOverride(
                loggedInInfo.getLoggedInProviderNo(), demographicNo, OlisTransactionLog.Transport.FHIR_R4)) {
            Map<String, Object> denied = new LinkedHashMap<>();
            denied.put("ok", false);
            denied.put("errorCode", "CONSENT_OVERRIDE_NOT_VERIFIED");
            denied.put("message", "An audited PCOI consent override is required before querying with override enabled.");
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_FORBIDDEN, denied);
            return;
        }

        OlisFhirQueryCriteria.Builder builder = OlisFhirQueryCriteria.builder()
                .demographicNo(demographicNo)
                .ontarioHin(hin)
                .patientBirthDate(dob)
                .consentOverrideUsed(requestedOverride);

        String axisParam = request.getParameter("dateAxis");
        OlisFhirQueryCriteria.DateAxis axis = (axisParam != null
                && "specimen.collected".equals(axisParam.trim().toLowerCase(Locale.ROOT)))
                ? OlisFhirQueryCriteria.DateAxis.SPECIMEN_COLLECTED
                : OlisFhirQueryCriteria.DateAxis.ISSUED;
        Instant start = parseInstantStart(request.getParameter("startDate"));
        Instant end = parseInstantEnd(request.getParameter("endDate"));
        builder.dateAxis(axis);
        if (start != null) {
            builder.startDate(start);
        }
        if (end != null) {
            builder.endDate(end);
        }

        List<String> reqCodes = splitCodes(request.getParameter("requestCodes"));
        if (!reqCodes.isEmpty()) {
            builder.requestCodes(reqCodes);
        }
        List<String> resCodes = splitCodes(request.getParameter("resultCodes"));
        if (!resCodes.isEmpty()) {
            builder.resultCodes(resCodes);
        }
        String status = request.getParameter("status");
        if (status != null && !status.isBlank()) {
            builder.status(status.trim());
        }
        String abnormal = request.getParameter("abnormalFlag");
        if (abnormal != null && !abnormal.isBlank()) {
            builder.abnormalFlag(abnormal.trim());
        }

        OlisFhirQueryResult result = queryGateway.getObject().executeFhirPatientQuery(
                request, loggedInInfo, builder.build(), null);

        List<OlisNormalizedReport> reports = new ArrayList<>();
        Set<String> seenFingerprints = new LinkedHashSet<>();
        for (Bundle bundle : result.bundles()) {
            for (OlisNormalizedReport parsed : fhirBundleParser.getObject().normalizeBundle(bundle, requestedOverride).reports()) {
                OlisNormalizedReport effective = requestedOverride
                        ? parsed.withOverrideApplied(true)
                        : parsed.withOverrideApplied(false);
                if (seenFingerprints.add(effective.searchResultKey())) {
                    reports.add(effective);
                }
            }
        }

        String resultHandle = OlisSearchSessionStore.storeResult(
                request.getSession(false),
                loggedInInfo.getLoggedInProviderNo(),
                demographicNo,
                OlisTransactionLog.Transport.FHIR_R4,
                reports,
                requestedOverride,
                result.isTruncated() || !result.isCompleted(),
                Instant.now());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", result.isCompleted() || result.isTruncated());
        body.put("transport", "FHIR_R4");
        body.put("format", "FHIR");
        body.put("outcome", result.outcome().name());
        body.put("transactionLogId", result.transactionLogId());
        body.put("resultHandle", resultHandle);
        body.put("reauthRequired", result.reauthRequired());
        if (result.reauthRequired()) {
            body.put("reconnectPath", OneIdReturnDestination.OLIS_RESUME.resolvePath(request.getContextPath()));
            body.put("oneIdConnectPath", request.getContextPath() + "/oneId/connect");
        }
        body.put("blocked320", result.consentDetection().blocked320());
        body.put("blocked920", result.consentDetection().blocked920());
        body.put("consentNotices", result.consentDetection().notices());
        body.put("warningCodes", result.consentDetection().warningCodes());
        body.put("pcoiFrameOrigins", consentCoordinator.getObject().allowedFrameOrigins());
        body.put("supportRef", result.supportRef());
        body.put("truncated", result.isTruncated());
        // The page shows the reports that arrived in every case, so the message has to say when they are not all.
        if (result.isTruncated()) {
            body.put("message", LocaleUtils.getMessage(request, "olis.search.results.shortened"));
        } else if (!result.isCompleted()) {
            body.put("errorCode", result.errorCategory() != null ? result.errorCategory() : result.outcome().name());
            body.put("message", reports.isEmpty()
                    ? "OLIS query did not complete (" + result.outcome().name() + ")."
                    : LocaleUtils.getMessage(request, "olis.search.results.stopped"));
        }
        body.put("reports", toReportDtos(reports, patient));

        OlisWebReplies.writeJson(response, HttpServletResponse.SC_OK, body);
    }

    private void executeHl7Query(
            HttpServletRequest request,
            HttpServletResponse response,
            LoggedInInfo loggedInInfo,
            Integer demographicNo) throws IOException {
        OlisHl7QueryProfile profile = parseProfile(request.getParameter("profile"));
        Demographic patient = demographicNo != null ? demographicDao.getDemographicById(demographicNo) : null;
        PcoiConsentCodes.ConsentBasis overrideBasis = Boolean.parseBoolean(request.getParameter("consentOverride"))
                ? consentBasisOf(request) : null;
        OlisHl7QueryRequest query;
        try {
            query = hl7QueryOf(request, loggedInInfo, demographicNo, patient, profile, overrideBasis);
        } catch (OlisValidationException incomplete) {
            if (overrideBasis != null && demographicNo != null) {
                consentCoordinator.getObject().recordHl7Result(
                        consentCoordinator.getObject().recordHl7InlineOverride(loggedInInfo.getLoggedInProviderNo(), demographicNo,
                                overrideBasis, request.getParameter("consentReason")),
                        OlisConsentOverrideLog.Hl7Result.HL7_NOT_SENT, null);
            }
            throw incomplete;
        }

        OlisHl7SearchResult result;
        try {
            result = queryGateway.getObject().executeHl7ClinicianQuery(loggedInInfo, query);
        } catch (OlisTransportException failed) {
            LOGGER.warn("OLIS query transport error: category={}", failed.getErrorCategory());
            Map<String, Object> error = new LinkedHashMap<>();
            error.put("ok", false);
            error.put("errorCode", failed.getErrorCategory());
            error.put("message", LocaleUtils.getMessage(request, OlisFailureCause.messageKey(failed.getErrorCategory())));
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_GATEWAY, error);
            return;
        }
        boolean truncated = result.completion() == Completion.SHORTENED;
        boolean stopped = result.completion() == Completion.STOPPED;
        List<OlisNormalizedReport> reports = result.reports().stream()
                .map(report -> report.withOverrideApplied(result.overrideAccepted())).toList();
        List<ConsentWarning> warnings = result.consentWarnings();

        boolean blocked920 = false;
        boolean blocked320 = false;
        List<String> notices = new ArrayList<>();
        for (ConsentWarning w : warnings) {
            if (PcoiConsentCodes.OLIS_PATIENT_BLOCK_CODE.equals(w.code())) {
                blocked920 = true;
            } else if (PcoiConsentCodes.OLIS_TEST_REQUEST_BLOCK_CODE.equals(w.code())) {
                blocked320 = true;
            }
            if (!w.canonicalNotice().isEmpty()) {
                notices.add(w.canonicalNotice());
            }
        }
        for (OlisNormalizedReport r : reports) {
            if (r.patient().patientLevelBlocked()) {
                blocked920 = true;
            } else if (r.containsBlockedData()) {
                blocked320 = true;
            }
        }

        String resultHandle = OlisSearchSessionStore.storeResult(
                request.getSession(false),
                loggedInInfo.getLoggedInProviderNo(),
                demographicNo,
                OlisTransactionLog.Transport.HL7_SOAP,
                reports,
                result.overrideAccepted(),
                truncated || stopped,
                Instant.now());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", !stopped);
        body.put("transport", "HL7_SOAP");
        body.put("format", "HL7");
        body.put("profile", profile.name());
        body.put("transactionLogId", result.transactionLogId());
        body.put("resultHandle", resultHandle);
        body.put("truncated", truncated);
        body.put("blocked320", blocked320);
        body.put("blocked920", blocked920);
        body.put("consentNotices", notices);
        body.put("consentWarnings", warnings);
        List<String> messages = new ArrayList<>();
        if (truncated) {
            messages.add(LocaleUtils.getMessage(request, "olis.search.results.shortened"));
        } else if (stopped) {
            body.put("errorCode", result.errorCategory());
            messages.add(reports.isEmpty()
                    ? causeOf(request, result) : LocaleUtils.getMessage(request, "olis.search.results.stopped"));
        }
        // A search that stopped has said more already.
        if (!stopped && overrideBasis != null && !result.overrideAccepted()) {
            messages.add(LocaleUtils.getMessage(request, "olis.search.consent.notApplied"));
        }
        if (!messages.isEmpty()) {
            body.put("message", String.join(" ", messages));
        }
        body.put("reports", toReportDtos(reports, patient));

        OlisWebReplies.writeJson(response, HttpServletResponse.SC_OK, body);
    }

    /** What OLIS itself says about a refusal is shown word for word; it can repeat a value of the query. */
    private static String causeOf(HttpServletRequest request, OlisHl7SearchResult result) {
        if (!result.refused()) {
            return LocaleUtils.getMessage(request, OlisFailureCause.messageKey(result.errorCategory()));
        }
        if (result.errors().isEmpty()) {
            return LocaleUtils.getMessage(request, "olis.search.failure.refusedWithoutReason");
        }
        String reported = result.errors().stream()
                .map(error -> error.text().isEmpty() ? error.code() : error.text() + " (" + error.code() + ")")
                .collect(Collectors.joining("; "));
        return LocaleUtils.getMessage(request, "olis.search.failure.refused") + " " + reported;
    }

    private OlisHl7QueryRequest hl7QueryOf(
            HttpServletRequest request,
            LoggedInInfo loggedInInfo,
            Integer demographicNo,
            Demographic patient,
            OlisHl7QueryProfile profile,
            PcoiConsentCodes.ConsentBasis overrideBasis) {
        OlisHl7QueryRequest.Builder builder = patientQuery(request, profile, demographicNo, patient);
        String placerGroup = request.getParameter("placerGroupNumber");
        if (placerGroup != null && !placerGroup.isBlank()) {
            builder.placerGroupNumber(placerGroup.trim())
                    .placerGroupAuthority(request.getParameter("placerGroupAuthority"));
        }
        Instant start = parseInstantStart(request.getParameter("startDate"));
        Instant end = parseInstantEnd(request.getParameter("endDate"));
        if (start != null) {
            builder.startTimestamp(start);
        }
        if (end != null) {
            builder.endTimestamp(end);
        }
        List<String> reqCodes = splitCodes(request.getParameter("requestCodes"));
        if (!reqCodes.isEmpty()) {
            builder.requestCodes(reqCodes);
        }
        List<String> resCodes = splitCodes(request.getParameter("resultCodes"));
        if (!resCodes.isEmpty()) {
            builder.resultCodes(resCodes);
        }
        if (overrideBasis != null) {
            if (demographicNo == null) {
                throw new OlisValidationException(
                        "demographicNo is required when executing an OLIS HL7 query with consent override");
            }
            addInlineOverride(builder, request, loggedInInfo.getLoggedInProvider(), overrideBasis);
        }
        return builder.build();
    }

    /** Starts an HL7 query about the patient of the chart. */
    static OlisHl7QueryRequest.Builder patientQuery(
            HttpServletRequest request, OlisHl7QueryProfile profile, Integer demographicNo, Demographic patient) {
        OlisHl7QueryRequest.Builder builder = OlisHl7QueryRequest.builder(profile)
                .patientHin(resolveVerifiedHin(request, patient))
                .patientName(patient.getLastName(), patient.getFirstName())
                .patientSex(patient.getSex());
        if (demographicNo != null) {
            builder.demographicNo(demographicNo);
        }
        LocalDate dob = parseDate(OlisPatientIdentity.birthDate(patient));
        if (dob != null) {
            builder.patientDob(dob);
        }
        return builder;
    }

    /** A request that names no basis counts as the consent of the patient. */
    private static PcoiConsentCodes.ConsentBasis consentBasisOf(HttpServletRequest request) {
        String basis = request.getParameter("consentBasis");
        if (StringUtils.isBlank(basis)) {
            return PcoiConsentCodes.ConsentBasis.PATIENT_EXPRESS;
        }
        return PcoiConsentCodes.ConsentBasis.fromCode(basis)
                .orElseThrow(() -> new OlisValidationException("Unsupported consent basis"));
    }

    /**
     * Adds the override with what OLIS wants to know about it: the licensed practitioner who overrides, and the
     * substitute decision maker or the person at risk.
     */
    private static void addInlineOverride(OlisHl7QueryRequest.Builder builder, HttpServletRequest request,
            Provider clinician, PcoiConsentCodes.ConsentBasis basis) {
        String licence = StringUtils.trimToEmpty(clinician.getPractitionerNo());
        String licenceType = OlisHl7RequestingHic.publishedLicenceType(clinician.getPractitionerNoType());
        if (licence.isEmpty() || licenceType.isEmpty()) {
            throw new OlisValidationException(LocaleUtils.getMessage(request, "olis.search.consent.noLicence"));
        }
        String risk = null;
        if (basis == PcoiConsentCodes.ConsentBasis.SDM_EXPRESS) {
            String firstName = StringUtils.trimToEmpty(request.getParameter("sdmFirstName"));
            String lastName = StringUtils.trimToEmpty(request.getParameter("sdmLastName"));
            if (firstName.isEmpty() || firstName.length() > OlisHl7QueryBuilder.MAX_DECISION_MAKER_FIRST_NAME
                    || lastName.isEmpty() || lastName.length() > OlisHl7QueryBuilder.MAX_DECISION_MAKER_LAST_NAME) {
                throw new OlisValidationException(LocaleUtils.getMessage(request, "olis.search.consent.noSdmName"));
            }
            builder.substituteDecisionMaker(firstName, lastName);
        } else if (basis == PcoiConsentCodes.ConsentBasis.EMERGENCY) {
            risk = switch (StringUtils.trimToEmpty(request.getParameter("emergencyRisk"))) {
                case "PATIENT" -> "R";
                case "OTHERS" -> "Q";
                default -> throw new OlisValidationException(
                        LocaleUtils.getMessage(request, "olis.search.consent.noRisk"));
            };
        }
        builder.inlineConsentOverride(licence, licenceType, risk, basis, request.getParameter("consentReason"));
    }

    /** Only mark a match when the chart that would receive the import also permits it. */
    private Set<PatientSnapshot> matchedPatients(List<OlisNormalizedReport> reports, Demographic chart) {
        if (chart == null || reports.isEmpty()) return Set.of();
        int open = chart.getDemographicNo();
        int remaining = patientResolver.getObject().remainingChart(open);
        Demographic destination = remaining == open ? chart : demographicDao.getDemographicById(remaining);
        if (destination == null) return Set.of();
        Predicate<PatientSnapshot> conflicts = patientResolver.getObject().conflictsWithCardHistory(open);
        return reports.stream().map(OlisNormalizedReport::patient)
                .filter(patient -> OlisPatientIdentity.compare(chart, patient).matched())
                .filter(patient -> remaining == open
                        || !OlisPatientIdentity.compare(destination, patient).namesAnotherPatient())
                .filter(conflicts.negate()).collect(Collectors.toSet());
    }

    private List<Map<String, Object>> toReportDtos(List<OlisNormalizedReport> reports, Demographic chart) {
        List<Map<String, Object>> out = new ArrayList<>(reports.size());
        Set<PatientSnapshot> matched = matchedPatients(reports, chart);
        List<OlisNormalizedReport> ofThisPatient = reports.stream()
                .filter(report -> matched.contains(report.patient())).toList();
        List<OlisNormalizedReport> fromLaboratory = ofThisPatient.isEmpty() ? List.of()
                : ingestionService.getObject().findReceivedFromLaboratory(ofThisPatient, chart.getDemographicNo());
        for (OlisNormalizedReport r : reports) {
            Map<String, Object> dto = new LinkedHashMap<>();
            dto.put("receivedFromLaboratory", fromLaboratory.stream().anyMatch(known -> known == r));
            dto.put("placerGroupNumber", r.placerGroupNumber());
            dto.put("fillerOrderNumber", r.fillerOrderNumber());
            dto.put("accessionNumber", r.accessionNumber());
            dto.put("reportStatus", r.reportStatus().name());
            dto.put("issuedTimestamp", OlisObservationTime.storedText(r.issuedTimestamp()));
            dto.put("patient", toPatientDto(r.patient(), matched.contains(r.patient())));
            dto.put("orderingProvider", nameOf(r.orderingProvider()));
            dto.put("attendingProvider", nameOf(r.attendingProvider()));
            dto.put("admittingProvider", nameOf(r.admittingProvider()));
            dto.put("copiedToProviders", r.copiedToProviders().stream().map(PractitionerInfo::formattedName).toList());
            dto.put("overrideApplied", r.overrideApplied());
            dto.put("containsBlockedData", r.containsBlockedData());
            if (r.reportingLab() != null) {
                Map<String, Object> lab = new LinkedHashMap<>();
                lab.put("identifier", r.reportingLab().identifier());
                lab.put("name", r.reportingLab().displayLabel());
                dto.put("reportingLab", lab);
            } else {
                dto.put("reportingLab", null);
            }
            dto.put("reportNotes", r.patient().patientLevelBlocked() && !r.overrideApplied()
                    ? List.of() : r.patient().patientNotes());
            List<Map<String, Object>> reqDtos = new ArrayList<>(r.testRequests().size());
            for (TestRequestRecord req : r.testRequests()) {
                boolean parentBlocked = req.testRequestBlocked() || r.patient().patientLevelBlocked();
                Map<String, Object> reqDto = new LinkedHashMap<>();
                reqDto.put("requestCode", req.requestCode());
                reqDto.put("requestName", req.parentResult() == null ? req.requestName() : req.heading());
                reqDto.put("specimenCollectedAt", OlisObservationTime.storedText(req.specimenCollectedAt()));
                reqDto.put("specimenReceivedAt", OlisObservationTime.storedText(req.specimenReceivedAt()));
                reqDto.put("specimenType", req.specimenType());
                reqDto.put("resultStatus", req.resultStatus());
                // OLIS does not send the discipline; its code list, which the clinic uploads, has one for each request.
                reqDto.put("discipline", nomenclatureService.getObject().findRequestCategoryByCode(req.requestCode())
                        .orElse(r.discipline()));
                reqDto.put("testRequestBlocked", req.testRequestBlocked());
                reqDto.put("requestNotes", (parentBlocked && !r.overrideApplied()) ? List.of() : req.displayNotes());
                reqDto.put("observations", toObservationDtos(req.observations(), parentBlocked, r.overrideApplied()));
                reqDtos.add(reqDto);
            }
            dto.put("testRequests", reqDtos);
            dto.put("consentWarnings", r.consentWarnings());
            out.add(dto);
        }
        return out;
    }

    private static Map<String, Object> toPatientDto(PatientSnapshot reported, boolean matched) {
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("name", reported.formattedFullName());
        dto.put("birthDate", reported.dob());
        dto.put("sex", reported.sex());
        dto.put("hin", reported.hin());
        dto.put("matched", matched);
        return dto;
    }

    private static String nameOf(PractitionerInfo practitioner) {
        return practitioner == null ? "" : practitioner.formattedName();
    }

    private static List<Map<String, Object>> toObservationDtos(
            List<ObservationRecord> observations,
            boolean parentBlocked,
            boolean reportOverride) {
        List<Map<String, Object>> out = new ArrayList<>(observations.size());
        for (ObservationRecord obs : observations) {
            boolean effBlocked = parentBlocked || obs.blocked();
            boolean effOverride = reportOverride || obs.sensitiveOverride();
            boolean redacted = effBlocked && !effOverride;
            String severity = "NORMAL";
            if (!redacted && !obs.isCancelled()) {
                if (obs.isCritical()) {
                    severity = "CRITICAL";
                } else if (obs.isAbnormal()) {
                    severity = "ABNORMAL";
                }
            }
            String displayValue;
            if (redacted) {
                displayValue = OlisNormalizedReport.BLOCKED_RESULT_PLACEHOLDER;
            } else if ("ED".equalsIgnoreCase(obs.valueType())) {
                displayValue = "[Embedded Document — import or print PDF to view]";
            } else {
                displayValue = obs.value();
            }
            Map<String, Object> obsDto = new LinkedHashMap<>();
            obsDto.put("observationCode", obs.observationCode());
            obsDto.put("observationName", obs.observationName());
            obsDto.put("subId", obs.subId());
            obsDto.put("valueType", obs.valueType());
            obsDto.put("value", displayValue);
            obsDto.put("units", redacted ? "" : obs.units());
            obsDto.put("referenceRange", redacted ? "" : obs.referenceRange());
            obsDto.put("abnormalFlag", redacted ? "" : obs.abnormalFlag());
            obsDto.put("severity", severity);
            obsDto.put("resultStatus", obs.resultStatus());
            obsDto.put("blocked", effBlocked);
            obsDto.put("sensitiveOverride", effOverride);
            obsDto.put("observationNotes", redacted ? List.of() : obs.observationNotes());
            obsDto.put("childObservations", toObservationDtos(obs.childObservations(), effBlocked, effOverride));
            out.add(obsDto);
        }
        return out;
    }

    /**
     * OLIS is only asked for the health number of the chart: the transaction log names the chart and not the number,
     * so it would not show that somebody else was looked up. A typed number can only confirm the one of the chart.
     */
    private static String resolveVerifiedHin(HttpServletRequest request, Demographic patient) {
        if (patient == null) {
            throw new OlisValidationException(LocaleUtils.getMessage(request, "olis.search.noChart"));
        }
        if (StringUtils.isBlank(patient.getHin())) {
            throw new OlisValidationException(LocaleUtils.getMessage(request, "olis.search.noHealthNumber"));
        }
        // OLIS files these patients under their other number, so its "nothing found" would say nothing about them.
        if (OntarioHealthCards.isIssuedElsewhere(patient)) {
            throw new OlisValidationException(LocaleUtils.getMessage(request, "olis.search.notOntarioCard"));
        }
        String chartHin = OlisPatientIdentity.healthNumber(patient.getHin());
        String submittedHin = request.getParameter("hin");
        if (StringUtils.isNotBlank(submittedHin) && !chartHin.equals(OlisPatientIdentity.healthNumber(submittedHin))) {
            throw new OlisValidationException("Submitted health card number does not match the selected patient chart");
        }
        return chartHin;
    }

    /**
     * OLIS is only asked for the date of birth of the chart, matching {@link #resolveVerifiedHin}:
     * a submitted {@code birthDate} parameter can only confirm the chart's date of birth, never
     * substitute a different patient's date of birth.
     */
    private static LocalDate resolveVerifiedBirthDate(HttpServletRequest request, Demographic patient) {
        LocalDate chartDob = parseDate(OlisPatientIdentity.birthDate(patient));
        String submitted = request.getParameter("birthDate");
        if (StringUtils.isNotBlank(submitted)) {
            LocalDate submittedDob = parseDate(submitted);
            if (chartDob == null || !chartDob.equals(submittedDob)) {
                throw new OlisValidationException(
                        "Submitted date of birth does not match the selected patient chart");
            }
        }
        return chartDob;
    }

    /** Only the queries about one patient: the other ones bring results of other people to the chart. */
    private static OlisHl7QueryProfile parseProfile(String raw) {
        return switch (StringUtils.trimToEmpty(raw).toUpperCase(Locale.ROOT)) {
            case "", "Z01" -> OlisHl7QueryProfile.Z01;
            case "Z02" -> OlisHl7QueryProfile.Z02;
            case "Z50" -> OlisHl7QueryProfile.Z50;
            default -> throw new OlisValidationException("Unsupported OLIS HL7 query profile");
        };
    }

    private static List<String> splitCodes(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        return Arrays.stream(raw.split("[,\\s]+"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private static LocalDate parseDate(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException e) {
            throw new OlisValidationException("Invalid ISO date format (expected YYYY-MM-DD)");
        }
    }

    /** The user types days of the clinic's calendar. Not every Ontario clinic is on Toronto time. */
    private static Instant parseInstantStart(String raw) {
        LocalDate d = parseDate(raw);
        return d == null ? null : d.atStartOfDay(ZoneId.systemDefault()).toInstant();
    }

    private static Instant parseInstantEnd(String raw) {
        LocalDate d = parseDate(raw);
        return d == null ? null : d.atTime(23, 59, 59).atZone(ZoneId.systemDefault()).toInstant();
    }

    private static String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) {
            return a.trim();
        }
        return b == null ? "" : b.trim();
    }
}
