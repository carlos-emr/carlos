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

import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisInboxIngestionService;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisIngestionResult;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisParseException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * {@code POST olis/import}: imports selected OLIS FHIR R4 or HL7 v2.5.1 result(s) into the
 * patient chart and clinician inbox via {@link OlisInboxIngestionService} ({@code _lab w}).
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

    /**
     * Constructs the OLIS result import action.
     *
     * @param securityInfoManager SecurityInfoManager RBAC privilege evaluator
     * @param featureAvailability OlisFeatureAvailability Ontario-region guard
     * @param configDao           OlisConfigDao singleton OLIS config DAO
     * @param ingestionService    OlisInboxIngestionService OSCAR 19 inbox ingestion service
     * @param hl7Parser           OlisHl7v251ResponseParser HL7 v2.5.1 parser
     */
    public ImportOlisResult2Action(
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            OlisConfigDao configDao,
            OlisInboxIngestionService ingestionService,
            OlisHl7v251ResponseParser hl7Parser) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.ingestionService = Objects.requireNonNull(ingestionService, "ingestionService");
        this.hl7Parser = Objects.requireNonNull(hl7Parser, "hl7Parser");
    }

    /**
     * Persists posted FHIR or HL7 OLIS lab result(s) into the patient chart and clinician inbox.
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
        if (!securityInfoManager.hasPrivilege(loggedInInfo, OlisPrivileges.LAB, "w", demoParam)) {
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

        String payload = request.getParameter("payload");
        String format = request.getParameter("format");
        boolean overrideApplied = Boolean.parseBoolean(request.getParameter("overrideApplied"));
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        if (payload == null || payload.isBlank()) {
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST,
                    Map.of("ok", false, "errorCode", "EMPTY_PAYLOAD"));
            return NONE;
        }

        try {
            List<OlisIngestionResult> results;
            if ("HL7".equalsIgnoreCase(format)) {
                OlisNormalizedReport parsed = hl7Parser.parseSingleReport(payload);
                OlisNormalizedReport effective = overrideApplied ? parsed.withOverrideApplied(true) : parsed;
                results = List.of(ingestionService.ingestNormalizedReport(
                        effective, demographicNo, providerNo, providerNo));
            } else {
                boolean isXml = "FHIR_XML".equalsIgnoreCase(format) || payload.trim().startsWith("<");
                results = ingestionService.ingestFhirBundle(
                        payload, isXml, demographicNo, providerNo, overrideApplied, providerNo);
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
                    Map.of("ok", false, "errorCode", invalid.getErrorCode()));
        }
        return NONE;
    }
}
