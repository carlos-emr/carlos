/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026.
 * The way a pair is split comes from dxResearch2Action.java.
 */
package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.app.mvc.form.Label;

/** A diagnosis to add or remove. The rules are for the ones that a page sends as a pair such as {@code icd9,250}. */
record CodedDiagnosis(
        @Label("oscarResearch.oscarDxResearch.codingSystem") @NotBlank(message = "errors.required") String codingSystem,
        @Label("oscarResearch.oscarDxResearch.dxResearch.msgCode") @NotBlank(message = "errors.required")
        @Pattern(regexp = "[^,]*", message = "errors.invalid") String code) {

    /** Takes the pairs apart, in the order in which they were sent. A text that is no pair breaks a rule. */
    static List<CodedDiagnosis> of(List<String> pairs) {
        return pairs.stream().map(pair ->
                new CodedDiagnosis(StringUtils.substringBefore(pair, ","), StringUtils.substringAfter(pair, ","))).toList();
    }
}
