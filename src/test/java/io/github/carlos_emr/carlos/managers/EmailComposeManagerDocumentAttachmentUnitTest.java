/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.managers;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EmailAttachment;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.documentManager.PdfPreviewCapabilityService;
import io.github.carlos_emr.carlos.email.core.EmailAttachmentSettings;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * A PDF document renders in place (its stored file), but the compose window's attachment preview
 * serves only CARLOS application temp files. An emailed PDF document is therefore copied into the
 * application temp tree, and the stored file is never handed on.
 *
 * @since 2026-10-14
 */
@ExtendWith(MockitoExtension.class)
@Tag("unit")
@Tag("email")
@DisplayName("EmailComposeManager document attachments")
class EmailComposeManagerDocumentAttachmentUnitTest {

    /** The email's patient; the document below belongs to it. */
    private static final int PATIENT = 7101;

    @Mock
    private SecurityInfoManager securityInfoManager;
    @Mock
    private AttachmentOwnershipService attachmentOwnershipService;

    @Mock
    private DocumentAttachmentManager documentAttachmentManager;
    @Mock
    private FormsManager formsManager;
    @Mock
    private PdfPreviewCapabilityService previews;

    /** The real file manager, so the copy really lands where the preview check looks. */
    @Spy
    private NioFileManager nioFileManager = new NioFileManagerImpl();

    private EmailComposeManager emailComposeManager;

    @TempDir
    Path documentDir;

    private Path created;

    /** Files a test rendered into the application temp tree; removed after each test if still there. */
    private final List<Path> rendered = new ArrayList<>();

    /** The manager takes SecurityInfoManager through its constructor; the collaborators used here are fields. */
    @BeforeEach
    void createManager() {
        emailComposeManager = new EmailComposeManager(securityInfoManager);
        ReflectionTestUtils.setField(emailComposeManager, "documentAttachmentManager", documentAttachmentManager);
        ReflectionTestUtils.setField(emailComposeManager, "nioFileManager", nioFileManager);
        ReflectionTestUtils.setField(emailComposeManager, "attachmentOwnershipService", attachmentOwnershipService);
        ReflectionTestUtils.setField(emailComposeManager, "formsManager", formsManager);
        ReflectionTestUtils.setField(emailComposeManager, "pdfPreviewCapabilityService", previews);
    }

    @AfterEach
    void removeCreatedTempFile() throws Exception {
        if (created != null) {
            Files.deleteIfExists(created);
            Files.deleteIfExists(created.getParent());
        }
        for (Path file : rendered) {
            Files.deleteIfExists(file);
            Files.deleteIfExists(file.getParent());
        }
    }

    @Test
    @DisplayName("should attach an application temp copy of a PDF document that renders in place, leaving the stored file alone")
    void shouldAttachApplicationTempCopy_whenPdfDocumentRendersInPlace() throws Exception {
        Path stored = Files.write(documentDir.resolve("FAKE-stored-letter.pdf"),
                "%PDF-1.4 FAKE stored letter".getBytes(StandardCharsets.US_ASCII));
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), anyString(), nullable(String.class))).thenReturn(true);
        when(documentAttachmentManager.renderDocument(any(), eq(DocumentType.DOC), eq(9401))).thenReturn(stored);
        when(attachmentOwnershipService.allBelongToDemographic(DocumentType.DOC, PATIENT, List.of(9401))).thenReturn(true);

        List<EmailAttachment> attachments = emailComposeManager.prepareEDocAttachments(null, new String[]{"9401"}, PATIENT);

        assertThat(attachments).hasSize(1);
        created = Path.of(attachments.get(0).getFilePath());
        assertThat(PathValidationUtils.isInApplicationTempDirectory(created.toFile()))
                .as("the attachment preview serves only application temp files").isTrue();
        assertThat(created).isNotEqualTo(stored).hasSameBinaryContentAs(stored);
        assertThat(stored).as("the stored document is untouched").exists()
                .hasBinaryContent("%PDF-1.4 FAKE stored letter".getBytes(StandardCharsets.US_ASCII));
    }

    @Test
    @DisplayName("should fail the attachment without naming the file when the copy cannot be made")
    void shouldFailWithoutFileName_whenCopyCannotBeMade() throws Exception {
        Path stored = Files.write(documentDir.resolve("FAKE-stored-letter.pdf"),
                "%PDF-1.4 FAKE stored letter".getBytes(StandardCharsets.US_ASCII));
        doThrow(new IOException("FAKE no space left for " + stored)).when(nioFileManager).createTempFileFrom(any(), any());

        assertThatThrownBy(() -> emailComposeManager.applicationTempFile(stored))
                .isInstanceOf(PDFGenerationException.class)
                .hasMessageNotContaining("FAKE")
                .hasCauseInstanceOf(IOException.class);
        assertThat(stored).exists();
    }

    @Test
    @DisplayName("should use a rendered application temp file as it is, without another copy")
    void shouldKeepRenderedFile_whenAlreadyInApplicationTemp() throws Exception {
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        pdf.writeBytes("%PDF-1.4 FAKE rendered scan".getBytes(StandardCharsets.US_ASCII));
        created = new NioFileManagerImpl().saveTempFile("FAKE-rendered-scan", pdf, "pdf");

        assertThat(emailComposeManager.applicationTempFile(created)).isEqualTo(created);
        verify(nioFileManager, never()).createTempFileFrom(any(), any());
    }

    @Test
    @DisplayName("should delete the files prepared for a compose window that then failed")
    void shouldDeletePreparedFiles_whenComposeFails() throws Exception {
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        pdf.writeBytes("%PDF-1.4 FAKE prepared eForm".getBytes(StandardCharsets.US_ASCII));
        created = new NioFileManagerImpl().saveTempFile("FAKE-prepared-eform", pdf, "pdf");

        emailComposeManager.discardPreparedAttachments(List.of(
                new EmailAttachment("attachment_001.pdf", created.toString(), DocumentType.EFORM, 1, pdf.size())));

        assertThat(created).doesNotExist();
    }

    @Test
    @DisplayName("should leave a file outside the application temp tree alone, such as a stored document")
    void shouldLeaveStoredFile_whenComposeFails() throws Exception {
        Path stored = Files.write(documentDir.resolve("FAKE-stored-letter.pdf"),
                "%PDF-1.4 FAKE stored letter".getBytes(StandardCharsets.US_ASCII));

        emailComposeManager.discardPreparedAttachments(List.of(
                new EmailAttachment("attachment_001.pdf", stored.toString(), DocumentType.DOC, 9401),
                new EmailAttachment("attachment_002.pdf", null, DocumentType.DOC, 9402)));

        assertThat(stored).exists();
        verify(nioFileManager, never()).deleteTempFile(anyString());
    }

    @Test
    @DisplayName("should skip unusable paths and stored documents while still deleting later prepared files")
    void shouldContinueCleanup_whenEarlierAttachmentsCannotBeDiscarded() throws Exception {
        Path stored = Files.write(documentDir.resolve("FAKE-stored-letter.pdf"),
                "%PDF-1.4 FAKE stored letter".getBytes(StandardCharsets.US_ASCII));
        Path prepared = renderedTempFile("FAKE-prepared-eform");

        emailComposeManager.discardPreparedAttachments(java.util.Arrays.asList(
                null,
                new EmailAttachment("attachment_001.pdf", null, DocumentType.DOC, 9401),
                new EmailAttachment("attachment_002.pdf", "  ", DocumentType.DOC, 9402),
                new EmailAttachment("attachment_003.pdf", stored.toString(), DocumentType.DOC, 9403),
                new EmailAttachment("attachment_004.pdf", prepared.toString(), DocumentType.EFORM, 9404)));

        assertThat(stored).exists();
        assertThat(prepared).doesNotExist();
        verify(nioFileManager).deleteTempFile(prepared.toFile().getCanonicalPath());
        verify(nioFileManager, never()).deleteTempFile(stored.toString());
    }

    @Test
    @DisplayName("should delete the checked canonical file, not the attachment's path as it was stored")
    void shouldDeleteCanonicalFile_whenStoredPathIsNotCanonical() throws Exception {
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        pdf.writeBytes("%PDF-1.4 FAKE prepared form".getBytes(StandardCharsets.US_ASCII));
        created = new NioFileManagerImpl().saveTempFile("FAKE-prepared-form", pdf, "pdf");
        // The same file, reached through an extra "." directory.
        String roundabout = created.getParent().resolve(".").resolve(created.getFileName()).toString();

        emailComposeManager.discardPreparedAttachments(List.of(
                new EmailAttachment("attachment_001.pdf", roundabout, DocumentType.FORM, 1, pdf.size())));

        verify(nioFileManager).deleteTempFile(created.toFile().getCanonicalPath());
        assertThat(created).doesNotExist();
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = DocumentType.class, names = {"EFORM", "DOC", "LAB", "HRM", "FORM"})
    @DisplayName("should delete the files of a type already rendered when a later one of that type fails to render")
    void shouldDeleteEarlierFilesOfType_whenLaterRenderFails(DocumentType type) throws Exception {
        Path first = renderedTempFile("FAKE-first-" + type);
        Path second = renderedTempFile("FAKE-second-" + type);
        PDFGenerationException failure = new PDFGenerationException("FAKE render failed");
        when(securityInfoManager.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        MockHttpServletRequest request = new MockHttpServletRequest();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
        MockHttpServletResponse response = new MockHttpServletResponse();
        if (type == DocumentType.FORM) {
            when(formsManager.renderForm(request, response, 9501, PATIENT)).thenReturn(first);
            when(formsManager.renderForm(request, response, 9502, PATIENT)).thenReturn(second);
            when(formsManager.renderForm(request, response, 9503, PATIENT)).thenThrow(failure);
        } else {
            when(attachmentOwnershipService.allBelongToDemographic(type, PATIENT, List.of(9501, 9502, 9503))).thenReturn(true);
            when(documentAttachmentManager.renderDocument(any(), eq(type), eq(9501))).thenReturn(first);
            when(documentAttachmentManager.renderDocument(any(), eq(type), eq(9502))).thenReturn(second);
            when(documentAttachmentManager.renderDocument(any(), eq(type), eq(9503))).thenThrow(failure);
        }

        // HRM attachments exist only in Ontario billing regions.
        try (MockedStatic<CarlosProperties> _ = type == DocumentType.HRM ? ontario() : null) {
            assertThatThrownBy(() -> prepare(type, new String[]{"9501", "9502", "9503"}, request, response))
                    .isSameAs(failure);
        }

        assertThat(first).as("rendered before the failure, never handed to the window").doesNotExist();
        assertThat(second).as("rendered before the failure, never handed to the window").doesNotExist();
    }

    @Test
    @DisplayName("should delete the files already rendered when a later render throws an unchecked exception")
    void shouldDeleteEarlierFiles_whenLaterRenderThrowsUnchecked() throws Exception {
        Path first = renderedTempFile("FAKE-first-eform");
        IllegalStateException failure = new IllegalStateException("FAKE renderer crashed");
        when(securityInfoManager.hasPrivilege(any(), eq("_eform"), anyString(), nullable(String.class))).thenReturn(true);
        when(attachmentOwnershipService.allBelongToDemographic(DocumentType.EFORM, PATIENT, List.of(9601, 9602))).thenReturn(true);
        when(documentAttachmentManager.renderDocument(any(), eq(DocumentType.EFORM), eq(9601))).thenReturn(first);
        when(documentAttachmentManager.renderDocument(any(), eq(DocumentType.EFORM), eq(9602))).thenThrow(failure);

        assertThatThrownBy(() -> emailComposeManager.prepareEFormAttachments(null, null, new String[]{"9601", "9602"}, PATIENT))
                .isSameAs(failure);

        assertThat(first).doesNotExist();
    }

    /** An eForm that asks for itself, document 9702 and encounter form 9703 to be attached. */
    private static EmailAttachmentSettings eFormWithItsAttachments(boolean attachItself) {
        return new EmailAttachmentSettings("9701", String.valueOf(PATIENT), null, new String[]{"9702"}, null, null,
                new String[]{"9703"}, attachItself, false, false, false, false, false, null, null, null, null, null,
                null, null);
    }

    private static MockHttpServletRequest requestOfAUser() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
        return request;
    }

    @Test
    @DisplayName("should make every chosen file ready for the window, under a name that says nothing about the patient")
    void shouldMakeEveryChosenFileReady_forTheWindow() throws Exception {
        MockHttpServletRequest request = requestOfAUser();
        MockHttpServletResponse response = new MockHttpServletResponse();
        Path eForm = renderedTempFile("FAKE-Smith-letter");
        Path document = renderedTempFile("FAKE-Smith-scan");
        Path form = renderedTempFile("FAKE-Smith-form");
        when(securityInfoManager.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        when(attachmentOwnershipService.allBelongToDemographic(any(DocumentType.class), eq(PATIENT), any())).thenReturn(true);
        when(documentAttachmentManager.renderDocument(any(), eq(DocumentType.EFORM), eq(9701))).thenReturn(eForm);
        when(documentAttachmentManager.renderDocument(any(), eq(DocumentType.DOC), eq(9702))).thenReturn(document);
        when(formsManager.renderForm(request, response, 9703, PATIENT)).thenReturn(form);
        when(previews.issue(eq(request), any(), any())).thenAnswer(call -> "token of " + call.getArgument(2));

        List<EmailAttachment> files = emailComposeManager.prepareAttachments(request, response,
                eFormWithItsAttachments(true), PATIENT);

        assertThat(files).extracting(EmailAttachment::getDocumentType, EmailAttachment::getDocumentId,
                EmailAttachment::getFileName, EmailAttachment::getFilePath, EmailAttachment::getPreviewToken)
                .containsExactly(
                        tuple(DocumentType.EFORM, 9701, "attachment_001.pdf", eForm.toString(), "token of " + eForm),
                        tuple(DocumentType.DOC, 9702, "attachment_002.pdf", document.toString(), "token of " + document),
                        tuple(DocumentType.FORM, 9703, "attachment_003.pdf", form.toString(), "token of " + form));
    }

    @Test
    @DisplayName("should delete the files made so far when the user may not read a later kind of record")
    void shouldDeleteTheFilesMadeSoFar_whenALaterRightIsMissing() throws Exception {
        MockHttpServletRequest request = requestOfAUser();
        Path eForm = renderedTempFile("FAKE-letter");
        when(securityInfoManager.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), anyString(), nullable(String.class))).thenReturn(false);
        when(attachmentOwnershipService.allBelongToDemographic(any(DocumentType.class), eq(PATIENT), any())).thenReturn(true);
        when(documentAttachmentManager.renderDocument(any(), eq(DocumentType.EFORM), eq(9701))).thenReturn(eForm);

        assertThatThrownBy(() -> emailComposeManager.prepareAttachments(request, new MockHttpServletResponse(),
                eFormWithItsAttachments(true), PATIENT)).isInstanceOf(SecurityException.class).hasMessageContaining("_edoc");

        assertThat(eForm).doesNotExist();
    }

    @Test
    @DisplayName("should leave the eForm itself out when it asks for that")
    void shouldLeaveTheEFormOut_whenItAsksForThat() throws Exception {
        MockHttpServletRequest request = requestOfAUser();
        MockHttpServletResponse response = new MockHttpServletResponse();
        Path document = renderedTempFile("FAKE-scan");
        Path form = renderedTempFile("FAKE-form");
        when(securityInfoManager.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        when(attachmentOwnershipService.allBelongToDemographic(any(DocumentType.class), eq(PATIENT), any())).thenReturn(true);
        when(documentAttachmentManager.renderDocument(any(), eq(DocumentType.DOC), eq(9702))).thenReturn(document);
        when(formsManager.renderForm(request, response, 9703, PATIENT)).thenReturn(form);

        assertThat(emailComposeManager.prepareAttachments(request, response, eFormWithItsAttachments(false), PATIENT))
                .extracting(EmailAttachment::getDocumentType).containsExactly(DocumentType.DOC, DocumentType.FORM);
    }

    @Test
    @DisplayName("should make new files for the copy of an earlier email, and leave the record of that email alone")
    void shouldMakeNewFiles_forTheCopyOfAnEarlierEmail() throws Exception {
        MockHttpServletRequest request = requestOfAUser();
        MockHttpServletResponse response = new MockHttpServletResponse();
        Path stored = Files.write(documentDir.resolve("FAKE-stored-letter.pdf"),
                "%PDF-1.4 FAKE stored letter".getBytes(StandardCharsets.US_ASCII));
        Path form = renderedTempFile("FAKE-form");
        when(documentAttachmentManager.renderDocument(any(), eq(DocumentType.DOC), eq(9702))).thenReturn(stored);
        when(formsManager.renderForm(request, response, 9703, PATIENT)).thenReturn(form);
        when(previews.issue(eq(request), any(), any())).thenReturn("token");
        EmailAttachment sentDocument = new EmailAttachment("attachment_001.pdf", null, DocumentType.DOC, 9702);
        EmailLog earlier = new EmailLog();
        earlier.setDemographic(new Demographic(PATIENT));
        earlier.setEmailAttachments(List.of(sentDocument,
                new EmailAttachment("attachment_002.pdf", null, DocumentType.FORM, 9703)));

        List<EmailAttachment> files = emailComposeManager.prepareAttachmentsAgain(request, response, earlier,
                earlier.getEmailAttachments());

        created = Path.of(files.get(0).getFilePath());
        assertThat(PathValidationUtils.isInApplicationTempDirectory(created.toFile())).isTrue();
        assertThat(created).hasSameBinaryContentAs(stored);
        assertThat(files).extracting(EmailAttachment::getFileName, EmailAttachment::getDocumentId,
                EmailAttachment::getPreviewToken).containsExactly(
                        tuple("attachment_001.pdf", 9702, "token"), tuple("attachment_002.pdf", 9703, "token"));
        assertThat(files.get(1).getFilePath()).isEqualTo(form.toString());
        assertThat(sentDocument.getFilePath()).isNull();
    }

    /** A PDF the renderer would have written: a fresh file in its own application temp folder. */
    private Path renderedTempFile(String name) throws IOException {
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        pdf.writeBytes(("%PDF-1.4 " + name).getBytes(StandardCharsets.US_ASCII));
        Path file = new NioFileManagerImpl().saveTempFile(name, pdf, "pdf");
        rendered.add(file);
        return file;
    }

    private static MockedStatic<CarlosProperties> ontario() {
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.isOntarioBillingRegion()).thenReturn(true);
        MockedStatic<CarlosProperties> config = mockStatic(CarlosProperties.class);
        config.when(CarlosProperties::getInstance).thenReturn(properties);
        return config;
    }

    private void prepare(DocumentType type, String[] ids, HttpServletRequest request, HttpServletResponse response)
            throws PDFGenerationException {
        switch (type) {
            case EFORM -> emailComposeManager.prepareEFormAttachments(null, null, ids, PATIENT);
            case DOC -> emailComposeManager.prepareEDocAttachments(null, ids, PATIENT);
            case LAB -> emailComposeManager.prepareLabAttachments(null, ids, PATIENT);
            case HRM -> emailComposeManager.prepareHRMAttachments(null, ids, PATIENT);
            case FORM -> emailComposeManager.prepareFormAttachments(request, response, ids, PATIENT);
            default -> throw new IllegalArgumentException(type.name());
        }
    }
}
