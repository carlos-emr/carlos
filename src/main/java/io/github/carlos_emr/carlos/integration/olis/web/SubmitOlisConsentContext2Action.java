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
import io.github.carlos_emr.carlos.integration.olis.consent.OlisConsentOverrideCoordinator;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * {@code POST olis/consentContext}: prepares the CMS hub topic, OLIS consent target
 * ({@link PcoiConsentCodes#OLIS_CONSENT_TARGET}), and PCOI viewlet frame-origin allowlist
 * for the active patient context ({@code _lab r}, POST-only).
 *
 * @since 2026-12-20
 */
public class SubmitOlisConsentContext2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;

    /** Session attribute storing the active OLIS CMS hub topic token per session. */
    public static final String SESSION_HUB_TOPIC_ATTR = "olis.pcoi.hubTopic";

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OlisFeatureAvailability featureAvailability;
    private final transient OlisConfigDao configDao;
    private final transient OlisConsentOverrideCoordinator consentCoordinator;

    /**
     * Constructs the consent context submission action.
     *
     * @param securityInfoManager SecurityInfoManager RBAC privilege evaluator
     * @param featureAvailability OlisFeatureAvailability Ontario-region guard
     * @param configDao           OlisConfigDao singleton OLIS config DAO
     * @param consentCoordinator  OlisConsentOverrideCoordinator PCOI/CMS consent coordinator
     */
    public SubmitOlisConsentContext2Action(
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            OlisConfigDao configDao,
            OlisConsentOverrideCoordinator consentCoordinator) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.consentCoordinator = Objects.requireNonNull(consentCoordinator, "consentCoordinator");
    }

    /**
     * Establishes the OLIS consent target context and returns a non-PHI JSON descriptor with
     * SHA-256 hub topic hash and pinned PCOI frame origins.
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
        if (demographicNo == null) {
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST,
                    Map.of("ok", false, "errorCode", "MISSING_DEMOGRAPHIC"));
            return NONE;
        }

        String hubTopic = "olis-" + UUID.randomUUID();
        if (request.getSession(false) != null) {
            request.getSession(false).setAttribute(SESSION_HUB_TOPIC_ATTR, hubTopic);
        }
        String hubTopicHash = OlisConsentOverrideCoordinator.sha256Hex(hubTopic);
        List<String> frameOrigins = consentCoordinator.allowedFrameOrigins();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", true);
        body.put("consentTarget", PcoiConsentCodes.OLIS_CONSENT_TARGET);
        body.put("hubTopicHash", hubTopicHash);
        body.put("frameOrigins", frameOrigins);
        body.put("pcoiToolbarKey", config.getPcoiToolbarKey());
        OlisWebReplies.writeJson(response, HttpServletResponse.SC_OK, body);
        return NONE;
    }
}
