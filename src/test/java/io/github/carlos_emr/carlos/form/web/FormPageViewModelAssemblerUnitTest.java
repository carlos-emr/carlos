/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.form.RehabStudyFormService;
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
@DisplayName("Page models of the medical forms")
class FormPageViewModelAssemblerUnitTest {

    private final RehabStudyFormService questionnaires = mock(RehabStudyFormService.class);
    private final AnnualAndLabReqFormPageAssembler annualAndLabReq = mock(AnnualAndLabReqFormPageAssembler.class);
    private final FormPageViewModelAssembler pages = new FormPageViewModelAssembler(
            questionnaires,
            annualAndLabReq,
            mock(BcAr2007FormPageAssembler.class),
            mock(BcAr2012FormPageAssembler.class),
            mock(BcAr2020FormPageAssembler.class),
            mock(BcArClassicFormPageAssembler.class),
            mock(BcNewbornFormPageAssembler.class),
            mock(BcPerinatalOtherFormPageAssembler.class),
            mock(ClinicalPartAFormPageAssembler.class),
            mock(ClinicalPartBFormPageAssembler.class),
            mock(MentalHealthFormPageAssembler.class),
            mock(RehabStudyPartAFormPageAssembler.class),
            mock(RehabStudyPartBFormPageAssembler.class),
            mock(RhAndGrowthFormPageAssembler.class));
    private final LoggedInInfo user = new LoggedInInfo();

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "0"})
    void shouldReadANewForm_whenTheRequestNamesNoVersion(String formId) {
        when(questionnaires.load(any(), any(), anyInt(), anyInt())).thenReturn(new Properties());

        assertThat(pages.assemble(user, "formSF36", 42, formId, false)).get()
                .returns("formSF36.jsp", FormPageViewModel::link)
                .returns(0, FormPageViewModel::formId);
        verify(questionnaires).load(user, RehabStudyForms.forView("formSF36").orElseThrow(), 42, 0);
    }

    @Test
    void shouldFail_whenTheVersionIsNoNumber() {
        assertThatThrownBy(() -> pages.assemble(user, "formSF36", 42, "7x", false)).isInstanceOf(NumberFormatException.class);
        verifyNoInteractions(questionnaires);
    }

    @Test
    void shouldLeaveOutAPage_thatReadsItsRecordItself() {
        assertThat(pages.assemble(user, "formannual", 42, "7", false)).isEmpty();
        verifyNoInteractions(questionnaires, annualAndLabReq);
    }

    @Test
    void shouldTickOnlyABoxThatIsStoredSo_forEachColumn() {
        Properties stored = new Properties();
        stored.setProperty("Q1Ex", "checked='checked'");
        stored.setProperty("Q1Cmt", "\"><script>");
        when(questionnaires.load(any(), any(), anyInt(), anyInt())).thenReturn(stored);

        FormPageViewModel page = pages.assemble(user, "formSF36", 42, "7", true).orElseThrow();

        assertThat(page.checked("Q1Ex")).isEqualTo("checked");
        assertThat(page.checked("Q1Cmt")).isEmpty();
        assertThat(page.checked("Q1F")).isEmpty();
        assertThat(page.viewOnly()).isTrue();
    }

    @Test
    void shouldResolveSF36Model_withoutChangingView() {
        when(questionnaires.load(any(), any(), anyInt(), anyInt())).thenReturn(new Properties());
        FormPageRequest request = new FormPageRequest(user, "formSF36", 42, 7, false, "/clinic",
                Locale.ENGLISH, Map.of(), null, null);

        FormPageResolution resolution = pages.resolve(request).orElseThrow();

        assertThat(resolution.resolvedView()).isNull();
        assertThat(resolution.pageModel()).isInstanceOfSatisfying(FormPageViewModel.class, page -> {
            assertThat(page.link()).isEqualTo("formSF36.jsp");
            assertThat(page.formId()).isEqualTo(7);
        });
    }

    @Test
    void shouldDelegateAnnualView_toAnnualAndLabReqAssembler() {
        FormPageRequest request = new FormPageRequest(user, "formannual", 42, 7, false, "/clinic",
                Locale.ENGLISH, Map.of(), null, null);
        FormPageResolution expected = FormPageResolution.ofView("form/formannualfemale", new Object());
        when(annualAndLabReq.resolve(request)).thenReturn(Optional.of(expected));

        assertThat(pages.resolve(request)).containsSame(expected);
        verify(annualAndLabReq).resolve(request);
    }

    @Test
    void shouldPassSessionDraft_forLabReq10Resolution() {
        FormPageRequest request = new FormPageRequest(user, "formlabreq10", 42, 0, false, "/clinic",
                Locale.ENGLISH, Map.of(), null, null);
        Properties sessionDraft = new Properties();
        sessionDraft.setProperty("testField", "FAKE");
        FormPageResolution expected = FormPageResolution.ofModel(new Object());
        when(annualAndLabReq.resolve(request, sessionDraft)).thenReturn(Optional.of(expected));

        assertThat(pages.resolve(request, sessionDraft)).containsSame(expected);
        verify(annualAndLabReq).resolve(request, sessionDraft);
    }

    @Test
    void shouldReturnEmpty_whenResolvingUnknownView() {
        FormPageRequest request = new FormPageRequest(user, "formUnknown", 42, 0, false, "/clinic",
                Locale.ENGLISH, Map.of(), null, null);

        assertThat(pages.resolve(request)).isEmpty();
        verifyNoInteractions(questionnaires, annualAndLabReq);
    }
}
