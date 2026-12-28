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
import java.util.List;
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
 * @param missingItems          List&lt;String&gt; names of what is missing, never their values: chart items
 *                              for {@link #PATIENT_CONTEXT_INCOMPLETE}, items of the user's record for
 *                              {@link #USER_CONTEXT_INCOMPLETE}, settings for {@link #CONTEXT_SERVICE_NOT_SET_UP}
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
        String errorCategory,
        List<String> missingItems) {

    /** The chart lacks an item the context service requires, so nothing was sent (CM08.01). */
    public static final String PATIENT_CONTEXT_INCOMPLETE = "PATIENT_CONTEXT_INCOMPLETE";

    /** The context service did not confirm that it now holds this patient (CM05.01, CM08.02). */
    public static final String PATIENT_CONTEXT_NOT_CONFIRMED = "PATIENT_CONTEXT_NOT_CONFIRMED";

    /** The application needs a clinician who signed in with MFA or ONE ID, and this one did neither. */
    public static final String MFA_REQUIRED = "NATIVE_MFA_REQUIRED";

    /**
     * CARLOS may not call the context service this connection names, or cannot with the present
     * settings. An administrator has to correct that; connecting again changes nothing.
     */
    public static final String CONTEXT_SERVICE_NOT_SET_UP = "CONTEXT_SERVICE_NOT_SET_UP";

    /** The gateway part of {@link #CONTEXT_SERVICE_NOT_SET_UP}, beside the names of {@code CmsEndpoint.Problem}. */
    public static final String GATEWAY_SETTINGS = "GATEWAY_SETTINGS";

    /** The user's own record lacks an item the context service requires (CM08.01). */
    public static final String USER_CONTEXT_INCOMPLETE = "USER_CONTEXT_INCOMPLETE";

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
        missingItems = missingItems == null ? List.of() : List.copyOf(missingItems);
    }

    public static ContextualLaunchResult ready(
            String launchUrl,
            String launchToken,
            Instant launchExpiresAt,
            String cmsHubTopic,
            String uaoUpi) {
        return new ContextualLaunchResult(
                Status.READY, launchUrl, launchToken, launchExpiresAt, cmsHubTopic, uaoUpi, null, null, List.of());
    }

    public static ContextualLaunchResult stepUpRequired(OneIdReturnDestination destination, String reason) {
        return new ContextualLaunchResult(
                Status.STEP_UP_REQUIRED, null, null, null, null, null, destination, reason, List.of());
    }

    public static ContextualLaunchResult authorityPending(String reason) {
        return new ContextualLaunchResult(
                Status.AUTHORITY_PENDING, null, null, null, null, null,
                OneIdReturnDestination.ONEID_UAO_SELECT, reason, List.of());
    }

    public static ContextualLaunchResult disabled(String reason) {
        return new ContextualLaunchResult(Status.DISABLED, null, null, null, null, null, null, reason, List.of());
    }

    public static ContextualLaunchResult denied(String reason) {
        return new ContextualLaunchResult(Status.DENIED, null, null, null, null, null, null, reason, List.of());
    }

    public static ContextualLaunchResult unavailable(String reason) {
        return new ContextualLaunchResult(
                Status.UNAVAILABLE, null, null, null, null, null, null, reason, List.of());
    }

    /**
     * @param missingItems List&lt;String&gt; the names of what the chart lacks
     * @return ContextualLaunchResult a launch refused because the patient could not be sent
     */
    public static ContextualLaunchResult patientContextIncomplete(List<String> missingItems) {
        return new ContextualLaunchResult(
                Status.UNAVAILABLE, null, null, null, null, null, null, PATIENT_CONTEXT_INCOMPLETE, missingItems);
    }

    /**
     * @param missingSetting String what is not set up: a name of {@code CmsEndpoint.Problem} or {@link #GATEWAY_SETTINGS}
     * @return ContextualLaunchResult a launch refused because the context service cannot be called
     */
    public static ContextualLaunchResult contextServiceNotSetUp(String missingSetting) {
        return new ContextualLaunchResult(Status.UNAVAILABLE, null, null, null, null, null, null,
                CONTEXT_SERVICE_NOT_SET_UP, List.of(missingSetting));
    }

    /**
     * @param missingItems List&lt;String&gt; the names of what the user's record lacks
     * @return ContextualLaunchResult a launch refused because the user could not be sent
     */
    public static ContextualLaunchResult userContextIncomplete(List<String> missingItems) {
        return new ContextualLaunchResult(
                Status.UNAVAILABLE, null, null, null, null, null, null, USER_CONTEXT_INCOMPLETE, missingItems);
    }

    /**
     * @return boolean whether the user can do something about it, and is therefore told the reason in words
     */
    public boolean isExplainedToUser() {
        return PATIENT_CONTEXT_INCOMPLETE.equals(errorCategory) || PATIENT_CONTEXT_NOT_CONFIRMED.equals(errorCategory)
                || CONTEXT_SERVICE_NOT_SET_UP.equals(errorCategory) || USER_CONTEXT_INCOMPLETE.equals(errorCategory)
                || MFA_REQUIRED.equals(errorCategory);
    }

    @Override
    public String toString() {
        return "ContextualLaunchResult[status=" + status
                + ", returnDestination=" + returnDestination
                + ", errorCategory=" + errorCategory + "]";
    }
}
