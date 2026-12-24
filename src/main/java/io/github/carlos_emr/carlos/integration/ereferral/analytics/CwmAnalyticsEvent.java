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
package io.github.carlos_emr.carlos.integration.ereferral.analytics;

import java.time.Instant;

/**
 * Strictly redacted Ontario Health eReferral Analytics Repository / Central Waitlist Management
 * (CWM) Minimum Data Set ({@code eReferral MDS}) event record.
 *
 * <p>By contract, contains ZERO direct patient identifiers: no patient name, HIN, DOB, address,
 * phone/telecom, or clinical free-text narratives.</p>
 *
 * @since 2026-12-21
 */
public record CwmAnalyticsEvent(
        String eventId,
        Instant eventTimestamp,
        String eventCode,
        String workflowKind,
        String referralStatus,
        String taskStatus,
        String priorityCode,
        String serviceCategoryCode,
        String requesterFacilityOid,
        String targetFacilityOid,
        boolean centralIntakeRouted,
        boolean convertedFromEconsult) {
}
