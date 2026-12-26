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

import io.github.carlos_emr.carlos.integration.oneid.config.OneIdSettingException;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.time.Instant;
import java.util.Objects;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.ObjectFactory;

/**
 * Verifies live Direct ONE ID grants for SMART-on-FHIR token issuance and bearer resource access,
 * delegating to {@link OneIdGrantEnforcementService#validateDirectGrantById(Long)}.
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

    private static final Logger logger = MiscUtils.getLogger();
    private static final String UNAVAILABLE = "ONEID_ENFORCEMENT_UNAVAILABLE";

    private final ObjectFactory<OneIdGrantEnforcementService> enforcementService;

    /**
     * Constructs the verifier backed by {@link OneIdGrantEnforcementService}.
     *
     * <p>The service is looked up when a grant is checked. The web filters of the SMART addresses
     * need this verifier at start-up in every province, and a wrong ONE ID setting must not keep
     * them, and with them CARLOS, from starting.</p>
     *
     * @param enforcementService ObjectFactory&lt;OneIdGrantEnforcementService&gt; looks the service up
     */
    public SmartDirectOneIdVerifier(ObjectFactory<OneIdGrantEnforcementService> enforcementService) {
        this.enforcementService = Objects.requireNonNull(enforcementService, "enforcementService");
    }

    /**
     * Executes the full Direct ONE ID validation predicate for {@code oneIdBrowserGrantId}.
     *
     * @param oneIdBrowserGrantId Long {@code oneid_browser_grant.id} bound to the SMART grant
     * @return VerificationResult live verdict and upper-bound lifetime cap
     */
    public VerificationResult verify(Long oneIdBrowserGrantId) {
        if (oneIdBrowserGrantId == null) {
            return VerificationResult.denied(UNAVAILABLE);
        }
        OneIdGrantEnforcementService enforcement;
        try {
            enforcement = enforcementService.getObject();
        } catch (BeansException e) {
            logger.error("A SMART connection made with ONE ID is refused because ONE ID is unavailable: {}",
                    OneIdSettingException.describe(e));
            return VerificationResult.denied(UNAVAILABLE);
        }
        OneIdGrantEnforcementService.DirectGrantCheckResult check =
                enforcement.validateDirectGrantById(oneIdBrowserGrantId);
        if (check == null || !check.valid()) {
            return VerificationResult.denied(check == null ? "ONEID_GRANT_INVALID" : check.refusalReason());
        }
        return VerificationResult.allowed(check.lifetimeCap());
    }
}
