/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.store;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/** Unsaved work of one user on one record. It is private to that user and never appears in the chart. */
public interface DraftStore {
    /** Drafts of this user for one form and patient, newest first. */
    List<Draft> find(int securityNo, int demographicNo, String formId);

    /**
     * Keeps the draft of one window. Two windows of a user on the same base share one place, so a window replaces only its own draft.
     *
     * @param replaces {@code kept} of the draft that this window kept or took over last, null when it has none
     * @return false when another window has kept a draft since; nothing has changed then
     */
    default boolean keep(int securityNo, String providerNo, int demographicNo, String formId, Draft draft, LocalDateTime replaces) {
        var stored = find(securityNo, demographicNo, formId).stream().filter(other -> Objects.equals(other.base(), draft.base())).findFirst();
        if (stored.isPresent() && !stored.get().kept().equals(replaces)) return false;
        keep(securityNo, providerNo, demographicNo, formId, draft);
        return true;
    }

    /**
     * Removes the draft of one window.
     *
     * @param kept of that draft
     * @return false when there is no such draft; one of another window stays
     */
    default boolean discard(int securityNo, int demographicNo, String formId, RecordRef base, LocalDateTime kept) {
        if (find(securityNo, demographicNo, formId).stream().noneMatch(draft -> Objects.equals(draft.base(), base) && draft.kept().equals(kept))) return false;
        discard(securityNo, demographicNo, formId, base);
        return true;
    }

    /** Replaces the draft of the same user, patient, form and base record, whichever window kept it. */
    void keep(int securityNo, String providerNo, int demographicNo, String formId, Draft draft);

    /** @param base record the draft was started from, null for a new record. Nothing happens when there is no such draft */
    void discard(int securityNo, int demographicNo, String formId, RecordRef base);

    /**
     * @param base revision that was edited, null for a new record
     * @param fingerprint of the base when it was opened, null for a new record
     * @param manifest release that the answers were entered in
     * @param openingDay clinic day of that editor
     * @param kept moment to the microsecond, which also tells the drafts of two windows apart
     */
    record Draft(RecordRef base, String fingerprint, String manifest, LocalDate openingDay, LocalDateTime kept, AnswerPatch patch) {
        @Override
        public String toString() {
            return "Draft[" + manifest + "]";
        }
    }
}
