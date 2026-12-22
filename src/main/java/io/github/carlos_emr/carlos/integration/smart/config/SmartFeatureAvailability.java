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
package io.github.carlos_emr.carlos.integration.smart.config;

import io.github.carlos_emr.CarlosProperties;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Ontario-only activation guard for SMART-on-FHIR v2.0, OntarioMD Contextual Launch, and
 * Ontario eReferral-eConsult features.
 *
 * <p>Outside {@code billregion=ON}, all callers short-circuit immediately without issuing any SQL
 * queries against {@code fhir_smart_*} or {@code ereferral_*} tables.</p>
 *
 * @since 2026-12-21
 */
@edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
        value = "IMPROPER_UNICODE",
        justification = "ASCII-only provincial region code comparison using Locale.ROOT")
public class SmartFeatureAvailability {

    private static final String ONTARIO_REGION = "ON";

    private final Supplier<String> billRegionSupplier;

    /** Default constructor backed by {@link CarlosProperties}. */
    public SmartFeatureAvailability() {
        this(() -> CarlosProperties.getInstance().getProperty("billregion"));
    }

    /**
     * Injectable constructor for deterministic unit testing.
     *
     * @param billRegionSupplier Supplier&lt;String&gt; supplier of the configured {@code billregion}
     */
    public SmartFeatureAvailability(Supplier<String> billRegionSupplier) {
        this.billRegionSupplier = Objects.requireNonNull(billRegionSupplier, "billRegionSupplier");
    }

    /**
     * Reports whether this deployment is configured for Ontario ({@code billregion=ON}).
     *
     * @return boolean {@code true} only when {@code billregion} normalizes to {@code ON}
     */
    public boolean isOntarioBillingRegion() {
        String raw = billRegionSupplier.get();
        if (raw == null || raw.isBlank()) {
            return false;
        }
        return ONTARIO_REGION.equals(raw.trim().toUpperCase(Locale.ROOT));
    }
}
