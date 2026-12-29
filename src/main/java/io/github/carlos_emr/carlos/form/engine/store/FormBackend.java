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

import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Reads and appends revisions of one storage kind. The caller has checked access and, for {@link #append}, holds the
 * patient lock inside a transaction.
 */
public interface FormBackend {
    boolean supports(FormPlan plan);

    /** Checks the granted relations and columns against the live schema. */
    void verify(FormPlan plan) throws StorageMismatch;

    /**
     * Checks only what is needed to show saved records. It can pass when {@link #verify} fails, for example because
     * a relation cannot take part in a transaction or the site has not granted writes.
     */
    default void verifyReadable(FormPlan plan) throws StorageMismatch {
        verify(plan);
    }

    /**
     * Questions without a place to store an answer at this site. An answer can exist in a relation that is missing here, so they
     * are shown as not available and never as unanswered, and they cannot be edited.
     */
    default Set<String> unavailable(FormPlan plan) {
        return Set.of();
    }

    Optional<StoredRecord> latest(FormPlan plan, int demographicNo);

    /** Which record {@link #latest} is, also when its content cannot be read. */
    default Optional<RecordRef> latestRef(FormPlan plan, int demographicNo) {
        return latest(plan, demographicNo).map(StoredRecord::ref);
    }

    /** Empty when the record does not exist or belongs to another patient. */
    Optional<StoredRecord> read(FormPlan plan, int demographicNo, RecordRef ref);

    /** For export only. Historical sources without verified completed revisions cannot establish an amendment. */
    default boolean amended(FormPlan plan, StoredRecord record) {
        return false;
    }

    /**
     * Newest revision of the line this record belongs to: its instance in the engine tables; in a mapped source the
     * newest row of the patient for a longitudinal form, otherwise the newest successor by ledger source_id, or the
     * record itself.
     */
    RecordRef newest(FormPlan plan, int demographicNo, RecordRef ref);

    /**
     * Some answers of a record, without everything else that {@link StoredRecord} has.
     *
     * @param origin of this revision itself, see {@link StoredRecord#revisionOrigin()}
     */
    record Excerpt(RecordRef ref, String author, LocalDateTime created, LocalDateTime edited, String origin, Map<String, Answer> answers) {
        public static Excerpt of(StoredRecord record) {
            return new Excerpt(record.ref(), record.author(), record.created(), record.edited(), record.revisionOrigin(), record.answers().values());
        }
    }

    /**
     * The same answers of many records of one patient, by reference. A record that {@link #read} does not find is absent, and so
     * is one that has these answers as text that cannot be read: it is not a record without them. A backend that can read these
     * answers alone does so, because a chart can have hundreds of records of one form.
     */
    default Map<RecordRef, Excerpt> excerpts(FormPlan plan, int demographicNo, List<RecordRef> refs, Set<String> linkIds) {
        var found = new HashMap<RecordRef, Excerpt>();
        for (var ref : refs) {
            read(plan, demographicNo, ref).filter(record -> Collections.disjoint(record.unreadable(), linkIds)).ifPresent(record -> found.put(ref, Excerpt.of(record)));
        }
        return found;
    }

    /** Reads the base record again with a row lock. */
    Optional<StoredRecord> lock(FormPlan plan, int demographicNo, RecordRef ref);

    /**
     * Columns that will stay empty in this save because the site cannot hold their value whole: a part of the number of a person,
     * a practice or a telephone is the number of somebody else. The caller tells the clinician before the save.
     *
     * @param values what the save sets by itself, as in {@link Revision#values()}
     */
    default Set<String> withheld(FormPlan plan, Map<String, String> values) {
        return Set.of();
    }

    /** Writes a new revision and returns it as read back from the database. */
    StoredRecord append(FormPlan plan, Revision revision);

    /**
     * The text with a question mark for every character that the column of this question cannot hold. Only for a copy from the
     * chart that nobody can edit: an answer that somebody can correct is refused instead.
     */
    default String supported(FormPlan plan, String linkId, String text) {
        return text;
    }

    /**
     * An answer that was read back with another text than the one that was written.
     *
     * @param sent null for a question that was never answered
     * @param isNew it is in a new record, or in a row that this revision has added
     */
    record Difference(String linkId, Answer sent, Answer stored, boolean isNew) { }

    /**
     * Those differences that no rule of the package explains. A package can declare a value for "not answered", such as 0 in a
     * column that has to have one, and a column can have its own spelling, such as 14:30:00 for 14:30.
     */
    default List<Difference> unexplained(FormPlan plan, Revision revision, List<Difference> differences) {
        return differences;
    }

    /**
     * Overload carrying the read-back {@link StoredRecord} so backends can verify stamped timestamps directly against
     * {@code saved.edited()} instead of a coarse time window.
     */
    default List<Difference> unexplained(FormPlan plan, Revision revision, StoredRecord saved, List<Difference> differences) {
        return unexplained(plan, revision, differences);
    }
}
