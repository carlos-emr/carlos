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
package io.github.carlos_emr.carlos.integration.smart.service;

import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import java.time.Instant;
import java.util.Objects;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Verifies live Direct ONE ID grants for SMART-on-FHIR token issuance and bearer resource access,
 * delegating to {@link OneIdGrantEnforcementService#validateDirectGrantById(Long)}.
 *
 * <p>Resolves Ontario's {@link OneIdGrantEnforcementService} lazily via {@link ObjectProvider}
 * only when {@code billregion=ON}, preventing eager Tomcat filter startup from instantiating
 * ONE ID keyrings or trust roots on non-Ontario deployments.</p>
 *
 * @since 2026-12-21
 */
public class SmartDirectOneIdVerifier {

    /**
     * Outcome of checking a Direct ONE ID browser grant bound to a SMART authorization.
     *
     * @param valid          boolean {@code true} only when every Direct ONE ID predicate passes
     * @param lifetimeCap    Instant upper bound ({@code min(absoluteExpiresAt, brokerExpiresAt)})
     * @param refusalReason  String fixed non-PHI refusal code when invalid
     */
    public record VerificationResult(boolean valid, Instant lifetimeCap, String refusalReason) {

        public static VerificationResult allowed(Instant lifetimeCap) {
            return new VerificationResult(true, lifetimeCap, null);
        }

        public static VerificationResult denied(String reason) {
            return new VerificationResult(false, null, reason);
        }
    }

    private final SmartFeatureAvailability availability;
    private final OneIdGrantEnforcementService directEnforcementService;
    private ObjectProvider<OneIdGrantEnforcementService> enforcementServiceProvider;

    /**
     * Province-independent Spring constructor avoiding eager instantiation of Ontario ONE ID beans
     * on non-Ontario deployments.
     *
     * @param availability SmartFeatureAvailability regional guard for ONE ID
     */
    public SmartDirectOneIdVerifier(SmartFeatureAvailability availability) {
        this(availability, null);
    }

    /**
     * Constructs the verifier backed directly by {@link OneIdGrantEnforcementService} (for tests
     * or direct wiring).
     *
     * @param availability       SmartFeatureAvailability regional guard for ONE ID
     * @param enforcementService OneIdGrantEnforcementService optional enforcement bean (fails closed if null)
     */
    public SmartDirectOneIdVerifier(
            SmartFeatureAvailability availability, OneIdGrantEnforcementService enforcementService) {
        this.availability = Objects.requireNonNull(availability, "availability");
        this.directEnforcementService = enforcementService;
    }

    /** Injects lazy {@link ObjectProvider} for Ontario {@link OneIdGrantEnforcementService}. */
    @Autowired(required = false)
    public void setEnforcementServiceProvider(ObjectProvider<OneIdGrantEnforcementService> provider) {
        this.enforcementServiceProvider = provider;
    }

    /**
     * Executes the full Direct ONE ID validation predicate for {@code oneIdBrowserGrantId}.
     *
     * @param oneIdBrowserGrantId Long {@code oneid_browser_grant.id} bound to the SMART grant
     * @return VerificationResult live verdict and upper-bound lifetime cap
     */
    public VerificationResult verify(Long oneIdBrowserGrantId) {
        if (!availability.isOntarioBillingRegion() || oneIdBrowserGrantId == null) {
            return VerificationResult.denied("ONEID_ENFORCEMENT_UNAVAILABLE");
        }
        OneIdGrantEnforcementService enforcementService = directEnforcementService;
        if (enforcementService == null && enforcementServiceProvider != null) {
            try {
                enforcementService = enforcementServiceProvider.getIfAvailable();
            } catch (BeansException unavailable) {
                return VerificationResult.denied("ONEID_ENFORCEMENT_UNAVAILABLE");
            }
        }
        if (enforcementService == null) {
            return VerificationResult.denied("ONEID_ENFORCEMENT_UNAVAILABLE");
        }
        OneIdGrantEnforcementService.DirectGrantCheckResult check =
                enforcementService.validateDirectGrantById(oneIdBrowserGrantId);
        if (check == null) {
            return VerificationResult.denied("ONEID_GRANT_INVALID");
        }
        if (!check.valid()) {
            return VerificationResult.denied(check.refusalReason());
        }
        return VerificationResult.allowed(check.lifetimeCap());
    }
}
