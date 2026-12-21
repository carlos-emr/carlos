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
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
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
import io.github.carlos_emr.carlos.integration.olis.parser.OlisParseException;
import io.github.carlos_emr.carlos.integration.olis.pdf.OlisLabPdfComposer;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.OlisHl7DisplayHandler;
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
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Qualifier;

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
public class PrintOlisReport2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OlisFeatureAvailability featureAvailability;
    private final transient OlisConfigDao configDao;
    private final transient Hl7TextMessageDao hl7TextMessageDao;
    private final transient PatientLabRoutingDao patientLabRoutingDao;
    private final transient OlisFhirBundleParser fhirBundleParser;
    private final transient OlisHl7v251ResponseParser hl7Parser;
    private final transient OlisLabPdfComposer pdfComposer;
    private final transient OlisConsentOverrideCoordinator consentCoordinator;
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
     * @param hl7Parser            OlisHl7v251ResponseParser HL7 v2.5.1 parser
     * @param pdfComposer          OlisLabPdfComposer OpenPDF 3.0.5 report composer
     * @param consentCoordinator   OlisConsentOverrideCoordinator server-side override verifier
     * @param clock                Clock UTC clock
     */
    public PrintOlisReport2Action(
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            OlisConfigDao configDao,
            Hl7TextMessageDao hl7TextMessageDao,
            PatientLabRoutingDao patientLabRoutingDao,
            OlisFhirBundleParser fhirBundleParser,
            OlisHl7v251ResponseParser hl7Parser,
            OlisLabPdfComposer pdfComposer,
            OlisConsentOverrideCoordinator consentCoordinator,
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
    @Override
    @SuppressFBWarnings(
            value = "XSS_SERVLET",
            justification = "Streams OpenPDF-generated binary PDF with Content-Type: application/pdf and nosniff")
    public String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        Integer demographicNo = OlisWebReplies.parsePositiveInt(request.getParameter("demographicNo"));
        String demoParam = demographicNo == null ? null : String.valueOf(demographicNo);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, OlisPrivileges.LAB, "r", demoParam)) {
            throw new SecurityException("missing required sec object (" + OlisPrivileges.LAB + ")");
        }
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
        OlisConfig config = configDao.findSingleton().orElse(null);
        if (config == null || !config.isEnabled()) {
            OlisWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        ResolvedReport resolved = resolveReport(request, method, loggedInInfo, demographicNo);
        if (resolved.httpErrorStatus() != null) {
            OlisWebReplies.sendError(response, resolved.httpErrorStatus());
            return NONE;
        }
        if (resolved.report() == null) {
            OlisWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        byte[] pdfBytes = pdfComposer.compose(resolved.report(), clock.instant());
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

    private record ResolvedReport(OlisNormalizedReport report, Integer httpErrorStatus) {
        static ResolvedReport ok(OlisNormalizedReport report) {
            return new ResolvedReport(report, null);
        }

        static ResolvedReport error(int status) {
            return new ResolvedReport(null, status);
        }
    }

    private ResolvedReport resolveReport(
            HttpServletRequest request,
            String method,
            LoggedInInfo loggedInInfo,
            Integer callerDemographicNo) {
        Integer labNo = OlisWebReplies.parsePositiveInt(request.getParameter("labNo"));
        if (labNo != null) {
            Integer ownerDemoNo = resolveOwnerDemographicNo(labNo);
            if (ownerDemoNo != null) {
                if (callerDemographicNo != null && !ownerDemoNo.equals(callerDemographicNo)) {
                    return ResolvedReport.error(HttpServletResponse.SC_FORBIDDEN);
                }
                if (!securityInfoManager.hasPrivilege(
                        loggedInInfo, OlisPrivileges.LAB, "r", String.valueOf(ownerDemoNo))) {
                    throw new SecurityException("missing required sec object (" + OlisPrivileges.LAB + ")");
                }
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
                return ResolvedReport.ok(handler.getNormalizedReport());
            } catch (IllegalArgumentException | HL7Exception e) {
                return ResolvedReport.error(HttpServletResponse.SC_NOT_FOUND);
            }
        }
        if ("POST".equals(method)) {
            String providerNo = loggedInInfo.getLoggedInProviderNo();
            boolean clientRequestedOverride = Boolean.parseBoolean(request.getParameter("overrideApplied"));
            String resultHandle = request.getParameter("resultHandle");
            if (resultHandle != null && !resultHandle.isBlank()) {
                Optional<OlisSearchSessionStore.StoredSearchResult> storedOpt = OlisSearchSessionStore.lookupResult(
                        request.getSession(false), resultHandle, providerNo, callerDemographicNo, clock.instant());
                if (storedOpt.isEmpty() || storedOpt.get().reports().isEmpty()) {
                    return ResolvedReport.error(HttpServletResponse.SC_NOT_FOUND);
                }
                OlisSearchSessionStore.StoredSearchResult stored = storedOpt.get();
                boolean needsOverride = clientRequestedOverride || stored.overrideVerified();
                boolean verifiedOverride = false;
                if (needsOverride) {
                    verifiedOverride = consentCoordinator.hasVerifiedActiveOverride(
                            providerNo, callerDemographicNo, stored.transport());
                    if (!verifiedOverride) {
                        return ResolvedReport.error(HttpServletResponse.SC_FORBIDDEN);
                    }
                }
                return ResolvedReport.ok(stored.reports().get(0).withOverrideApplied(verifiedOverride));
            }

            String payload = request.getParameter("payload");
            String format = request.getParameter("format");
            if (payload == null || payload.isBlank()) {
                return ResolvedReport.error(HttpServletResponse.SC_NOT_FOUND);
            }
            String normalizedFormat = format == null ? "" : format.trim().toUpperCase(Locale.ROOT);
            try {
                boolean isHl7 = "HL7".equals(normalizedFormat);
                OlisNormalizedReport parsed;
                if (isHl7) {
                    parsed = hl7Parser.parseSingleReport(payload);
                } else {
                    List<OlisNormalizedReport> list = fhirBundleParser.parse(payload).reports();
                    parsed = list.isEmpty() ? null : list.get(0);
                }
                if (parsed == null) {
                    return ResolvedReport.error(HttpServletResponse.SC_NOT_FOUND);
                }
                boolean payloadClaimsOverride = ImportOlisResult2Action.claimsOverride(parsed);
                boolean verifiedOverride = false;
                if (clientRequestedOverride || payloadClaimsOverride) {
                    OlisTransactionLog.Transport requiredTransport = isHl7
                            ? OlisTransactionLog.Transport.HL7_SOAP
                            : OlisTransactionLog.Transport.FHIR_R4;
                    verifiedOverride = consentCoordinator.hasVerifiedActiveOverride(
                            providerNo, callerDemographicNo, requiredTransport);
                    if (!verifiedOverride) {
                        return ResolvedReport.error(HttpServletResponse.SC_FORBIDDEN);
                    }
                }
                return ResolvedReport.ok(parsed.withOverrideApplied(verifiedOverride));
            } catch (OlisParseException e) {
                return ResolvedReport.error(HttpServletResponse.SC_BAD_REQUEST);
            }
        }
        return ResolvedReport.error(HttpServletResponse.SC_NOT_FOUND);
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
}
