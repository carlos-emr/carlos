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
package io.github.carlos_emr.carlos.integration.launch.dto;

import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import java.time.Instant;
import java.util.Objects;

/**
 * Outcome of preparing an OntarioMD Contextual Launch session.
 *
 * <p>{@link #toString()} deliberately omits the launch URL and opaque launch handle to keep
 * transient tokens out of application logs.</p>
 *
 * @param status                Status outcome classification
 * @param launchUrl             String validated HTTPS launch URL when {@code READY}, else {@code null}
 * @param launchToken           String opaque SMART EHR launch handle when {@code READY}, else {@code null}
 * @param launchExpiresAt       Instant launch handle expiry when {@code READY}, else {@code null}
 * @param cmsHubTopic           String CMS hub topic when synchronized, else {@code null}
 * @param uaoUpi                String active ONE ID UAO UPI when verified, else {@code null}
 * @param returnDestination     OneIdReturnDestination resume target when step-up/picker is needed
 * @param errorCategory         String fixed non-PHI refusal category when not ready
 * @since 2026-12-21
 */
public record ContextualLaunchResult(
        Status status,
        String launchUrl,
        String launchToken,
        Instant launchExpiresAt,
        String cmsHubTopic,
        String uaoUpi,
        OneIdReturnDestination returnDestination,
        String errorCategory) {

    /** High-level contextual launch outcomes. */
    public enum Status {
        /** Context established and validated HTTPS launch URL constructed. */
        READY,
        /** Active ONE ID gateway token required; redirect clinician through ONE ID step-up returning to {@code /econsult/resume}. */
        STEP_UP_REQUIRED,
        /** Clinician has an active step-up grant awaiting UAO authority selection. */
        AUTHORITY_PENDING,
        /** Feature disabled or running outside Ontario. */
        DISABLED,
        /** Clinician lacks patient-chart or eReferral authorization. */
        DENIED,
        /** Configuration invalid, origin rejected, or upstream CMS synchronization unavailable. */
        UNAVAILABLE
    }

    public ContextualLaunchResult {
        Objects.requireNonNull(status, "status");
    }

    public static ContextualLaunchResult ready(
            String launchUrl,
            String launchToken,
            Instant launchExpiresAt,
            String cmsHubTopic,
            String uaoUpi) {
        return new ContextualLaunchResult(
                Status.READY, launchUrl, launchToken, launchExpiresAt, cmsHubTopic, uaoUpi, null, null);
    }

    public static ContextualLaunchResult stepUpRequired(OneIdReturnDestination destination, String reason) {
        return new ContextualLaunchResult(
                Status.STEP_UP_REQUIRED, null, null, null, null, null, destination, reason);
    }

    public static ContextualLaunchResult authorityPending(String reason) {
        return new ContextualLaunchResult(
                Status.AUTHORITY_PENDING, null, null, null, null, null,
                OneIdReturnDestination.ONEID_UAO_SELECT, reason);
    }

    public static ContextualLaunchResult disabled(String reason) {
        return new ContextualLaunchResult(Status.DISABLED, null, null, null, null, null, null, reason);
    }

    public static ContextualLaunchResult denied(String reason) {
        return new ContextualLaunchResult(Status.DENIED, null, null, null, null, null, null, reason);
    }

    public static ContextualLaunchResult unavailable(String reason) {
        return new ContextualLaunchResult(Status.UNAVAILABLE, null, null, null, null, null, null, reason);
    }

    @Override
    public String toString() {
        return "ContextualLaunchResult[status=" + status
                + ", returnDestination=" + returnDestination
                + ", errorCategory=" + errorCategory + "]";
    }
}
