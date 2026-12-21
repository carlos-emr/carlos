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
package io.github.carlos_emr.carlos.integration.ereferral.schedule;

import io.github.carlos_emr.carlos.integration.ereferral.retry.EReferralRetryWorkerService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import java.util.Objects;

/**
 * Scheduled entry point for Ontario eReferral–eConsult outbound delivery retries.
 *
 * <p>Short-circuits immediately outside Ontario ({@code billregion != ON}) with zero database
 * queries.</p>
 *
 * @since 2026-12-21
 */
public class EReferralRetryScheduler {

    private final SmartFeatureAvailability availability;
    private final EReferralRetryWorkerService workerService;

    public EReferralRetryScheduler(
            SmartFeatureAvailability availability,
            EReferralRetryWorkerService workerService) {
        this.availability = Objects.requireNonNull(availability, "availability");
        this.workerService = Objects.requireNonNull(workerService, "workerService");
    }

    /** Executes one bounded retry sweep when running in Ontario. */
    public EReferralRetryWorkerService.RetrySweepSummary runScheduledSweep() {
        if (!availability.isOntarioBillingRegion()) {
            return new EReferralRetryWorkerService.RetrySweepSummary(0, 0, 0, 0);
        }
        return workerService.processDueRetries();
    }
}
