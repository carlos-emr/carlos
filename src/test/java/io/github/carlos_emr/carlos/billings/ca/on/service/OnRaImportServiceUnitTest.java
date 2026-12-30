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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.DocumentBean;
import io.github.carlos_emr.carlos.billings.ca.on.MohFileStore;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;

import java.io.File;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link OnRaImportService}. Pins the four contract branches:
 * <ol>
 *   <li>no DocumentBean → no-op success</li>
 *   <li>blank filename → no-op success</li>
 *   <li>{@link PathValidationUtils#validatePath} throws → false (blocked)</li>
 *   <li>{@code importRAFile} throws → false</li>
 * </ol>
 *
 * <p>The path-traversal guard at line 82 of {@code OnRaImportService} is the
 * load-bearing security check for OHIP RA file imports; if a refactor swaps
 * the order or drops the guard, these tests fail.</p>
 *
 * @since 2026-04-30
 */
@DisplayName("OnRaImportService")
@Tag("unit")
@Tag("billing")
class OnRaImportServiceUnitTest {

    @TempDir
    private Path tempDir;

    private BillingOnRaService mockRaService;
    private OnRaImportService service;
    private MockHttpServletRequest request;
    private String previousDocumentDir;

    @BeforeEach
    void setUp() {
        previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", tempDir.toString());
        mockRaService = mock(BillingOnRaService.class);
        service = new OnRaImportService(mockRaService);
        request = new MockHttpServletRequest();
    }

    @AfterEach
    void tearDown() {
        if (previousDocumentDir == null) {
            CarlosProperties.getInstance().remove("DOCUMENT_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", previousDocumentDir);
        }
    }

    @Test
    void shouldReturnTrue_whenNoDocumentBeanAttribute() throws Exception {
        // No `documentBean` request attribute → no-op success.
        assertThat(service.importDocumentBeanFile(request)).isTrue();
        assertThat(service.importDocumentBeanFileOutcome(request))
                .isEqualTo(OnRaImportService.ImportOutcome.NOT_REQUESTED);
        verify(mockRaService, never()).importRAFile(anyString());
    }

    @Test
    void shouldReturnTrue_whenDocumentBeanFilenameIsNull() throws Exception {
        DocumentBean db = mock(DocumentBean.class);
        when(db.getFilename()).thenReturn(null);
        request.setAttribute("documentBean", db);

        assertThat(service.importDocumentBeanFile(request)).isTrue();
        assertThat(service.importDocumentBeanFileOutcome(request))
                .isEqualTo(OnRaImportService.ImportOutcome.EMPTY_FILENAME);
        verify(mockRaService, never()).importRAFile(anyString());
    }

    @Test
    void shouldReturnTrue_whenDocumentBeanFilenameIsEmpty() throws Exception {
        DocumentBean db = mock(DocumentBean.class);
        when(db.getFilename()).thenReturn("");
        request.setAttribute("documentBean", db);

        assertThat(service.importDocumentBeanFile(request)).isTrue();
        assertThat(service.importDocumentBeanFileOutcome(request))
                .isEqualTo(OnRaImportService.ImportOutcome.EMPTY_FILENAME);
        verify(mockRaService, never()).importRAFile(anyString());
    }

    @Test
    void shouldReturnImported_whenValidatedFileImportsSuccessfully() throws Exception {
        DocumentBean db = mock(DocumentBean.class);
        when(db.getFilename()).thenReturn("ra-file.txt");
        request.setAttribute("documentBean", db);

        try (MockedStatic<PathValidationUtils> pathMock = mockStatic(PathValidationUtils.class)) {
            File validated = tempDir.resolve("ra-file.txt").toFile();
            pathMock.when(() -> PathValidationUtils.validatePath(anyString(), any(File.class)))
                    .thenReturn(validated);

            assertThat(service.importDocumentBeanFileOutcome(request))
                    .isEqualTo(OnRaImportService.ImportOutcome.IMPORTED);
            verify(mockRaService).importRAFile(validated.getPath());
        }
    }

    @Test
    void shouldReturnDocumentDirMissing_whenDocumentDirIsBlank() throws Exception {
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", " ");
        DocumentBean db = mock(DocumentBean.class);
        when(db.getFilename()).thenReturn("ra-file.txt");
        request.setAttribute("documentBean", db);

        assertThat(service.importDocumentBeanFileOutcome(request))
                .isEqualTo(OnRaImportService.ImportOutcome.DOCUMENT_DIR_MISSING);
        verify(mockRaService, never()).importRAFile(anyString());
    }

    @Test
    void shouldReturnFalse_whenPathValidationBlocksTraversalAttempt() throws Exception {
        // The path-traversal guard MUST run before importRAFile is called.
        // PathValidationUtils.validatePath throws SecurityException on
        // attempts that escape the DOCUMENT_DIR root; the import must
        // surface false to the caller and not invoke the RA service.
        DocumentBean db = mock(DocumentBean.class);
        when(db.getFilename()).thenReturn("../../etc/passwd");
        request.setAttribute("documentBean", db);

        try (MockedStatic<PathValidationUtils> pathMock = mockStatic(PathValidationUtils.class)) {
            pathMock.when(() -> PathValidationUtils.validatePath(anyString(), any(File.class)))
                    .thenThrow(new SecurityException("path traversal"));

            assertThat(service.importDocumentBeanFile(request)).isFalse();
            assertThat(service.importDocumentBeanFileOutcome(request))
                    .isEqualTo(OnRaImportService.ImportOutcome.BLOCKED_PATH);
            verify(mockRaService, never()).importRAFile(anyString());
        }
    }

    @Test
    void shouldReturnFalse_whenImportRAFileThrows() throws Exception {
        DocumentBean db = mock(DocumentBean.class);
        when(db.getFilename()).thenReturn("ra-file.txt");
        request.setAttribute("documentBean", db);

        try (MockedStatic<PathValidationUtils> pathMock = mockStatic(PathValidationUtils.class)) {
            pathMock.when(() -> PathValidationUtils.validatePath(anyString(), any(File.class)))
                    .thenReturn(new File("/tmp/ra-file.txt"));
            when(mockRaService.importRAFile(anyString()))
                    .thenThrow(new RuntimeException("DAO crash mid-import"));

            OnRaImportService.ImportOutcome outcome = service.importDocumentBeanFileOutcome(request);
            assertThat(outcome).isEqualTo(OnRaImportService.ImportOutcome.IMPORT_FAILED);
            assertThat(outcome.ok()).isFalse();
            verify(mockRaService).importRAFile(anyString());
        }
    }

    @Test
    void shouldReturnSeparateVisibleOutcomes_whenAnImportCannotHoldItsLock() throws Exception {
        DocumentBean db = mock(DocumentBean.class);
        when(db.getFilename()).thenReturn("PA0001.001-2");
        request.setAttribute("documentBean", db);

        try (MockedStatic<PathValidationUtils> pathMock = mockStatic(PathValidationUtils.class)) {
            pathMock.when(() -> PathValidationUtils.validatePath(anyString(), any(File.class)))
                    .thenReturn(new File("/tmp/PA0001.001-2"));
            when(mockRaService.importRAFile(anyString()))
                    .thenThrow(RaImportLockException.busy())
                    .thenThrow(RaImportLockException.unavailable("Lost the held lock before commit."));

            OnRaImportService.ImportOutcome busy = service.importDocumentBeanFileOutcome(request);
            assertThat(busy).isEqualTo(OnRaImportService.ImportOutcome.IMPORT_BUSY);
            assertThat(busy.ok()).isFalse();
            OnRaImportService.ImportOutcome lost = service.importDocumentBeanFileOutcome(request);
            assertThat(lost).isEqualTo(OnRaImportService.ImportOutcome.IMPORT_LOCK_UNAVAILABLE);
            assertThat(lost.ok()).isFalse();
            assertThat(request.getAttribute("raAlreadyImported")).isNull();
        }
    }

    @Test
    void shouldReportAlreadyImported_whenTheServiceRefusesADuplicate() throws Exception {
        DocumentBean db = mock(DocumentBean.class);
        when(db.getFilename()).thenReturn("PA0001.001-2");
        request.setAttribute("documentBean", db);

        try (MockedStatic<PathValidationUtils> pathMock = mockStatic(PathValidationUtils.class)) {
            pathMock.when(() -> PathValidationUtils.validatePath(anyString(), any(File.class)))
                    .thenReturn(new File("/tmp/PA0001.001-2"));
            when(mockRaService.importRAFile(anyString()))
                    .thenThrow(new RaAlreadyImportedException("PA0001.001", "20261115", "123.45"));

            OnRaImportService.ImportOutcome outcome = service.importDocumentBeanFileOutcome(request);

            assertThat(outcome).isEqualTo(OnRaImportService.ImportOutcome.ALREADY_IMPORTED);
            assertThat(outcome.ok()).isTrue();
            assertThat(request.getAttribute("raAlreadyImported")).isEqualTo(Boolean.TRUE);
            assertThat(request.getAttribute("raAlreadyImportedFile")).isEqualTo("PA0001.001");
            assertThat(request.getAttribute("raAlreadyImportedPaymentDate")).isEqualTo("20261115");
            assertThat(request.getAttribute("raAlreadyImportedTotal")).isEqualTo("123.45");
            assertThat(request.getAttribute("raPossiblyAlreadyImported")).isNull();
        }
    }

    @Test
    void shouldRequestVerification_whenTheServiceRefusesAPossibleLegacyDuplicate() throws Exception {
        DocumentBean db = mock(DocumentBean.class);
        when(db.getFilename()).thenReturn("PA0001.001-2");
        request.setAttribute("documentBean", db);

        MohFileStore.RaUpload upload = mock(MohFileStore.RaUpload.class);
        request.setAttribute(MohFileStore.RaUpload.class.getName(), upload);
        try (MockedStatic<PathValidationUtils> pathMock = mockStatic(PathValidationUtils.class)) {
            pathMock.when(() -> PathValidationUtils.validatePath(anyString(), any(File.class)))
                    .thenReturn(new File("/tmp/PA0001.001-2"));
            when(mockRaService.importRAFile(anyString()))
                    .thenThrow(new RaAlreadyImportedException("PA0001.001", "20261115", "123.45", false));

            OnRaImportService.ImportOutcome outcome = service.importDocumentBeanFileOutcome(request);

            assertThat(outcome).isEqualTo(OnRaImportService.ImportOutcome.POSSIBLE_DUPLICATE);
            verifyNoInteractions(upload);
            assertThat(outcome.ok()).isTrue();
            assertThat(request.getAttribute("raAlreadyImported")).isEqualTo(Boolean.TRUE);
            assertThat(request.getAttribute("raPossiblyAlreadyImported")).isEqualTo(Boolean.TRUE);
            assertThat(request.getAttribute("raAlreadyImportedFile")).isEqualTo("PA0001.001");
        }
    }

    @Test
    void shouldLogBothFileNames_whenTheServiceRefusesADuplicate() throws Exception {
        DocumentBean db = mock(DocumentBean.class);
        when(db.getFilename()).thenReturn("PA0001.001-2");
        request.setAttribute("documentBean", db);

        try (MockedStatic<PathValidationUtils> pathMock = mockStatic(PathValidationUtils.class);
             LogCapture logs = LogCapture.forLogger(OnRaImportService.class)) {
            pathMock.when(() -> PathValidationUtils.validatePath(anyString(), any(File.class)))
                    .thenReturn(new File("/tmp/PA0001.001-2"));
            when(mockRaService.importRAFile(anyString()))
                    .thenThrow(new RaAlreadyImportedException("PA0001.001", "20261115", "123.45"));

            service.importDocumentBeanFileOutcome(request);

            assertThat(logs.messages()).contains(
                    "RA file PA0001.001-2 was not imported: the same remittance advice was already imported from PA0001.001");
        }
    }
}
