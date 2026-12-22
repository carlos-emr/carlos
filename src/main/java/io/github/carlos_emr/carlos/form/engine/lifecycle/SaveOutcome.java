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
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import java.util.List;

/**
 * @param token next editor token, null when the record can no longer be edited
 * @param then {@code stay}, {@code exit} or {@code continue}
 * @param replayed the receipt had already been saved; nothing was written now
 */
public record SaveOutcome(StoredRecord record, String token, String then, List<EffectState> effects, List<OpenedForm.Notice> notices, boolean replayed) {
    public record EffectState(String id, String state) { }
}
