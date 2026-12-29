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
package io.github.carlos_emr.carlos.integration.ereferral.retry;

import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * Fail-closed {@link BooleanSupplier} adapter exposing {@link CdsImportMaintenanceService#isClinicalAccessBlocked()}
 * to {@link EReferralRetryWorkerService} so background retry sweeps defer cleanly during CDS
 * import maintenance.
 *
 * @since 2026-12-21
 */
public class EReferralMaintenanceActiveSupplier implements BooleanSupplier {

    private final CdsImportMaintenanceService maintenanceService;

    /**
     * Constructs the maintenance-state supplier.
     *
     * @param maintenanceService CdsImportMaintenanceService clinical import maintenance barrier
     */
    public EReferralMaintenanceActiveSupplier(CdsImportMaintenanceService maintenanceService) {
        this.maintenanceService = Objects.requireNonNull(maintenanceService, "maintenanceService");
    }

    @Override
    public boolean getAsBoolean() {
        try {
            return maintenanceService.isClinicalAccessBlocked();
        } catch (RuntimeException unavailable) {
            return true;
        }
    }
}
