/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.form.web;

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
    private final FormPageViewModelAssembler pages = new FormPageViewModelAssembler(questionnaires);
    private final LoggedInInfo user = new LoggedInInfo();

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "0"})
    void shouldReadANewForm_whenTheRequestNamesNoVersion(String formId) {
        when(questionnaires.load(any(), any(), anyInt(), anyInt())).thenReturn(new Properties());

        assertThat(pages.assemble(user, "formSF36", 42, formId, false)).get()
                .returns("SF36", FormPageViewModel::formClass)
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
        verifyNoInteractions(questionnaires);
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
}
