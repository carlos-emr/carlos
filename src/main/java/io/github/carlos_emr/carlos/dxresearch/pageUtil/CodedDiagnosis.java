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

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** The registry sends each checked diagnosis as a pair such as {@code icd9,250}. */
record CodedDiagnosis(String codingSystem, String code) {

    /** Parse the whole selection before the first write, keeping the submitted order. */
    static List<CodedDiagnosis> checked(List<String> selections) {
        return selections.stream().map(CodedDiagnosis::parse).toList();
    }

    static CodedDiagnosis parse(String sent) {
        String[] systemAndCode = sent.split(",", -1);
        if (systemAndCode.length != 2 || systemAndCode[0].isBlank() || systemAndCode[1].isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return new CodedDiagnosis(systemAndCode[0], systemAndCode[1]);
    }
}
