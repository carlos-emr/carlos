/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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

import java.util.List;
import java.util.Optional;

/** Lists saved records of a patient without any package. A failure is an exception, never an empty list. */
public interface RecordDirectory {
    List<HistorySource> sources();

    Optional<HistorySource> source(String key);

    /** Engine records of every form, newest first. */
    List<RecordSummary> engineRecords(int demographicNo);

    /**
     * Rows of one historical source, newest first, with continuation records of a frozen source included.
     *
     * @throws StorageMismatch when the relation is missing or cannot be read
     */
    List<RecordSummary> sourceRecords(HistorySource source, int demographicNo) throws StorageMismatch;

    /** Label of a form that has records although nothing is installed. */
    Optional<String> releaseLabel(String formKey);
}
