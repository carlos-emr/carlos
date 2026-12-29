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
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.consent.OlisConsentOverrideCoordinator;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryProfile;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryRequest;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConsentOverrideLog;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.olis.service.OlisQueryGateway;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code POST olis/consentDecision}: records a clinician consent-override decision
 * ({@code CONTINUE}, {@code REFUSE}, or {@code CANCEL}), PHIPA consent basis, and prose reason
 * into {@code olis_consent_override_log} ({@code _lab r}, POST-only). A refusal also ends an override that the
 * clinician gave over HL7 before; OLIS has to be told about that.
 *
 * @since 2026-12-20
 */
@PageController
public class RecordOlisConsentDecisionController extends PageSupport {

    private static final long serialVersionUID = 1L;
    private static final Logger LOGGER = MiscUtils.getLogger();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OlisFeatureAvailability featureAvailability;
    private final ObjectProvider<OlisConfigDao> configDao;
    private final ObjectProvider<OlisConsentOverrideCoordinator> consentCoordinator;
    private final transient DemographicDao demographicDao;
    private final ObjectProvider<OlisQueryGateway> queryGateway;

    /**
     * Constructs the consent decision recording action.
     *
     * @param securityInfoManager SecurityInfoManager RBAC privilege evaluator
     * @param featureAvailability OlisFeatureAvailability Ontario-region guard
     * @param configDao           OlisConfigDao singleton OLIS config DAO
     * @param consentCoordinator  OlisConsentOverrideCoordinator consent override coordinator
     * @param demographicDao      DemographicDao patient chart DAO
     * @param queryGateway        OlisQueryGateway OLIS gateway
     */
    public RecordOlisConsentDecisionController(
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            ObjectProvider<OlisConfigDao> configDao,
            ObjectProvider<OlisConsentOverrideCoordinator> consentCoordinator,
            DemographicDao demographicDao,
            ObjectProvider<OlisQueryGateway> queryGateway) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.consentCoordinator = Objects.requireNonNull(consentCoordinator, "consentCoordinator");
        this.demographicDao = Objects.requireNonNull(demographicDao, "demographicDao");
        this.queryGateway = Objects.requireNonNull(queryGateway, "queryGateway");
    }

    /**
     * Validates privilege, POST method, Ontario + enabled status, and records the decision.
     *
     * @return String {@link #NONE}
     * @throws IOException if writing the JSON response fails
     */
    @RequestMapping(path = "/olis/consentDecision", method = {RequestMethod.GET, RequestMethod.POST})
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

        if (demographicNo == null) {
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST,
                    Map.of("ok", false, "errorCode", "MISSING_DEMOGRAPHIC", "message", "demographicNo is required."));
            return NONE;
        }

        PcoiConsentCodes.Decision decision = PcoiConsentCodes.Decision
                .fromCode(request.getParameter("decision")).orElse(null);
        if (decision == PcoiConsentCodes.Decision.CONTINUE) {
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST,
                    Map.of("ok", false, "errorCode", "OVERRIDE_DECISION_NOT_ALLOWED",
                            "message", "Consent overrides must be completed through the PCOI viewlet session."));
            return NONE;
        }
        if (decision == null) {
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST,
                    Map.of("ok", false, "errorCode", "INVALID_DECISION",
                            "message", "Only REFUSE or CANCEL decisions may be recorded via consentDecision."));
            return NONE;
        }
        PcoiConsentCodes.ConsentBasis basis = PcoiConsentCodes.ConsentBasis
                .fromCode(request.getParameter("consentBasis"))
                .orElse(PcoiConsentCodes.ConsentBasis.PATIENT_EXPRESS);
        String rawTransport = request.getParameter("transport");
        OlisTransactionLog.Transport transport = (rawTransport != null
                && "HL7_SOAP".equals(rawTransport.trim().toUpperCase(Locale.ROOT)))
                ? OlisTransactionLog.Transport.HL7_SOAP
                : OlisTransactionLog.Transport.FHIR_R4;
        String rawBlockType = request.getParameter("blockType");
        PcoiConsentCodes.BlockType blockType;
        if (rawBlockType == null || rawBlockType.isBlank()) {
            blockType = transport == OlisTransactionLog.Transport.HL7_SOAP
                    ? PcoiConsentCodes.BlockType.HL7_BLOCKED
                    : PcoiConsentCodes.BlockType.TEST_REQUEST_320;
        } else {
            blockType = PcoiConsentCodes.BlockType.fromCode(rawBlockType).orElse(null);
            if (blockType == null) {
                OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST,
                        Map.of("ok", false, "errorCode", "INVALID_BLOCK_TYPE", "message", "Invalid consent block type."));
                return NONE;
            }
        }
        String reason = request.getParameter("reason");
        Long txId = parseOptionalLong(request.getParameter("transactionLogId"));

        try {
            boolean heldByOlis = decision == PcoiConsentCodes.Decision.REFUSE
                    && consentCoordinator.getObject().mayOlisHoldHl7Override(loggedInInfo.getLoggedInProviderNo(), demographicNo);
            OlisConsentOverrideLog saved = consentCoordinator.getObject().recordConsentDecision(
                    loggedInInfo.getLoggedInProviderNo(),
                    demographicNo,
                    transport,
                    blockType,
                    decision,
                    basis,
                    reason,
                    txId);
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("ok", true);
            body.put("overrideId", saved != null ? saved.getId() : null);
            body.put("decision", decision.name());
            body.put("consentBasis", basis.name());
            body.put("blockType", blockType.name());
            if (heldByOlis) {
                boolean withdrawn = withdrawInOlis(request, loggedInInfo, demographicNo, config, saved);
                body.put("withdrawn", withdrawn);
                body.put("message", LocaleUtils.getMessage(request,
                        withdrawn ? "olis.search.consent.withdrawn" : "olis.search.consent.notWithdrawn"));
            }
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_OK, body);
        } catch (OlisValidationException invalid) {
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST,
                    Map.of("ok", false, "errorCode", "VALIDATION_ERROR", "message", invalid.getMessage()));
        }
        return NONE;
    }

    /** Tells OLIS that the override has ended, and adds to the refusal what OLIS said to that. */
    private boolean withdrawInOlis(HttpServletRequest request, LoggedInInfo loggedInInfo, Integer demographicNo,
            OlisConfig config, OlisConsentOverrideLog refusal) {
        OlisHl7QueryRequest withdrawal = null;
        if (featureAvailability.isHl7TransportOffered() && config.isHl7SoapEnabled()) {
            try {
                // OLIS takes a withdrawal only with a query, so this one asks for as little as possible.
                withdrawal = ExecuteOlisQueryController.patientQuery(request, OlisHl7QueryProfile.Z01, demographicNo,
                                demographicDao.getDemographicById(demographicNo))
                        .startTimestamp(Instant.now().minus(Duration.ofHours(1)))
                        .maxQuantity(1)
                        .withdrawConsentOverride()
                        .build();
            } catch (OlisValidationException incomplete) {
                LOGGER.warn("The patient record lacks what OLIS needs to end a consent override");
            }
        }
        if (withdrawal == null) {
            consentCoordinator.getObject().recordHl7Result(refusal, OlisConsentOverrideLog.Hl7Result.HL7_NOT_SENT, null);
            return false;
        }
        return queryGateway.getObject().withdrawHl7Override(loggedInInfo, withdrawal, refusal);
    }

    private static Long parseOptionalLong(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            long parsed = Long.parseLong(raw.trim());
            return parsed > 0 ? parsed : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
