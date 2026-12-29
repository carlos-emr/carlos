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
import io.github.carlos_emr.carlos.integration.cms.dto.CmsCallScope;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsPatientContext;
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
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code POST olis/viewletOutcome}: classifies PCOI viewlet completion codes via
 * {@link OlisConsentOverrideCoordinator#completeFhirPcoiSession} ({@code PcoiViewletMessageParser}),
 * closes the active CMS patient context ({@code Patient-close}) using the session-stored topic and
 * patient context, and audits the final outcome ({@code _lab r}, POST-only).
 *
 * @since 2026-12-20
 */
@PageController
public class RecordOlisViewletOutcomeController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OlisFeatureAvailability featureAvailability;
    private final ObjectProvider<OlisConfigDao> configDao;
    private final ObjectProvider<OlisConsentOverrideCoordinator> consentCoordinator;
    private final ObjectProvider<OlisAuditLogService> auditLogService;
    private final transient Clock clock;

    /**
     * Constructs the viewlet outcome recording action.
     *
     * @param securityInfoManager SecurityInfoManager RBAC privilege evaluator
     * @param featureAvailability OlisFeatureAvailability Ontario-region guard
     * @param configDao           OlisConfigDao singleton OLIS config DAO
     * @param consentCoordinator  OlisConsentOverrideCoordinator PCOI/CMS consent coordinator
     * @param auditLogService     OlisAuditLogService operational audit logger
     * @param clock               Clock UTC clock
     */
    public RecordOlisViewletOutcomeController(
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            ObjectProvider<OlisConfigDao> configDao,
            ObjectProvider<OlisConsentOverrideCoordinator> consentCoordinator,
            ObjectProvider<OlisAuditLogService> auditLogService,
            @Qualifier("olisClock") Clock clock) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.consentCoordinator = Objects.requireNonNull(consentCoordinator, "consentCoordinator");
        this.auditLogService = Objects.requireNonNull(auditLogService, "auditLogService");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Parses PCOI completion codes, sends CMS {@code Patient-close} for any active session topic,
     * persists the verified outcome in {@code olis_consent_override_log}, and replies with JSON
     * telling the page whether to retry the OLIS search.
     *
     * @return String {@link #NONE}
     * @throws IOException if writing the JSON response fails
     */
    @RequestMapping(path = "/olis/viewletOutcome", method = {RequestMethod.GET, RequestMethod.POST})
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

        DhdrConsentCodes.Ending ending = parseEnding(request.getParameter("ending"));
        String[] successes = request.getParameterValues("success");
        String[] errors = request.getParameterValues("error");
        String[] utility = request.getParameterValues("utility");
        Integer droppedObj = OlisWebReplies.parsePositiveInt(request.getParameter("dropped"));
        int dropped = droppedObj == null ? 0 : droppedObj;

        String providerNo = loggedInInfo.getLoggedInProviderNo();
        Instant now = clock.instant();
        Optional<OlisSearchSessionStore.StoredPcoiSession> pcoiOpt = OlisSearchSessionStore.consumePcoiSession(
                request.getSession(false), providerNo, demographicNo, now);
        if (pcoiOpt.isEmpty()) {
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST,
                    Map.of("ok", false,
                            "errorCode", "NO_ACTIVE_PCOI_SESSION",
                            "overrideGranted", false,
                            "message", "No active PCOI consent viewlet session was found for this patient."));
            return NONE;
        }

        OlisSearchSessionStore.StoredPcoiSession state = pcoiOpt.get();
        int effectiveDemoNo = state.demographicNo();
        String hubTopic = state.hubTopic();
        CmsPatientContext patientContext = state.patientContext();
        CmsCallScope scope = null;
        if (state.cmsEndpoint() != null && state.cmsEndpoint().isUsable() && state.launchContext() != null) {
            scope = new CmsCallScope(
                    request,
                    state.launchContext(),
                    state.gatewayClientId(),
                    state.wholeCall(),
                    providerNo,
                    OlisPrivileges.LAB,
                    "r",
                    state.cmsEndpoint(),
                    now.plus(state.wholeCall().multipliedBy(2L)),
                    0);
        }

        DhdrConsentCodes.FinalOutcome finalOutcome = consentCoordinator.getObject().completeFhirPcoiSession(
                scope,
                hubTopic,
                patientContext,
                effectiveDemoNo,
                ending,
                successes,
                errors,
                utility,
                dropped);

        boolean overrideGranted = finalOutcome == DhdrConsentCodes.FinalOutcome.OVERRIDE_REPORTED;
        consentCoordinator.getObject().recordPcoiViewletOutcome(
                providerNo,
                state.demographicNo(),
                state.blockType(),
                state.consentBasis(),
                state.reasonText(),
                finalOutcome,
                state.hubTopicHash(),
                state.transactionLogId());

        auditLogService.getObject().recordTransaction(
                providerNo,
                effectiveDemoNo > 0 ? Integer.valueOf(effectiveDemoNo) : demographicNo,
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
