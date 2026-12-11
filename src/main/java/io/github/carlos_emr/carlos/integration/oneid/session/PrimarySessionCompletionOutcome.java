/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.session;

import io.github.carlos_emr.carlos.commn.model.Facility;
import io.github.carlos_emr.carlos.commn.model.Provider;
import jakarta.servlet.http.HttpSession;

import java.util.Objects;

/**
 * Result of {@link PrimarySessionCompletionService#completePrimarySession}, describing whether the
 * rotated primary session was activated, staged for multi-facility selection, or aborted before
 * session publication because the provider record was missing or the account was revoked.
 *
 * @since 2026-12-05
 */
public final class PrimarySessionCompletionOutcome {

    /** Terminal outcome classification of primary session activation. */
    public enum Status {
        /** Session is active with resolved facility (or null facility when 0 active facilities exist). */
        COMPLETED,
        /** Session is active with {@code PENDING_FACILITY_SELECTION = Boolean.TRUE}; caller must redirect to {@code /select_facility}. */
        PENDING_FACILITY,
        /** Pre-load found no matching {@code Provider} record; no new session was created or registered. */
        MISSING_PROVIDER,
        /**
         * A revocation of the login or provider landed after the credential check began. The new
         * session was unregistered and invalidated; the sign-in was not audited and no facility
         * was assigned.
         */
        REVOKED
    }

    private final Status status;
    private final HttpSession session;
    private final Provider provider;
    private final Facility resolvedFacility;
    private final Integer resolvedFacilityId;
    private final String landingTarget;
    private final String auditFacilityData;
    private final CommittedOneIdPrimaryGrant committedGrant;

    private PrimarySessionCompletionOutcome(
            Status status,
            HttpSession session,
            Provider provider,
            Facility resolvedFacility,
            Integer resolvedFacilityId,
            String landingTarget,
            String auditFacilityData,
            CommittedOneIdPrimaryGrant committedGrant) {
        this.status = Objects.requireNonNull(status, "status");
        this.session = session;
        this.provider = provider;
        this.resolvedFacility = resolvedFacility;
        this.resolvedFacilityId = resolvedFacilityId;
        this.landingTarget = landingTarget;
        this.auditFacilityData = auditFacilityData != null ? auditFacilityData : "";
        this.committedGrant = committedGrant;
    }

    /**
     * Constructs an outcome indicating the provider row was not found during pre-load.
     *
     * @return PrimarySessionCompletionOutcome missing-provider outcome
     */
    public static PrimarySessionCompletionOutcome missingProvider() {
        return new PrimarySessionCompletionOutcome(
                Status.MISSING_PROVIDER, null, null, null, null, null, "", null);
    }

    /**
     * Constructs an outcome indicating the sign-in was revoked while it was being completed.
     *
     * @return PrimarySessionCompletionOutcome revoked outcome
     */
    public static PrimarySessionCompletionOutcome revoked() {
        return new PrimarySessionCompletionOutcome(
                Status.REVOKED, null, null, null, null, null, "", null);
    }

    /**
     * Constructs an outcome indicating an activated session awaiting multi-facility selection.
     *
     * @param session        HttpSession newly rotated session
     * @param provider       Provider loaded provider entity
     * @param landingTarget  String canonical post-facility destination ({@code provider}, {@code caisiPMM}, {@code programLocation})
     * @param committedGrant CommittedOneIdPrimaryGrant optional Direct ONE ID grant metadata
     * @return PrimarySessionCompletionOutcome pending-facility outcome
     */
    public static PrimarySessionCompletionOutcome pendingFacility(
            HttpSession session,
            Provider provider,
            String landingTarget,
            CommittedOneIdPrimaryGrant committedGrant) {
        return new PrimarySessionCompletionOutcome(
                Status.PENDING_FACILITY, session, provider, null, null, landingTarget, "", committedGrant);
    }

    /**
     * Constructs an outcome indicating a fully activated primary session.
     *
     * @param session            HttpSession newly rotated session
     * @param provider           Provider loaded provider entity
     * @param resolvedFacility   Facility resolved current facility (null if zero active facilities exist)
     * @param resolvedFacilityId Integer resolved facility id (null if zero active facilities exist)
     * @param landingTarget      String canonical landing target ({@code provider}, {@code caisiPMM}, {@code programLocation})
     * @param auditFacilityData  String audit data string ({@code facilityId=N} or empty)
     * @param committedGrant     CommittedOneIdPrimaryGrant optional Direct ONE ID grant metadata
     * @return PrimarySessionCompletionOutcome completed outcome
     */
    public static PrimarySessionCompletionOutcome completed(
            HttpSession session,
            Provider provider,
            Facility resolvedFacility,
            Integer resolvedFacilityId,
            String landingTarget,
            String auditFacilityData,
            CommittedOneIdPrimaryGrant committedGrant) {
        return new PrimarySessionCompletionOutcome(
                Status.COMPLETED,
                session,
                provider,
                resolvedFacility,
                resolvedFacilityId,
                landingTarget,
                auditFacilityData,
                committedGrant);
    }

    public Status getStatus() {
        return status;
    }

    public HttpSession getSession() {
        return session;
    }

    public Provider getProvider() {
        return provider;
    }

    public Facility getResolvedFacility() {
        return resolvedFacility;
    }

    public Integer getResolvedFacilityId() {
        return resolvedFacilityId;
    }

    public String getLandingTarget() {
        return landingTarget;
    }

    public String getAuditFacilityData() {
        return auditFacilityData;
    }

    public CommittedOneIdPrimaryGrant getCommittedGrant() {
        return committedGrant;
    }
}
