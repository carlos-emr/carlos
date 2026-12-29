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
 * @since 2026-12-29
 */
public class ReconcileEReferralCorrectionForm {

    private String serviceRequestId;
    private String correctionVersion;
    private String decision;
    private String correctionReceived;
    private String contentApplied;

    public void setServiceRequestId(String serviceRequestId) {
        this.serviceRequestId = serviceRequestId;
    }

    /** Digest of a correction saved in the earlier workflow, before separate pending content. */
    public void setCorrectionVersion(String correctionVersion) {
        this.correctionVersion = correctionVersion;
    }

    /** {@code accept} or {@code keep}. */
    public void setDecision(String decision) {
        this.decision = decision;
    }

    /** When the correction the clinician saw arrived, so that a newer one is not decided on unseen. */
    public void setCorrectionReceived(String correctionReceived) {
        this.correctionReceived = correctionReceived;
    }

    /**
     * The time CARLOS keeps with the values the clinician saw as the present ones (the last update of the partner that
     * was applied), so that a later update is not overwritten unseen. Blank for a referral that does not know it.
     */
    public void setContentApplied(String contentApplied) {
        this.contentApplied = contentApplied;
    }

    public String getContentApplied() {
        return contentApplied;
    }

    public String getCorrectionReceived() {
        return correctionReceived;
    }

    public String getCorrectionVersion() {
        return correctionVersion;
    }

    public String getDecision() {
        return decision;
    }

    public String getServiceRequestId() {
        return serviceRequestId;
    }
}
