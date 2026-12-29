/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.ereferral.dao;

import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import java.util.Locale;
import java.util.Set;

/**
 * What a search of the stored referrals asks for. A {@code null} asks nothing about that column.
 *
 * @param demographicNo          Integer the patient
 * @param status                 StoredWords the accepted words in {@code status} of a referral without a waiting change
 * @param statusWhileChangeWaits StoredWords the same while a change from the partner waits for a clinician
 * @param taskStatus             StoredWords the accepted words in {@code task_status}
 * @param workflowKinds          Set the accepted workflows, as stored
 * @param identifiers            Set of which one is the placer identifier or the FHIR id of the referral, letter by
 *                               letter
 * @since 2026-12-25
 */
public record EReferralRequestCriteria(
        Integer demographicNo,
        StoredWords status,
        StoredWords statusWhileChangeWaits,
        StoredWords taskStatus,
        Set<String> workflowKinds,
        Set<String> identifiers) {

    /**
     * The words a column may hold. A partner's message can store a word that this version does not know, so a search
     * has to be able to ask for the rest as well.
     *
     * @param words  Set lower-case words
     * @param others boolean false when the column must hold one of {@code words}, true when it must hold any other
     * @param blank  boolean whether a column without a word is accepted too
     */
    public record StoredWords(Set<String> words, boolean others, boolean blank) {

        boolean matches(String stored) {
            if (stored == null || stored.isBlank()) {
                return blank;
            }
            return words.contains(stored.trim().toLowerCase(Locale.ROOT)) != others;
        }
    }

    /** @return EReferralRequestCriteria every referral that is not revoked, of one patient or of all with null */
    public static EReferralRequestCriteria ofPatient(Integer demographicNo) {
        return new EReferralRequestCriteria(demographicNo, null, null, null, null, null);
    }

    /** @return boolean whether the search of the database would find this referral too */
    public boolean matches(EReferralRequest referral) {
        return !referral.isRevoked()
                && (demographicNo == null || demographicNo.equals(referral.getDemographicNo()))
                && (status == null || referral.getPendingCorrectionAt() != null || status.matches(referral.getStatus()))
                && (statusWhileChangeWaits == null || referral.getPendingCorrectionAt() == null
                        || statusWhileChangeWaits.matches(referral.getStatus()))
                && (taskStatus == null || taskStatus.matches(referral.getTaskStatus()))
                && (workflowKinds == null || workflowKinds.contains(referral.getWorkflowKind()))
                && matchesIdentifier(referral);
    }

    /** The database ignores case and accents where this does not. */
    boolean matchesIdentifier(EReferralRequest referral) {
        return identifiers == null || demographicNo != null && identifiers.contains(referral.getFhirServiceRequestId())
                || (referral.getPlacerIdentifier() != null && identifiers.contains(referral.getPlacerIdentifier()));
    }
}
