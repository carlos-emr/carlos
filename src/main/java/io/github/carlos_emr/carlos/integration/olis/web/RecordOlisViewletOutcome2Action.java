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

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.consent.OlisConsentOverrideCoordinator;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.olis.service.OlisAuditLogService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * {@code POST olis/viewletOutcome}: classifies PCOI viewlet completion codes via
 * {@link OlisConsentOverrideCoordinator#completeFhirPcoiSession} ({@code PcoiViewletMessageParser})
 * and audits the final outcome ({@code _lab r}, POST-only).
 *
 * @since 2026-12-20
 */
public class RecordOlisViewletOutcome2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OlisFeatureAvailability featureAvailability;
    private final transient OlisConfigDao configDao;
    private final transient OlisConsentOverrideCoordinator consentCoordinator;
    private final transient OlisAuditLogService auditLogService;

    /**
     * Constructs the viewlet outcome recording action.
     *
     * @param securityInfoManager SecurityInfoManager RBAC privilege evaluator
     * @param featureAvailability OlisFeatureAvailability Ontario-region guard
     * @param configDao           OlisConfigDao singleton OLIS config DAO
     * @param consentCoordinator  OlisConsentOverrideCoordinator PCOI/CMS consent coordinator
     * @param auditLogService     OlisAuditLogService operational audit logger
     */
    public RecordOlisViewletOutcome2Action(
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            OlisConfigDao configDao,
            OlisConsentOverrideCoordinator consentCoordinator,
            OlisAuditLogService auditLogService) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.consentCoordinator = Objects.requireNonNull(consentCoordinator, "consentCoordinator");
        this.auditLogService = Objects.requireNonNull(auditLogService, "auditLogService");
    }

    /**
     * Parses PCOI completion codes, clears any session hub topic, audits the final outcome, and
     * replies with JSON telling the page whether to retry the OLIS search.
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

        DhdrConsentCodes.Ending ending = parseEnding(request.getParameter("ending"));
        String[] successes = request.getParameterValues("success");
        String[] errors = request.getParameterValues("error");
        String[] utility = request.getParameterValues("utility");
        Integer droppedObj = OlisWebReplies.parsePositiveInt(request.getParameter("dropped"));
        int dropped = droppedObj == null ? 0 : droppedObj;

        if (request.getSession(false) != null) {
            request.getSession(false).removeAttribute(SubmitOlisConsentContext2Action.SESSION_HUB_TOPIC_ATTR);
        }

        DhdrConsentCodes.FinalOutcome finalOutcome = consentCoordinator.completeFhirPcoiSession(
                null,
                null,
                null,
                demographicNo == null ? 0 : demographicNo,
                ending,
                successes,
                errors,
                utility,
                dropped);

        boolean overrideGranted = finalOutcome == DhdrConsentCodes.FinalOutcome.OVERRIDE_REPORTED;
        auditLogService.recordTransaction(
                loggedInInfo.getLoggedInProviderNo(),
                demographicNo,
                OlisTransactionLog.Transport.FHIR_R4,
                "PCOI_VIEWLET_OUTCOME",
                overrideGranted ? OlisTransactionLog.Outcome.SUCCESS : OlisTransactionLog.Outcome.CLIENT_ERROR,
                null, null, null, null, null, null,
                overrideGranted, 0, 0L,
                finalOutcome.name(),
                finalOutcome.name());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", true);
        body.put("finalOutcome", finalOutcome.name());
        body.put("retrySearch", finalOutcome.isViewletResult());
        body.put("overrideGranted", overrideGranted);
        OlisWebReplies.writeJson(response, HttpServletResponse.SC_OK, body);
        return NONE;
    }

    private static DhdrConsentCodes.Ending parseEnding(String raw) {
        if (raw == null || raw.isBlank()) {
            return DhdrConsentCodes.Ending.MESSAGE;
        }
        try {
            return DhdrConsentCodes.Ending.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return DhdrConsentCodes.Ending.MESSAGE;
        }
    }
}
