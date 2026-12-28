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

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdKeyring;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdProfileConfigDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.utility.ClinicalStartupCoordinator;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.logging.log4j.Logger;

import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Pre-flush login-page bootstrap for Direct ONE ID Login on {@code /WEB-INF/jsp/login/index.jsp}.
 *
 * <p>Strictly enforces zero-session contracts for anonymous {@code GET /} traffic:</p>
 * <ul>
 *   <li>Outside Ontario ({@code billregion != ON}), before {@link ClinicalStartupCoordinator}
 *       readiness, or during an active {@link CdsImportMaintenanceService} hold, returns
 *       {@link State#DISABLED} immediately with zero {@code HttpSession} creation and zero
 *       {@code oneid_*} SQL queries.</li>
 *   <li>When Ontario, ready, unblocked, and the persisted profile is {@code ACTIVE} with
 *       {@code directLoginEnabled == true} (cached briefly to avoid per-GET DB hits), mints a
 *       stateless HMAC-SHA256 launch nonce from the cluster-shared {@link OneIdKeyring} without
 *       allocating an {@code HttpSession}.</li>
 * </ul>
 *
 * @since 2026-12-05
 */
public final class OneIdLoginPageBootstrap {

    /** Hidden form parameter name carrying the stateless HMAC-SHA256 launch nonce. */
    public static final String LAUNCH_TOKEN_PARAM = "oneIdLaunchToken";

    /** Maximum accepted age of a stateless launch nonce on {@code POST /oneId/login}. */
    public static final Duration LAUNCH_TOKEN_TTL = Duration.ofMinutes(15);

    private static final Duration DIRECT_LOGIN_CACHE_TTL = Duration.ofSeconds(20);
    private static final Logger LOGGER = MiscUtils.getLogger();

    private record LoginCacheKey(String deploymentId, long generation) {}

    private static final AtomicLong DIRECT_LOGIN_GENERATION = new AtomicLong();
    private static final Cache<LoginCacheKey, Boolean> DIRECT_LOGIN_ENABLED_CACHE = Caffeine.newBuilder()
            .expireAfterWrite(DIRECT_LOGIN_CACHE_TTL)
            .maximumSize(16)
            .build();

    /**
     * Immutable render state passed to {@code index.jsp}.
     *
     * @param directLoginEnabled boolean {@code true} only when Direct ONE ID button should render
     * @param csrfTokenName      String hidden input parameter name for the stateless launch nonce
     * @param csrfTokenValue     String stateless HMAC-SHA256 launch nonce value
     */
    public record State(boolean directLoginEnabled, String csrfTokenName, String csrfTokenValue) {
        /** Disabled singleton creating zero sessions and rendering no ONE ID form. */
        public static final State DISABLED = new State(false, "", "");
    }

    private OneIdLoginPageBootstrap() {
    }

    /**
     * Clears the short-lived local {@code directLoginEnabled} cache (invoked on admin profile
     * updates and unit test setup).
     */
    public static void invalidateCache() {
        // A database read already in progress can only populate its old generation.
        DIRECT_LOGIN_GENERATION.incrementAndGet();
    }

    /**
     * Evaluates Direct ONE ID Login availability for {@code index.jsp} using live Spring beans
     * and mints a stateless HMAC launch nonce without creating an {@code HttpSession}.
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
            OneIdKeyring keyring = resolveKeyring();
            if (trustRoots == null || profileConfigDao == null || keyring == null) {
                return State.DISABLED;
            }
            return prepareWithDependencies(request, availability, trustRoots, profileConfigDao, keyring, Clock.systemUTC());
        } catch (RuntimeException failure) {
            LOGGER.debug("Direct ONE ID login bootstrap disabled due to unavailable profile state");
            return State.DISABLED;
        }
    }

    /**
     * Testable entrypoint accepting injected dependencies (resolving the keyring lazily when enabled).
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
        return prepareWithDependencies(request, availability, trustRoots, profileConfigDao, null, Clock.systemUTC());
    }

    /**
     * Testable entrypoint accepting explicit {@link OneIdKeyring} and {@link Clock}.
     *
     * @param request          HttpServletRequest incoming login-page request
     * @param availability     OneIdFeatureAvailability Ontario/mode availability evaluator
     * @param trustRoots       OneIdDeploymentTrustRoots server-owned deployment trust roots
     * @param profileConfigDao OneIdProfileConfigDao profile configuration DAO
     * @param keyring          OneIdKeyring cluster-shared HMAC keyring
     * @param clock            Clock UTC clock
     * @return State stateless Direct ONE ID render state (never allocates an {@code HttpSession})
     */
    public static State prepareWithDependencies(
            HttpServletRequest request,
            OneIdFeatureAvailability availability,
            OneIdDeploymentTrustRoots trustRoots,
            OneIdProfileConfigDao profileConfigDao,
            OneIdKeyring keyring,
            Clock clock) {
        if (request == null || availability == null || !availability.isOntarioBillingRegion()
                || trustRoots == null || profileConfigDao == null) {
            return State.DISABLED;
        }
        String deploymentId = trustRoots.getDeploymentId();
        var cacheKey = new LoginCacheKey(deploymentId, DIRECT_LOGIN_GENERATION.get());
        boolean enabled = Boolean.TRUE.equals(DIRECT_LOGIN_ENABLED_CACHE.get(cacheKey, key -> {
            Optional<OneIdProfileConfig> configOpt =
                    profileConfigDao.findByDeploymentId(OneIdExactBytes.toUtf8Bytes(key.deploymentId()));
            return configOpt.isPresent() && availability.isDirectLoginAvailable(configOpt.get());
        }));
        if (!enabled) {
            return State.DISABLED;
        }

        OneIdKeyring effectiveKeyring = keyring != null ? keyring : resolveKeyring();
        if (effectiveKeyring == null) {
            return State.DISABLED;
        }
        Clock effectiveClock = clock != null ? clock : Clock.systemUTC();
        String nonce = effectiveKeyring.mintLaunchNonce(deploymentId, effectiveClock.instant());
        return new State(true, LAUNCH_TOKEN_PARAM, nonce);
    }

    private static OneIdKeyring resolveKeyring() {
        try {
            Object bean = SpringUtils.getBean("oneIdKeyring");
            return bean instanceof OneIdKeyring kr ? kr : null;
        } catch (RuntimeException unavailable) {
            return null;
        }
    }
}
