/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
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
package io.github.carlos_emr.carlos.form.web;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.form.RehabStudyFormService;
import io.github.carlos_emr.carlos.form.RehabStudyFormType;
import io.github.carlos_emr.carlos.form.RehabStudyForms;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link RehabStudyPartAFormPageAssembler}.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("form")
@DisplayName("RehabStudyPartAFormPageAssembler")
class RehabStudyPartAFormPageAssemblerUnitTest {

    private final RehabStudyFormService rehabStudyFormService = mock(RehabStudyFormService.class);
    private final RehabStudyPartAFormPageAssembler assembler =
            new RehabStudyPartAFormPageAssembler(rehabStudyFormService);
    private final LoggedInInfo user = new LoggedInInfo();

    private FormPageRequest requestFor(String view, int formId, boolean viewOnly) {
        return new FormPageRequest(user, view, 42, formId, viewOnly, "/carlos", Locale.ENGLISH, Map.of(), null, null);
    }

    @ParameterizedTest
    @ValueSource(strings = {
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
            "formintakeinfo"
    })
    void shouldResolveViewModel_forEachPartAView(String view) {
        RehabStudyFormType<?> expectedType = RehabStudyForms.forView(view).orElseThrow();
        Properties stored = new Properties();
        stored.setProperty("demographic_no", "42");
        stored.setProperty("studyID", "900000001");
        when(rehabStudyFormService.load(user, expectedType, 42, 7)).thenReturn(stored);

        Optional<FormPageResolution> resolution = assembler.resolve(requestFor(view, 7, true));

        assertThat(resolution).isPresent();
        assertThat(resolution.get().resolvedView()).isNull();
        assertThat(resolution.get().pageModel()).isInstanceOf(FormPageViewModel.class);
        FormPageViewModel model = (FormPageViewModel) resolution.get().pageModel();
        assertThat(model.link()).isEqualTo(view + ".jsp");
        assertThat(model.formId()).isEqualTo(7);
        assertThat(model.viewOnly()).isTrue();
        assertThat(model.values()).containsEntry("demographic_no", "42").containsEntry("studyID", "900000001");
        verify(rehabStudyFormService).load(user, expectedType, 42, 7);
    }

    @Test
    void shouldReturnEmpty_forUnsupportedViewsAndNullRequest() {
        assertThat(assembler.resolve(null)).isEmpty();
        assertThat(assembler.resolve(requestFor("formSF36", 0, false))).isEmpty();
        assertThat(assembler.resolve(requestFor("formannual", 0, false))).isEmpty();
        assertThat(assembler.resolve(requestFor(null, 0, false))).isEmpty();
        verifyNoInteractions(rehabStudyFormService);
    }

    @Test
    void shouldPropagateSecurityException_whenServiceRefusesAccess() {
        when(rehabStudyFormService.load(any(), any(), anyInt(), anyInt()))
                .thenThrow(new SecurityException("missing required sec object (_form)"));

        assertThatThrownBy(() -> assembler.resolve(requestFor("formCESD", 99, false)))
                .isInstanceOf(SecurityException.class);
    }
}
