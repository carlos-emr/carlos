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
package io.github.carlos_emr.carlos.integration.ereferral.web;

/**
 * The fields of a request to {@link ReconcileEReferralCorrectionController}.
 *
 * @param correctionVersion digest of a correction saved in the earlier workflow, before separate pending content
 * @param decision {@code accept} or {@code keep}
 * @param correctionReceived when the correction the clinician saw arrived, so that a newer one is not decided on
 *         unseen
 * @param contentApplied the time CARLOS keeps with the values the clinician saw as the present ones (the last update
 *         of the partner that was applied), so that a later update is not overwritten unseen; blank for a referral
 *         that does not know it
 * @since 2026-12-29
 */
public record ReconcileEReferralCorrectionForm(String serviceRequestId, String correctionVersion, String decision,
        String correctionReceived, String contentApplied) {
}
