/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.letter;

import java.util.List;
import java.util.Objects;

/**
 * Validated, canonical patient letter template and the distinct placeholder/condition token names
 * it references in first-use order.
 *
 * @param canonicalHtml String canonical UTF-8 HTML serialized by {@link PatientLetterTemplateParser}
 * @param tokens List&lt;String&gt; distinct token names used in placeholders or conditions, in first-use order
 * @since 2026-12-04
 */
public record PatientLetterTemplateDto(String canonicalHtml, List<String> tokens) {

    /**
     * Validates non-null fields and snapshots {@code tokens} as an unmodifiable list.
     */
    public PatientLetterTemplateDto {
        Objects.requireNonNull(canonicalHtml, "canonicalHtml");
        tokens = tokens == null ? List.of() : List.copyOf(tokens);
    }
}
