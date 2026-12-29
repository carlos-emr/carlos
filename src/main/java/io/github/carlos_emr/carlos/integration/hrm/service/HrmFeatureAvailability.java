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
package io.github.carlos_emr.carlos.integration.hrm.service;

import io.github.carlos_emr.CarlosProperties;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Deployment-level feature guard restricting OntarioMD HRM SFTP transport activation
 * strictly to Ontario ({@code billregion=ON}) installations.
 *
 * <p>Evaluates purely from application properties without touching any database table so
 * BC or generic deployments never query Ontario-only {@code hrm_*} transport tables.</p>
 *
 * @since 2026-12-20
 */
public class HrmFeatureAvailability {

    private static final String ONTARIO_BILL_REGION = "ON";

    private final Supplier<String> billRegionSupplier;

    /**
     * Constructs the guard reading {@code billregion} from {@link CarlosProperties}.
     */
    public HrmFeatureAvailability() {
        this(() -> CarlosProperties.getInstance().getProperty("billregion"));
    }

    /**
     * Constructs the guard with a custom region supplier (for deterministic unit testing).
     *
     * @param billRegionSupplier Supplier returning the configured {@code billregion} code
     */
    public HrmFeatureAvailability(Supplier<String> billRegionSupplier) {
        this.billRegionSupplier = Objects.requireNonNull(billRegionSupplier);
    }

    /**
     * Returns {@code true} iff the active deployment targets Ontario ({@code billregion=ON}).
     *
     * @return boolean {@code true} only for Ontario deployments
     */
    public boolean isOntarioDeployment() {
        String region = billRegionSupplier.get();
        return region != null && ONTARIO_BILL_REGION.equalsIgnoreCase(region.trim());
    }
}
