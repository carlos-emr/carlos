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
package io.github.carlos_emr.carlos.form.engine.plan;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * List that shows a stored value without a visible place in the form. A package chooses one of the two but can never hide such
 * a value from the page, the history and the export.
 */
public enum KeptGroup {
    /** With the record, also on paper. This is what happens unless a package states something else. */
    ANSWERS,
    /** Folded, and not on paper: copies of patient, clinic, clinician or technical details that nobody could type. */
    DETAILS;

    /** @param declaration checked JSON object of a retained column or of a control */
    public static KeptGroup of(JsonNode declaration) {
        return "details".equals(declaration.path("group").asText()) ? DETAILS : ANSWERS;
    }
}
