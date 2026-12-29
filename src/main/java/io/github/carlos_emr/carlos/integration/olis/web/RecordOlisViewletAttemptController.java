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
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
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

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code POST olis/viewletAttempt}: records a PCOI consent viewlet iframe launch attempt
 * ({@code LOADED}, {@code FAILED}, {@code BLOCKED}) in the OLIS operational audit log
 * ({@code _lab r}, POST-only).
 *
 * @since 2026-12-20
 */
@PageController
public class RecordOlisViewletAttemptController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OlisFeatureAvailability featureAvailability;
    private final ObjectProvider<OlisConfigDao> configDao;
    private final ObjectProvider<OlisAuditLogService> auditLogService;

    /**
     * Constructs the viewlet attempt recording action.
     *
     * @param securityInfoManager SecurityInfoManager RBAC privilege evaluator
     * @param featureAvailability OlisFeatureAvailability Ontario-region guard
     * @param configDao           OlisConfigDao singleton OLIS config DAO
     * @param auditLogService     OlisAuditLogService REQUIRES_NEW operational audit logger
     */
    public RecordOlisViewletAttemptController(
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            ObjectProvider<OlisConfigDao> configDao,
            ObjectProvider<OlisAuditLogService> auditLogService) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.auditLogService = Objects.requireNonNull(auditLogService, "auditLogService");
    }

    /**
     * Records a PCOI viewlet attempt status without storing any PHI.
     *
     * @return String {@link #NONE}
     * @throws IOException if writing the JSON response fails
     */
    @RequestMapping(path = "/olis/viewletAttempt", method = {RequestMethod.GET, RequestMethod.POST})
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

        DhdrConsentCodes.AttemptStatus attemptStatus = parseAttemptStatus(request.getParameter("status"));
        if (attemptStatus == null) {
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST,
                    Map.of("ok", false, "errorCode", "INVALID_ATTEMPT_STATUS"));
            return NONE;
        }

        OlisTransactionLog.Outcome outcome = attemptStatus == DhdrConsentCodes.AttemptStatus.LOADED
                ? OlisTransactionLog.Outcome.SUCCESS
                : OlisTransactionLog.Outcome.CLIENT_ERROR;
        auditLogService.getObject().recordTransaction(
                loggedInInfo.getLoggedInProviderNo(),
                demographicNo,
                OlisTransactionLog.Transport.FHIR_R4,
                "PCOI_VIEWLET_ATTEMPT",
                outcome,
                null, null, null, null, null, null,
                false, 0, 0L,
                attemptStatus.name(),
                attemptStatus.name());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", true);
        body.put("attemptStatus", attemptStatus.name());
        OlisWebReplies.writeJson(response, HttpServletResponse.SC_OK, body);
        return NONE;
    }

    private static DhdrConsentCodes.AttemptStatus parseAttemptStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return DhdrConsentCodes.AttemptStatus.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
