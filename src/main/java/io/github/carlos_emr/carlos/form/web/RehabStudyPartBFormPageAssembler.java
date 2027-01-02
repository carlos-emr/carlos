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

import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.form.RehabStudyFormService;
import io.github.carlos_emr.carlos.form.RehabStudyFormType;
import io.github.carlos_emr.carlos.form.RehabStudyForms;

/**
 * Assembles page view models for the Part B rehabilitation study questionnaires and the static LateLife FDI visual aid
 * popups.
 *
 * @since 2027-01-02
 */
@Service
public class RehabStudyPartBFormPageAssembler {

    private static final Set<String> REHAB_VIEWS = Set.of(
            "formlatelifeFDIdisability",
            "formlatelifeFDIfunction",
            "formselfadministered",
            "formselfefficacy",
            "formselfmanagement",
            "formtreatmentpref");

    private static final Set<String> VISUAL_AID_VIEWS = Set.of(
            "formlatelifedisabilityvisualAid1",
            "formlatelifedisabilityvisualAid2",
            "formlatelifefunctionvisualAid1",
            "formlatelifefunctionvisualAid2");

    private final RehabStudyFormService rehabStudyFormService;

    /**
     * Creates an assembler backed by {@link RehabStudyFormService}.
     *
     * @param rehabStudyFormService RehabStudyFormService patient-bound rehabilitation study form loader
     */
    public RehabStudyPartBFormPageAssembler(RehabStudyFormService rehabStudyFormService) {
        this.rehabStudyFormService = rehabStudyFormService;
    }

    /**
     * Resolves a view model for any of the six Part B rehabilitation study questionnaires or the four LateLife FDI
     * visual aid popup views.
     *
     * @param request FormPageRequest immutable request context
     * @return Optional&lt;FormPageResolution&gt; resolved page model when the view belongs to this group, otherwise
     *         {@link Optional#empty()}
     * @throws SecurityException        if the caller lacks access to the form or the requested revision belongs to
     *                                  another patient
     * @throws IllegalArgumentException if a questionnaire request does not carry a positive patient identifier
     */
    public Optional<FormPageResolution> resolve(FormPageRequest request) {
        if (request == null || request.view() == null) {
            return Optional.empty();
        }
        String view = request.view();
        if (VISUAL_AID_VIEWS.contains(view)) {
            return Optional.of(FormPageResolution.ofModel(
                    new FormPageViewModel(view + ".jsp", 0, true, Map.of())));
        }
        if (!REHAB_VIEWS.contains(view)) {
            return Optional.empty();
        }
        RehabStudyFormType<?> type = RehabStudyForms.forView(view).orElseThrow();
        Map<String, String> values = FormPageAssemblerSupport.propertiesToMap(
                rehabStudyFormService.load(request.user(), type, request.demographicNo(), request.formId()));
        return Optional.of(FormPageResolution.ofModel(
                new FormPageViewModel(view + ".jsp", request.formId(), request.viewOnly(), values)));
    }
}
