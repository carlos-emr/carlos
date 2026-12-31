/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.actions;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.eform.actions.EFormResultPageComposer.StoredEForm;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService;
import io.github.carlos_emr.carlos.eform.util.EFormRenderCompletenessReport;
import io.github.carlos_emr.carlos.eform.util.EFormRenderMessage;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.EformContentUnavailableException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("eform")
class EFormResultPageComposerUnitTest extends CarlosUnitTestBase {

    private static final String PRIVATE = "PRIVATE_RENDERER_PATH";
    private static final StoredEForm SUBMITTED = new StoredEForm(42, 123, "7", null, true);

    private final DocumentAttachmentManager documents = mock(DocumentAttachmentManager.class);
    private final DemographicManager patients = mock(DemographicManager.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private EFormResultPageComposer results;
    @TempDir
    private Path rendered;

    @BeforeEach
    void create() {
        request.getSession();
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        when(patients.getDemographicFormattedName(user, 123)).thenReturn("FAKE-Doe, Jane");
        results = new EFormResultPageComposer(documents, new EFormRenderApprovalService(), patients);
    }

    private Path pdf() throws Exception {
        return Files.writeString(rendered.resolve("form.pdf"), "FAKE");
    }

    @Test
    void shouldShowTheStoredForm_withItsPreview() throws Exception {
        Path pdf = pdf();
        when(documents.renderEFormWithAttachments(request, response)).thenReturn(pdf);
        when(documents.convertPDFToBase64(pdf)).thenReturn("QUJD");

        assertThat(results.close(request, response, user, SUBMITTED)).isEqualTo(EFormResultPageComposer.STORED_FORM);

        assertThat(request.getAttribute("eFormPDF")).isEqualTo("QUJD");
        assertThat(request.getAttribute("eFormPDFName").toString()).matches("\\d{4}_\\d{2}_\\d{2}_FAKE-Doe\\.pdf");
        assertThat(request.getAttribute("isSuccess_Autoclose")).isEqualTo("true");
        assertThat(request.getAttribute("fdid")).isEqualTo("42");
        assertThat(request.getAttribute("warningMessage")).isNull();
        assertThat(pdf).doesNotExist();
    }

    /** The form is stored, so nothing that happens to its preview may look like a failed save. */
    @ParameterizedTest
    @ValueSource(strings = {"no path", "renderer", "unexpected"})
    void shouldOnlyWarn_withoutAPreview(String cause) throws Exception {
        switch (cause) {
            case "renderer" -> when(documents.renderEFormWithAttachments(request, response))
                    .thenThrow(new PDFGenerationException(PRIVATE));
            case "unexpected" -> when(documents.renderEFormWithAttachments(request, response))
                    .thenThrow(new IllegalStateException(PRIVATE));
            default -> when(documents.renderEFormWithAttachments(request, response)).thenReturn(null);
        }
        results.warn(request, "Earlier.");
        try (LogCapture log = LogCapture.forLogger(EFormResultPageComposer.class)) {
            assertThat(results.close(request, response, user, SUBMITTED)).isEqualTo(EFormResultPageComposer.STORED_FORM);
            assertThat(log.messages()).isNotEmpty();
            assertThat(log.messages().toString()).doesNotContain(PRIVATE);
            assertThat(log.events()).allMatch(event -> event.getThrown() == null);
        }
        assertThat(request.getAttribute("warningMessage"))
                .isEqualTo("Earlier. This eForm was saved, but its PDF preview could not be generated.");
        assertThat(request.getAttribute("errorMessage")).isNull();
        assertThat(request.getAttribute("eFormPDF")).isEqualTo("");
        assertThat(request.getAttribute("isSuccess_Autoclose")).isEqualTo("true");
    }

    @Test
    void shouldNameThePdfInGeneral_whenThePatientCannotBeRead() {
        when(patients.getDemographicFormattedName(user, 123)).thenThrow(new IllegalStateException(PRIVATE));
        results.close(request, response, user, SUBMITTED);
        assertThat(request.getAttribute("eFormPDFName").toString()).matches("\\d{4}_\\d{2}_\\d{2}_eform\\.pdf");
        when(patients.getDemographicFormattedName(any(), anyInt())).thenReturn(null);
        request.removeAttribute("eFormPDFName");
        results.close(request, response, user, new StoredEForm(42, 124, null, null, false));
        assertThat(request.getAttribute("eFormPDFName").toString()).endsWith("_eform.pdf");
    }

    /** The more general failure must not hide that the user can agree and go on. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldAskForConsent_whenContentIsMissing(boolean toDocuments) throws Exception {
        var incomplete = new EformContentUnavailableException("incomplete", 42,
                new EFormRenderCompletenessReport(2, 0, 0, 0, false, false, false, false));
        when(documents.saveEFormAsEDoc(any(), any(), isNull())).thenThrow(incomplete);
        when(documents.renderEFormPacketWithCompleteness(any(), any(), isNull())).thenThrow(incomplete);

        String page = toDocuments ? results.addToDocuments(request, response, user, SUBMITTED)
                : results.download(request, response, user, SUBMITTED);

        assertThat(page).isEqualTo(SubmittedEForm.INCOMPLETE);
        assertThat(request.getAttribute("failedContentResources")).isEqualTo(2);
        assertThat(request.getAttribute("approvalAction")).isEqualTo(toDocuments ? "eform/saveEFormAsEDoc" : "eform/downloadEFormPdf");
        // The lookups of the form on the next page need its number in the library (#4979).
        assertThat(request.getAttribute("approvalFormId")).isEqualTo("7");
        assertThat(request.getAttribute("approvalAutoClose")).isEqualTo("true");
        assertThat(request.getAttribute("renderApproval")).isNotNull();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldNameWhatFailed_inTheLanguageOfThePage(boolean toDocuments) throws Exception {
        request.addHeader("Accept-Language", "fr-CA,fr;q=0.9");
        request.setPreferredLocales(List.of(Locale.CANADA_FRENCH, Locale.FRENCH));
        when(documents.saveEFormAsEDoc(any(), any(), isNull())).thenThrow(new PDFGenerationException(PRIVATE));
        when(documents.renderEFormPacketWithCompleteness(any(), any(), isNull())).thenThrow(new PDFGenerationException(PRIVATE));
        try (LogCapture log = LogCapture.forLogger(EFormResultPageComposer.class)) {
            assertThat(toDocuments ? results.addToDocuments(request, response, user, SUBMITTED)
                    : results.download(request, response, user, SUBMITTED)).isEqualTo(EFormResultPageComposer.STORED_FORM);
            assertThat(log.messages()).isNotEmpty();
            assertThat(log.messages().toString()).doesNotContain(PRIVATE);
            assertThat(log.events()).allMatch(event -> event.getThrown() == null);
        }
        EFormRenderMessage expected = toDocuments ? EFormRenderMessage.EDOC_FAILURE : EFormRenderMessage.DOWNLOAD_FAILURE;
        assertThat(request.getAttribute("error")).isEqualTo("true");
        assertThat(request.getAttribute("errorMessage")).isEqualTo(expected.text(request)).isNotEqualTo(expected.english());
    }

    @Test
    void shouldCountWhatTheRendererReports_withoutItsTexts() throws Exception {
        var rendered = new EformDataManager.EformPdfRender(pdf(), EFormRenderCompletenessReport.complete());
        when(documents.renderEFormPacketWithCompleteness(any(), any(), isNull())).thenReturn(rendered);
        assertThat(results.download(request, response, user, new StoredEForm(42, 123, "7", null, false)))
                .isEqualTo(EFormResultPageComposer.STORED_FORM);
        assertThat(request.getAttribute("advisoryIssues")).isEqualTo(rendered.completeness().advisoryIssueCount());
        assertThat(request.getAttribute("isSuccess_Autoclose")).isNull();
        assertThat(rendered.path()).doesNotExist();
    }
}
