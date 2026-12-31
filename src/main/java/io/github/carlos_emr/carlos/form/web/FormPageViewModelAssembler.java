/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
