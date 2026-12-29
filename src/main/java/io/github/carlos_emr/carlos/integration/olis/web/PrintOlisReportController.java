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

import ca.uhn.hl7v2.HL7Exception;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.enumerator.LabType;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.consent.OlisConsentOverrideCoordinator;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirBundleParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ObservationRecord;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.TestRequestRecord;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisParseException;
import io.github.carlos_emr.carlos.integration.olis.pdf.OlisLabPdfComposer;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.OlisHl7DisplayHandler;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code GET/POST olis/pdf}: streams an OntarioMD OLIS report PDF composed via
 * {@link OlisLabPdfComposer} with {@code Content-Type: application/pdf},
 * {@code X-Content-Type-Options: nosniff}, and {@code Cache-Control: no-store} ({@code _lab r}).
 *
 * <p>Enforces patient-scoped {@code _lab r} authorization against the actual {@code PatientLabRouting}
 * owner of {@code labNo} (preventing cross-patient IDOR), and requires server-side consent-override
 * verification via {@link OlisConsentOverrideCoordinator} before releasing blocked observations on
 * posted search results.</p>
 *
 * @since 2026-12-20
 */
@PageController
public class PrintOlisReportController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OlisFeatureAvailability featureAvailability;
    private final ObjectProvider<OlisConfigDao> configDao;
    private final transient Hl7TextMessageDao hl7TextMessageDao;
    private final transient PatientLabRoutingDao patientLabRoutingDao;
    private final ObjectProvider<OlisFhirBundleParser> fhirBundleParser;
    private final ObjectProvider<OlisHl7v251ResponseParser> hl7Parser;
    private final ObjectProvider<OlisLabPdfComposer> pdfComposer;
    private final ObjectProvider<OlisConsentOverrideCoordinator> consentCoordinator;
    private final transient Clock clock;

    /**
     * Constructs the OLIS PDF report streaming action.
     *
     * @param securityInfoManager  SecurityInfoManager RBAC privilege evaluator
     * @param featureAvailability  OlisFeatureAvailability Ontario-region guard
     * @param configDao            OlisConfigDao singleton OLIS config DAO
     * @param hl7TextMessageDao    Hl7TextMessageDao stored HL7 lab message DAO
     * @param patientLabRoutingDao PatientLabRoutingDao patient-to-lab ownership lookup DAO
     * @param fhirBundleParser     OlisFhirBundleParser FHIR R4 bundle parser
     * @param hl7Parser            OlisHl7v251ResponseParser HL7 parser
     * @param pdfComposer          OlisLabPdfComposer OpenPDF 3.0.5 report composer
     * @param consentCoordinator   OlisConsentOverrideCoordinator server-side override verifier
     * @param clock                Clock UTC clock
     */
    public PrintOlisReportController(
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            ObjectProvider<OlisConfigDao> configDao,
            Hl7TextMessageDao hl7TextMessageDao,
            PatientLabRoutingDao patientLabRoutingDao,
            ObjectProvider<OlisFhirBundleParser> fhirBundleParser,
            ObjectProvider<OlisHl7v251ResponseParser> hl7Parser,
            ObjectProvider<OlisLabPdfComposer> pdfComposer,
            ObjectProvider<OlisConsentOverrideCoordinator> consentCoordinator,
            @Qualifier("olisClock") Clock clock) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.hl7TextMessageDao = Objects.requireNonNull(hl7TextMessageDao, "hl7TextMessageDao");
        this.patientLabRoutingDao = Objects.requireNonNull(patientLabRoutingDao, "patientLabRoutingDao");
        this.fhirBundleParser = Objects.requireNonNull(fhirBundleParser, "fhirBundleParser");
        this.hl7Parser = Objects.requireNonNull(hl7Parser, "hl7Parser");
        this.pdfComposer = Objects.requireNonNull(pdfComposer, "pdfComposer");
        this.consentCoordinator = Objects.requireNonNull(consentCoordinator, "consentCoordinator");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Streams a composed OLIS laboratory report PDF.
     *
     * @return String {@link #NONE}
     * @throws IOException if writing the PDF response fails
     */
    @RequestMapping(path = "/olis/pdf", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        Integer demographicNo = OlisWebReplies.parsePositiveInt(request.getParameter("demographicNo"));
        OlisPrivileges.requireClinicalAccess(securityInfoManager, loggedInInfo, "r", demographicNo);
        String method = request.getMethod();
        if (!"GET".equals(method) && !"POST".equals(method)) {
            response.setHeader("Allow", "GET, POST");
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

        Integer labNo = OlisWebReplies.parsePositiveInt(request.getParameter("labNo"));
        ResolvedReport resolved = resolveReport(request, method, loggedInInfo, labNo, demographicNo);
        if (resolved.httpErrorStatus() != null) {
            if (resolved.httpErrorStatus() == HttpServletResponse.SC_FORBIDDEN) {
                audit(loggedInInfo, LogConst.REFUSED, labNo, resolved.demographicNo());
            }
            OlisWebReplies.sendError(response, resolved.httpErrorStatus());
            return NONE;
        }
        if (resolved.reports().isEmpty()) {
            OlisWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        byte[] pdfBytes = pdfComposer.getObject().compose(resolved.reports(), resolved.incomplete(), clock.instant());
        audit(loggedInInfo, LogConst.READ, labNo, resolved.demographicNo());
        OlisWebReplies.applySensitiveHeaders(response);
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("application/pdf");
        response.setHeader("Content-Disposition", "inline; filename=\"olis-report.pdf\"");
        response.setContentLength(pdfBytes.length);
        // Binary application/pdf bytes generated by OlisLabPdfComposer with nosniff header (not HTML/text).
        // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer
        response.getOutputStream().write(pdfBytes);
        response.getOutputStream().flush();
        return NONE;
    }

    private static void audit(LoggedInInfo loggedInInfo, String action, Integer labNo, Integer demographicNo) {
        LogAction.addLog(loggedInInfo, action, LogConst.CON_OLIS, Objects.toString(labNo, null),
                Objects.toString(demographicNo, null), "print");
    }

    /**
     * The reports to print or the status to answer, and the chart they belong to (null for an unmatched lab).
     * They are {@code incomplete} when their search ended before OLIS had sent everything.
     */
    private record ResolvedReport(
            List<OlisNormalizedReport> reports, boolean incomplete, Integer demographicNo, Integer httpErrorStatus) {
        static ResolvedReport ok(List<OlisNormalizedReport> reports, Integer demographicNo) {
            return new ResolvedReport(reports, false, demographicNo, null);
        }

        static ResolvedReport refused(Integer demographicNo) {
            return new ResolvedReport(List.of(), false, demographicNo, HttpServletResponse.SC_FORBIDDEN);
        }

        static ResolvedReport error(int status) {
            return new ResolvedReport(List.of(), false, null, status);
        }
    }

    private ResolvedReport resolveReport(
            HttpServletRequest request,
            String method,
            LoggedInInfo loggedInInfo,
            Integer labNo,
            Integer callerDemographicNo) {
        if (labNo != null) {
            return resolveStoredLabReport(labNo, loggedInInfo, callerDemographicNo);
        }
        if ("POST".equals(method)) {
            return resolvePostedReport(request, loggedInInfo, callerDemographicNo);
        }
        return ResolvedReport.error(HttpServletResponse.SC_NOT_FOUND);
    }

    private ResolvedReport resolveStoredLabReport(
            Integer labNo, LoggedInInfo loggedInInfo, Integer callerDemographicNo) {
        Integer ownerDemoNo = resolveOwnerDemographicNo(labNo);
        if (ownerDemoNo != null) {
            if (callerDemographicNo != null && !ownerDemoNo.equals(callerDemographicNo)) {
                return ResolvedReport.refused(ownerDemoNo);
            }
            OlisPrivileges.requireClinicalAccess(securityInfoManager, loggedInInfo, "r", ownerDemoNo);
        }
        Hl7TextMessage stored = hl7TextMessageDao.find(labNo);
        if (stored == null || !LabType.OLIS_HL7.name().equals(stored.getType())
                || stored.getBase64EncodedeMessage() == null || stored.getBase64EncodedeMessage().isBlank()) {
            return ResolvedReport.error(HttpServletResponse.SC_NOT_FOUND);
        }
        try {
            String er7 = new String(
                    Base64.getMimeDecoder().decode(stored.getBase64EncodedeMessage()), StandardCharsets.UTF_8);
            OlisHl7DisplayHandler handler = new OlisHl7DisplayHandler();
            handler.init(er7);
            OlisNormalizedReport report = handler.getNormalizedReport();
            return ResolvedReport.ok(report == null ? List.of() : List.of(report), ownerDemoNo);
        } catch (IllegalArgumentException | HL7Exception e) {
            return ResolvedReport.error(HttpServletResponse.SC_NOT_FOUND);
        }
    }

    private ResolvedReport resolvePostedReport(
            HttpServletRequest request, LoggedInInfo loggedInInfo, Integer callerDemographicNo) {
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        boolean clientRequestedOverride = Boolean.parseBoolean(request.getParameter("overrideApplied"));
        Integer reportIndex = parseNonNegativeIndex(request.getParameter("reportIndex"));
        if (reportIndex != null && reportIndex < 0) {
            return ResolvedReport.error(HttpServletResponse.SC_BAD_REQUEST);
        }
        String resultHandle = request.getParameter("resultHandle");
        if (resultHandle != null && !resultHandle.isBlank()) {
            return resolveSessionResultReport(
                    request, providerNo, callerDemographicNo, resultHandle, reportIndex, clientRequestedOverride);
        }
        return resolveRawPayloadReport(
                request, providerNo, callerDemographicNo, reportIndex, clientRequestedOverride);
    }

    private ResolvedReport resolveSessionResultReport(
            HttpServletRequest request,
            String providerNo,
            Integer callerDemographicNo,
            String resultHandle,
            Integer reportIndex,
            boolean clientRequestedOverride) {
        Optional<OlisSearchSessionStore.StoredSearchResult> storedOpt = OlisSearchSessionStore.lookupResult(
                request.getSession(false), resultHandle, providerNo, callerDemographicNo, clock.instant());
        if (storedOpt.isEmpty()) {
            return ResolvedReport.error(HttpServletResponse.SC_NOT_FOUND);
        }
        OlisSearchSessionStore.StoredSearchResult stored = storedOpt.get();
        List<OlisNormalizedReport> asked = askedReports(stored.reports(), reportIndex);
        if (asked.isEmpty()) {
            return ResolvedReport.error(HttpServletResponse.SC_NOT_FOUND);
        }
        boolean needsOverride = clientRequestedOverride || stored.overrideVerified();
        boolean verifiedOverride = false;
        if (needsOverride) {
            verifiedOverride = consentCoordinator.getObject().hasVerifiedActiveOverride(
                    providerNo, callerDemographicNo, stored.transport());
            if (!verifiedOverride) {
                return ResolvedReport.refused(callerDemographicNo);
            }
        }
        return new ResolvedReport(
                withOverrideApplied(asked, verifiedOverride), stored.incomplete(), callerDemographicNo, null);
    }

    /** The page asks for no report in particular and gets every one, as the import takes every one. */
    private static List<OlisNormalizedReport> askedReports(List<OlisNormalizedReport> found, Integer reportIndex) {
        if (reportIndex == null) {
            return found;
        }
        return reportIndex < found.size() ? List.of(found.get(reportIndex)) : List.of();
    }

    private static List<OlisNormalizedReport> withOverrideApplied(
            List<OlisNormalizedReport> reports, boolean verifiedOverride) {
        return reports.stream().map(report -> report.withOverrideApplied(verifiedOverride)).toList();
    }

    private ResolvedReport resolveRawPayloadReport(
            HttpServletRequest request,
            String providerNo,
            Integer callerDemographicNo,
            Integer reportIndex,
            boolean clientRequestedOverride) {
        String payload = request.getParameter("payload");
        String format = request.getParameter("format");
        if (payload == null || payload.isBlank()) {
            return ResolvedReport.error(HttpServletResponse.SC_NOT_FOUND);
        }
        String normalizedFormat = format == null ? "" : format.trim().toUpperCase(Locale.ROOT);
        boolean isHl7 = "HL7".equals(normalizedFormat);
        OlisTransactionLog.Transport requiredTransport = isHl7
                ? OlisTransactionLog.Transport.HL7_SOAP
                : OlisTransactionLog.Transport.FHIR_R4;
        boolean verifiedOverride = false;
        if (clientRequestedOverride) {
            verifiedOverride = consentCoordinator.getObject().hasVerifiedActiveOverride(
                    providerNo, callerDemographicNo, requiredTransport);
            if (!verifiedOverride) {
                return ResolvedReport.refused(callerDemographicNo);
            }
        }
        try {
            List<OlisNormalizedReport> list = isHl7
                    ? hl7Parser.getObject().parse(payload).reports()
                    : fhirBundleParser.getObject().parse(payload, verifiedOverride).reports();
            List<OlisNormalizedReport> asked = askedReports(list, reportIndex);
            if (asked.isEmpty()) {
                return ResolvedReport.error(HttpServletResponse.SC_NOT_FOUND);
            }
            if (!verifiedOverride && asked.stream().anyMatch(PrintOlisReportController::claimsOverride)) {
                verifiedOverride = consentCoordinator.getObject().hasVerifiedActiveOverride(
                        providerNo, callerDemographicNo, requiredTransport);
                if (!verifiedOverride) {
                    return ResolvedReport.refused(callerDemographicNo);
                }
            }
            return ResolvedReport.ok(withOverrideApplied(asked, verifiedOverride), callerDemographicNo);
        } catch (OlisParseException e) {
            return ResolvedReport.error(HttpServletResponse.SC_BAD_REQUEST);
        }
    }

    /** The index asked for, null when none is, and -1 when it cannot be one. */
    private static Integer parseNonNegativeIndex(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(raw.trim());
            return parsed >= 0 ? parsed : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private Integer resolveOwnerDemographicNo(int labNo) {
        List<PatientLabRouting> routes = patientLabRoutingDao.findByLabNoAndLabType(
                labNo, PatientLabRoutingDao.HL7);
        if (routes != null) {
            for (PatientLabRouting r : routes) {
                if (r != null && r.getDemographicNo() != null && r.getDemographicNo() > 0) {
                    return r.getDemographicNo();
                }
            }
        }
        return null;
    }

    private static boolean claimsOverride(OlisNormalizedReport report) {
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
