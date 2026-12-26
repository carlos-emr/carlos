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
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import java.util.List;

/**
 * Report of a saved record ({@code record} set) or of an open editor ({@code token}, {@code patch} and {@code refresh} set).
 *
 * @param refresh questions whose offered chart value the clinician accepted, as in a save
 */
public record ReportCommand(String formId, int demographicNo, String record, String source, String token, AnswerPatch patch, List<String> refresh,
                            String report, String selection) {
    public ReportCommand {
        refresh = refresh == null ? List.of() : List.copyOf(refresh);
    }

    public ReportCommand(String formId, int demographicNo, String record, String source, String token, AnswerPatch patch, String report, String selection) {
        this(formId, demographicNo, record, source, token, patch, List.of(), report, selection);
    }
}
