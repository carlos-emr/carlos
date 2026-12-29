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

import io.github.carlos_emr.carlos.form.engine.plan.KeptGroup;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A saved revision as it is stored.
 *
 * @param manifest release of this engine that wrote it, null when none did
 * @param origin of the first revision behind this one, also after it was edited here: {@code carlos} when the engine wrote it, {@code oscar19}
 *               for a verified import from there, {@code unknown} otherwise
 * @param undisplayed recorded values that have no question in the current definition
 * @param fingerprint digest of every stored byte of the record; changes when anything changes
 * @param complete whether it was saved as a completed form; null when the source does not tell
 * @param beginning release that wrote the first revision behind this one
 * @param page id of the page on which it was saved last, null when the source does not keep it or names no page of this definition
 * @param unreadable questions whose stored text is damaged. They have no answer here, which is not the same as unanswered. The text itself
 *                   is in {@code undisplayed}, and the record is read-only
 * @param revisionOrigin where this revision itself comes from, in the words of {@code origin}. It differs after an edit here
 * @param oneDigitTexts stored text, such as 1/6/2026, of each date that was read although its day or month has one digit. The page shows it
 *                      beside the answer, and it stays in the record until the question is edited
 */
public record StoredRecord(RecordRef ref, int demographicNo, String author, LocalDateTime created, LocalDateTime edited,
                           String manifest, String origin, Answers answers, List<Undisplayed> undisplayed, String fingerprint,
                           boolean latest, boolean readOnly, Boolean complete, Beginning beginning, String page,
                           Set<String> unreadable, String revisionOrigin, Map<String, String> oneDigitTexts) {
    public StoredRecord {
        undisplayed = List.copyOf(undisplayed);
        unreadable = Set.copyOf(unreadable);
        oneDigitTexts = Map.copyOf(oneDigitTexts);
    }

    /** A record whose dates are all written with two digits. */
    public StoredRecord(RecordRef ref, int demographicNo, String author, LocalDateTime created, LocalDateTime edited, String manifest, String origin, Answers answers,
                        List<Undisplayed> undisplayed, String fingerprint, boolean latest, boolean readOnly, Boolean complete, Beginning beginning, String page, Set<String> unreadable, String revisionOrigin) {
        this(ref, demographicNo, author, created, edited, manifest, origin, answers, undisplayed, fingerprint, latest, readOnly, complete, beginning, page, unreadable, revisionOrigin, Map.of());
    }

    /** A first revision. */
    public StoredRecord(RecordRef ref, int demographicNo, String author, LocalDateTime created, LocalDateTime edited, String manifest, String origin, Answers answers,
                        List<Undisplayed> undisplayed, String fingerprint, boolean latest, boolean readOnly, Boolean complete, Beginning beginning, String page, Set<String> unreadable) {
        this(ref, demographicNo, author, created, edited, manifest, origin, answers, undisplayed, fingerprint, latest, readOnly, complete, beginning, page, unreadable, origin);
    }

    /** A record that was read completely, of a source that does not keep the page of the last save. */
    public StoredRecord(RecordRef ref, int demographicNo, String author, LocalDateTime created, LocalDateTime edited, String manifest, String origin, Answers answers,
                        List<Undisplayed> undisplayed, String fingerprint, boolean latest, boolean readOnly, Boolean complete, Beginning beginning) {
        this(ref, demographicNo, author, created, edited, manifest, origin, answers, undisplayed, fingerprint, latest, readOnly, complete, beginning, null, Set.of());
    }

    /** A record whose beginning was not read, for example in a test. */
    public StoredRecord(RecordRef ref, int demographicNo, String author, LocalDateTime created, LocalDateTime edited, String manifest, String origin, Answers answers,
                        List<Undisplayed> undisplayed, String fingerprint, boolean latest, boolean readOnly, Boolean complete) {
        this(ref, demographicNo, author, created, edited, manifest, origin, answers, undisplayed, fingerprint, latest, readOnly, complete, null);
    }

    /** @throws IllegalStateException when it was not read. That must never look like a record of the earlier program */
    @Override
    public Beginning beginning() {
        if (beginning == null) throw new IllegalStateException("The first revision of this record was not read");
        return beginning;
    }

    /**
     * Release of the first revision of a record, also when the record continues one of a frozen source.
     *
     * @param manifest null when the first revision has no ledger row of this site, see {@link #EARLIER_PROGRAM}
     * @param release number that the package gave itself, null when an earlier program wrote the first revision. With a manifest, that
     *                was the structured form of an earlier CARLOS release, because this engine registers its release with every save
     */
    public record Beginning(String manifest, String release) {
        public static final Beginning EARLIER_PROGRAM = new Beginning(null, null);

        public boolean isEarlierProgram() {
            return release == null;
        }
    }

    /**
     * @param column identifies it for an administrator
     * @param label null when the package has no wording for it
     * @param noDate a date column holds a text that is no date. The clinician has to read that no valid date is stored, together with the text
     * @param group list in which the page, the paper and the export show it
     */
    public record Undisplayed(String column, String label, String text, boolean noDate, KeptGroup group) {
        public Undisplayed(String column, String label, String text) {
            this(column, label, text, false, KeptGroup.ANSWERS);
        }

        @Override
        public String toString() {
            return "Undisplayed[" + column + "]";
        }
    }

    @Override
    public String toString() {
        return "StoredRecord[" + ref.source() + "]";
    }
}
