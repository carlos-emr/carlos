/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
package io.github.carlos_emr.carlos.webserv.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.List;

import io.github.carlos_emr.carlos.test.base.RestTestEntity;
import io.github.carlos_emr.carlos.test.base.RestTestResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;

import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.managers.DocumentManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosRestTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.SecurityExceptionMapper;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DocumentTo1;

/**
 * CXF local-transport endpoint tests for {@link DocumentService} using CXF local transport.
 *
 * <p>These tests verify the full CXF JAX-RS pipeline: path routing,
 * JSON serialization via Jackson, query parameter binding, and HTTP
 * status codes. Dependencies are mocked — no database required.</p>
 *
 * @since 2026-03-31
 * @see CarlosRestTestBase
 */
@Tag("unit")
@Tag("endpoint")
@Tag("rest")
@DisplayName("DocumentService REST endpoint tests")
class DocumentServiceEndpointTest extends CarlosRestTestBase {

    @Mock
    private DocumentManager mockDocumentManager;

    @Mock
    private ProgramManager2 mockProgramManager2;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Override
    protected Object getServiceBean() {
        DocumentService service = new DocumentService();
        injectDependency(service, "documentManager", mockDocumentManager);
        injectDependency(service, "programManager2", mockProgramManager2);
        injectDependency(service, "securityInfoManager", mockSecurityInfoManager);
        return service;
    }

    @Override
    protected List<Object> additionalServerProviders() {
        return List.of(new SecurityExceptionMapper());
    }

    @BeforeEach
    void setUpSecurity() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), any(), any(), any()))
            .thenReturn(true);
    }

    private DocumentTo1 createValidDocumentTo1() {
        DocumentTo1 doc = new DocumentTo1();
        doc.setFileName("test-report.pdf");
        doc.setFileContents(new byte[]{1, 2, 3, 4});
        doc.setDemographicNo(123);
        doc.setProviderNo("999");
        doc.setContentType("application/pdf");
        return doc;
    }

    @Test
    void shouldReturnForbidden_whenManagerDeniesPatientDocumentWrite() throws IOException {
        when(mockDocumentManager.createDocument(eq(mockLoggedInInfo), any(Document.class), eq(123),
                eq("999"), any(byte[].class))).thenThrow(new SecurityException("Patient document write access denied"));
        DocumentTo1 document = createValidDocumentTo1();
        document.setQueue(1);

        for (String route : List.of("saveDocumentToDemographic", "uploadPendingDocuments")) {
            try (RestTestResponse response = request().path("/document/" + route).post(RestTestEntity.json(document))) {
                assertThat(response.getStatus()).as(route).isEqualTo(403);
                assertThat(responseJson(response).path("code").textValue()).isEqualTo("SECURITY_ERROR");
            }
        }
        verify(mockDocumentManager, never()).addDocumentToQueue(any(), any(), any());
    }

    /** Tests for POST /document/saveDocumentToDemographic endpoint. */
    @Nested
    @DisplayName("POST /document/saveDocumentToDemographic")
    class SaveDocumentToDemographic {

        @Test
        @DisplayName("should return 200 when document is saved successfully")
        void shouldReturn200_whenDocumentSavedSuccessfully() throws IOException {
            DocumentTo1 docTo1 = createValidDocumentTo1();
            Document savedDoc = new Document();
            savedDoc.setDocumentNo(1);

            when(mockDocumentManager.createDocument(any(LoggedInInfo.class), any(Document.class), eq(123), eq("999"), any(byte[].class)))
                .thenReturn(savedDoc);

            RestTestResponse response = request().path("/document/saveDocumentToDemographic")
                .post(RestTestEntity.json(docTo1));

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/id").intValue()).isEqualTo(1);
            assertThat(wireJson.at("/reviews").isArray()).isTrue();
            assertThat(wireJson.at("/reviews")).hasSize(0);
        }

        @Test
        @DisplayName("should return 400 when required fields are missing")
        void shouldReturn400_whenRequiredFieldsMissing() {
            DocumentTo1 emptyDoc = new DocumentTo1();

            RestTestResponse response = request().path("/document/saveDocumentToDemographic")
                .post(RestTestEntity.json(emptyDoc));

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.readEntity(String.class)).isEqualTo(
                    "The request body must contain a title, encoded documentData, a fileType (png, jpg, pdf, etc.), and a demographicNo");
            org.mockito.Mockito.verifyNoInteractions(mockDocumentManager);
        }

        @Test
        @DisplayName("should return 500 when document save throws IOException")
        void shouldReturn500_whenDocumentSaveThrowsIOException() throws IOException {
            DocumentTo1 docTo1 = createValidDocumentTo1();

            when(mockDocumentManager.createDocument(any(LoggedInInfo.class), any(Document.class), eq(123), eq("999"), any(byte[].class)))
                .thenThrow(new IOException("Disk full"));

            RestTestResponse response = request().path("/document/saveDocumentToDemographic")
                .post(RestTestEntity.json(docTo1));

            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.readEntity(String.class)).isEqualTo("The document could not be saved.");
        }
    }

    /** Tests for POST /document/uploadPendingDocuments endpoint. */
    @Nested
    @DisplayName("POST /document/uploadPendingDocuments")
    class UploadPendingDocuments {

        @Test
        @DisplayName("should return 400 when required fields are missing")
        void shouldReturn400_whenRequiredFieldsMissing() {
            DocumentTo1 emptyDoc = new DocumentTo1();
            emptyDoc.setFileName("test.pdf");

            RestTestResponse response = request().path("/document/uploadPendingDocuments")
                .post(RestTestEntity.json(emptyDoc));

            assertThat(response.getStatus()).isEqualTo(400);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/message").textValue()).isEqualTo("Missing required fields: fileName, fileContent, contentType, or queue");
            assertThat(wireJson.at("/status").textValue()).isEqualTo("Failed");
            org.mockito.Mockito.verifyNoInteractions(mockDocumentManager);
        }

        @Test
        @DisplayName("should return 403 when user lacks edoc write privilege")
        void shouldReturn403_whenAccessDenied() {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_edoc"), eq(SecurityInfoManager.WRITE), eq("")))
                .thenReturn(false);

            DocumentTo1 docTo1 = createValidDocumentTo1();
            docTo1.setQueue(1);
            docTo1.setContentType("application/pdf");

            RestTestResponse response = request().path("/document/uploadPendingDocuments")
                .post(RestTestEntity.json(docTo1));

            assertThat(response.getStatus()).isEqualTo(403);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/message").textValue()).isEqualTo("Access Denied");
            assertThat(wireJson.at("/status").textValue()).isEqualTo("Failed");
        }
    }
}
