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
 * Assembles view models for the Part A 2004 rehabilitation-study questionnaire JSPs.
 *
 * @since 2027-01-01
 */
@Service
public class RehabStudyPartAFormPageAssembler {

    private static final Set<String> SUPPORTED_VIEWS = Set.of(
            "form2minwalk",
            "formCESD",
            "formInternetAccess",
            "formSF36caregiver",
            "formSatisfactionScale",
            "formcaregiver",
            "formcostquestionnaire",
            "formfalls",
            "formgripstrength",
            "formhomefalls",
            "formintakeinfo");

    private final RehabStudyFormService rehabStudyFormService;

    /**
     * @param rehabStudyFormService RehabStudyFormService patient-bound loader for rehabilitation-study forms
     */
    public RehabStudyPartAFormPageAssembler(RehabStudyFormService rehabStudyFormService) {
        this.rehabStudyFormService = rehabStudyFormService;
    }

    /**
     * Resolves a {@link FormPageViewModel} for any supported Part A rehabilitation-study view.
     *
     * @param request FormPageRequest immutable request context for the form page
     * @return Optional&lt;FormPageResolution&gt; populated resolution, or empty when the view is outside this assembler
     * @throws SecurityException if the user lacks access or the requested saved form belongs to another patient
     */
    public Optional<FormPageResolution> resolve(FormPageRequest request) {
        if (request == null || request.view() == null || !SUPPORTED_VIEWS.contains(request.view())) {
            return Optional.empty();
        }
        String view = request.view();
        RehabStudyFormType<?> type = RehabStudyForms.forView(view).orElseThrow();
        Map<String, String> values = FormPageAssemblerSupport.propertiesToMap(
                rehabStudyFormService.load(request.user(), type, request.demographicNo(), request.formId()));
        return Optional.of(FormPageResolution.ofModel(
                new FormPageViewModel(view + ".jsp", request.formId(), request.viewOnly(), values)));
    }
}
