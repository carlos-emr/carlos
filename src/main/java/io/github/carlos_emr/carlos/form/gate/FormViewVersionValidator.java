/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.form.gate;

import io.github.carlos_emr.carlos.form.ClinicalFormService;
import io.github.carlos_emr.carlos.form.ClinicalForms;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.stereotype.Component;

/**
 * Refuses a typed clinical form page's record before the page renders (issue #5693).
 *
 * <p>Clinical form pages load their record through {@link ClinicalFormService}, which refuses
 * another patient's or a missing version, or a patient the actor may not see. Thrown while the
 * page renders, that refusal is a page failure: the container logs it as SEVERE and, unless the
 * controller catches it in time, answers 500. Asked here first, it is an ordinary
 * {@link SecurityException}, which ends in the 403 page.</p>
 *
 * <p>Other pages are untouched, and the service is asked only about a registered clinical page.
 * A parameter the page itself cannot read is left to the page, which fails on it as before.</p>
 *
 * @since 2026-11-26
 */
@Component
public final class FormViewVersionValidator {
    private final ClinicalFormService clinicalForms;

    /**
     * Creates the view version validator for retained clinical forms.
     *
     * @param clinicalForms ClinicalFormService service verifying patient-bound record access
     */
    public FormViewVersionValidator(ClinicalFormService clinicalForms) {
        this.clinicalForms = clinicalForms;
    }

    /**
     * Verifies that the requested clinical form version is readable by {@code actor}.
     *
     * @param view    String the {@code form/<view>} route name
     * @param actor   LoggedInInfo the authenticated caller
     * @param patient String the {@code demographic_no} parameter, as the page reads it
     * @param formId  String the {@code formId} parameter, as the page reads it
     * @throws SecurityException if the page's service would refuse the record
     */
    public void requireReadable(String view, LoggedInInfo actor, String patient, String formId) {
        var clinicalForm = ClinicalForms.forView(view);
        if (clinicalForm.isEmpty()) {
            return;
        }
        Integer patientNo = parse(patient);
        Integer id = parse(formId);
        // The pages parse both with Integer.parseInt; anything else fails there, as it always has.
        if (patientNo == null || id == null || patientNo <= 0) {
            return;
        }
        clinicalForms.requireReadable(actor, clinicalForm.get(), patientNo, id);
    }

    private static Integer parse(String value) {
        if (value == null) {
            return null;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException _) {
            return null;
        }
    }
}
