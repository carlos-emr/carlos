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

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.consent.OlisConsentOverrideCoordinator;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryCriteria;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryResult;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryProfile;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryRequest;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirBundleParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisParseException;
import io.github.carlos_emr.carlos.integration.olis.service.OlisQueryGateway;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapResponse;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.hl7.fhir.r4.model.Bundle;

/**
 * {@code POST olis/query}: dispatches a clinician OLIS FHIR R4 or HL7 v2.5.1 query via
 * {@link OlisQueryGateway}, normalizes results, surfaces {@code 320}/{@code 920} consent warnings,
 * and returns a JSON payload without logging PHI.
 *
 * @since 2026-12-20
 */
public class ExecuteOlisQuery2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;
    private static final Logger LOGGER = MiscUtils.getLogger();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OlisFeatureAvailability featureAvailability;
    private final transient OlisConfigDao configDao;
    private final transient DemographicDao demographicDao;
    private final transient OlisQueryGateway queryGateway;
    private final transient OlisFhirBundleParser fhirBundleParser;
    private final transient OlisHl7v251ResponseParser hl7ResponseParser;
    private final transient OlisConsentOverrideCoordinator consentCoordinator;

    /**
     * Constructs the OLIS query execution action.
     *
     * @param securityInfoManager SecurityInfoManager RBAC privilege evaluator
     * @param featureAvailability OlisFeatureAvailability Ontario-region guard
     * @param configDao           OlisConfigDao singleton OLIS configuration DAO
     * @param demographicDao      DemographicDao patient chart DAO
     * @param queryGateway        OlisQueryGateway dual-transport OLIS query gateway
     * @param fhirBundleParser    OlisFhirBundleParser FHIR R4 bundle parser
     * @param hl7ResponseParser   OlisHl7v251ResponseParser HL7 v2.5.1 response parser
     * @param consentCoordinator  OlisConsentOverrideCoordinator PCOI/CMS consent coordinator
     */
    public ExecuteOlisQuery2Action(
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            OlisConfigDao configDao,
            DemographicDao demographicDao,
            OlisQueryGateway queryGateway,
            OlisFhirBundleParser fhirBundleParser,
            OlisHl7v251ResponseParser hl7ResponseParser,
            OlisConsentOverrideCoordinator consentCoordinator) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.demographicDao = Objects.requireNonNull(demographicDao, "demographicDao");
        this.queryGateway = Objects.requireNonNull(queryGateway, "queryGateway");
        this.fhirBundleParser = Objects.requireNonNull(fhirBundleParser, "fhirBundleParser");
        this.hl7ResponseParser = Objects.requireNonNull(hl7ResponseParser, "hl7ResponseParser");
        this.consentCoordinator = Objects.requireNonNull(consentCoordinator, "consentCoordinator");
    }

    /**
     * Executes a POST-only OLIS FHIR R4 or HL7 v2.5.1 query and writes a JSON response.
     *
     * @return String {@link #NONE}
     * @throws IOException if writing the JSON response fails
     */
    @Override
    public String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        Integer demographicNo = OlisWebReplies.parsePositiveInt(request.getParameter("demographicNo"));
        String demoParam = demographicNo == null ? null : String.valueOf(demographicNo);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, OlisPrivileges.LAB, "r", demoParam)) {
            throw new SecurityException("missing required sec object (" + OlisPrivileges.LAB + ")");
        }
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            OlisWebReplies.sendError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!featureAvailability.isAvailable()) {
            OlisWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        OlisConfig config = configDao.findSingleton().orElse(null);
        if (config == null || !config.isEnabled()) {
            OlisWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        String transport = request.getParameter("transport");
        boolean useHl7 = "HL7_SOAP".equalsIgnoreCase(transport == null ? "" : transport.trim());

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
        String hin = firstNonBlank(request.getParameter("hin"), patient != null ? patient.getHin() : null);
        LocalDate dob = parseDate(firstNonBlank(request.getParameter("birthDate"), formatDemoDob(patient)));

        OlisFhirQueryCriteria.Builder builder = OlisFhirQueryCriteria.builder()
                .demographicNo(demographicNo)
                .ontarioHin(hin)
                .patientBirthDate(dob)
                .consentOverrideUsed(Boolean.parseBoolean(request.getParameter("consentOverride")));

        String axisParam = request.getParameter("dateAxis");
        OlisFhirQueryCriteria.DateAxis axis = "specimen.collected".equalsIgnoreCase(axisParam)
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

        OlisFhirQueryResult result = queryGateway.executeFhirPatientQuery(
                request, loggedInInfo, builder.build(), null);

        List<OlisNormalizedReport> reports = new ArrayList<>();
        for (Bundle bundle : result.bundles()) {
            reports.addAll(fhirBundleParser.normalizeBundle(bundle).reports());
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", result.isCompleted());
        body.put("transport", "FHIR_R4");
        body.put("outcome", result.outcome().name());
        body.put("reauthRequired", result.reauthRequired());
        if (result.reauthRequired()) {
            body.put("reconnectPath", OneIdReturnDestination.OLIS_RESUME.resolvePath(request.getContextPath()));
            body.put("oneIdConnectPath", request.getContextPath() + "/oneId/connect?returnTo=OLIS_RESUME");
        }
        body.put("blocked320", result.consentDetection().blocked320());
        body.put("blocked920", result.consentDetection().blocked920());
        body.put("consentNotices", result.consentDetection().notices());
        body.put("warningCodes", result.consentDetection().warningCodes());
        body.put("pcoiFrameOrigins", consentCoordinator.allowedFrameOrigins());
        body.put("supportRef", result.supportRef());
        body.put("reports", reports);

        OlisWebReplies.writeJson(response, HttpServletResponse.SC_OK, body);
    }

    private void executeHl7Query(
            HttpServletRequest request,
            HttpServletResponse response,
            LoggedInInfo loggedInInfo,
            Integer demographicNo) throws IOException {
        OlisHl7QueryProfile profile = parseProfile(request.getParameter("profile"));
        Demographic patient = demographicNo != null ? demographicDao.getDemographicById(demographicNo) : null;
        String hin = firstNonBlank(request.getParameter("hin"), patient != null ? patient.getHin() : null);

        OlisHl7QueryRequest.Builder builder = OlisHl7QueryRequest.builder(profile);
        if (demographicNo != null) {
            builder.demographicNo(demographicNo);
        }
        if (hin != null && !hin.isBlank()) {
            builder.patientHin(hin);
        }
        if (patient != null) {
            builder.patientName(patient.getLastName(), patient.getFirstName())
                    .patientSex(patient.getSex());
            LocalDate dob = parseDate(formatDemoDob(patient));
            if (dob != null) {
                builder.patientDob(dob);
            }
        }
        String placerGroup = request.getParameter("placerGroupNumber");
        if (placerGroup != null && !placerGroup.isBlank()) {
            builder.placerGroupNumber(placerGroup.trim());
        }
        Instant start = parseInstantStart(request.getParameter("startDate"));
        Instant end = parseInstantEnd(request.getParameter("endDate"));
        if (start != null) {
            builder.startTimestamp(start);
        }
        if (end != null) {
            builder.endTimestamp(end);
        }
        if (Boolean.parseBoolean(request.getParameter("consentOverride"))) {
            PcoiConsentCodes.ConsentBasis basis = PcoiConsentCodes.ConsentBasis
                    .fromCode(request.getParameter("consentBasis"))
                    .orElse(PcoiConsentCodes.ConsentBasis.PATIENT_EXPRESS);
            builder.inlineConsentOverride(
                    firstNonBlank(request.getParameter("overridingLicense"), loggedInInfo.getLoggedInProviderNo()),
                    firstNonBlank(request.getParameter("overridingLicenseType"), "MDL"),
                    firstNonBlank(request.getParameter("blockIndicator"), "B"),
                    basis,
                    request.getParameter("consentReason"));
        }

        OlisSoapResponse soapResp = queryGateway.executeHl7ClinicianQuery(loggedInInfo, builder.build());
        List<OlisNormalizedReport> reports = List.of();
        List<OlisNormalizedReport.ConsentWarning> warnings = List.of();
        if (soapResp.success() && soapResp.hl7ResponsePayload() != null && !soapResp.hl7ResponsePayload().isBlank()) {
            OlisHl7v251ResponseParser.OlisHl7ParseResult parsed = hl7ResponseParser.parse(soapResp.hl7ResponsePayload());
            reports = parsed.reports();
            warnings = parsed.consentWarnings();
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", soapResp.success());
        body.put("transport", "HL7_SOAP");
        body.put("profile", profile.name());
        body.put("faultCategory", soapResp.faultCategory());
        body.put("consentWarnings", warnings);
        body.put("reports", reports);

        OlisWebReplies.writeJson(response, HttpServletResponse.SC_OK, body);
    }

    private static OlisHl7QueryProfile parseProfile(String raw) {
        if (raw == null || raw.isBlank()) {
            return OlisHl7QueryProfile.Z01;
        }
        try {
            return OlisHl7QueryProfile.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new OlisValidationException("Unsupported OLIS HL7 query profile");
        }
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

    private static Instant parseInstantStart(String raw) {
        LocalDate d = parseDate(raw);
        return d == null ? null : d.atStartOfDay().toInstant(ZoneOffset.UTC);
    }

    private static Instant parseInstantEnd(String raw) {
        LocalDate d = parseDate(raw);
        return d == null ? null : d.atTime(23, 59, 59).toInstant(ZoneOffset.UTC);
    }

    private static String formatDemoDob(Demographic patient) {
        if (patient == null || patient.getYearOfBirth() == null
                || patient.getMonthOfBirth() == null || patient.getDateOfBirth() == null) {
            return null;
        }
        return patient.getYearOfBirth().trim() + "-" + patient.getMonthOfBirth().trim()
                + "-" + patient.getDateOfBirth().trim();
    }

    private static String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) {
            return a.trim();
        }
        return b == null ? "" : b.trim();
    }
}
