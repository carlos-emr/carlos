/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
