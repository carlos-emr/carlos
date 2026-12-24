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
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.consent.OlisConsentOverrideCoordinator;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisInboxIngestionService;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisIngestionResult;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ObservationRecord;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.TestRequestRecord;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisParseException;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * {@code POST olis/import}: imports selected OLIS FHIR R4 or HL7 v2.5.1 result(s) into the
 * patient chart and clinician inbox via {@link OlisInboxIngestionService} ({@code _lab w}).
 *
 * <p>Never trusts client-supplied {@code overrideApplied=true} or forged HL7
 * override markers of a CARLOS copy; every override must be backed by an active server-recorded
 * {@code olis_consent_override_log} entry verified via {@link OlisConsentOverrideCoordinator}.</p>
 *
 * @since 2026-12-20
 */
public class ImportOlisResult2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OlisFeatureAvailability featureAvailability;
    private final transient OlisConfigDao configDao;
    private final transient OlisInboxIngestionService ingestionService;
    private final transient OlisHl7v251ResponseParser hl7Parser;
    private final transient OlisConsentOverrideCoordinator consentCoordinator;
    private final transient DemographicDao demographicDao;

    /**
     * Constructs the OLIS result import action.
     *
     * @param securityInfoManager SecurityInfoManager RBAC privilege evaluator
     * @param featureAvailability OlisFeatureAvailability Ontario-region guard
     * @param configDao           OlisConfigDao singleton OLIS config DAO
     * @param ingestionService    OlisInboxIngestionService OSCAR 19 inbox ingestion service
     * @param hl7Parser           OlisHl7v251ResponseParser HL7 v2.5.1 parser
     * @param consentCoordinator  OlisConsentOverrideCoordinator server-side consent override verifier
     * @param demographicDao      DemographicDao patient chart DAO
     */
    public ImportOlisResult2Action(
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            OlisConfigDao configDao,
            OlisInboxIngestionService ingestionService,
            OlisHl7v251ResponseParser hl7Parser,
            OlisConsentOverrideCoordinator consentCoordinator,
            DemographicDao demographicDao) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.ingestionService = Objects.requireNonNull(ingestionService, "ingestionService");
        this.hl7Parser = Objects.requireNonNull(hl7Parser, "hl7Parser");
        this.consentCoordinator = Objects.requireNonNull(consentCoordinator, "consentCoordinator");
        this.demographicDao = Objects.requireNonNull(demographicDao, "demographicDao");
    }

    /**
     * Persists session-referenced or posted FHIR/HL7 OLIS lab result(s) into the patient chart and
     * clinician inbox after verifying any consent override server-side.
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
        OlisPrivileges.requireClinicalAccess(securityInfoManager, loggedInInfo, "w", demographicNo);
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
        // A lab routed to a number without a chart can be opened by nobody and is listed as matched.
        if (demographicNo != null && !demographicDao.clientExists(demographicNo)) {
            LogAction.addLog(loggedInInfo, LogConst.REFUSED, LogConst.CON_OLIS, null, null,
                    "import: no chart " + demographicNo);
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST,
                    Map.of("ok", false,
                            "errorCode", "CHART_NOT_FOUND",
                            "message", LocaleUtils.getMessage(request, "olis.search.import.noChart")));
            return NONE;
        }

        String resultHandle = request.getParameter("resultHandle");
        String payload = request.getParameter("payload");
        String format = request.getParameter("format");
        boolean clientRequestedOverride = Boolean.parseBoolean(request.getParameter("overrideApplied"));
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        try {
            List<OlisIngestionResult> results;
            if (resultHandle != null && !resultHandle.isBlank()) {
                Optional<OlisSearchSessionStore.StoredSearchResult> storedOpt = OlisSearchSessionStore.lookupResult(
                        request.getSession(false), resultHandle, providerNo, demographicNo, Instant.now());
                if (storedOpt.isEmpty()) {
                    OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST,
                            Map.of("ok", false,
                                    "errorCode", "INVALID_RESULT_HANDLE",
                                    "message", "Search result session expired or invalid; please re-run the OLIS query."));
                    return NONE;
                }
                OlisSearchSessionStore.StoredSearchResult stored = storedOpt.get();
                boolean needsOverride = clientRequestedOverride || stored.overrideVerified();
                boolean verifiedOverride = false;
                if (needsOverride) {
                    verifiedOverride = consentCoordinator.hasVerifiedActiveOverride(
                            providerNo, demographicNo, stored.transport());
                    if (!verifiedOverride) {
                        refuseOverride(response, loggedInInfo, demographicNo);
                        return NONE;
                    }
                }
                results = new ArrayList<>(stored.reports().size());
                for (OlisNormalizedReport report : stored.reports()) {
                    OlisNormalizedReport safeReport = report.withOverrideApplied(verifiedOverride);
                    results.add(recorded(loggedInInfo, ingestionService.ingestNormalizedReport(
                            safeReport, demographicNo, providerNo, providerNo)));
                }
            } else {
                if (payload == null || payload.isBlank()) {
                    OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST,
                            Map.of("ok", false,
                                    "errorCode", "EMPTY_PAYLOAD",
                                    "message", "An OLIS result handle or payload is required."));
                    return NONE;
                }
                String normalizedFormat = format == null ? "" : format.trim().toUpperCase(Locale.ROOT);
                if ("HL7".equals(normalizedFormat)) {
                    List<OlisNormalizedReport> parsedList = hl7Parser.parse(payload).reports();
                    if (parsedList.isEmpty()) {
                        throw new OlisParseException("EMPTY_HL7_REPORT", "HL7 payload did not contain any OLIS report");
                    }
                    boolean payloadClaimsOverride = parsedList.stream().anyMatch(ImportOlisResult2Action::claimsOverride);
                    boolean verifiedOverride = false;
                    if (clientRequestedOverride || payloadClaimsOverride) {
                        verifiedOverride = consentCoordinator.hasVerifiedActiveOverride(
                                providerNo, demographicNo, OlisTransactionLog.Transport.HL7_SOAP);
                        if (!verifiedOverride) {
                            refuseOverride(response, loggedInInfo, demographicNo);
                            return NONE;
                        }
                    }
                    results = new ArrayList<>(parsedList.size());
                    for (OlisNormalizedReport parsed : parsedList) {
                        OlisNormalizedReport effective = parsed.withOverrideApplied(verifiedOverride);
                        results.add(recorded(loggedInInfo, ingestionService.ingestNormalizedReport(
                                effective, demographicNo, providerNo, providerNo)));
                    }
                } else {
                    boolean verifiedOverride = false;
                    if (clientRequestedOverride) {
                        verifiedOverride = consentCoordinator.hasVerifiedActiveOverride(
                                providerNo, demographicNo, OlisTransactionLog.Transport.FHIR_R4);
                        if (!verifiedOverride) {
                            refuseOverride(response, loggedInInfo, demographicNo);
                            return NONE;
                        }
                    }
                    boolean isXml = "FHIR_XML".equals(normalizedFormat) || payload.trim().startsWith("<");
                    results = ingestionService.ingestFhirBundle(
                            payload, isXml, demographicNo, providerNo, verifiedOverride, providerNo);
                    results.forEach(result -> recorded(loggedInInfo, result));
                }
            }

            List<Map<String, Object>> items = new ArrayList<>(results.size());
            for (OlisIngestionResult r : results) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("status", r.status().name());
                item.put("labNumber", r.labNumber());
                item.put("attachmentKey", r.labAttachmentReference() != null ? r.labAttachmentReference().key() : null);
                item.put("matchedDemographicNo", r.matchedDemographicNo());
                item.put("measurementsFiled", r.measurementsFiled());
                item.put("reopened", r.reopenedForAmendmentOrCancellation());
                items.add(item);
            }

            OlisWebReplies.writeJson(response, HttpServletResponse.SC_OK, Map.of("ok", true, "imported", items));
        } catch (OlisParseException invalid) {
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST,
                    Map.of("ok", false,
                            "errorCode", invalid.getErrorCode(),
                            "message", "OLIS payload could not be parsed."));
        }
        return NONE;
    }

    /** Writes the audit entry of one stored report at once: a later report of the same import can still fail. */
    private static OlisIngestionResult recorded(LoggedInInfo loggedInInfo, OlisIngestionResult result) {
        LogAction.addLog(loggedInInfo, LogConst.IMPORT, LogConst.CON_OLIS,
                Objects.toString(result.labNumber(), null),
                Objects.toString(result.matchedDemographicNo(), null), result.status().name());
        return result;
    }

    private static void refuseOverride(
            HttpServletResponse response, LoggedInInfo loggedInInfo, Integer demographicNo) throws IOException {
        LogAction.addLog(loggedInInfo, LogConst.REFUSED, LogConst.CON_OLIS, null,
                Objects.toString(demographicNo, null), "import: no verified consent override");
        OlisWebReplies.writeJson(response, HttpServletResponse.SC_FORBIDDEN,
                Map.of("ok", false,
                        "errorCode", "CONSENT_OVERRIDE_NOT_VERIFIED",
                        "message", "An active audited server-side consent override is required."));
    }

    static boolean claimsOverride(OlisNormalizedReport report) {
        if (report == null) {
            return false;
        }
        if (report.overrideApplied()) {
            return true;
        }
        for (TestRequestRecord req : report.testRequests()) {
            if (hasObservationOverride(req.observations())) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasObservationOverride(List<ObservationRecord> observations) {
        for (ObservationRecord obs : observations) {
            if (obs.sensitiveOverride() || hasObservationOverride(obs.childObservations())) {
                return true;
            }
        }
        return false;
    }
}
