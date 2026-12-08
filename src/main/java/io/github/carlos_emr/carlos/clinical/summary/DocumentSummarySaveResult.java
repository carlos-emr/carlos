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
package io.github.carlos_emr.carlos.clinical.summary;

import java.util.Objects;
import java.util.Optional;

/**
 * What happened when a draft summary was offered for saving. Every refusal is an ordinary answer, not an exception:
 * the interactive button still shows the summary it made, and the planner (S3) simply moves on.
 *
 * @param outcome what happened
 * @param summary the saved row for {@link Outcome#SAVED} and {@link Outcome#EXISTING}; empty for a refusal
 * @since 2026-12-03
 */
public record DocumentSummarySaveResult(Outcome outcome, Optional<SavedDocumentSummary> summary) {
    /** The four answers. */
    public enum Outcome {
        /** A new row was written. */
        SAVED,
        /** A row with the same key already existed (an earlier or concurrent save); it is returned unchanged. */
        EXISTING,
        /** The patient opted out of saved summaries; nothing was written. */
        REFUSED_OPTED_OUT,
        /** The document was deleted, moved to another patient, or its bytes changed since the summary was made. */
        REFUSED_DOCUMENT_CHANGED
    }

    /** Requires a row exactly for the two outcomes that have one. */
    public DocumentSummarySaveResult {
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(summary, "summary");
        boolean hasRow = outcome == Outcome.SAVED || outcome == Outcome.EXISTING;
        if (hasRow != summary.isPresent()) {
            throw new IllegalArgumentException(outcome + (hasRow ? " needs a saved row" : " must not carry a row"));
        }
    }

    public static DocumentSummarySaveResult saved(SavedDocumentSummary row) {
        return new DocumentSummarySaveResult(Outcome.SAVED, Optional.of(row));
    }

    public static DocumentSummarySaveResult existing(SavedDocumentSummary row) {
        return new DocumentSummarySaveResult(Outcome.EXISTING, Optional.of(row));
    }

    public static DocumentSummarySaveResult refused(Outcome outcome) {
        return new DocumentSummarySaveResult(outcome, Optional.empty());
    }
}
