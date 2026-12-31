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
package io.github.carlos_emr.carlos.app.security;

import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.commn.dao.MeasurementCSSLocationDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctAddMeasurementStyleSheetController;
import io.github.carlos_emr.carlos.form.pageUtil.FrmXmlUploadController;
import io.github.carlos_emr.carlos.lab.ca.all.pageUtil.InsideLabUploadController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.web.ProviderSignatureStampController;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@DisplayName("upload action callback validation")
@Tag("unit")
@Tag("security")
class UploadActionCallbackValidationUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;

    @TempDir
    Path tempDir;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();

        securityInfoManager = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(MeasurementCSSLocationDao.class, mock(MeasurementCSSLocationDao.class));
        registerMock(UserPropertyDAO.class, mock(UserPropertyDAO.class));
    }

    @Test
    @DisplayName("measurement stylesheet callback should capture valid upload metadata")
    void shouldCaptureMeasurementStylesheetUpload_whenCallbackReceivesValidFile() throws Exception {
        Path upload = Files.createTempFile(tempDir, "measurement-style", ".css");
        UploadedFile uploadedFile = uploadedFile(upload.toFile(), "style.css", "text/css");

        EctAddMeasurementStyleSheetController action = newController(EctAddMeasurementStyleSheetController.class);
        action.withUploadedFiles(List.of(uploadedFile));

        assertThat(action.getFile()).isNotNull();
        assertThat(action.getFile().getCanonicalPath()).isEqualTo(upload.toFile().getCanonicalPath());
        assertThat(action.getFileName()).isEqualTo("style.css");
    }

    @Test
    @DisplayName("measurement stylesheet callback should convert invalid content to upload error")
    void shouldRejectMeasurementStylesheetUpload_whenContentIsNotFile() {
        UploadedFile uploadedFile = uploadedFile(tempDir.toFile(), "style.css", "text/css");

        EctAddMeasurementStyleSheetController action = newController(EctAddMeasurementStyleSheetController.class);
        action.withUploadedFiles(List.of(uploadedFile));

        assertThat(action.getFile()).isNull();
        assertThat(action.getFileName()).isNull();
    }

    @Test
    @DisplayName("form XML callback should capture valid upload content type and filename")
    void shouldCaptureFormXmlUpload_whenCallbackReceivesValidFile() throws Exception {
        Path upload = Files.createTempFile(tempDir, "forms", ".zip");
        UploadedFile uploadedFile = uploadedFile(upload.toFile(), "forms.zip", "application/zip");

        FrmXmlUploadController action = newController(FrmXmlUploadController.class);
        action.withUploadedFiles(List.of(uploadedFile));

        assertThat(action.getFile1()).isNotNull();
        assertThat(action.getFile1().getCanonicalPath()).isEqualTo(upload.toFile().getCanonicalPath());
        assertThat(action.getFile1FileName()).isEqualTo("forms.zip");
        assertThat(action.getFile1ContentType()).isEqualTo("application/zip");
    }

    @Test
    @DisplayName("inside lab callback should retain valid files and flag invalid filenames")
    void shouldFlagInsideLabUpload_whenOneFilenameIsInvalid() throws Exception {
        Path validUpload = Files.createTempFile(tempDir, "lab-valid", ".hl7");
        Path hiddenUpload = Files.createTempFile(tempDir, "lab-hidden", ".hl7");

        InsideLabUploadController action = newController(InsideLabUploadController.class);
        action.withUploadedFiles(List.of(
                uploadedFile(validUpload.toFile(), "valid.hl7", "text/plain"),
                uploadedFile(hiddenUpload.toFile(), ".hidden.hl7", "text/plain")
        ));

        assertThat(action.getImportFiles()).hasSize(2);
        assertThat(action.getImportFiles().get(0).getCanonicalPath()).isEqualTo(validUpload.toFile().getCanonicalPath());
        assertThat(action.getImportFilesFileName()).containsExactly("valid.hl7", null);
        assertThat(action.getImportFilesContentType()).containsExactly("text/plain", "text/plain");
    }

    @Test
    @DisplayName("provider signature callback should capture image metadata")
    void shouldCaptureProviderSignatureUpload_whenCallbackReceivesValidFile() throws Exception {
        Path upload = Files.createTempFile(tempDir, "signature", ".png");
        UploadedFile uploadedFile = uploadedFile(upload.toFile(), "signature.png", "image/png");

        ProviderSignatureStampController action = newController(ProviderSignatureStampController.class);
        action.withUploadedFiles(List.of(uploadedFile));

        assertThat(action.getImage()).isNotNull();
        assertThat(action.getImage().getCanonicalPath()).isEqualTo(upload.toFile().getCanonicalPath());
        assertThat(action.getImageFileName()).isEqualTo("signature.png");
        assertThat(action.getImageFileContentType()).isEqualTo("image/png");
    }

    private static UploadedFile uploadedFile(File content, String originalName, String contentType) {
        UploadedFile uploadedFile = mock(UploadedFile.class);
        when(uploadedFile.getContent()).thenReturn(content);
        when(uploadedFile.getOriginalName()).thenReturn(originalName);
        when(uploadedFile.getContentType()).thenReturn(contentType);
        return uploadedFile;
    }
}
