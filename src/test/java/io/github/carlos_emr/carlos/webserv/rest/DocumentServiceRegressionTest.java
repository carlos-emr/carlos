/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.webserv.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.managers.DocumentManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DocumentTo1;
import io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Regression tests for document REST service validation and error handling.
 *
 * @since 2026-05-26
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("DocumentService regression tests")
@Tag("unit")
@Tag("rest")
@Tag("regression")
class DocumentServiceRegressionTest {

    private static final Integer DEMOGRAPHIC_NO = 123;
    private static final String PROVIDER_NO = "999998";
    private static final byte[] FILE_CONTENTS = "document body".getBytes(StandardCharsets.UTF_8);

    @Mock
    private DocumentManager documentManager;

    @Mock
    private ProgramManager2 programManager2;

    @Mock
    private SecurityInfoManager securityInfoManager;

    @Mock
    private LoggedInInfo loggedInInfo;

    private DocumentService service;

    @BeforeEach
    void setUp() {
        service = new DocumentService() {
            @Override
            protected LoggedInInfo getLoggedInInfo() {
                return loggedInInfo;
            }
        };
        ReflectionTestUtils.setField(service, "documentManager", documentManager);
        ReflectionTestUtils.setField(service, "programManager2", programManager2);
        ReflectionTestUtils.setField(service, "securityInfoManager", securityInfoManager);
    }

    @Test
    void shouldRefuseSave_whenCallerLacksDocumentWrite() {
        assertThatThrownBy(() -> service.saveDocumentToDemographic(validDocument()))
                .isInstanceOf(RestForbiddenException.class);
        verifyNoInteractions(documentManager);
    }

    @Test
    @DisplayName("should return bad request when save payload has null file contents")
    void shouldReturnBadRequest_whenSavePayloadHasNullFileContents() {
        grantDocumentWriteAccess();
        DocumentTo1 document = validDocument();
        document.setFileContents(null);

        ResponseEntity<?> response = service.saveDocumentToDemographic(document);

        assertThat(response.getStatusCode().value()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        verifyNoInteractions(documentManager);
    }

    @Test
    @DisplayName("should return bad request when save payload has empty file contents")
    void shouldReturnBadRequest_whenSavePayloadHasEmptyFileContents() {
        grantDocumentWriteAccess();
        DocumentTo1 document = validDocument();
        document.setFileContents(new byte[0]);

        ResponseEntity<?> response = service.saveDocumentToDemographic(document);

        assertThat(response.getStatusCode().value()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        verifyNoInteractions(documentManager);
    }

    @Test
    @DisplayName("should return bad request when save document filename validation is wrapped")
    void shouldReturnBadRequest_whenSaveDocumentFilenameValidationIsWrapped() throws Exception {
        grantDocumentWriteAccess();
        String validationMessage = "unsafe filename ../secret.pdf";
        when(documentManager.createDocument(eq(loggedInInfo), any(Document.class), eq(DEMOGRAPHIC_NO),
                eq(PROVIDER_NO), eq(FILE_CONTENTS)))
                .thenThrow(new IOException("Document filename failed path validation",
                        new FileValidationException(validationMessage)));

        ResponseEntity<?> response = service.saveDocumentToDemographic(validDocument());

        assertThat(response.getStatusCode().value()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        assertThat(response.getBody()).isEqualTo("Invalid filename.");
        assertThat(response.getBody().toString()).doesNotContain("../secret.pdf");
    }

    @Test
    @DisplayName("should return bad request when pending document filename validation is wrapped")
    void shouldReturnBadRequest_whenPendingDocumentFilenameValidationIsWrapped() throws Exception {
        String validationMessage = "unsafe filename ../secret.pdf";
        DocumentTo1 document = validPendingDocument();
        grantPendingDocumentWriteAccess();
        when(documentManager.createDocument(eq(loggedInInfo), any(Document.class), eq(DEMOGRAPHIC_NO),
                eq(PROVIDER_NO), eq(FILE_CONTENTS)))
                .thenThrow(new IOException("Document filename failed path validation",
                        new FileValidationException(validationMessage)));

        ResponseEntity<?> response = service.uploadPendingDocuments(document, null);

        assertThat(response.getStatusCode().value()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        assertThat(response.getBody()).isEqualTo("Invalid filename.");
        assertThat(response.getBody().toString()).doesNotContain("../secret.pdf");
    }

    @Test
    @DisplayName("should hide internal exception message when pending document save fails")
    void shouldHideInternalExceptionMessage_whenPendingDocumentSaveFails() throws Exception {
        DocumentTo1 document = validPendingDocument();
        grantPendingDocumentWriteAccess();
        when(documentManager.createDocument(eq(loggedInInfo), any(Document.class), eq(DEMOGRAPHIC_NO),
                eq(PROVIDER_NO), eq(FILE_CONTENTS)))
                .thenThrow(new IOException("disk path /tmp/upload failed"));

        ResponseEntity<?> response = service.uploadPendingDocuments(document, null);

        assertThat(response.getStatusCode().value()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR.value());
        Map<String, String> entity = responseEntity(response);
        assertThat(entity.get("message")).isEqualTo("The document could not be saved.");
        assertThat(entity).doesNotContainKey("fileName");
    }

    private void grantPendingDocumentWriteAccess() {
        grantDocumentWriteAccess();
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);
        when(programManager2.getCurrentProgramInDomain(loggedInInfo, PROVIDER_NO)).thenReturn(null);
    }

    private void grantDocumentWriteAccess() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", SecurityInfoManager.WRITE, ""))
                .thenReturn(true);
    }

    private static DocumentTo1 validPendingDocument() {
        DocumentTo1 document = validDocument();
        document.setQueue(1);
        document.setContentType("application/pdf");
        return document;
    }

    private static DocumentTo1 validDocument() {
        DocumentTo1 document = new DocumentTo1();
        document.setFileName("safe.pdf");
        document.setFileContents(FILE_CONTENTS);
        document.setDemographicNo(DEMOGRAPHIC_NO);
        document.setProviderNo(PROVIDER_NO);
        document.setContentType("application/pdf");
        return document;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> responseEntity(ResponseEntity<?> response) {
        return (Map<String, String>) response.getBody();
    }

    @Test
    void shouldRejectPendingUpload_whenBodyIsMissing() {
        assertThat(service.uploadPendingDocuments(null, null).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        verifyNoInteractions(documentManager);
    }

    @ParameterizedTest
    @CsvSource({"-1,-1", "A-2!,A2", "!!!,0"})
    void shouldPreserveOnlyTheUnassignedSentinel_whenRoutingPendingDocuments(String supplied, String expected)
            throws Exception {
        grantPendingDocumentWriteAccess();
        var document = validPendingDocument();
        document.setProviderNo(supplied);
        when(documentManager.createDocument(eq(loggedInInfo), any(Document.class), eq(DEMOGRAPHIC_NO),
                eq(expected), eq(FILE_CONTENTS))).thenThrow(new FileValidationException("invalid file"));

        assertThat(service.uploadPendingDocuments(document, null).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(document.getProviderNo()).isEqualTo(expected);
    }
}
