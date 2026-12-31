/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;


import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;

/**
 * What a saved new-consultation form records with its {@link FormSubmissionGuard} claim, so that a
 * repeat of the same form ends as the first save did.
 *
 * @param requestId the stored consultation request
 * @param digest the {@linkplain FormSubmissionGuard#digest content} that was saved; the content itself is not kept
 * @param signatureNotApplied whether that save warned that the signature was left out
 */
record ConsultationCreateSubmission(String requestId, String digest, boolean signatureNotApplied) {

    /** @return the text for {@link FormSubmissionGuard.Claim#saved} */
    String result() {
        return requestId + ":" + digest + ":" + signatureNotApplied;
    }

    static ConsultationCreateSubmission parse(String result) {
        String[] parts = result.split(":");
        return new ConsultationCreateSubmission(parts[0], parts[1], Boolean.parseBoolean(parts[2]));
    }
}
