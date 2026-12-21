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
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.enumerator.LabType;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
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
import java.util.Objects;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Qualifier;

/**
 * {@code GET/POST olis/pdf}: streams an OntarioMD OLIS report PDF composed via
 * {@link OlisLabPdfComposer} with {@code Content-Type: application/pdf},
 * {@code X-Content-Type-Options: nosniff}, and {@code Cache-Control: no-store} ({@code _lab r}).
 *
 * <p>Accepts {@code GET} (by stored {@code labNo}) or {@code POST} (by {@code labNo} or posted
 * FHIR/HL7 payload so sensitive search results never enter URL query strings); rejects all other
 * HTTP methods with {@code 405 Method Not Allowed}.</p>
 *
 * @since 2026-12-20
 */
public class PrintOlisReport2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OlisFeatureAvailability featureAvailability;
    private final transient OlisConfigDao configDao;
    private final transient Hl7TextMessageDao hl7TextMessageDao;
    private final transient OlisFhirBundleParser fhirBundleParser;
    private final transient OlisHl7v251ResponseParser hl7Parser;
    private final transient OlisLabPdfComposer pdfComposer;
    private final transient Clock clock;

    /**
     * Constructs the OLIS PDF report streaming action.
     *
     * @param securityInfoManager SecurityInfoManager RBAC privilege evaluator
     * @param featureAvailability OlisFeatureAvailability Ontario-region guard
     * @param configDao           OlisConfigDao singleton OLIS config DAO
     * @param hl7TextMessageDao   Hl7TextMessageDao stored HL7 lab message DAO
     * @param fhirBundleParser    OlisFhirBundleParser FHIR R4 bundle parser
     * @param hl7Parser           OlisHl7v251ResponseParser HL7 v2.5.1 parser
     * @param pdfComposer         OlisLabPdfComposer OpenPDF 3.0.5 report composer
     * @param clock               Clock UTC clock
     */
    public PrintOlisReport2Action(
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            OlisConfigDao configDao,
            Hl7TextMessageDao hl7TextMessageDao,
            OlisFhirBundleParser fhirBundleParser,
            OlisHl7v251ResponseParser hl7Parser,
            OlisLabPdfComposer pdfComposer,
            @Qualifier("olisClock") Clock clock) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.hl7TextMessageDao = Objects.requireNonNull(hl7TextMessageDao, "hl7TextMessageDao");
        this.fhirBundleParser = Objects.requireNonNull(fhirBundleParser, "fhirBundleParser");
        this.hl7Parser = Objects.requireNonNull(hl7Parser, "hl7Parser");
        this.pdfComposer = Objects.requireNonNull(pdfComposer, "pdfComposer");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Streams a composed OLIS laboratory report PDF.
     *
     * @return String {@link #NONE}
     * @throws IOException if writing the PDF response fails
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

        OlisNormalizedReport report = resolveReport(request, method);
        if (report == null) {
            OlisWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        byte[] pdfBytes = pdfComposer.compose(report, clock.instant());
        OlisWebReplies.applySensitiveHeaders(response);
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("application/pdf");
        response.setHeader("Content-Disposition", "inline; filename=\"olis-report.pdf\"");
        response.setContentLength(pdfBytes.length);
        response.getOutputStream().write(pdfBytes);
        response.getOutputStream().flush();
        return NONE;
    }

    private OlisNormalizedReport resolveReport(HttpServletRequest request, String method) {
        Integer labNo = OlisWebReplies.parsePositiveInt(request.getParameter("labNo"));
        if (labNo != null) {
            Hl7TextMessage stored = hl7TextMessageDao.find(labNo);
            if (stored == null || !LabType.OLIS_HL7.name().equals(stored.getType())
                    || stored.getBase64EncodedeMessage() == null || stored.getBase64EncodedeMessage().isBlank()) {
                return null;
            }
            try {
                String er7 = new String(
                        Base64.getMimeDecoder().decode(stored.getBase64EncodedeMessage()), StandardCharsets.UTF_8);
                OlisHl7DisplayHandler handler = new OlisHl7DisplayHandler();
                handler.init(er7);
                return handler.getNormalizedReport();
            } catch (IllegalArgumentException | HL7Exception e) {
                return null;
            }
        }
        if ("POST".equals(method)) {
            String payload = request.getParameter("payload");
            String format = request.getParameter("format");
            boolean overrideApplied = Boolean.parseBoolean(request.getParameter("overrideApplied"));
            if (payload == null || payload.isBlank()) {
                return null;
            }
            try {
                OlisNormalizedReport parsed;
                if ("HL7".equalsIgnoreCase(format)) {
                    parsed = hl7Parser.parseSingleReport(payload);
                } else {
                    List<OlisNormalizedReport> list = fhirBundleParser.parse(payload).reports();
                    parsed = list.isEmpty() ? null : list.get(0);
                }
                return parsed != null && overrideApplied ? parsed.withOverrideApplied(true) : parsed;
            } catch (OlisParseException e) {
                return null;
            }
        }
        return null;
    }
}
