/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * You may redistribute and/or modify it under GPL version 2 or later.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.decision.gate;

import java.io.IOException;

import io.github.carlos_emr.carlos.decision.AnnualReviewConfig;

/** POST endpoint for the shared annual review checklist document. */
public final class SaveAnnualReviewChecklist2Action extends AnnualReviewEditor2Action {
    @Override
    public String execute() throws IOException {
        return save(AnnualReviewConfig.CHECKLIST);
    }
}
