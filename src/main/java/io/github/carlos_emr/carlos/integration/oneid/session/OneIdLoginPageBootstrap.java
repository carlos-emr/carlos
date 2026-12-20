/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.integration.oneid.session;

import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdProfileConfigDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.utility.ClinicalStartupCoordinator;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.apache.logging.log4j.Logger;
import org.owasp.csrfguard.CsrfGuard;
import org.owasp.csrfguard.session.LogicalSession;

import java.util.Optional;

/**
 * Pre-flush login-page bootstrap for Direct ONE ID Login on {@code /WEB-INF/jsp/login/index.jsp}.
 *
 * <p>Strictly enforces zero-session and zero-SQL off-state contracts:</p>
 * <ul>
 *   <li>Outside Ontario ({@code billregion != ON}), before {@link ClinicalStartupCoordinator}
 *       readiness, or during an active {@link CdsImportMaintenanceService} hold, returns
 *       {@link State#DISABLED} immediately with zero {@code HttpSession} creation and zero
 *       {@code oneid_*} SQL queries.</li>
 *   <li>When Ontario, ready, unblocked, and the persisted profile is {@code ACTIVE} with
 *       {@code directLoginEnabled == true}, creates a bounded {@code 300s} pre-auth
 *       {@code HttpSession} and generates the OWASP CSRFGuard master token <em>before any HTML
 *       output is written</em> so first visits to both {@code /} and {@code /index} emit
 *       {@code Set-Cookie: JSESSIONID} cleanly.</li>
 * </ul>
 *
 * @since 2026-12-05
 */
public final class OneIdLoginPageBootstrap {

    /** Pre-auth anonymous login-page session TTL in seconds when Direct ONE ID is active. */
    public static final int PRE_AUTH_SESSION_TIMEOUT_SECONDS = 300;

    private static final Logger LOGGER = MiscUtils.getLogger();

    /**
     * Immutable render state passed to {@code index.jsp}.
     *
     * @param directLoginEnabled boolean {@code true} only when Direct ONE ID button should render
     * @param csrfTokenName      String OWASP CSRFGuard hidden input name
     * @param csrfTokenValue     String master CSRF token bound to the pre-auth session
     */
    public record State(boolean directLoginEnabled, String csrfTokenName, String csrfTokenValue) {
        /** Disabled singleton creating zero sessions and rendering no ONE ID form. */
        public static final State DISABLED = new State(false, "", "");
    }

    private OneIdLoginPageBootstrap() {
    }

    /**
     * Evaluates Direct ONE ID Login availability for {@code index.jsp} using live Spring beans
     * and bootstraps the {@code 300s} pre-auth CSRF session prior to HTML output when active.
     *
     * @param request HttpServletRequest incoming login-page request
     * @return State render state (never {@code null})
     */
    public static State prepare(HttpServletRequest request) {
        if (request == null) {
            return State.DISABLED;
        }
        OneIdFeatureAvailability availability = new OneIdFeatureAvailability();
        if (!availability.isOntarioBillingRegion()) {
            return State.DISABLED;
        }
        ServletContext servletContext = request.getServletContext();
        if (servletContext != null) {
            Object coordinatorAttr = servletContext.getAttribute(ClinicalStartupCoordinator.ATTRIBUTE);
            if (coordinatorAttr instanceof ClinicalStartupCoordinator coordinator && !coordinator.isReady()) {
                return State.DISABLED;
            }
        }
        try {
            CdsImportMaintenanceService maintenance = SpringUtils.getBean(CdsImportMaintenanceService.class);
            if (maintenance != null && maintenance.isClinicalAccessBlocked()) {
                return State.DISABLED;
            }
        } catch (RuntimeException maintenanceLookupFailure) {
            LOGGER.debug("Skipping Direct ONE ID login bootstrap while CDS maintenance status is unavailable");
            return State.DISABLED;
        }
        try {
            OneIdDeploymentTrustRoots trustRoots = SpringUtils.getBean(OneIdDeploymentTrustRoots.class);
            OneIdProfileConfigDao profileConfigDao = SpringUtils.getBean(OneIdProfileConfigDao.class);
            if (trustRoots == null || profileConfigDao == null) {
                return State.DISABLED;
            }
            return prepareWithDependencies(request, availability, trustRoots, profileConfigDao);
        } catch (RuntimeException failure) {
            LOGGER.debug("Direct ONE ID login bootstrap disabled due to unavailable profile state");
            return State.DISABLED;
        }
    }

    /**
     * Testable entrypoint accepting injected dependencies.
     *
     * @param request          HttpServletRequest incoming login-page request
     * @param availability     OneIdFeatureAvailability Ontario/mode availability evaluator
     * @param trustRoots       OneIdDeploymentTrustRoots server-owned deployment trust roots
     * @param profileConfigDao OneIdProfileConfigDao profile configuration DAO
     * @return State pre-flush Direct ONE ID state
     */
    public static State prepareWithDependencies(
            HttpServletRequest request,
            OneIdFeatureAvailability availability,
            OneIdDeploymentTrustRoots trustRoots,
            OneIdProfileConfigDao profileConfigDao) {
        if (request == null || !availability.isOntarioBillingRegion()) {
            return State.DISABLED;
        }
        Optional<OneIdProfileConfig> configOpt = profileConfigDao.findByDeploymentId(
                OneIdExactBytes.toUtf8Bytes(trustRoots.getDeploymentId()));
        if (configOpt.isEmpty() || !availability.isDirectLoginAvailable(configOpt.get())) {
            return State.DISABLED;
        }

        // Only create pre-auth session + master CSRF token when Direct ONE ID Login is active.
        HttpSession session = request.getSession(true);
        if (session.getAttribute("user") == null) {
            session.setMaxInactiveInterval(PRE_AUTH_SESSION_TIMEOUT_SECONDS);
        }

        String tokenName = "CSRF-TOKEN";
        String tokenValue = "";
        try {
            CsrfGuard csrfGuard = CsrfGuard.getInstance();
            if (csrfGuard != null && csrfGuard.isEnabled()) {
                tokenName = csrfGuard.getTokenName();
                LogicalSession logicalSession = csrfGuard.getLogicalSessionExtractor().extractOrCreate(request);
                if (logicalSession != null) {
                    csrfGuard.getTokenService().generateTokensIfAbsent(
                            logicalSession.getKey(), request.getMethod(), request.getRequestURI());
                    String masterToken = csrfGuard.getTokenService().getMasterToken(logicalSession.getKey());
                    if (masterToken != null) {
                        tokenValue = masterToken;
                    }
                }
            }
        } catch (RuntimeException csrfFailure) {
            LOGGER.warn("Unable to bootstrap pre-flush CSRF token for Direct ONE ID login form", csrfFailure);
            return State.DISABLED;
        }
        return new State(true, tokenName, tokenValue);
    }
}
