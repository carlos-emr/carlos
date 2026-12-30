/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 */
package io.github.carlos_emr.carlos.managers;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.eform.util.EFormBrowserPdfService;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApproval;
import io.github.carlos_emr.carlos.encounter.data.EctFormData.PatientForm;
import io.github.carlos_emr.carlos.form.engine.history.HistoryUnavailable;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.EformTextOverflowException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("EformDataManagerImpl createEformPDF")
@Tag("unit")
@Tag("fast")
class EformDataManagerImplCreatePdfUnitTest extends CarlosUnitTestBase {

    @Mock private SecurityInfoManager securityInfoManager;
    @Mock private EFormDataDao eFormDataDao;
    @Mock private DocumentManager documentManager;
    @Mock private DocumentAttachmentManager documentAttachmentManager;
    @Mock private FormsManager formsManager;
    @Mock private LoggedInInfo loggedInInfo;
    @Mock private EFormBrowserPdfService eFormBrowserPdfService;

    private AutoCloseable mocks;
    private EformDataManagerImpl manager;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(NioFileManager.class, org.mockito.Mockito.mock(NioFileManager.class));
        registerMock(DocumentAttachmentManager.class, documentAttachmentManager);
        registerMock(FormsManager.class, formsManager);

        manager = new EformDataManagerImpl(securityInfoManager, eFormBrowserPdfService);
        injectDependency(manager, "eFormDataDao", eFormDataDao);
        injectDependency(manager, "documentManager", documentManager);
        injectDependency(manager, "documentAttachmentManager", documentAttachmentManager);
        injectDependency(manager, "formsManager", formsManager);

        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_eform"), eq(SecurityInfoManager.READ), eq("123"))).thenReturn(true);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        EFormData eformData = new EFormData();
        eformData.setId(77);
        eformData.setDemographicId(123);
        eformData.setFormName("Consult Form");
        eformData.setFormData("<html></html>");
        when(eFormDataDao.find(77)).thenReturn(eformData);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (mocks != null) mocks.close();
    }

    @Test
    void shouldSkipEncounterFormHistory_whenThePacketHasNoFormLinks() {
        when(documentAttachmentManager.getEFormAttachments(loggedInInfo, 77, DocumentType.FORM, 123)).thenReturn(List.of());
        EformDataManager lookup = manager;
        assertThat(lookup.getFormsAttachedToEForm(loggedInInfo, "77", "123")).isEmpty();
        verifyNoInteractions(formsManager);
    }

    @Test
    void shouldRefuseAnUnverifiedPacket_whenAnImplementationOnlyProvidesTheOriginalMethod() {
        EformDataManager lookup = org.mockito.Mockito.mock(EformDataManager.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        assertThatThrownBy(() -> lookup.resolveFormsForPdf(loggedInInfo, "77", "123"))
                .isInstanceOf(PDFGenerationException.class).hasMessageContaining("Cannot verify");
        verify(lookup, never()).getFormsAttachedToEForm(loggedInInfo, "77", "123");
    }

    @Test
    void shouldPreserveLinkOrderAndDuplicates_whenEachNumberHasOneMatch() {
        PatientForm older = new PatientForm("formAnnual", "Annual", 11, 123);
        PatientForm newer = new PatientForm("formAnnual", "Annual", 12, 123);
        when(documentAttachmentManager.getEFormAttachments(loggedInInfo, 77, DocumentType.FORM, 123))
                .thenReturn(List.of("11", "12", "11"));
        when(formsManager.getEncounterFormsbyDemographicNumber(loggedInInfo, 123, true, true))
                .thenReturn(List.of(newer, older));
        assertThat(manager.getFormsAttachedToEForm(loggedInInfo, "77", "123")).containsExactly(older, newer, older);
    }

    @Test
    void shouldRefuseThePacket_whenTwoSourcesShareAnAttachedNumber() {
        when(documentAttachmentManager.getEFormAttachments(loggedInInfo, 77, DocumentType.FORM, 123)).thenReturn(List.of("11", "12"));
        when(formsManager.getEncounterFormsbyDemographicNumber(loggedInInfo, 123, true, true)).thenReturn(List.of(
                new PatientForm("formAnnual", "Annual", 11, 123),
                new PatientForm("formAnnual", "Annual", 12, 123),
                new PatientForm("annual", "Annual", 12, 123)));
        assertThatThrownBy(() -> manager.resolveFormsForPdf(loggedInInfo, "77", "123"))
                .isInstanceOf(PDFGenerationException.class).hasMessageContaining("ambiguous").hasMessageNotContaining("12");
        assertThatThrownBy(() -> manager.getFormsAttachedToEForm(loggedInInfo, "77", "123"))
                .isInstanceOf(IllegalStateException.class).hasCauseInstanceOf(PDFGenerationException.class)
                .hasMessageNotContaining("12");
    }

    @Test
    void shouldReportAPdfFailure_whenEncounterFormHistoryCannotBeRead() {
        when(documentAttachmentManager.getEFormAttachments(loggedInInfo, 77, DocumentType.FORM, 123)).thenReturn(List.of("11"));
        HistoryUnavailable failure = new HistoryUnavailable(HandlerProblem.of(HandlerState.STORAGE_UNAVAILABLE, null, null, "FAKE"));
        when(formsManager.getEncounterFormsbyDemographicNumber(loggedInInfo, 123, true, true)).thenThrow(failure);
        assertThatThrownBy(() -> manager.resolveFormsForPdf(loggedInInfo, "77", "123"))
                .isInstanceOf(PDFGenerationException.class).hasCause(failure).hasMessageNotContaining("FAKE");
    }

    @Test
    @DisplayName("should throw PDFGenerationException when browser renderer returns null path")
    void shouldThrowPdfGenerationException_whenBrowserRendererReturnsNullPath() throws Exception {
        when(eFormBrowserPdfService.renderSavedEformPdf(
                loggedInInfo, 77, (EFormRenderApproval) null)).thenReturn(null);

        assertThatThrownBy(() -> manager.createEformPDF(loggedInInfo, 77))
                .isInstanceOf(PDFGenerationException.class)
                .hasMessageContaining("browser rendering");
    }

    @Test
    void shouldAttributeFiledDocument_toAuthenticatedProvider() throws Exception {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_eform"),
                eq(SecurityInfoManager.UPDATE), eq("123"))).thenReturn(true);
        Path pdf = Path.of("/tmp/synthetic-eform.pdf");
        var document = new io.github.carlos_emr.carlos.documentManager.EDoc();
        document.setCreatorId("-1");
        when(documentManager.saveDocument(loggedInInfo, document)).thenAnswer(invocation -> {
            assertThat(document.getCreatorId()).isEqualTo("999998");
            return 42;
        });
        try (var converter = org.mockito.Mockito.mockStatic(
                io.github.carlos_emr.carlos.documentManager.ConvertToEdoc.class)) {
            converter.when(() -> io.github.carlos_emr.carlos.documentManager.ConvertToEdoc.from(
                    eFormDataDao.find(77), pdf)).thenReturn(document);
            manager.saveEFormWithAttachmentsAsEDoc(loggedInInfo, "77", "123", pdf);
            verify(documentManager).saveDocument(loggedInInfo, document);
            assertThat(document.getCreatorId()).isEqualTo("999998");
        }
    }

    @Test
    @DisplayName("should return the readable PDF path from the browser renderer")
    void shouldReturnReadablePdfPath_whenBrowserRendererSucceeds() throws Exception {
        // Filename must match the RenderedEformPdf guard prefix (the real renderer output name).
        Path pdfPath = Files.createTempFile("eform-browser-render-", ".pdf");
        try {
            Files.write(pdfPath, new byte[] {1, 2, 3, 4});
            when(eFormBrowserPdfService.renderSavedEformPdf(
                    loggedInInfo, 77, (EFormRenderApproval) null))
                .thenReturn(new EFormBrowserPdfService.RenderedEformPdf(pdfPath));

            Path actualPath = manager.createEformPDF(loggedInInfo, 77);

            assertThat(actualPath).isEqualTo(pdfPath);
            verify(eFormBrowserPdfService).renderSavedEformPdf(
                    loggedInInfo, 77, (EFormRenderApproval) null);
        } finally {
            Files.deleteIfExists(pdfPath);
        }
    }

    @Test
    @DisplayName("should throw PDFGenerationException when browser renderer returns an unreadable path")
    void shouldThrowPdfGenerationException_whenBrowserRendererReturnsUnreadablePath() throws Exception {
        // Create a unique temp path and delete it so the renderer result is guaranteed unreadable,
        // regardless of any files other processes may have left in the shared temp directory.
        // Filename must match the RenderedEformPdf guard prefix (the real renderer output name).
        Path pdfPath = Files.createTempFile("eform-browser-render-missing-", ".pdf");
        Files.deleteIfExists(pdfPath);
        when(eFormBrowserPdfService.renderSavedEformPdf(
                loggedInInfo, 77, (EFormRenderApproval) null))
                .thenReturn(new EFormBrowserPdfService.RenderedEformPdf(pdfPath));

        assertThatThrownBy(() -> manager.createEformPDF(loggedInInfo, 77))
                .isInstanceOf(PDFGenerationException.class)
                .hasMessageContaining("unreadable temporary file");

        verify(eFormBrowserPdfService).renderSavedEformPdf(
                loggedInInfo, 77, (EFormRenderApproval) null);
    }

    @Test
    @DisplayName("should require demographic-scoped eForm read privilege before browser rendering")
    void shouldRequireDemographicScopedEformReadPrivilege_beforeBrowserRendering() throws Exception {
        when(eFormBrowserPdfService.renderSavedEformPdf(
                loggedInInfo, 77, (EFormRenderApproval) null)).thenReturn(null);

        // This test's contract is the demographic-scoped privilege check below; the null-path →
        // exception-message contract is owned by shouldThrowPdfGenerationException_whenBrowserRendererReturnsNullPath,
        // so assert only the exception type here to avoid duplicating that message assertion.
        assertThatThrownBy(() -> manager.createEformPDF(loggedInInfo, 77))
                .isInstanceOf(PDFGenerationException.class);

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, "123");
        verify(securityInfoManager, never()).hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, null);
        verify(securityInfoManager, never()).hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.UPDATE, "123");
        verify(eFormBrowserPdfService).renderSavedEformPdf(
                loggedInInfo, 77, (EFormRenderApproval) null);
    }

    @Test
    @DisplayName("should preserve a retryable renderer failure's message and retryability structurally, not by matching its wording")
    void shouldPreserveRetryableRendererFailure_structurally() throws Exception {
        when(eFormBrowserPdfService.renderSavedEformPdf(
                loggedInInfo, 77, (EFormRenderApproval) null))
                .thenThrow(new PDFGenerationException(
                        "Browser rendering is at capacity; please retry shortly.", true));

        PDFGenerationException thrown = catchThrowableOfType(
                PDFGenerationException.class, () -> manager.createEformPDF(loggedInInfo, 77));

        assertThat(thrown).hasMessage("Browser rendering is at capacity; please retry shortly.");
        assertThat(thrown.isRetryable()).isTrue();
    }

    @Test
    @DisplayName("should mask a non-retryable renderer failure's message behind a stable diagnosis")
    void shouldMaskNonRetryableRendererFailure_behindStableDiagnosis() throws Exception {
        // A non-retryable renderer message can carry page-generated text, URLs, or paths, so it
        // must never reach the caller verbatim -- only the two known-transient messages do, and
        // only because they are marked retryable() structurally, not because of their wording.
        when(eFormBrowserPdfService.renderSavedEformPdf(
                loggedInInfo, 77, (EFormRenderApproval) null))
                .thenThrow(new PDFGenerationException("<script>page-generated text</script>"));

        PDFGenerationException thrown = catchThrowableOfType(
                PDFGenerationException.class, () -> manager.createEformPDF(loggedInInfo, 77));

        assertThat(thrown).hasMessage("EForm PDF generation failed during browser rendering.");
        assertThat(thrown.isRetryable()).isFalse();
    }

    @Test
    @DisplayName("should throw SecurityException before rendering when demographic-scoped eForm read is denied")
    void shouldThrowSecurityException_whenDemographicScopedEformReadDenied() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, "123")).thenReturn(false);

        assertThatThrownBy(() -> manager.createEformPDF(loggedInInfo, 77))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing required sec object (_eform)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, "123");
        verifyNoInteractions(eFormBrowserPdfService);
    }

    @org.junit.jupiter.api.Test
    void shouldRefuseSavingAnEform_whenRevisionBelongsToAnotherPatientOrTemplate() {
        var form = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.eform.data.EForm.class);
        when(form.getDemographicNo()).thenReturn("42");
        when(form.getFdid()).thenReturn("901");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.UPDATE, null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_eform", "w", "42")).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 42)).thenReturn(true);
        var prior = new io.github.carlos_emr.carlos.commn.model.EFormData();
        org.mockito.Mockito.lenient().when(form.getFid()).thenReturn("5");
        prior.setFormId(5);
        prior.setDemographicId(43);
        when(eFormDataDao.find(Integer.valueOf(901))).thenReturn(prior);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> manager.saveEformData(loggedInInfo, form))
                .isInstanceOf(SecurityException.class);
        prior.setDemographicId(42);
        prior.setFormId(6);
        assertThatThrownBy(() -> manager.saveEformData(loggedInInfo, form)).isInstanceOf(SecurityException.class);
        org.mockito.Mockito.verify(eFormDataDao, org.mockito.Mockito.never()).persist(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void shouldLeaveTheFormAndAttachmentsUntouched_whenRemovalIsDenied() {
        assertThatThrownBy(() -> manager.removeEFormData(loggedInInfo, 901, 42)).isInstanceOf(SecurityException.class);
        verify(eFormDataDao, never()).lockForAttachmentSync(901);
        verifyNoInteractions(documentAttachmentManager);
    }

    @org.junit.jupiter.api.Test
    void shouldRecheckTheOwnerUnderLock_beforeRemovingASentEform() {
        var stored = new io.github.carlos_emr.carlos.commn.model.EFormData();
        stored.setCurrent(true);
        stored.setDemographicId(43);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.DELETE, null)).thenReturn(true);
        when(eFormDataDao.lockForAttachmentSync(901)).thenReturn(stored);
        assertThatThrownBy(() -> manager.removeEFormData(loggedInInfo, 901, 42)).isInstanceOf(SecurityException.class);
        verify(eFormDataDao, never()).merge(stored);
        stored.setDemographicId(42);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.DELETE, "42")).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 42)).thenReturn(true);
        manager.removeEFormData(loggedInInfo, 901, 42);
        verify(eFormDataDao).merge(stored);
        org.assertj.core.api.Assertions.assertThat(stored.isCurrent()).isFalse();
    }


    @Test
    @DisplayName("keep text overflow distinct from an approvable omission or a capacity retry")
    void shouldPreserveOverflow_whenRenderingSavedForm() throws Exception {
        when(eFormBrowserPdfService.renderSavedEformPdf(loggedInInfo, 77, (EFormRenderApproval) null))
                .thenThrow(new EformTextOverflowException());

        PDFGenerationException failure = catchThrowableOfType(PDFGenerationException.class,
                () -> manager.createEformPDF(loggedInInfo, 77));

        assertThat(failure).isExactlyInstanceOf(EformTextOverflowException.class);
        assertThat(failure.isRetryable()).isFalse();
    }
}
