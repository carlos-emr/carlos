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

import io.github.carlos_emr.carlos.admin.web.ManageFlowsheetsUploadController;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.commn.dao.MeasurementCSSLocationDao;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig.UploadResult;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctAddMeasurementStyleSheetController;
import io.github.carlos_emr.carlos.form.pageUtil.FrmXmlUploadController;
import io.github.carlos_emr.carlos.lab.ca.all.pageUtil.InsideLabUploadController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.web.ProviderSignatureStampController;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@DisplayName("upload action callback validation")
@Tag("unit")
@Tag("security")
class UploadActionCallbackValidationUnitTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private SecurityInfoManager securityInfoManager;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

        securityInfoManager = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(MeasurementCSSLocationDao.class, mock(MeasurementCSSLocationDao.class));
        registerMock(UserPropertyDAO.class, mock(UserPropertyDAO.class));
    }

    @AfterEach
    void tearDown() {
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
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

    @Test
    @DisplayName("flowsheet callback should redirect invalid filenames through flash error")
    void shouldSetFlashError_whenFlowsheetFilenameIsInvalid() throws Exception {
        Path upload = Files.createTempFile(tempDir, "flowsheet", ".xml");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("POST");
        MockHttpServletResponse response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        when(securityInfoManager.hasPrivilege(any(), eq("_admin"), eq("w"), isNull())).thenReturn(true);

        ManageFlowsheetsUploadController action = newController(ManageFlowsheetsUploadController.class);
        action.withUploadedFiles(List.of(uploadedFile(upload.toFile(), ".hidden.xml", "application/xml")));

        String result = action.execute();

        assertThat(result).isEqualTo("none");
        assertThat(request.getSession().getAttribute("flashError"))
                .isEqualTo(PathValidationUtils.INVALID_FILENAME_MESSAGE);
        assertThat(response.getRedirectedUrl()).isEqualTo("ManageFlowsheets");
    }

    @ParameterizedTest
    @ValueSource(strings = {"invalid", "save failed", "refresh failed", "unverified", "success"})
    void shouldDistinguishACommittedUploadFromARejectedWrite_whenRefreshingFlowsheets(String outcome) throws Exception {
        String xml = "<flowsheet name='FAKE'/>";
        Path upload = Files.writeString(tempDir.resolve("test.xml"), xml);
        var request = (MockHttpServletRequest) CurrentRequest.getRequest();
        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(any(), eq("_admin.flowsheet"), eq("w"), isNull())).thenReturn(true);
        var config = mock(MeasurementTemplateFlowSheetConfig.class);
        if ("save failed".equals(outcome)) {
            when(config.saveUpload(xml)).thenThrow(new org.springframework.dao.QueryTimeoutException("FAKE timeout"));
        } else {
            when(config.saveUpload(xml)).thenReturn(switch (outcome) {
                case "invalid" -> UploadResult.INVALID;
                case "unverified" -> UploadResult.STORAGE_MISMATCH;
                case "refresh failed" -> UploadResult.REFRESH_PENDING;
                default -> UploadResult.SAVED;
            });
        }
        try (var registry = mockStatic(MeasurementTemplateFlowSheetConfig.class)) {
            registry.when(MeasurementTemplateFlowSheetConfig::getInstance).thenReturn(config);
            var action = newController(ManageFlowsheetsUploadController.class);
            action.withUploadedFiles(List.of(uploadedFile(upload.toFile(), "test.xml", "application/xml")));
            assertThat(action.execute()).isEqualTo("none");
        }

        verify(config).saveUpload(xml);
        var message = (String) request.getSession().getAttribute("flashError");
        switch (outcome) {
            case "invalid" -> assertThat(message).contains("invalid flowsheet definition");
            case "save failed" -> assertThat(message).startsWith("Flowsheet upload failed");
            case "unverified" -> assertThat(message).contains("could not be verified").doesNotContain("retry");
            case "refresh failed" -> assertThat(message).contains("saved", "retry").doesNotContain("FAKE");
            default -> assertThat(message).isNull();
        }
    }

    private static UploadedFile uploadedFile(File content, String originalName, String contentType) {
        UploadedFile uploadedFile = mock(UploadedFile.class);
        when(uploadedFile.getContent()).thenReturn(content);
        when(uploadedFile.getOriginalName()).thenReturn(originalName);
        when(uploadedFile.getContentType()).thenReturn(contentType);
        return uploadedFile;
    }
}
