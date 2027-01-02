/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.documentManager.actions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.intThat;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.stream.IntStream;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletResponse;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;

/** What a page shows about a document, and which descriptions it offers while one is typed. */
@DisplayName("What is known about documents")
@Tag("unit")
@Tag("documentManager")
class DocumentInformationControllerUnitTest extends StoredDocumentReadTestBase {

    private static final String MARKUP = "<i data-xp=\"1\">q</i> \"dq\" 'sq' &amp; </script>";

    /** The parts from {@link EDocUtil} are encoded there; {@code EDocUtilDocumentInfoHtmlUnitTest} checks it. */
    @ParameterizedTest
    @CsvSource({"ManageDocumentViewInformation,true,true", "ManageDocumentViewDescription,false,true",
            "ManageDocumentViewAnnotations,true,false"})
    void shouldShowStoredValuesAsText_forEachPart(String address, boolean notes, boolean details) throws Exception {
        EDoc document = new EDoc();
        document.setDescription("description " + MARKUP);
        document.setType("type " + MARKUP);
        document.setDocClass("class " + MARKUP);
        document.setDocSubClass("subclass " + MARKUP);
        document.setSource("source " + MARKUP);
        document.setCreatorId("999998");
        // The names of the responsible provider and of the reviewer are missing.
        MockHttpServletResponse answer;
        try (MockedStatic<EDocUtil> texts = mockStatic(EDocUtil.class)) {
            texts.when(() -> EDocUtil.getDoc("42")).thenReturn(document);
            texts.when(() -> EDocUtil.getProviderName("999998")).thenReturn("creator " + MARKUP);
            texts.when(() -> EDocUtil.getHtmlAnnotation("42")).thenReturn("FAKE annotation");
            texts.when(() -> EDocUtil.getHtmlTicklers(any(), eq("42"))).thenReturn("FAKE tickler");
            texts.when(() -> EDocUtil.getHtmlAcknowledgement(any(), eq("42"))).thenReturn(null);

            answer = get(address, "doc_no", "42");
        }

        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(answer.getContentType()).startsWith("text/html");
        assertThat(answer.getHeader("Cache-Control")).isEqualTo("no-store");
        org.jsoup.nodes.Document html = Jsoup.parse(answer.getContentAsString());
        assertThat(html.select("i, [data-xp], script")).isEmpty();
        String text = html.body().text();
        assertThat(text.contains("FAKE annotationFAKE tickler")).isEqualTo(notes);
        for (String field : List.of("description", "type", "class", "subclass", "source", "creator")) {
            assertThat(text.contains(field + " <i data-xp=\"1\">q</i> \"dq\" 'sq' &amp; </script>")).as(field)
                    .isEqualTo(details);
        }
        assertThat(text).doesNotContainIgnoringCase("null");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ManageDocumentViewInformation", "ManageDocumentViewDescription", "ManageDocumentViewAnnotations"})
    void shouldRefuseARequest_withoutTheNumberOfADocument(String address) throws Exception {
        try (MockedStatic<EDocUtil> texts = mockStatic(EDocUtil.class)) {
            assertThat(get(address).getStatus()).isEqualTo(400);
            assertThat(get(address, "doc_no", "42a").getStatus()).isEqualTo(400);
            texts.verifyNoInteractions();
        }
    }

    // --- descriptions -----------------------------------------------------------------------------------------------

    @Test
    void shouldOfferADescriptionOfAnotherDocument_whenTheNewestIsLocked() throws Exception {
        letTheUserFindDocumentsOf(10);
        fileUnder(200, 11);
        fileUnder(199, 10);
        fileUnder(198, 10);
        candidates("%needle%", null, stored(200, "Shared"), stored(199, "Open other"), stored(198, "Shared"));

        JsonNode found = search(" needle ");

        assertThat(found).extracting(suggestion -> suggestion.get("label").asText()).containsExactly("Open other", "Shared");
        verify(rights).isAllowedAccessToPatientRecord(any(), eq(11));
        logActionMock.verify(() -> LogAction.addLogSynchronous("999998", LogConst.READ, LogConst.CON_DOCUMENT,
                "document_description_lookup", "127.0.0.1"));
    }

    @Test
    void shouldReadOn_whenTheUserMayReadNoneOfTheNewest() throws Exception {
        letTheUserFindDocumentsOf(10);
        candidates("%", null, stored(300, 201, "LOCKED-", 11));
        candidates("%", 201, stored(200, 176, "Open-", 10));

        JsonNode found = search(null);

        assertThat(found).hasSize(20);
        assertThat(found.get(0).get("label").asText()).isEqualTo("Open-200");
        assertThat(found.get(19).get("label").asText()).isEqualTo("Open-181");
    }

    @Test
    void shouldStopReading_afterSomePages() throws Exception {
        letTheUserFindDocumentsOf(10);
        for (int page = 0; page < DocumentInformationController.CANDIDATE_PAGES + 3; page++) {
            int newest = 100_000 - page * 100;
            candidates("%", page == 0 ? null : newest + 1, stored(newest, newest - 99, "LOCKED-", 11));
        }

        assertThat(search(null)).isEmpty();

        verify(documents, times(DocumentInformationController.CANDIDATE_PAGES))
                .findDocumentDescriptionCandidates(anyString(), any(), anyInt());
    }

    @Test
    void shouldAskOnlyForTheNewest_whenDocumentsHaveTheSameDescription() throws Exception {
        letTheUserFindDocumentsOf(10);
        candidates("%", null, stored(200, 151, "Repeated", 10));
        for (Document candidate : documents.findDocumentDescriptionCandidates("%", null, 100)) {
            candidate.setDocdesc("Repeated");
        }

        assertThat(search(null)).extracting(suggestion -> suggestion.get("label").asText()).containsExactly("Repeated");

        verify(owners, atLeastOnce()).findByDocumentNoAndModule(200, "demographic");
        verify(owners, never()).findByDocumentNoAndModule(intThat(number -> number < 200), eq("demographic"));
    }

    @Test
    void shouldOfferNoDescription_whenTheUserMayReadOnlyOneOfTheOwners() throws Exception {
        letTheUserFindDocumentsOf(10);
        fileUnder(200, 10, 11);
        fileUnder(199, 10);
        candidates("%", null, stored(200, "Mixed-owner private"), stored(199, "Open"));

        assertThat(search(null)).extracting(suggestion -> suggestion.get("label").asText()).containsExactly("Open");
    }

    @Test
    void shouldFail_whenTheOwnersCannotBeRead() throws Exception {
        letTheUserFindDocumentsOf(10);
        candidates("%", null, stored(200, "Private"));
        when(owners.findByDocumentNoAndModule(200, "demographic")).thenThrow(new IllegalStateException("unavailable"));

        assertThat(get("ManageDocumentSearchDescriptions").getStatus()).isEqualTo(500);
    }

    /** The number of the last document is where the next search goes on, so a wrong order would leave documents out. */
    @Test
    void shouldFail_whenTheDocumentsComeInAnotherOrder() throws Exception {
        letTheUserFindDocumentsOf(10);
        fileUnder(200, 10);
        candidates("%", null, stored(200, "First"), stored(201, "Out of order"));

        assertThat(get("ManageDocumentSearchDescriptions").getStatus()).isEqualTo(500);
    }

    @Test
    void shouldNeedTheRightToReadAsWell_forDescriptions() throws Exception {
        when(rights.hasPrivilege(any(), eq("_edoc"), eq("w"), isNull())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(false);

        assertThat(get("ManageDocumentSearchDescriptions").getStatus()).isEqualTo(403);

        verify(documents, never()).findDocumentDescriptionCandidates(anyString(), any(), anyInt());
    }

    private JsonNode search(String term) throws Exception {
        MockHttpServletResponse answer = term == null ? get("ManageDocumentSearchDescriptions")
                : get("ManageDocumentSearchDescriptions", "term", term);
        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(answer.getContentType()).startsWith("application/json");
        return new ObjectMapper().readTree(answer.getContentAsString());
    }

    private void candidates(String pattern, Integer before, Document... found) {
        when(documents.findDocumentDescriptionCandidates(pattern, before, 100)).thenReturn(List.of(found));
    }

    /** One hundred documents of a patient, or fewer. */
    private Document[] stored(int newest, int oldest, String description, int patient) {
        return IntStream.iterate(newest, number -> number >= oldest, number -> number - 1).mapToObj(number -> {
            fileUnder(number, patient);
            return stored(number, description + number);
        }).toArray(Document[]::new);
    }

    private Document stored(int number, String description) {
        Document document = new Document(number);
        document.setDocdesc(description);
        document.setRestrictToProgram(false);
        document.setStatus('A');
        when(documents.find(number)).thenReturn(document);
        return document;
    }
}
