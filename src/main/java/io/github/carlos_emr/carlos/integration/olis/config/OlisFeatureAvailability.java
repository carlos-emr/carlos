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
package io.github.carlos_emr.carlos.integration.olis.config;

import io.github.carlos_emr.CarlosProperties;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Property-based jurisdictional feature guard restricting OntarioMD OLIS integration
 * strictly to Ontario ({@code billregion=ON}) deployments.
 *
 * <p>Evaluates solely from application properties without touching any database table so
 * non-Ontario deployments (such as BC or generic clinics) execute zero {@code olis_*} SQL
 * queries at startup or runtime.</p>
 *
 * @since 2026-12-20
 */
public class OlisFeatureAvailability {

    private static final String ONTARIO_BILL_REGION = "ON";
    private static final boolean HL7_TRANSPORT_OFFERED = false;

    private final Supplier<String> billRegionSupplier;

    /**
     * Constructs the guard reading {@code billregion} from {@link CarlosProperties}.
     */
    public OlisFeatureAvailability() {
        this(() -> CarlosProperties.getInstance().getProperty("billregion"));
    }

    /**
     * Constructs the guard with a custom region supplier for deterministic testing.
     *
     * @param billRegionSupplier Supplier returning the configured {@code billregion} value
     */
    public OlisFeatureAvailability(Supplier<String> billRegionSupplier) {
        this.billRegionSupplier = Objects.requireNonNull(billRegionSupplier, "billRegionSupplier");
    }

    /**
     * Returns {@code true} iff the active deployment targets Ontario ({@code billregion=ON}).
     *
     * @return boolean {@code true} only for Ontario installations
     */
    public boolean isAvailable() {
        String region = billRegionSupplier.get();
        return region != null && ONTARIO_BILL_REGION.equals(region.trim().toUpperCase(Locale.ROOT));
    }

    /**
     * Alias for {@link #isAvailable()} matching peer Ontario integration feature guards.
     *
     * @return boolean {@code true} only for Ontario installations
     */
    public boolean isOntarioDeployment() {
        return isAvailable();
    }

    /**
     * Returns whether this release offers the OLIS HL7/SOAP transport and the polling that runs on it.
     *
     * <p>Both are closed: the message and envelope that the code builds are not the ones Ontario
     * Health publishes in its OLIS Interface Specification (HL7 2.3.1 {@code SPQ^Znn^SPQ_Q08}
     * inside PKCS#7 {@code SignedRequest/SignedData}), so no result could arrive over them. This is
     * a constant and not a property, because no setting of a site can make the transport work. The
     * code behind it stays, unreachable, for the project that builds the published format. Every
     * entry point asks this method; clinicians search by hand over FHIR.</p>
     *
     * @return boolean {@code true} only when the HL7/SOAP transport and polling may be used
     */
    public boolean isHl7TransportOffered() {
        return HL7_TRANSPORT_OFFERED;
    }
}
