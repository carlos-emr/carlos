/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.eform;

import io.github.carlos_emr.carlos.commn.model.EFormData;

/** The hidden field selects a stamp. Only the authenticated actor or the verified prior revision authorizes it. */
public final class EFormStampSigner {
    public static final String FIELD = "current_user_id";

    private EFormStampSigner() { }

    /**
     * The signer to record with a saved form, or none. A clear is intentional. A new signature must be the acting
     * user's own. A copy from before signers were recorded can be saved again as it stands, without a signer: its
     * stamp stays off the PDF ({@link #trusted}) until the signer saves it.
     */
    public static String verify(String requested, String actor, EFormData prior, String priorValue) {
        if (requested == null || requested.isBlank()) return null;
        if (requested.equals(actor)) return actor;
        if (prior != null && requested.equals(priorValue)) {
            return trusted(requested, prior.getStampSigner(), prior.getProviderNo()) ? requested : null;
        }
        throw new SecurityException("Unverified eForm signature stamp");
    }

    /** Legacy rows lack provenance. Accept only a stamp matching the recorded author on those rows. */
    public static boolean trusted(String value, String verified, String author) {
        return value != null && !value.isBlank() && value.equals(verified == null ? author : verified);
    }
}
