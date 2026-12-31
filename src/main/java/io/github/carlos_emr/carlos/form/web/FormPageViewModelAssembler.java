/*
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
 */
package io.github.carlos_emr.carlos.form.web;

import java.util.Optional;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.form.RehabStudyFormService;
import io.github.carlos_emr.carlos.form.RehabStudyFormType;
import io.github.carlos_emr.carlos.form.RehabStudyForms;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Reads what the page of a medical form draws.
 *
 * @since 2026-12-31
 */
@Service
public class FormPageViewModelAssembler {

    private final RehabStudyFormService questionnaires;

    public FormPageViewModelAssembler(RehabStudyFormService questionnaires) {
        this.questionnaires = questionnaires;
    }

    /**
     * @param view   the name of the page, such as {@code formSF36}
     * @param formId the saved version as the request names it; nothing or 0 for a new form
     * @return empty for a page that reads its record itself
     * @throws SecurityException     if the user may not read the form of this patient, or it is no form of this patient
     * @throws NumberFormatException if the version is no number; an empty form would look like a lost record
     */
    public Optional<FormPageViewModel> assemble(LoggedInInfo user, String view, int patient, String formId, boolean viewOnly) {
        return switch (view) {
            case "formSF36" -> Optional.of(questionnaire(user, view, patient, version(formId), viewOnly));
            default -> Optional.empty();
        };
    }

    private static int version(String formId) {
        return StringUtils.isBlank(formId) ? 0 : Integer.parseInt(formId.trim());
    }

    private FormPageViewModel questionnaire(LoggedInInfo user, String view, int patient, int formId, boolean viewOnly) {
        RehabStudyFormType<?> type = RehabStudyForms.forView(view).orElseThrow();
        return new FormPageViewModel(type.formClass(), view + ".jsp", formId, viewOnly,
                questionnaires.load(user, type, patient, formId).entrySet().stream()
                        .collect(Collectors.toMap(value -> (String) value.getKey(), value -> (String) value.getValue())));
    }
}
