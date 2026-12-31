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

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Lists saved records of a patient without any package. A failure is an exception, never an empty list. */
public interface RecordDirectory {
    List<HistorySource> sources();

    Optional<HistorySource> source(String key);

    /** Keys of the sources that the site itself has described, in contrast to those that only CARLOS has registered. */
    default Set<String> siteSources() {
        return Set.of();
    }

    /**
     * Whether original writers must stay away from this table because its source is frozen, the engine has written
     * a row there, or a form bound to that source has saved shared revisions. Rows of the structured forms of earlier
     * CARLOS releases do not count. The check needs no installed package. A failure is an exception, never a permission.
     *
     * @param table name of the relation, in any case
     */
    default boolean isWrittenByEngine(String table) {
        throw new UnsupportedOperationException("Not known here");
    }

    /**
     * Clears any cached knowledge of which relations the engine has written, so the next {@link #isWrittenByEngine}
     * check re-reads the database.
     */
    default void forgetWritten() {
    }

    /** A missing grant or a table the account cannot inspect is never evidence of absence. */
    default boolean confirmedAbsent(HistorySource source) {
        return false;
    }

    /** Engine records of every form, newest first. */
    List<RecordSummary> engineRecords(int demographicNo);

    /** Point lookup of one engine-numbered record for a patient. */
    default Optional<RecordSummary> engineRecord(int demographicNo, RecordRef ref) {
        return engineRecords(demographicNo).stream().filter(record -> record.ref().equals(ref)).findFirst();
    }

    /**
     * Rows of one historical source, newest first, with continuation records of a frozen source included.
     *
     * @throws StorageMismatch when the relation is missing or cannot be read
     */
    List<RecordSummary> sourceRecords(HistorySource source, int demographicNo) throws StorageMismatch;

    /**
     * Stored values of named columns of one row of a source, as text. A column without a value has no entry.
     *
     * @throws StorageMismatch when the row or a column does not exist or cannot be read
     */
    default Map<String, String> columns(HistorySource source, int id, int demographicNo, List<String> names) throws StorageMismatch {
        throw new StorageMismatch(StorageMismatch.Reason.UNAVAILABLE, "columns are not readable");
    }

    /** Label of a form that has records although nothing is installed. */
    Optional<String> releaseLabel(String formKey);

    /** Restrictions of the last used release, so that a removed package does not reveal its records. */
    default Optional<HistorySource.Access> releaseAccess(String formKey) {
        return Optional.empty();
    }

    /** Restrictions of the exact release that saved a record, falling back to the form's latest release when manifest is absent. */
    default Optional<HistorySource.Access> releaseAccess(String formKey, String manifest) {
        return releaseAccess(formKey);
    }

    /**
     * Records of many sources of one chart, by source key. A source that cannot be read has its own failure and does not
     * affect the others. The chart calls this with every known source, so an implementation should not need a query each.
     */
    default Map<String, SourceRecords> chartRecords(Collection<HistorySource> sources, int demographicNo) {
        Map<String, SourceRecords> found = new LinkedHashMap<>();
        for (HistorySource source : sources) {
            try {
                found.put(source.key(), new SourceRecords(sourceRecords(source, demographicNo), null));
            } catch (StorageMismatch mismatch) {
                found.put(source.key(), new SourceRecords(List.of(), mismatch));
            } catch (RuntimeException failure) {
                found.put(source.key(), new SourceRecords(List.of(), new StorageMismatch(StorageMismatch.Reason.UNAVAILABLE, "cannot be read")));
            }
        }
        return found;
    }

    /** Totals of one source over all charts, for administration. */
    default Usage usage(HistorySource source) throws StorageMismatch {
        throw new StorageMismatch(StorageMismatch.Reason.UNAVAILABLE, "not counted");
    }

    /**
     * Totals of the records of this engine over all charts by manifest. Records of the structured forms of earlier CARLOS releases are not
     * among them, because no release is missing for them: see {@link #earlierUsage}.
     */
    default Map<String, Usage> releaseUsage() {
        return Map.of();
    }

    /**
     * Totals over all charts of the records whose ledger row names a package that this engine has never saved with, by its manifest. They
     * open like every other row of their source and count in {@link #usage}, so this is for information and never a problem.
     */
    default Map<String, Usage> earlierUsage() {
        return Map.of();
    }

    /** Releases that have saved records, by manifest, whether or not they are still installed. */
    default Map<String, SavedRelease> savedReleases() {
        return Map.of();
    }

    /** Unfinished work of operations by state. */
    default Map<String, Long> deliveries() {
        return Map.of();
    }

    /** {@code failure} is null when the list is complete. {@code latestUnclear} is true when damaged ledger rows prevented naming a latest revision. */
    record SourceRecords(List<RecordSummary> records, StorageMismatch failure, boolean latestUnclear) {
        public SourceRecords(List<RecordSummary> records, StorageMismatch failure) {
            this(records, failure, false);
        }
    }

    record Usage(long records, LocalDateTime lastSaved) { }

    record SavedRelease(String formKey, String release, String label) { }
}
