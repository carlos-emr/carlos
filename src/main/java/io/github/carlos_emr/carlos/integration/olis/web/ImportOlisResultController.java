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
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.consent.OlisConsentOverrideCoordinator;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisInboxIngestionService;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisIngestionResult;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisPatientIdentity;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisPatientIdentity.Element;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisPatientResolver;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PatientSnapshot;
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
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code POST olis/import}: imports selected OLIS FHIR R4 or HL7 result(s) into the
 * patient chart and clinician inbox via {@link OlisInboxIngestionService} ({@code _lab w}).
 *
 * <p>Takes no report from the browser, only the handle of a search result. Never trusts client-supplied
 * {@code overrideApplied=true}; every override must be backed by an active server-recorded
 * {@code olis_consent_override_log} entry verified via {@link OlisConsentOverrideCoordinator}.</p>
 *
 * @since 2026-12-20
 */
@PageController
public class ImportOlisResultController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OlisFeatureAvailability featureAvailability;
    private final ObjectProvider<OlisConfigDao> configDao;
    private final ObjectProvider<OlisInboxIngestionService> ingestionService;
    private final ObjectProvider<OlisConsentOverrideCoordinator> consentCoordinator;
    private final transient DemographicDao demographicDao;
    private final ObjectProvider<OlisPatientResolver> patientResolver;

    /**
     * Constructs the OLIS result import action.
     *
     * @param securityInfoManager SecurityInfoManager RBAC privilege evaluator
     * @param featureAvailability OlisFeatureAvailability Ontario-region guard
     * @param configDao           OlisConfigDao singleton OLIS config DAO
     * @param ingestionService    OlisInboxIngestionService OSCAR 19 inbox ingestion service
     * @param consentCoordinator  OlisConsentOverrideCoordinator server-side consent override verifier
     * @param demographicDao      DemographicDao patient chart DAO
     * @param patientResolver     OlisPatientResolver follows a merged chart to the one that remains
     */
    public ImportOlisResultController(
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            ObjectProvider<OlisConfigDao> configDao,
            ObjectProvider<OlisInboxIngestionService> ingestionService,
            ObjectProvider<OlisConsentOverrideCoordinator> consentCoordinator,
            DemographicDao demographicDao,
            ObjectProvider<OlisPatientResolver> patientResolver) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.ingestionService = Objects.requireNonNull(ingestionService, "ingestionService");
        this.consentCoordinator = Objects.requireNonNull(consentCoordinator, "consentCoordinator");
        this.demographicDao = Objects.requireNonNull(demographicDao, "demographicDao");
        this.patientResolver = Objects.requireNonNull(patientResolver, "patientResolver");
    }

    /**
     * Persists the results of a search that CARLOS keeps for this session into the patient chart and
     * clinician inbox after verifying any consent override server-side. When the chart was merged into
     * another one, they go into the chart that remains. A result that names another
     * patient than the chart is left out. One that the chart cannot confirm waits for the user's
     * confirmation, which is recorded.
     *
     * @return String {@link #NONE}
     * @throws IOException if writing the JSON response fails
     */
    @RequestMapping(path = "/olis/import", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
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
        OlisConfig config = configDao.getObject().findSingleton().orElse(null);
        if (config == null || !config.isEnabled()) {
            OlisWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        // A lab routed to a number without a chart can be opened by nobody and is listed as matched.
        if (demographicNo != null && !demographicDao.clientExists(demographicNo)) {
            refuseMissingChart(request, response, loggedInInfo, demographicNo);
            return NONE;
        }

        // The results go into the chart that remains after a merge.
        Integer remainingChart = demographicNo == null ? null : patientResolver.getObject().remainingChart(demographicNo);
        boolean merged = !Objects.equals(remainingChart, demographicNo);
        if (merged) {
            OlisPrivileges.requireClinicalAccess(securityInfoManager, loggedInInfo, "w", remainingChart);
        }

        String providerNo = loggedInInfo.getLoggedInProviderNo();
        Optional<OlisSearchSessionStore.StoredSearchResult> storedOpt = OlisSearchSessionStore.lookupResult(
                request.getSession(false), request.getParameter("resultHandle"), providerNo, demographicNo, Instant.now());
        if (storedOpt.isEmpty()) {
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST,
                    Map.of("ok", false,
                            "errorCode", "INVALID_RESULT_HANDLE",
                            "message", "Search result session expired or invalid; please re-run the OLIS query."));
            return NONE;
        }
        OlisSearchSessionStore.StoredSearchResult stored = storedOpt.get();
        boolean needsOverride = Boolean.parseBoolean(request.getParameter("overrideApplied")) || stored.overrideVerified();
        boolean verifiedOverride = false;
        if (needsOverride) {
            verifiedOverride = consentCoordinator.getObject().hasVerifiedActiveOverride(
                    providerNo, demographicNo, stored.transport());
            if (!verifiedOverride) {
                refuseOverride(response, loggedInInfo, demographicNo);
                return NONE;
            }
        }

        // Without a chart the ingestion service looks for the patient's chart itself.
        Demographic chart = demographicNo == null ? null : demographicDao.getDemographicById(demographicNo);
        Demographic destination = merged ? demographicDao.getDemographicById(remainingChart) : chart;
        if (merged && destination == null) {
            refuseMissingChart(request, response, loggedInInfo, remainingChart);
            return NONE;
        }
        Predicate<PatientSnapshot> conflicts = demographicNo == null
                ? patient -> false : patientResolver.getObject().conflictsWithCardHistory(demographicNo);
        List<OlisNormalizedReport> reports = demographicNo == null ? stored.reports() : stored.reports().stream()
                .filter(report -> !OlisPatientIdentity.compare(chart, report.patient()).namesAnotherPatient())
                .filter(report -> !merged || !OlisPatientIdentity.compare(destination, report.patient()).namesAnotherPatient())
                .filter(report -> !conflicts.test(report.patient()))
                .toList();
        List<Set<Element>> open = reports.stream()
                .map(report -> demographicNo == null
                        ? Set.<Element>of() : OlisPatientIdentity.compare(chart, report.patient()).open())
                .toList();
        String details = open.stream().flatMap(Set::stream).distinct().sorted()
                .map(element -> LocaleUtils.getMessage(request, "olis.patient.element." + element))
                .collect(Collectors.joining(", "));
        if (!details.isEmpty() && !Boolean.parseBoolean(request.getParameter("patientConfirmed"))) {
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_CONFLICT,
                    Map.of("ok", false,
                            "errorCode", "PATIENT_NOT_CONFIRMED",
                            "message", LocaleUtils.getMessage(request, "olis.search.import.confirmPatient")
                                    .replace("{0}", details)));
            return NONE;
        }
        int otherPatients = stored.reports().size() - reports.size();
        if (otherPatients > 0) {
            LogAction.addLog(loggedInInfo, LogConst.REFUSED, LogConst.CON_OLIS, null, demographicNo.toString(),
                    "import: " + otherPatients + " of " + stored.reports().size() + " reports name another patient");
        }
        if (otherPatients > 0 && reports.isEmpty()) {
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_CONFLICT,
                    Map.of("ok", false,
                            "errorCode", "OTHER_PATIENT",
                            "message", LocaleUtils.getMessage(request, "olis.search.import.otherPatient")));
            return NONE;
        }

        List<Map<String, Object>> items = new ArrayList<>(reports.size());
        try {
            for (int i = 0; i < reports.size(); i++) {
                OlisNormalizedReport report = reports.get(i).withOverrideApplied(verifiedOverride);
                OlisIngestionResult r = demographicNo == null
                        ? ingestionService.getObject().ingestNormalizedReport(report, null, providerNo, providerNo)
                        : ingestionService.getObject().importIntoChart(report, demographicNo, remainingChart, providerNo);
                String confirmed = open.get(i).isEmpty() ? "" : ", patient confirmed by the user: "
                        + open.get(i).stream().map(Element::name).collect(Collectors.joining(", "));
                // At once, because a later report of the same import can still fail.
                LogAction.addLog(loggedInInfo, LogConst.IMPORT, LogConst.CON_OLIS,
                        Objects.toString(r.labNumber(), null),
                        Objects.toString(r.matchedDemographicNo(), null), r.status().name() + confirmed);
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("status", r.status().name());
                item.put("labNumber", r.labNumber());
                item.put("attachmentKey", r.labAttachmentReference() != null ? r.labAttachmentReference().key() : null);
                item.put("matchedDemographicNo", r.matchedDemographicNo());
                item.put("measurementsFiled", r.measurementsFiled());
                item.put("reopened", r.reopenedForAmendmentOrCancellation());
                items.add(item);
            }
        } catch (OlisInboxIngestionService.ChartChangedException changed) {
            LogAction.addLog(loggedInInfo, LogConst.REFUSED, LogConst.CON_OLIS, null,
                    Objects.toString(demographicNo, null), "import: chart or health card changed");
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_CONFLICT,
                    Map.of("ok", false,
                            "errorCode", "CHART_CHANGED",
                            "message", LocaleUtils.getMessage(request, "olis.search.import.unknown")));
            return NONE;
        } catch (OlisParseException invalid) {
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST,
                    Map.of("ok", false,
                            "errorCode", invalid.getErrorCode(),
                            "message", "OLIS payload could not be parsed."));
            return NONE;
        }

        OlisWebReplies.writeJson(response, HttpServletResponse.SC_OK,
                Map.of("ok", true, "imported", items, "otherPatients", otherPatients,
                        "mergedInto", merged ? remainingChart : 0));
        return NONE;
    }

    private static void refuseMissingChart(HttpServletRequest request, HttpServletResponse response,
            LoggedInInfo loggedInInfo, Integer demographicNo) throws IOException {
        LogAction.addLog(loggedInInfo, LogConst.REFUSED, LogConst.CON_OLIS, null, null,
                "import: no chart " + demographicNo);
        OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST,
                Map.of("ok", false,
                        "errorCode", "CHART_NOT_FOUND",
                        "message", LocaleUtils.getMessage(request, "olis.search.import.noChart")));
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
}
