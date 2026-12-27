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

/**
 * One saved revision without its answers.
 *
 * @param formKey null for a row of a historical source that no release of this engine has written
 * @param manifest release of this engine that wrote it, null otherwise. The ledger can name a package of an earlier engine: its row is
 *                 complete, so it is opened like every other row of the source and not by that package
 * @param origin the same as {@link StoredRecord#origin()}. {@code unknown} also when the ledger cannot tell
 */
public record RecordSummary(RecordRef ref, String formKey, LocalDateTime created, LocalDateTime edited, String author, String manifest,
                            String origin, Boolean complete, boolean latest) {
    RecordSummary from(String first) {
        return new RecordSummary(ref, formKey, created, edited, author, manifest, first, complete, latest);
    }
}
