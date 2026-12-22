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
import java.util.Map;

/**
 * A complete new revision to write.
 *
 * @param base locked record it was edited from, null for a new record
 * @param answers complete merged answers
 * @param patch the part that the clinician changed; a backend may write only this part over the copied base
 * @param values computed values of {@code storage.columns} by column name, already formatted as text or null
 * @param page id of the page on which it was saved, null when it is not known. Only a source with a column for it keeps it
 */
public record Revision(int demographicNo, StoredRecord base, Answers answers, AnswerPatch patch, Map<String, String> values,
                       String providerNo, int securityNo, Integer appointmentNo, LocalDateTime recorded, String submission, boolean complete,
                       String language, String page) {
    /** A revision that keeps the page of its base. */
    public Revision(int demographicNo, StoredRecord base, Answers answers, AnswerPatch patch, Map<String, String> values, String providerNo, int securityNo,
                    Integer appointmentNo, LocalDateTime recorded, String submission, boolean complete, String language) {
        this(demographicNo, base, answers, patch, values, providerNo, securityNo, appointmentNo, recorded, submission, complete, language, null);
    }
}
