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
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.model.OlisPollRun;
import io.github.carlos_emr.carlos.integration.olis.service.OlisPollingOrchestrator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Objects;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code POST admin/olis/pollNow}: triggers an administrator-initiated OLIS HL7 polling
 * cycle via {@link OlisPollingOrchestrator#runManualPoll} and redirects via PRG ({@code 303}) to
 * {@code /admin/olis/settings}, whose {@code outcome} tells how the run ended: {@code POLLED},
 * {@code POLLED_WITH_GAPS} when a report could not be read or stored, {@code POLL_NO_TARGET} when no polling
 * target is switched on, or {@code ERROR} for every other run that did not succeed. While
 * {@link OlisFeatureAvailability#isHl7TransportOffered()} says that polling is not offered, nothing runs and the
 * settings page says so ({@code outcome=POLL_NOT_OFFERED}).
 *
 * @since 2026-12-20
 */
@PageController
public class TriggerOlisPollController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OlisFeatureAvailability featureAvailability;
    private final ObjectProvider<OlisPollingOrchestrator> pollingOrchestrator;

    /**
     * Constructs the manual polling trigger action.
     *
     * @param securityInfoManager SecurityInfoManager RBAC privilege evaluator
     * @param featureAvailability OlisFeatureAvailability Ontario-region guard
     * @param pollingOrchestrator OlisPollingOrchestrator distributed-lease polling orchestrator
     */
    public TriggerOlisPollController(
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            ObjectProvider<OlisPollingOrchestrator> pollingOrchestrator) {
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
    @RequestMapping(path = "/admin/olis/pollNow", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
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

        OlisPollRun run = pollingOrchestrator.getObject().runManualPoll(loggedInInfo);
        OlisWebReplies.sendValidatedPrgRedirect(request, response, "/admin/olis/settings?outcome=" + outcomeOf(run));
        return NONE;
    }

    private static String outcomeOf(OlisPollRun run) {
        if (OlisPollingOrchestrator.NO_POLLING_TARGET.equals(run.getErrorCategory())) {
            return "POLL_NO_TARGET";
        }
        if (!OlisPollRun.RunStatus.SUCCESS.name().equals(run.getStatus())) {
            return "ERROR";
        }
        // A run whose connection worked is a success, also when it had to leave a report out.
        return run.getErrorCategory() == null ? "POLLED" : "POLLED_WITH_GAPS";
    }
}
