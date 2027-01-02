/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import java.sql.Date;
import java.sql.Time;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.commn.dao.EncounterTemplateDao;
import io.github.carlos_emr.carlos.commn.model.Encounter;
import io.github.carlos_emr.carlos.commn.model.EncounterTemplate;
import io.github.carlos_emr.carlos.provider.web.EncounterSingleViewModel.Attachment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link EncounterPrintViewModelAssembler}.
 *
 * @since 2026-12-31
 */
@Tag("unit")
@Tag("provider")
@Tag("security")
@DisplayName("Encounter print view model assembler")
class EncounterPrintViewModelAssemblerUnitTest {

    private final EncounterTemplateDao templateDao = mock(EncounterTemplateDao.class);
    private final EncounterPrintViewModelAssembler assembler = new EncounterPrintViewModelAssembler(templateDao);

    @Test
    void shouldExtractAllXmlFieldsAndReason_forEncounterPrint() {
        Encounter encounter = new Encounter();
        encounter.setEncounterDate(Date.valueOf("2026-05-01"));
        encounter.setEncounterTime(Time.valueOf("09:30:00"));
        encounter.setSubject("R|Annual|Checkup");
        encounter.setContent("<xml_name>FAKE Patient</xml_name>"
                + "<xml_hp>555-0100</xml_hp>"
                + "<xml_address>100 FAKE St</xml_address>"
                + "<xml_dob>1980/01/02</xml_dob>"
                + "<xml_age>46</xml_age>"
                + "<xml_sex>F</xml_sex>"
                + "<xml_roster>RO</xml_roster>"
                + "<xml_hin>1234567890</xml_hin>"
                + "<xml_ver>AB</xml_ver>"
                + "<xml_fd>FAKE Doctor</xml_fd>"
                + "<xml_Problem_List>FAKE Problem</xml_Problem_List>"
                + "<xml_Medication>FAKE Med</xml_Medication>"
                + "<xml_Alert>FAKE Alert</xml_Alert>"
                + "<xml_Family_Social_History>FAKE History</xml_Family_Social_History>"
                + "<xml_content>FAKE Note</xml_content>"
                + "<xml_username>fakeuser</xml_username>");

        EncounterPrintViewModel model = assembler.assemblePrint(encounter);

        assertThat(model.encounterReason()).isEqualTo("Annual Checkup");
        assertThat(model.name()).isEqualTo("FAKE Patient");
        assertThat(model.phone()).isEqualTo("555-0100");
        assertThat(model.address()).isEqualTo("100 FAKE St");
        assertThat(model.dob()).isEqualTo("1980/01/02");
        assertThat(model.age()).isEqualTo("46");
        assertThat(model.sex()).isEqualTo("F");
        assertThat(model.rosterStatus()).isEqualTo("RO");
        assertThat(model.hin()).isEqualTo("1234567890");
        assertThat(model.hinVersion()).isEqualTo("AB");
        assertThat(model.familyDoctor()).isEqualTo("FAKE Doctor");
        assertThat(model.problemList()).isEqualTo("FAKE Problem");
        assertThat(model.medication()).isEqualTo("FAKE Med");
        assertThat(model.allergyAlert()).isEqualTo("FAKE Alert");
        assertThat(model.familySocialHistory()).isEqualTo("FAKE History");
        assertThat(model.content()).isEqualTo("FAKE Note");
        assertThat(model.username()).isEqualTo("fakeuser");
    }

    @Test
    void shouldLoadTemplateBodies_whenTemplateNameIsProvided() {
        Encounter encounter = new Encounter();
        encounter.setContent("<xml_content>Ignored</xml_content><xml_username>fakeuser</xml_username>");
        EncounterTemplate withBody = new EncounterTemplate();
        withBody.setEncounterTemplateValue("FAKE <b>Template</b>");
        EncounterTemplate withoutBody = new EncounterTemplate();
        when(templateDao.findByName("annual")).thenReturn(List.of(withBody, withoutBody));

        EncounterSingleViewModel model = assembler.assembleSingle(encounter, "41", "101", "fake user", "annual");

        assertThat(model.showingTemplates()).isTrue();
        assertThat(model.templateValues()).containsExactly("FAKE <b>Template</b>");
        assertThat(model.printPreviewUrl())
                .isEqualTo("/provider/ViewProviderEncounterPrint?encounter_no=41&demographic_no=101&username=fake+user");
    }

    @Test
    void shouldShowEncounterContent_whenTemplateIsNullOrDot() {
        Encounter encounter = new Encounter();
        encounter.setContent("<xml_content>FAKE Body</xml_content><xml_username>fakeuser</xml_username>");

        EncounterSingleViewModel model = assembler.assembleSingle(encounter, "41", null, null, ".");

        assertThat(model.showingTemplates()).isFalse();
        assertThat(model.xmlContent()).isEqualTo("FAKE Body");
        verifyNoInteractions(templateDao);
    }

    @Test
    void shouldFilterUnsafeAttachmentUrls_whenParsingLegacyTokens() {
        String raw = "<Safe>/carlos/doc/1</a1> <Remote>https://example.invalid/r</a2> "
                + "<Bad>javascript:alert(1)</a3> <Proto>//evil.example/x</a4>";

        assertThat(EncounterPrintViewModelAssembler.parseAttachments(raw)).containsExactly(
                new Attachment("Safe", "/carlos/doc/1"),
                new Attachment("Remote", "https://example.invalid/r"));
    }

    @Test
    void shouldReturnNoAttachments_whenTokenStringIsMalformed() {
        assertThat(EncounterPrintViewModelAssembler.parseAttachments("<Unclosed")).isEmpty();
        assertThat(EncounterPrintViewModelAssembler.parseAttachments("")).isEmpty();
        assertThat(EncounterPrintViewModelAssembler.parseAttachments(null)).isEmpty();
    }
}
