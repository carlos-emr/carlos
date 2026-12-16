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

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * One saved summary, already opened: the key it is current for, who it belongs to, the draft the model wrote, and the
 * clinician-reviewed text once someone has approved it. Only {@code SavedDocumentSummaryService} builds these, after
 * the rights check, the owner check and the integrity check on both sealed columns.
 *
 * <p>It holds clinical text: {@link #toString()} names only the row id and the document.</p>
 *
 * @param id the row id, a lower-case UUID (also bound into each sealed column's associated data)
 * @param key what the summary is current for
 * @param demographicNo the patient the document belonged to when the summary was saved
 * @param origin who asked for it
 * @param requestedBy the provider who pressed the button ({@link Origin#INTERACTIVE}), otherwise {@code null}
 * @param draft the model's summary
 * @param reviewed the approved text, when a clinician has approved it
 * @param reviewedBy the approving provider, exactly when {@code reviewed} is present
 * @param reviewedAt when it was approved, exactly when {@code reviewed} is present
 * @param traceCounts how it was made, names and numbers only
 * @param createdAt when it was saved
 * @param rowVersion the optimistic-lock version an approval must name
 * @since 2026-12-03
 */
public record SavedDocumentSummary(String id, DocumentSummaryKey key, int demographicNo, Origin origin, String requestedBy,
        DraftPayload draft, Optional<DraftPayload> reviewed, String reviewedBy, Instant reviewedAt, TraceCounts traceCounts,
        Instant createdAt, int rowVersion) {
    static final Pattern ID = Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    /** Checks the invariants the table also enforces, so a row that breaks one is never shown. */
    public SavedDocumentSummary {
        if (id == null || !ID.matcher(id).matches()) throw new IllegalArgumentException("A saved summary id is not a UUID");
        Objects.requireNonNull(key, "key");
        if (demographicNo <= 0) throw new IllegalArgumentException("A patient number is not positive");
        Objects.requireNonNull(origin, "origin").checkRequestedBy(requestedBy);
        Objects.requireNonNull(draft, "draft");
        Objects.requireNonNull(reviewed, "reviewed");
        boolean approved = reviewed.isPresent();
        if (approved != (reviewedBy != null && !reviewedBy.isBlank()) || approved != (reviewedAt != null)) {
            throw new IllegalArgumentException("A reviewed summary needs exactly its reviewer and time");
        }
        Objects.requireNonNull(traceCounts, "traceCounts");
        Objects.requireNonNull(createdAt, "createdAt");
        if (rowVersion < 0) throw new IllegalArgumentException("A row version is negative");
    }

    /** @return the text to show: the reviewed text once approved, otherwise the draft */
    public DraftPayload shown() {
        return reviewed.orElse(draft);
    }

    /** @return {@code true} once a clinician has approved it */
    public boolean approved() {
        return reviewed.isPresent();
    }

    /** Never the text. */
    @Override
    public String toString() {
        return "SavedDocumentSummary[id=" + id + ", documentNo=" + key.documentNo() + ", approved=" + approved() + "]";
    }
}
