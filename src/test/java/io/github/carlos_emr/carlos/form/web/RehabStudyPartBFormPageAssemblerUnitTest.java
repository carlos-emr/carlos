/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.form.web;

import java.util.Locale;
import java.util.Map;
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

@Tag("unit")
@Tag("form")
@DisplayName("Page models for Part B rehabilitation study forms and visual aids")
class RehabStudyPartBFormPageAssemblerUnitTest {

    private final RehabStudyFormService rehabStudyFormService = mock(RehabStudyFormService.class);
    private final RehabStudyPartBFormPageAssembler assembler =
            new RehabStudyPartBFormPageAssembler(rehabStudyFormService);
    private final LoggedInInfo user = new LoggedInInfo();

    @ParameterizedTest
    @ValueSource(strings = {
            "formlatelifeFDIdisability",
            "formlatelifeFDIfunction",
            "formselfadministered",
            "formselfefficacy",
            "formselfmanagement",
            "formtreatmentpref"
    })
    void shouldLoadFormValues_forEachPartBRehabView(String view) {
        Properties stored = new Properties();
        stored.setProperty("studyID", "FAKE-100");
        stored.setProperty("demographic_no", "42");
        stored.setProperty("formCreated", "2026/05/01");
        when(rehabStudyFormService.load(any(), any(), anyInt(), anyInt())).thenReturn(stored);

        FormPageRequest request = new FormPageRequest(
                user, view, 42, 7, true, "/carlos", Locale.ENGLISH, Map.of(), null, null);

        FormPageResolution resolution = assembler.resolve(request).orElseThrow();
        RehabStudyFormType<?> expectedType = RehabStudyForms.forView(view).orElseThrow();

        assertThat(resolution.resolvedView()).isNull();
        assertThat(resolution.pageModel()).isInstanceOf(FormPageViewModel.class);
        FormPageViewModel page = (FormPageViewModel) resolution.pageModel();
        assertThat(page.link()).isEqualTo(view + ".jsp");
        assertThat(page.formId()).isEqualTo(7);
        assertThat(page.viewOnly()).isTrue();
        assertThat(page.values()).containsEntry("studyID", "FAKE-100")
                .containsEntry("demographic_no", "42")
                .containsEntry("formCreated", "2026/05/01");
        verify(rehabStudyFormService).load(user, expectedType, 42, 7);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "formlatelifedisabilityvisualAid1",
            "formlatelifedisabilityvisualAid2",
            "formlatelifefunctionvisualAid1",
            "formlatelifefunctionvisualAid2"
    })
    void shouldReturnEmptyViewModel_forEachVisualAidPopup(String view) {
        FormPageRequest request = new FormPageRequest(
                user, view, 0, 0, false, "/carlos", Locale.ENGLISH, Map.of(), null, null);

        FormPageResolution resolution = assembler.resolve(request).orElseThrow();

        assertThat(resolution.resolvedView()).isNull();
        assertThat(resolution.pageModel()).isInstanceOf(FormPageViewModel.class);
        FormPageViewModel page = (FormPageViewModel) resolution.pageModel();
        assertThat(page.link()).isEqualTo(view + ".jsp");
        assertThat(page.formId()).isZero();
        assertThat(page.viewOnly()).isTrue();
        assertThat(page.values()).isEmpty();
        verifyNoInteractions(rehabStudyFormService);
    }

    @Test
    void shouldReturnEmpty_whenViewDoesNotBelongToPartB() {
        FormPageRequest request = new FormPageRequest(
                user, "formSF36", 42, 0, false, "/carlos", Locale.ENGLISH, Map.of(), null, null);

        assertThat(assembler.resolve(request)).isEmpty();
        verifyNoInteractions(rehabStudyFormService);
    }

    @Test
    void shouldReturnEmpty_whenRequestOrViewIsNull() {
        FormPageRequest nullView = new FormPageRequest(
                user, null, 42, 0, false, "/carlos", Locale.ENGLISH, Map.of(), null, null);

        assertThat(assembler.resolve(null)).isEmpty();
        assertThat(assembler.resolve(nullView)).isEmpty();
        verifyNoInteractions(rehabStudyFormService);
    }

    @Test
    void shouldExposeCheckedAttribute_onlyForCheckedMarker() {
        Properties stored = new Properties();
        stored.setProperty("treatmentGr", "checked='checked'");
        stored.setProperty("controlGr", "");
        stored.setProperty("eitherGr", "checked");
        when(rehabStudyFormService.load(any(), any(), anyInt(), anyInt())).thenReturn(stored);

        FormPageRequest request = new FormPageRequest(
                user, "formtreatmentpref", 42, 3, false, "/carlos", Locale.ENGLISH, Map.of(), null, null);

        FormPageViewModel page = (FormPageViewModel) assembler.resolve(request).orElseThrow().pageModel();
        assertThat(page.checked("treatmentGr")).isEqualTo("checked");
        assertThat(page.checked("controlGr")).isEmpty();
        assertThat(page.checked("eitherGr")).isEmpty();
    }

    @Test
    void shouldPropagateSecurityException_whenServiceRefusesAccess() {
        when(rehabStudyFormService.load(any(), any(), anyInt(), anyInt()))
                .thenThrow(new SecurityException("missing required sec object (_form)"));

        FormPageRequest request = new FormPageRequest(
                user, "formselfadministered", 42, 9, false, "/carlos", Locale.ENGLISH, Map.of(), null, null);

        assertThatThrownBy(() -> assembler.resolve(request)).isInstanceOf(SecurityException.class);
    }
}
