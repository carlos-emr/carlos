/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.documentManager.actions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.QueueDocumentLink;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/** Every address that shows something of a stored document asks first whose document it is. */
@DisplayName("Who may read a stored document")
@Tag("unit")
@Tag("documentManager")
class StoredDocumentAccessUnitTest extends StoredDocumentReadTestBase {

    @ParameterizedTest
    @ValueSource(strings = {"displayForOtherPrograms", "display", "viewPage", "showPage"})
    void shouldNeedTheRightToReadDocuments_forTheDocumentAndItsPages(String handler) {
        DeclaredRights.assertNeeds(new DocumentDisplayController(documents, owners, pictures, rights), handler,
                SecurityInfoManager.READ, "_edoc");
    }

    @ParameterizedTest
    @CsvSource({"viewInformation,r", "viewDescription,r", "viewAnnotations,r", "searchDescriptions,w"})
    void shouldNeedARightToDocuments_forWhatIsKnownAboutThem(String handler, String level) {
        DeclaredRights.assertNeeds(new DocumentInformationController(documents, rights), handler, level, "_edoc");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ManageDocumentDisplay", "ManageDocumentViewPage", "ManageDocumentShowPage",
            "ManageDocumentViewInformation", "ManageDocumentViewDescription", "ManageDocumentViewAnnotations"})
    void shouldShowNothing_whenTheUserMayNotOpenTheRecordOfThePatient(String address) throws Exception {
        fileUnder(42, 10);

        assertRefusedUnread(address);

        verify(rights).isAllowedAccessToPatientRecord(any(), eq(10));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ManageDocumentDisplay", "ManageDocumentViewPage", "ManageDocumentShowPage",
            "ManageDocumentViewInformation", "ManageDocumentViewDescription", "ManageDocumentViewAnnotations"})
    void shouldShowNothing_whenTheDocumentIsRoutedToSuchAPatient(String address) throws Exception {
        routeTo(20);

        assertRefusedUnread(address);

        verify(rights).isAllowedAccessToPatientRecord(any(), eq(20));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ManageDocumentDisplay", "ManageDocumentViewPage", "ManageDocumentShowPage",
            "ManageDocumentViewInformation", "ManageDocumentViewDescription", "ManageDocumentViewAnnotations"})
    void shouldShowNothing_whenTheDocumentBelongsToAnotherProgram(String address) throws Exception {
        fileUnder(42, 10);
        letTheUserReadDocumentsOf(10);
        Document restricted = new Document();
        restricted.setRestrictToProgram(true);
        restricted.setProgramId(17);
        when(documents.find(42)).thenReturn(restricted);

        assertRefusedUnread(address);
    }

    /** The patient and the program that a request names itself do not count. */
    private void assertRefusedUnread(String address) throws Exception {
        try (MockedStatic<EDocUtil> texts = mockStatic(EDocUtil.class)) {
            MockHttpServletResponse answer = get(address, "method", "display", "doc_no", "42", "page", "1",
                    "demoNo", "11", "programId", "17", "queueId", "1");

            assertThat(answer.getStatus()).isEqualTo(403);
            assertThat(answer.getHeader("Cache-Control")).contains("no-store");
            assertThat(answer.getContentType()).isNotIn("application/pdf", "image/png");
            texts.verifyNoInteractions();
        }
        verify(documents, never()).getDocument(anyString());
        verify(owners, never()).getCtrlDocument(anyInt());
        verifyNoInteractions(pictures);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldAskForEveryPatient_whenADocumentBelongsToTwo() throws Exception {
        fileUnder(42, 10, 20);
        letTheUserReadDocumentsOf(10);

        assertThat(showPage().getStatus()).isEqualTo(403);

        verify(rights).isAllowedAccessToPatientRecord(any(), eq(20));
        verifyNoInteractions(pictures);
    }

    @Test
    void shouldAskForThePatientOfTheInbox_whenTheChartIsOfAnother() throws Exception {
        fileUnder(42, 10);
        letTheUserReadDocumentsOf(10);
        routeTo(20);

        assertThat(showPage().getStatus()).isEqualTo(403);

        verify(rights).isAllowedAccessToPatientRecord(any(), eq(20));
        verifyNoInteractions(pictures);
    }

    @Test
    void shouldShowNothing_whenTheUserMayOpenTheRecordButNotItsDocuments() throws Exception {
        routeTo(20);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(20))).thenReturn(true);

        assertThat(showPage().getStatus()).isEqualTo(403);

        verify(rights).hasPrivilege(any(), eq("_edoc"), eq("r"), eq("20"));
        verifyNoInteractions(pictures);
    }

    @Test
    void shouldShowNothing_whenTheUserMayNotUseTheQueueOfTheDocument() throws Exception {
        QueueDocumentLink queue = new QueueDocumentLink();
        queue.setQueueId(17);
        queue.setStatus("A");
        when(queues.getQueueFromDocument(42)).thenReturn(List.of(queue));

        assertThat(showPage().getStatus()).isEqualTo(403);

        verifyNoInteractions(pictures);
    }

    /** Pictures are kept on the server, for whoever asks next. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldAskAgainForEachUser_whenAPictureIsThere(boolean inTheChart) throws Exception {
        if (inTheChart) {
            fileUnder(42, 10);
        } else {
            routeTo(10);
        }
        letTheUserReadDocumentsOf(10);
        Document document = pdf();
        when(pictures.ofStoredDocument(document, 1, 96)).thenReturn(Optional.of(new byte[] {3, 7, 11}));
        MockHttpServletResponse first = showPage();
        assertThat(first.getStatus()).isEqualTo(200);
        assertThat(first.getContentAsByteArray()).containsExactly(3, 7, 11);
        assertThat(first.getHeader("Cache-Control")).contains("no-store");

        when(rights.isAllowedAccessToPatientRecord(any(), eq(10))).thenReturn(false);
        MockHttpServletResponse second = showPage();

        assertThat(second.getStatus()).isEqualTo(403);
        assertThat(second.getHeader("Cache-Control")).contains("no-store");
        verify(pictures, times(1)).ofStoredDocument(document, 1, 96);
    }

    @Test
    void shouldAskForNoPatient_whenTheDocumentHasNone() throws Exception {
        fileUnder(42, 0, -1);
        Document document = pdf();
        when(pictures.ofStoredDocument(document, 1, 96)).thenReturn(Optional.of(new byte[] {9}));

        MockHttpServletResponse answer = showPage();

        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(answer.getContentAsByteArray()).containsExactly(9);
        verify(rights, never()).isAllowedAccessToPatientRecord(any(), anyInt());
    }

    /** The name of a patient is behind the right for this patient, not behind a right to documents. */
    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldTellTheNameOfAPatient_onlyToAUserWithTheRight(String method) throws Exception {
        when(rights.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(false);
        try (MockedStatic<EDocUtil> names = mockStatic(EDocUtil.class)) {
            names.when(() -> EDocUtil.getDemographicName(any(), eq("10"))).thenReturn("FAKE-<b>Patient</b>, \"A\"");
            assertThat(patientName(method, "10").getStatus()).isEqualTo(403);
            names.verifyNoInteractions();

            when(rights.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("10"))).thenReturn(true);
            MockHttpServletResponse answer = patientName(method, "10");

            assertThat(answer.getStatus()).isEqualTo(200);
            assertThat(answer.getContentType()).startsWith("application/json");
            assertThat(answer.getContentAsString())
                    .isEqualTo("{\"demoName\":\"FAKE-<b>Patient</b>, \\\"A\\\"\"}");
            assertThat(patientName(method, "x").getStatus()).isEqualTo(400);
        }
    }

    private MockHttpServletResponse patientName(String method, String patient) throws Exception {
        DocumentInformationController controller = new DocumentInformationController(documents, rights);
        try (PageServletFixture pages =
                PageServletFixture.with(rights, DocumentInformationController.class, () -> controller)) {
            MockHttpServletRequest request = pages.signedIn(method, "/documentManager/PatientName");
            request.setParameter("demo_no", patient);
            return pages.send(request);
        }
    }

    private Document pdf() {
        Document document = new Document(42);
        document.setDocfilename("stored.pdf");
        when(documents.getDocument("42")).thenReturn(document);
        return document;
    }

    private MockHttpServletResponse showPage() throws Exception {
        return get("ManageDocumentShowPage", "doc_no", "42", "page", "1", "demoNo", "10", "queueId", "1");
    }
}
