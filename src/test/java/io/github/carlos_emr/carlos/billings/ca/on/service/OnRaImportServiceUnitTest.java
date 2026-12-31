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
import io.github.carlos_emr.carlos.billings.ca.on.MohFileStore;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.mockito.MockedStatic;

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
 * Unit tests for {@link OnRaImportService}. Pins these branches:
 * <ol>
 *   <li>blank filename → no-op success</li>
 *   <li>{@link PathValidationUtils#validatePath} throws → false (blocked)</li>
 *   <li>{@code importRAFile} throws → false</li>
 * </ol>
 *
 * <p>The path-traversal guard of {@code importFile} is the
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
    private final MohFileStore.RaUpload upload = mock(MohFileStore.RaUpload.class);
    private String previousDocumentDir;

    @BeforeEach
    void setUp() {
        previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", tempDir.toString());
        mockRaService = mock(BillingOnRaService.class);
        service = new OnRaImportService(mockRaService);
    }

    @AfterEach
    void tearDown() {
        if (previousDocumentDir == null) {
            CarlosProperties.getInstance().remove("DOCUMENT_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", previousDocumentDir);
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldImportNothing_withoutAFileName(String filename) throws Exception {
        OnRaImportService.Result result = service.importFile(filename, upload);

        assertThat(result.outcome()).isEqualTo(OnRaImportService.ImportOutcome.EMPTY_FILENAME);
        assertThat(result.outcome().ok()).isTrue();
        verify(mockRaService, never()).importRAFile(anyString());
    }

    @Test
    void shouldReturnImported_whenValidatedFileImportsSuccessfully() throws Exception {
        String filename = "ra-file.txt";
        try (MockedStatic<PathValidationUtils> pathMock = mockStatic(PathValidationUtils.class)) {
            File validated = tempDir.resolve("ra-file.txt").toFile();
            pathMock.when(() -> PathValidationUtils.validatePath(anyString(), any(File.class)))
                    .thenReturn(validated);

            assertThat(service.importFile(filename, upload).outcome())
                    .isEqualTo(OnRaImportService.ImportOutcome.IMPORTED);
            verify(mockRaService).importRAFile(validated.getPath());
        }
    }

    @Test
    void shouldReturnDocumentDirMissing_whenDocumentDirIsBlank() throws Exception {
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", " ");
        String filename = "ra-file.txt";
        assertThat(service.importFile(filename, upload).outcome())
                .isEqualTo(OnRaImportService.ImportOutcome.DOCUMENT_DIR_MISSING);
        verify(mockRaService, never()).importRAFile(anyString());
    }

    @Test
    void shouldReturnFalse_whenPathValidationBlocksTraversalAttempt() throws Exception {
        // The path-traversal guard MUST run before importRAFile is called.
        // PathValidationUtils.validatePath throws SecurityException on
        // attempts that escape the DOCUMENT_DIR root; the import must
        // surface false to the caller and not invoke the RA service.
        String filename = "../../etc/passwd";
        try (MockedStatic<PathValidationUtils> pathMock = mockStatic(PathValidationUtils.class)) {
            pathMock.when(() -> PathValidationUtils.validatePath(anyString(), any(File.class)))
                    .thenThrow(new SecurityException("path traversal"));

            assertThat(service.importFile(filename, upload).outcome())
                    .isEqualTo(OnRaImportService.ImportOutcome.BLOCKED_PATH);
            verify(mockRaService, never()).importRAFile(anyString());
        }
    }

    @Test
    void shouldReturnFalse_whenImportRAFileThrows() throws Exception {
        String filename = "ra-file.txt";
        try (MockedStatic<PathValidationUtils> pathMock = mockStatic(PathValidationUtils.class)) {
            pathMock.when(() -> PathValidationUtils.validatePath(anyString(), any(File.class)))
                    .thenReturn(new File("/tmp/ra-file.txt"));
            when(mockRaService.importRAFile(anyString()))
                    .thenThrow(new RuntimeException("DAO crash mid-import"));

            OnRaImportService.ImportOutcome outcome = service.importFile(filename, upload).outcome();
            assertThat(outcome).isEqualTo(OnRaImportService.ImportOutcome.IMPORT_FAILED);
            assertThat(outcome.ok()).isFalse();
            verify(mockRaService).importRAFile(anyString());
        }
    }

    @Test
    void shouldReturnSeparateVisibleOutcomes_whenAnImportCannotHoldItsLock() throws Exception {
        String filename = "PA0001.001-2";
        try (MockedStatic<PathValidationUtils> pathMock = mockStatic(PathValidationUtils.class)) {
            pathMock.when(() -> PathValidationUtils.validatePath(anyString(), any(File.class)))
                    .thenReturn(new File("/tmp/PA0001.001-2"));
            when(mockRaService.importRAFile(anyString()))
                    .thenThrow(RaImportLockException.busy())
                    .thenThrow(RaImportLockException.unavailable("Lost the held lock before commit."));

            OnRaImportService.ImportOutcome busy = service.importFile(filename, upload).outcome();
            assertThat(busy).isEqualTo(OnRaImportService.ImportOutcome.IMPORT_BUSY);
            assertThat(busy.ok()).isFalse();
            OnRaImportService.ImportOutcome lost = service.importFile(filename, upload).outcome();
            assertThat(lost).isEqualTo(OnRaImportService.ImportOutcome.IMPORT_LOCK_UNAVAILABLE);
            assertThat(lost.ok()).isFalse();
        }
    }

    @Test
    void shouldReportAlreadyImported_whenTheServiceRefusesADuplicate() throws Exception {
        String filename = "PA0001.001-2";
        try (MockedStatic<PathValidationUtils> pathMock = mockStatic(PathValidationUtils.class)) {
            pathMock.when(() -> PathValidationUtils.validatePath(anyString(), any(File.class)))
                    .thenReturn(new File("/tmp/PA0001.001-2"));
            when(mockRaService.importRAFile(anyString()))
                    .thenThrow(new RaAlreadyImportedException("PA0001.001", "20261115", "123.45"));

            OnRaImportService.Result result = service.importFile(filename, upload);

            assertThat(result).isEqualTo(new OnRaImportService.Result(OnRaImportService.ImportOutcome.ALREADY_IMPORTED,
                    new OnRaImportService.Duplicate("PA0001.001", "20261115", "123.45", true)));
            assertThat(result.outcome().ok()).isTrue();
            verify(upload).discardDuplicate(tempDir.toFile(), filename, "PA0001.001");
        }
    }

    @Test
    void shouldRequestVerification_whenTheServiceRefusesAPossibleLegacyDuplicate() throws Exception {
        String filename = "PA0001.001-2";
        try (MockedStatic<PathValidationUtils> pathMock = mockStatic(PathValidationUtils.class)) {
            pathMock.when(() -> PathValidationUtils.validatePath(anyString(), any(File.class)))
                    .thenReturn(new File("/tmp/PA0001.001-2"));
            when(mockRaService.importRAFile(anyString()))
                    .thenThrow(new RaAlreadyImportedException("PA0001.001", "20261115", "123.45", false));

            OnRaImportService.Result result = service.importFile(filename, upload);

            assertThat(result).isEqualTo(new OnRaImportService.Result(OnRaImportService.ImportOutcome.POSSIBLE_DUPLICATE,
                    new OnRaImportService.Duplicate("PA0001.001", "20261115", "123.45", false)));
            verifyNoInteractions(upload);
            assertThat(result.outcome().ok()).isTrue();
        }
    }

    @Test
    void shouldLogBothFileNames_whenTheServiceRefusesADuplicate() throws Exception {
        String filename = "PA0001.001-2";
        try (MockedStatic<PathValidationUtils> pathMock = mockStatic(PathValidationUtils.class);
             LogCapture logs = LogCapture.forLogger(OnRaImportService.class)) {
            pathMock.when(() -> PathValidationUtils.validatePath(anyString(), any(File.class)))
                    .thenReturn(new File("/tmp/PA0001.001-2"));
            when(mockRaService.importRAFile(anyString()))
                    .thenThrow(new RaAlreadyImportedException("PA0001.001", "20261115", "123.45"));

            service.importFile(filename, upload);

            assertThat(logs.messages()).contains(
                    "RA file PA0001.001-2 was not imported: the same remittance advice was already imported from PA0001.001");
        }
    }
}
