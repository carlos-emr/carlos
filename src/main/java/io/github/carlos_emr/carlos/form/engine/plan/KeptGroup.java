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
package io.github.carlos_emr.carlos.form.engine.plan;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * List in which the page, the printed record and the export show a stored value that has no visible place in the form. A
 * package chooses one of the two but can never hide such a value.
 */
public enum KeptGroup {
    /** Shown with the record. This is what happens unless a package states something else. */
    ANSWERS,
    /** Folded in the page and last on paper: values that only repeat patient, clinic, clinician or technical details. */
    DETAILS;

    /** @param declaration checked JSON object of a retained column or of a control */
    public static KeptGroup of(JsonNode declaration) {
        return "details".equals(declaration.path("group").asText()) ? DETAILS : ANSWERS;
    }
}
