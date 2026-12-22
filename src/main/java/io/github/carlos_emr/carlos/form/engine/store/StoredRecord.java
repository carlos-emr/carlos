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

import java.time.LocalDateTime;
import java.util.List;

/**
 * A saved revision as it is stored.
 *
 * @param manifest release that wrote it, null when it is not known
 * @param origin {@code carlos}, {@code oscar19} or another verified origin, {@code unknown} otherwise
 * @param undisplayed recorded values that have no question in the current definition
 * @param fingerprint digest of every stored byte of the record; changes when anything changes
 * @param complete whether it was saved as a completed form; null when the source does not tell
 */
public record StoredRecord(RecordRef ref, int demographicNo, String author, LocalDateTime created, LocalDateTime edited,
                           String manifest, String origin, Answers answers, List<Undisplayed> undisplayed, String fingerprint,
                           boolean latest, boolean readOnly, Boolean complete) {
    public StoredRecord {
        undisplayed = List.copyOf(undisplayed);
    }

    /** {@code column} identifies it for an administrator; {@code label} is null when the package has no wording for it. */
    public record Undisplayed(String column, String label, String text) {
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
