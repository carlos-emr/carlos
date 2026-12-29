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
import java.util.Map;

/**
 * A complete new revision to write.
 *
 * @param base locked record it was edited from, null for a new record
 * @param answers complete merged answers
 * @param patch the part that the clinician changed; a backend may write only this part over the copied base
 * @param values computed values of {@code storage.columns} by column name, already formatted as text or null. A column that is absent keeps what the base has
 * @param page id of the page on which it was saved, null when it is not known. Only a source with a column for it keeps it
 * @param openedOn clinic day on which the editor was opened, null for the day of the save. A new record of a mapped source has it as its day of creation
 */
public record Revision(int demographicNo, StoredRecord base, Answers answers, AnswerPatch patch, Map<String, String> values,
                       String providerNo, int securityNo, Integer appointmentNo, LocalDateTime recorded, String submission, boolean complete,
                       String language, String page, LocalDate openedOn) {
    /** A revision that was opened on the day of its save. */
    public Revision(int demographicNo, StoredRecord base, Answers answers, AnswerPatch patch, Map<String, String> values, String providerNo, int securityNo,
                    Integer appointmentNo, LocalDateTime recorded, String submission, boolean complete, String language, String page) {
        this(demographicNo, base, answers, patch, values, providerNo, securityNo, appointmentNo, recorded, submission, complete, language, page, null);
    }

    /** A revision that keeps the page of its base. */
    public Revision(int demographicNo, StoredRecord base, Answers answers, AnswerPatch patch, Map<String, String> values, String providerNo, int securityNo,
                    Integer appointmentNo, LocalDateTime recorded, String submission, boolean complete, String language) {
        this(demographicNo, base, answers, patch, values, providerNo, securityNo, appointmentNo, recorded, submission, complete, language, null);
    }
}
