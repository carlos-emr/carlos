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
import io.github.carlos_emr.carlos.integration.olis.service.OlisPollingOrchestrator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Objects;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * {@code POST admin/olis/pollNow}: triggers an administrator-initiated OLIS HL7 v2.5.1 polling
 * cycle via {@link OlisPollingOrchestrator#runManualPoll} and redirects via PRG ({@code 303}) to
 * {@code /admin/olis/settings?outcome=POLLED}. While
 * {@link OlisFeatureAvailability#isHl7TransportOffered()} says that polling is not offered, nothing
 * runs and the settings page says so ({@code outcome=POLL_NOT_OFFERED}).
 *
 * @since 2026-12-20
 */
public class TriggerOlisPoll2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OlisFeatureAvailability featureAvailability;
    private final transient OlisPollingOrchestrator pollingOrchestrator;

    /**
     * Constructs the manual polling trigger action.
     *
     * @param securityInfoManager SecurityInfoManager RBAC privilege evaluator
     * @param featureAvailability OlisFeatureAvailability Ontario-region guard
     * @param pollingOrchestrator OlisPollingOrchestrator distributed-lease polling orchestrator
     */
    public TriggerOlisPoll2Action(
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            OlisPollingOrchestrator pollingOrchestrator) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.pollingOrchestrator = Objects.requireNonNull(pollingOrchestrator, "pollingOrchestrator");
    }

    /**
     * Executes a manual OLIS polling run and redirects via validated PRG.
     *
     * @return String {@link #NONE}
     * @throws IOException if writing an HTTP error fails
     */
    @Override
    public String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, OlisPrivileges.ADMIN_OLIS, "w", null)) {
            throw new SecurityException("missing required sec object (" + OlisPrivileges.ADMIN_OLIS + ")");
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

        if (!featureAvailability.isHl7TransportOffered()) {
            OlisWebReplies.sendValidatedPrgRedirect(
                    request, response, "/admin/olis/settings?outcome=POLL_NOT_OFFERED");
            return NONE;
        }

        pollingOrchestrator.runManualPoll(loggedInInfo);
        OlisWebReplies.sendValidatedPrgRedirect(request, response, "/admin/olis/settings?outcome=POLLED");
        return NONE;
    }
}
