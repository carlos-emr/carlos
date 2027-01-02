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
package io.github.carlos_emr.carlos.integration.oneid.config;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import jakarta.servlet.http.HttpServletResponse;

import java.util.function.Supplier;

/**
 * Evaluates Ontario jurisdictional isolation and independent ONE ID capability gates
 * ({@code directLoginEnabled}, {@code stepUpEnabled}, {@code gatewayEnabled}) plus the controlled
 * off-state HTTP response contract ({@code 404} non-ON, {@code 503} ON, {@code Cache-Control: no-store}).
 *
 * <p>Outside Ontario billing regions ({@code billregion != ON}), all ONE ID capabilities are
 * unconditionally disabled with zero database queries and zero outbound network calls.</p>
 *
 * @since 2026-12-05
 */
public class OneIdFeatureAvailability {

    private static final String ONTARIO_BILL_REGION = "ON";

    private final Supplier<String> billRegionSupplier;

    /**
     * Constructs availability evaluator backed by {@link CarlosProperties}.
     */
    public OneIdFeatureAvailability() {
        this(() -> CarlosProperties.getInstance().getProperty("billregion", ""));
    }

    /**
     * Constructs availability evaluator with an injectable billing-region supplier for testing.
     *
     * @param billRegionSupplier Supplier&lt;String&gt; returning the configured {@code billregion}
     */
    public OneIdFeatureAvailability(Supplier<String> billRegionSupplier) {
        this.billRegionSupplier = billRegionSupplier != null ? billRegionSupplier : () -> "";
    }

    /**
     * Returns whether this CARLOS EMR deployment is configured for the Ontario billing region.
     *
     * @return boolean {@code true} only when {@code billregion} is {@code ON} (case-insensitive)
     */
    public boolean isOntarioBillingRegion() {
        String region = billRegionSupplier.get();
        return region != null && ONTARIO_BILL_REGION.equals(region.trim().toUpperCase(java.util.Locale.ROOT));
    }

    /**
     * Returns whether the ONE ID administration console is reachable on this deployment
     * (Ontario billing region only; the individual pages still enforce {@code _admin.oneid.*}).
     *
     * @return boolean {@code true} on Ontario deployments
     */
    public boolean isAdminSurfaceAvailable() {
        return isOntarioBillingRegion();
    }

    /**
     * Returns whether the persisted profile configuration is {@link OneIdProfileStatus#ACTIVE}
     * on an Ontario deployment.
     *
     * @param config OneIdProfileConfig persisted deployment profile (may be {@code null})
     * @return boolean {@code true} when Ontario and profile status is {@code ACTIVE}
     */
    public boolean isProfileActive(OneIdProfileConfig config) {
        return isOntarioBillingRegion()
                && config != null
                && OneIdProfileStatus.ACTIVE.name().equals(config.getProfileStatus())
                && config.getActiveProfileJson() != null
                && !config.getActiveProfileJson().isBlank();
    }

    /**
     * Returns whether Direct ONE ID Login on the login page is active.
     *
     * @param config OneIdProfileConfig persisted deployment profile (may be {@code null})
     * @return boolean {@code true} only when Ontario, profile is ACTIVE, and {@code directLoginEnabled} is true
     */
    public boolean isDirectLoginAvailable(OneIdProfileConfig config) {
        return isProfileActive(config) && config.isDirectLoginEnabled();
    }

    /**
     * Returns whether post-login Step-Up ("Connect ONE ID") is active.
     *
     * @param config OneIdProfileConfig persisted deployment profile (may be {@code null})
     * @return boolean {@code true} only when Ontario, profile is ACTIVE, and {@code stepUpEnabled} is true
     */
    public boolean isStepUpAvailable(OneIdProfileConfig config) {
        return isProfileActive(config) && config.isStepUpEnabled();
    }

    /**
     * Returns whether clinician ONE ID self-service / linking is active (either Direct Login or Step-Up).
     *
     * @param config OneIdProfileConfig persisted deployment profile (may be {@code null})
     * @return boolean {@code true} when Ontario, profile is ACTIVE, and at least one identity mode is enabled
     */
    public boolean isIdentityFlowAvailable(OneIdProfileConfig config) {
        return isDirectLoginAvailable(config) || isStepUpAvailable(config);
    }

    /**
     * Returns whether outbound ONE Access Provider Gateway calls are permitted.
     *
     * @param config OneIdProfileConfig persisted deployment profile (may be {@code null})
     * @return boolean {@code true} only when Ontario, profile is ACTIVE, and {@code gatewayEnabled} is true
     */
    public boolean isGatewayAvailable(OneIdProfileConfig config) {
        return isProfileActive(config) && config.isGatewayEnabled();
    }

    /**
     * Returns the controlled HTTP status code when a ONE ID endpoint is requested in an
     * unavailable/off state ({@code 404} outside Ontario; {@code 503} on Ontario).
     *
     * @return int {@link HttpServletResponse#SC_NOT_FOUND} or {@link HttpServletResponse#SC_SERVICE_UNAVAILABLE}
     */
    public int unavailableHttpStatus() {
        return isOntarioBillingRegion()
                ? HttpServletResponse.SC_SERVICE_UNAVAILABLE
                : HttpServletResponse.SC_NOT_FOUND;
    }

    /**
     * Applies mandatory {@code no-store} cache headers and controlled unavailable HTTP status
     * without allocating a session or performing database writes.
     *
     * @param response HttpServletResponse servlet response
     */
    public void applyUnavailableHeadersAndStatus(HttpServletResponse response) {
        if (response == null) {
            return;
        }
        response.setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
        response.setHeader("Pragma", "no-cache");
        response.setStatus(unavailableHttpStatus());
    }
}
