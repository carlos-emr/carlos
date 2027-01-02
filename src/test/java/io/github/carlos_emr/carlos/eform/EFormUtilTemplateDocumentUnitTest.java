/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.eform;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.managers.MessengerGroupManager;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.messenger.data.ContactIdentifier;
import io.github.carlos_emr.carlos.messenger.data.MsgProviderData;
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
    void shouldKeepTheWholeDescription_whenItFitsTheColumn() {
        assertThat(fileTemplateDocument("Asthma action plan", List.of(), List.of()).getDescription())
                .isEqualTo("Asthma action plan");
    }

    @Test
    void strictDestinationsMustResolveBeforeFiling() {
        createAndRegisterMock(ProviderDao.class);
        EForm form = new EForm();
        form.setDemographicNo("7");
        form.setProviderNo("111");
        form.setFormName("FAKE destinations");
        form.setFormDate("2026-10-16");
        form.setFormHtml("<!-- <template><document belong='$t{where}'><content>Summary</content></document></template> -->");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            documents.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("42");
            EFormUtil.writeInstanceTemplate(null, List.of("where"), List.of(" patient "), form, "5", null, "/carlos");
            var filed = ArgumentCaptor.forClass(EDoc.class);
            documents.verify(() -> EDocUtil.addDocumentSQL(filed.capture()));
            assertThat(filed.getValue().getModuleId()).isEqualTo("7");
            assertThatThrownBy(() -> EFormUtil.writeInstanceTemplate(null, List.of("where"), List.of("providers"), form, "5", null, "/carlos"))
                    .isInstanceOf(EFormInstanceService.EFormInstanceException.class);
        }
        form.setFormHtml("<!-- <template><message><sendto>,</sendto><content>Summary</content></message></template> -->");
        assertThatThrownBy(() -> EFormUtil.writeInstanceTemplate(null, List.of(), List.of(), form, "5", null, "/carlos"))
                .isInstanceOf(EFormInstanceService.EFormInstanceException.class);
        form.setFormHtml("<!-- <template><consultRequest><referredToService>22</referredToService>"
                + "<referredToSpecialist>1</referredToSpecialist></consultRequest></template> -->");
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao.class);
        assertThatThrownBy(() -> EFormUtil.writeInstanceTemplate(null, List.of(), List.of(), form, "5", null, "/carlos"))
                .isInstanceOf(EFormInstanceService.EFormInstanceException.class);
    }

    @Test
    void shouldStripFormActionsFromEachCopy_whenFilingAnAuthorizedProviderDocument() {
        EForm form = new EForm();
        form.setFormName("Vitals");
        form.setProviderNo("111");
        form.setFormDate("2026-08-04");
        form.setFormHtml("<form action='/submit' method='post'><input name=bp value='123/80'></form>"
                + "<!-- <template><document><docowner>222</docowner>"
                + "<docdesc>$te{eform.name} $te{eform.html}</docdesc>"
                + "<content>$te{eform.html} $te{eform.html}</content></document></template> -->");
        var providers = createAndRegisterMock(ProviderDao.class);
        try (var documents = mockStatic(EDocUtil.class)) {
            assertThatThrownBy(() -> EFormUtil.writeInstanceTemplate(null, List.of(), List.of(), form, "5", null, "/carlos"))
                    .isInstanceOf(EFormInstanceService.EFormInstanceException.class);
            documents.verifyNoInteractions();
            when(providers.getProvider("222")).thenReturn(new Provider());
            documents.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("42");
            EFormUtil.writeInstanceTemplate(null, List.of(), List.of(), form, "5", null, "/carlos");

            ArgumentCaptor<EDoc> filed = ArgumentCaptor.captor();
            documents.verify(() -> EDocUtil.addDocumentSQL(filed.capture()));
            assertThat(filed.getValue().getModuleId()).isEqualTo("222");
            assertThat(filed.getValue().getDescription()).isEqualTo("Vitals $te{eform.html}");
            var copy = Jsoup.parse(filed.getValue().getHtml());
            assertThat(copy.select("form[action], form[method]")).isEmpty();
            assertThat(copy.select("form input[name=bp]").eachAttr("value")).containsExactly("123/80", "123/80");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"Cost $10", "Missing $t{answer", "Missing $te{eform.name", "Ends with $"})
    void shouldPreserveLiteralDollars_whenTheDescriptionContainsNoCompleteToken(String description) {
        assertThat(fileTemplateDocument(description, List.of(), List.of()).getDescription()).isEqualTo(description);
    }

    @Test
    void shouldLeaveNoUnresolvedValues_whenTheSubmittedFieldOrMetadataDoesNotExist() {
        EDoc filed = fileTemplateDocument("Summary $t{missing}$t{extra}$te{unknown}",
                List.of("answer", "extra"), List.of("first"));
        assertThat(filed.getDescription()).isEqualTo("Summary");
    }

    @Test
    void shouldRefuseTheDocument_whenItsPatientDiffersFromTheAuthorizedChart() {
        EForm form = new EForm();
        form.setDemographicNo("7");
        form.setFormName("FAKE patient document");
        form.setFormDate("2026-10-16");
        form.setProviderNo("111");
        form.setFormHtml("<!-- <template><document belong='patient'><docowner>$t{owner}</docowner>"
                + "<content>Summary</content></document></template> -->");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThatThrownBy(() -> EFormUtil.writeInstanceTemplate(null, List.of("owner"), List.of("8"),
                    form, "5", null, "/carlos"))
                    .isInstanceOf(EFormInstanceService.EFormInstanceException.class);
            documents.verifyNoInteractions();
            documents.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("42");
            EFormUtil.writeInstanceTemplate(null, List.of("owner"), List.of("7"), form, "5", null, "/carlos");
            var filed = ArgumentCaptor.forClass(EDoc.class);
            documents.verify(() -> EDocUtil.addDocumentSQL(filed.capture()));
            assertThat(filed.getValue().getModuleId()).isEqualTo("7");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"tickler", "message", "prevention", "consultRequest"})
    void shouldRejectEmptyActionsOnlyOnStrictSaves_whenAnActionIsDeclared(String tag) {
        EForm form = new EForm();
        form.setFormHtml("<!-- <template><" + tag + ">  </" + tag + "></template> -->");
        assertThatThrownBy(() -> EFormUtil.writeInstanceTemplate(null, List.of(), List.of(), form, "5", null, "/carlos"))
                .isInstanceOf(EFormInstanceService.EFormInstanceException.class)
                .extracting(e -> ((EFormInstanceService.EFormInstanceException) e).getReason())
                .isEqualTo(EFormInstanceService.EFormInstanceException.Reason.CHART_WRITE_FAILED);
        EFormUtil.writeEformTemplate(null, new ArrayList<>(), new ArrayList<>(), form, "5", null, "/carlos");
    }

    @Test
    void shouldRequireResolvedContacts_whenFilingMessages() {
        EForm form = new EForm();
        form.setProviderNo("111");
        form.setFormName("FAKE message");
        form.setFormHtml("<!-- <template><message><sendto>222</sendto><content>Summary</content></message></template> -->");
        createAndRegisterMock(ProviderDao.class);
        var contacts = createAndRegisterMock(MessengerGroupManager.class);
        var messages = createAndRegisterMock(MessagingManager.class);
        assertThatThrownBy(() -> EFormUtil.writeInstanceTemplate(null, List.of(), List.of(), form, "5", null, "/carlos"))
                .isInstanceOf(EFormInstanceService.EFormInstanceException.class)
                .extracting(e -> ((EFormInstanceService.EFormInstanceException) e).getReason())
                .isEqualTo(EFormInstanceService.EFormInstanceException.Reason.CHART_WRITE_FAILED);
        org.mockito.Mockito.verifyNoInteractions(messages);
        when(contacts.getMemberData(isNull(), any(ContactIdentifier.class)))
                .thenReturn(new MsgProviderData());
        EFormUtil.writeInstanceTemplate(null, List.of(), List.of(), form, "5", null, "/carlos");
        // A strict save needs every recipient, so it never uses the send that may leave one out.
        verify(messages).sendSystemMessageToEveryRecipient(isNull(), any());
        verify(messages, never()).sendSystemMessage(any(), any());
    }

    /**
     * The recipient check and the send read the providers separately. When the send cannot reach
     * every recipient it writes nothing, and the strict save is refused as the check refuses it.
     * The browser save keeps delivering to the recipients who can receive the message.
     */
    @Test
    void shouldRefuseAStrictSave_whenTheSendCannotReachEveryRecipient() {
        EForm form = new EForm();
        form.setProviderNo("111");
        form.setFormName("FAKE message");
        form.setFormHtml("<!-- <template><message><sendto>222</sendto><content>Summary</content></message></template> -->");
        createAndRegisterMock(ProviderDao.class);
        var contacts = createAndRegisterMock(MessengerGroupManager.class);
        var messages = createAndRegisterMock(MessagingManager.class);
        when(contacts.getMemberData(isNull(), any(ContactIdentifier.class))).thenReturn(new MsgProviderData());
        when(messages.sendSystemMessageToEveryRecipient(isNull(), any())).thenReturn(null);

        assertThatThrownBy(() -> EFormUtil.writeInstanceTemplate(null, List.of(), List.of(), form, "5", null, "/carlos"))
                .isInstanceOf(EFormInstanceService.EFormInstanceException.class)
                .extracting(e -> ((EFormInstanceService.EFormInstanceException) e).getReason())
                .isEqualTo(EFormInstanceService.EFormInstanceException.Reason.CHART_WRITE_FAILED);
        verify(messages, never()).sendSystemMessage(any(), any());

        EFormUtil.writeEformTemplate(null, new ArrayList<>(), new ArrayList<>(), form, "5", null, "/carlos");
        verify(messages).sendSystemMessage(isNull(), any());
    }

    @Test
    void shouldAbortTheSave_whenTheReferencedSpecialistIsUnavailable() {
        EForm form = new EForm();
        form.setFormHtml("<!-- <template><consultRequest><referredToService>1</referredToService>"
                + "<referredToSpecialist>7</referredToSpecialist><referredBy>111</referredBy>"
                + "</consultRequest></template> -->");
        var services = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao.class);
        var active = new io.github.carlos_emr.carlos.commn.model.ConsultationServices();
        active.setActive("1");
        org.mockito.Mockito.when(services.find(1)).thenReturn(active);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao.class);
        assertThatThrownBy(() -> EFormUtil.writeInstanceTemplate(null, List.of(), List.of(), form, "5", null, ""))
                .isInstanceOf(EFormInstanceService.EFormInstanceException.class);
    }

    private LoggedInInfo clinician() {
        createAndRegisterMock(SecurityInfoManager.class);
        var actor = org.mockito.Mockito.mock(LoggedInInfo.class);
        org.mockito.Mockito.when(actor.getLoggedInProviderNo()).thenReturn("111");
        return actor;
    }

    /** A clinic may rename the stock "doctor" role. The note is still written, with no author role. */
    @Test
    void shouldFileTheEncounterNote_whenDoctorRoleIsRenamed() {
        io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager cmm =
                createAndRegisterMock(io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager.class);
        io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO linkDao =
                createAndRegisterMock(io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.SecRoleDao.class);
        org.mockito.Mockito.doAnswer(invocation -> {
            invocation.getArgument(0, io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote.class).setId(41L);
            return null;
        }).when(cmm).saveNoteSimple(any());
        EForm eForm = new EForm();
        eForm.setFormName("FAKE template form");
        eForm.setDemographicNo("7");
        eForm.setProviderNo("111");
        eForm.setFormDate("2026-10-16");
        eForm.setFormHtml("<html><body><form><input name=\"notes\"></form>"
                + "<!-- <template><EncounterNote>Summary: $t{notes}</EncounterNote></template> --></body></html>");

        EFormUtil.writeEformTemplate(clinician(), new ArrayList<>(List.of("notes")), new ArrayList<>(List.of("FAKE text")),
                eForm, "5", "10016", "/carlos");

        var note = org.mockito.ArgumentCaptor.forClass(
                io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote.class);
        verify(cmm).saveNoteSimple(note.capture());
        assertThat(note.getValue().getNote()).isEqualTo("Summary: FAKE text");
        assertThat(note.getValue().getReporter_caisi_role()).isEqualTo("0");
        verify(linkDao).save(any(io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink.class));
    }

    @Test
    @DisplayName("should ignore a document directive injected through a field value inside an EncounterNote template")
    void shouldIgnoreInjectedDocumentDirective_whenFieldValueClosesEncounterNote() {
        io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager cmm =
                createAndRegisterMock(io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager.class);
        io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO linkDao =
                createAndRegisterMock(io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO.class);
        io.github.carlos_emr.carlos.commn.dao.SecRoleDao secRoleDao =
                createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.SecRoleDao.class);
        io.github.carlos_emr.carlos.commn.model.SecRole doctorRole = new io.github.carlos_emr.carlos.commn.model.SecRole();
        org.springframework.test.util.ReflectionTestUtils.setField(doctorRole, "id", 2);
        when(secRoleDao.findByName("doctor")).thenReturn(doctorRole);

        String payload = "Clinical note</EncounterNote>"
                + "<document belong=\"patient\"><docdesc>Injected</docdesc><content>Forged</content></document>"
                + "<EncounterNote>tail";
        EForm eForm = new EForm();
        eForm.setFormName("FAKE template form");
        eForm.setDemographicNo("7");
        eForm.setProviderNo("111");
        eForm.setFormDate("2026-10-16");
        eForm.setFormHtml("<html><body><form><input name=\"notes\"></form>"
                + "<!-- <template><EncounterNote>Summary: $t{notes}</EncounterNote></template> --></body></html>");

        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            EFormUtil.writeEformTemplate(clinician(), new ArrayList<>(List.of("notes")), new ArrayList<>(List.of(payload)),
                    eForm, "5", "10016", "/carlos");

            documents.verify(() -> EDocUtil.addDocumentSQL(any(EDoc.class)), never());
            ArgumentCaptor<io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote> noteCaptor =
                    ArgumentCaptor.forClass(io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote.class);
            verify(cmm, times(1)).saveNoteSimple(noteCaptor.capture());
            verify(linkDao, times(1)).save(any());
            assertThat(noteCaptor.getValue().getNote()).isEqualTo("Summary: " + payload);
        }
    }

    @Test
    @DisplayName("should keep the authored document owner and avoid re-expanding placeholders inside field values")
    void shouldKeepAuthoredOwnerAndLiteralTokens_whenFieldValueContainsTagsAndPlaceholders() {
        String injectedDesc = "Summary</docdesc><docowner>999999</docowner><docdesc> $te{eform.html} $t{secret}";
        EDoc filed = fileTemplateDocument("$t{title}", List.of("title", "secret"), List.of(injectedDesc, "LEAKED"));

        assertThat(filed.getModuleId()).isEqualTo("7");
        assertThat(filed.getDescription()).isEqualTo(injectedDesc);
        assertThat(filed.getDescription()).doesNotContain("LEAKED");
    }

    @Test
    @DisplayName("should ignore template markup placed inside an input value attribute or textarea")
    void shouldIgnoreTemplateMarkup_whenPlacedInsideControlValues() {
        EForm eForm = new EForm();
        eForm.setFormName("FAKE template form");
        eForm.setDemographicNo("7");
        eForm.setProviderNo("111");
        eForm.setFormDate("2026-10-16");
        eForm.setFormHtml("<html><body><form>"
                + "<input type=\"text\" name=\"bp\" value=\"\">"
                + "<textarea name=\"note\"></textarea>"
                + "</form></body></html>");
        String malicious = "<!-- <template><document belong=\"patient\"><docdesc>Pwn</docdesc><content>X</content></document></template> -->";
        eForm.setValues(new ArrayList<>(List.of("bp", "note")), new ArrayList<>(List.of(malicious, malicious)));

        assertThat(eForm.getTemplate()).isEmpty();
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            EFormUtil.writeEformTemplate(null, new ArrayList<>(List.of("bp", "note")),
                    new ArrayList<>(List.of(malicious, malicious)), eForm, "5", "10016", "/carlos");
            documents.verify(() -> EDocUtil.addDocumentSQL(any(EDoc.class)), never());
        }
    }
}
