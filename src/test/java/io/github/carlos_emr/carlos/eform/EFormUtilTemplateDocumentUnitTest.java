/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.eform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * An eForm action template's {@code <document>} section files a document whose description is its
 * {@code <docdesc>}, with the form's field values filled in, so its length is not bounded by
 * anything the eForm author controls. document.docdesc holds 255 characters (code points) and the
 * packaged database cut a longer description without a word. The eForm is already saved when the
 * template runs, so the description is shortened to the column rather than the save refused.
 */
@Tag("unit")
@DisplayName("eForm template document description")
class EFormUtilTemplateDocumentUnitTest extends CarlosUnitTestBase {

    private static final int MAX = Document.DESCRIPTION_MAX_LENGTH;
    /** One character in the column, two Java chars. */
    private static final String EMOJI = "😀";

    /** Submits an eForm whose template files one patient document described by {@code docdesc}. */
    private EDoc fileTemplateDocument(String docdesc, List<String> names, List<String> values) {
        EForm eForm = new EForm();
        eForm.setFormName("FAKE template form");
        eForm.setDemographicNo("7");
        eForm.setProviderNo("111");
        eForm.setFormDate("2026-10-16");
        eForm.setFormHtml("<html><body><form></form><!-- <template><document belong=\"patient\"><docdesc>" + docdesc
                + "</docdesc><content>Summary</content></document></template> --></body></html>");

        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            documents.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("42");
            EFormUtil.writeEformTemplate(null, new ArrayList<>(names), new ArrayList<>(values), eForm, "5", null, "/carlos");
            ArgumentCaptor<EDoc> filed = ArgumentCaptor.forClass(EDoc.class);
            documents.verify(() -> EDocUtil.addDocumentSQL(filed.capture()));
            return filed.getValue();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"d", EMOJI})
    void shouldShortenTheDescriptionToTheColumn_whenTheTemplateBuildsALongerOne(String character) {
        EDoc filed = fileTemplateDocument("Summary " + character.repeat(MAX + 20), List.of(), List.of());

        String description = filed.getDescription();
        assertThat(description.codePointCount(0, description.length())).isEqualTo(MAX);
        assertThat(description).isEqualTo("Summary " + character.repeat(MAX - "Summary ".length()));
    }

    @Test
    void shouldTreatInstanceValuesAsText_whenFilingPatientDocuments() {
        EForm form = new EForm();
        form.setDemographicNo("7");
        form.setProviderNo("111");
        form.setFormDate("2026-10-16");
        form.setFormHtml("<form></form>");
        form.setFormSubject("Follow-up <today>");
        String actions = "<document belong=\"patient\"><docdesc>$te{eform.subject} $t{note}</docdesc>"
                + "<content>$t{note}</content></document>";
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            EFormUtil.writeInstanceTemplate(null, new ArrayList<>(List.of("note")),
                    new ArrayList<>(List.of("İ A < B & C $te{eform.patient}")), form, "5", null, "/carlos", actions);
            ArgumentCaptor<EDoc> filed = ArgumentCaptor.forClass(EDoc.class);
            documents.verify(() -> EDocUtil.addDocumentSQL(filed.capture()));
            assertThat(filed.getValue().getDescription()).isEqualTo("Follow-up <today> İ A < B & C $te{eform.patient}");
            assertThat(filed.getValue().getHtml()).contains("İ A &lt; B &amp; C $te{eform.patient}");
            documents.clearInvocations();
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> EFormUtil.writeInstanceTemplate(null,
                    new ArrayList<>(), new ArrayList<>(), form, "5", null, "/carlos",
                    "<document belong=\"patient\"><docowner>8</docowner><content>Summary</content></document>"))
                    .isInstanceOf(SecurityException.class);
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> EFormUtil.writeInstanceTemplate(null,
                    new ArrayList<>(List.of("owner")), new ArrayList<>(List.of("222")), form, "5", null, "/carlos",
                    "<document><docowner>$t{owner}</docowner><content>Summary</content></document>"))
                    .isInstanceOf(SecurityException.class);
            documents.verifyNoMoreInteractions();
        }
    }

    @Test
    void shouldPreserveUnfinishedDirectives_whenExpandingAnInstanceTemplate() {
        EForm form = new EForm();
        form.setFormName("Report <one>");
        form.setDemographicNo("7");
        form.setProviderNo("111");
        form.setFormDate("2026-10-16");
        form.setFormHtml("<form action=\"old\"><p>Report</p></form>");
        String unfinished = "$t{unfinished $te{eform.name";
        String actions = "<document belong=\"patient\"><docdesc>$TE{EFORM.PATIENT}/$te{eform.provider}"
                + " $te{eform.link} $T{cost}$t{absent}</docdesc>"
                + "<content>$te{eform.link} $te{eform.html} " + unfinished + "</content></document>";
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            EFormUtil.writeInstanceTemplate(null, new ArrayList<>(List.of("cost")),
                    new ArrayList<>(List.of("$5\\unit")), form, "5", null, "/carlos", actions);
            ArgumentCaptor<EDoc> filed = ArgumentCaptor.forClass(EDoc.class);
            documents.verify(() -> EDocUtil.addDocumentSQL(filed.capture()));
            assertThat(filed.getValue().getDescription()).isEqualTo(
                    "7/111 /carlos/eform/efmshowform_data?fdid=5 $5\\unit");
            assertThat(filed.getValue().getHtml()).contains("Report &lt;one&gt;", "<p>Report</p>")
                    .doesNotContain("action=\"old\"").endsWith(unfinished);
        }
    }

    @Test
    void shouldRefuseConsultation_whenCallerLacksWriteOrNamesAnotherProvider() {
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        LoggedInInfo info = org.mockito.Mockito.mock(LoggedInInfo.class);
        EForm form = new EForm();
        form.setDemographicNo("7");
        form.setProviderNo("111");
        String actions = "<consultRequest><referredBy>$t{provider}</referredBy></consultRequest>";
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> EFormUtil.writeInstanceTemplate(info,
                new ArrayList<>(List.of("provider")), new ArrayList<>(List.of("111")), form, "5", null, "/carlos", actions))
                .isInstanceOf(SecurityException.class);
        org.mockito.Mockito.when(security.hasPrivilege(info, "_con", SecurityInfoManager.WRITE, 7)).thenReturn(true);
        org.mockito.Mockito.when(security.isAllowedAccessToPatientRecord(info, 7)).thenReturn(true);
        org.mockito.Mockito.when(info.getLoggedInProviderNo()).thenReturn("111");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> EFormUtil.writeInstanceTemplate(info,
                new ArrayList<>(List.of("provider")), new ArrayList<>(List.of("222")), form, "5", null, "/carlos", actions))
                .isInstanceOf(SecurityException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> EFormUtil.writeInstanceTemplate(info,
                new ArrayList<>(List.of("provider")), new ArrayList<>(List.of("111")), form, "5", null, "/carlos", actions))
                .isInstanceOf(EFormInstanceService.EFormInstanceException.class)
                .hasMessage(EFormInstanceService.EFormInstanceException.Reason.INVALID_CHART_ACTION.message());
    }

    @Test
    void shouldRejectMissingRecipients_whenFilingAnInstanceMessage() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> EFormUtil.writeInstanceTemplate(null,
                new ArrayList<>(), new ArrayList<>(), new EForm(), "5", null, "/carlos",
                "<message><content>Review this form</content></message>"))
                .isInstanceOf(EFormInstanceService.EFormInstanceException.class)
                .hasMessage(EFormInstanceService.EFormInstanceException.Reason.INVALID_CHART_ACTION.message());
    }

    @Test
    void shouldPreserveTagOffsets_whenTextContainsExpandingUnicodeCaseMappings() {
        String text = "<EncounterNote>İ</EncounterNote>";
        assertThat(EFormUtil.findIgnoreCase("</encounternote>", text, 0)).isEqualTo(text.indexOf("</"));
    }

    @Test
    void shouldKeepTheWholeDescription_whenItFitsTheColumn() {
        assertThat(fileTemplateDocument("Asthma action plan", List.of(), List.of()).getDescription())
                .isEqualTo("Asthma action plan");
    }
}
