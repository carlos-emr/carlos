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
package io.github.carlos_emr.carlos.documentManager.actions;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.documentManager.annotation.AnnotatedDocumentPersister;
import io.github.carlos_emr.carlos.documentManager.annotation.AnnotatedDocumentService;
import io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask;
import io.github.carlos_emr.carlos.documentManager.annotation.DocumentAnnotationParser;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Pins the POST-only contract on the annotation save endpoint.
 *
 * <p>The verb gate has to fire before anything else, including the privilege lookup, so a
 * crafted link cannot drive a document write through a browser GET. The aggregated
 * contract test drives this class too; these cases add the positive path and the
 * dependency-untouched assertion that the aggregate cannot express.
 */
@Tag("unit")
@Tag("documentManager")
@DisplayName("SaveAnnotatedDocumentController")
class SaveAnnotatedDocumentControllerUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private AnnotatedDocumentService service;
    private AnnotatedDocumentPersister persister;
    private CtlDocumentDao links;
    private NioFileManager nioFileManager;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        service = mock(AnnotatedDocumentService.class);
        persister = mock(AnnotatedDocumentPersister.class);
        links = mock(CtlDocumentDao.class);
        nioFileManager = mock(NioFileManager.class);
        Document stored = new Document();
        stored.setDocumentNo(42);
        stored.setRestrictToProgram(false);
        patientLabRoutingDao = createAndRegisterMock(PatientLabRoutingDao.class);
        queueDocumentLinkDao = createAndRegisterMock(QueueDocumentLinkDao.class);
        documentDao = createAndRegisterMock(DocumentDao.class);
        org.mockito.Mockito.when(documentDao.find(42)).thenReturn(stored);
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), mock(LoggedInInfo.class));
    }

    private PatientLabRoutingDao patientLabRoutingDao;
    private QueueDocumentLinkDao queueDocumentLinkDao;
    private DocumentDao documentDao;

    private SaveAnnotatedDocumentController action() {
        return new SaveAnnotatedDocumentController(
                securityInfoManager, links, patientLabRoutingDao, documentDao, queueDocumentLinkDao,
                mock(io.github.carlos_emr.carlos.managers.ProgramManager2.class),
                new DocumentAnnotationParser(), persister, nioFileManager) {
            @Override
            AnnotatedDocumentService annotatedDocuments(HttpServletRequest request) {
                return service;
            }
        };
    }

    @Test
    @DisplayName("should reject GET with 405 before touching any dependency")
    void shouldReject_whenMethodIsGet() throws Exception {
        assertRefusedWithoutSideEffects("GET");
    }

    @Test
    @DisplayName("should reject HEAD with 405 before touching any dependency")
    void shouldReject_whenMethodIsHead() throws Exception {
        assertRefusedWithoutSideEffects("HEAD");
    }

    @Test
    @DisplayName("should check patient access before parsing the source PDF")
    void shouldRejectUnauthorizedPatient_beforePdfParsing() throws Exception {
        request.setMethod("POST");
        request.setParameter("docId", "42");
        org.mockito.Mockito.when(securityInfoManager.hasPrivilege(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq("_edoc"),
                org.mockito.ArgumentMatchers.eq("w"), org.mockito.ArgumentMatchers.isNull())).thenReturn(true);
        var doc = new io.github.carlos_emr.carlos.documentManager.EDoc();
        doc.setFileName("synthetic.pdf");
        doc.setModule("demographic");
        doc.setModuleId("10");
        try (var documents = mockStatic(io.github.carlos_emr.carlos.documentManager.EDocUtil.class);
             var pdf = mockStatic(AnnotatedDocumentService.class)) {
            documents.when(() -> io.github.carlos_emr.carlos.documentManager.EDocUtil.getDoc("42")).thenReturn(doc);
            action().execute(request, response);
            assertThat(response.getStatus()).isEqualTo(403);
            pdf.verifyNoInteractions();
            verifyNoInteractions(service);
            org.mockito.Mockito.verify(securityInfoManager).isAllowedAccessToPatientRecord(
                    org.mockito.ArgumentMatchers.any(LoggedInInfo.class),
                    org.mockito.ArgumentMatchers.eq(10));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "pageCount", "composition", "filing" })
    void shouldDistinguishSafeCapacityRetryFromUncertainFiling_whenSaveCannotComplete(String phase)
            throws Exception {
        request.setMethod("POST");
        request.setParameter("docId", "42");
        request.setContentType("application/json");
        request.setContent(("{\"sourceDigest\":\"" + "a".repeat(64)
                + "\",\"annotations\":[{\"page\":1,\"type\":\"highlight\",\"x\":0.1,\"y\":0.1,\"w\":0.2,\"h\":0.1,\"color\":\"yellow\"}]}")
                .getBytes(StandardCharsets.UTF_8));
        org.mockito.Mockito.when(securityInfoManager.hasPrivilege(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq("_edoc"),
                org.mockito.ArgumentMatchers.eq("w"), org.mockito.ArgumentMatchers.isNull())).thenReturn(true);
        EDoc doc = new EDoc();
        doc.setFileName("source.pdf");
        try (var documents = mockStatic(EDocUtil.class);
             var pdf = mockStatic(AnnotatedDocumentService.class)) {
            documents.when(() -> EDocUtil.getDoc("42")).thenReturn(doc);
            if (!"pageCount".equals(phase)) {
                pdf.when(() -> AnnotatedDocumentService.pageCountOf(doc)).thenReturn(1);
                org.mockito.Mockito.when(service.save(org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.eq(42), org.mockito.ArgumentMatchers.anyList(),
                        org.mockito.ArgumentMatchers.anyString())).thenThrow("filing".equals(phase)
                                ? new AnnotatedDocumentService.FilingException() : new BoundedPdfTask.BusyException());
            } else {
                pdf.when(() -> AnnotatedDocumentService.pageCountOf(doc)).thenThrow(new BoundedPdfTask.BusyException());
            }
            action().execute(request, response);
            assertThat(response.getStatus()).isEqualTo(503);
            assertThat(response.getHeader("Retry-After")).isEqualTo("filing".equals(phase) ? null : "1");
            var payload = new ObjectMapper().readTree(response.getContentAsString());
            assertThat(payload.path("retryable").asBoolean()).isEqualTo(!"filing".equals(phase));
            assertThat(payload.path("success").asBoolean()).isFalse();
            assertThat(payload.path("error").asText()).contains("filing".equals(phase) ? "could not be confirmed" : "busy");
            if ("pageCount".equals(phase)) {
                verifyNoInteractions(service);
            }
        }
    }

    @Test
    void shouldDenyBeforeReadingSource_whenAnyAuthoritativePatientLinkIsRestricted() throws Exception {
        request.setMethod("POST");
        request.setParameter("docId", "42");
        org.mockito.Mockito.when(securityInfoManager.hasPrivilege(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq("_edoc"),
                org.mockito.ArgumentMatchers.eq("w"), org.mockito.ArgumentMatchers.isNull())).thenReturn(true);
        var link = new io.github.carlos_emr.carlos.commn.model.CtlDocument();
        link.setId(new io.github.carlos_emr.carlos.commn.model.CtlDocumentPK("demographic", 20, 42));
        org.mockito.Mockito.when(links.findByDocumentNoAndModule(42, "demographic")).thenReturn(java.util.List.of(link));
        try (var documents = mockStatic(EDocUtil.class)) {
            action().execute(request, response);
            assertThat(response.getStatus()).isEqualTo(403);
            documents.verifyNoInteractions();
            verifyNoInteractions(service);
            org.mockito.Mockito.verify(securityInfoManager).isAllowedAccessToPatientRecord(
                    org.mockito.ArgumentMatchers.any(LoggedInInfo.class),
                    org.mockito.ArgumentMatchers.eq(20));
        }
    }

    private void assertRefusedWithoutSideEffects(String verb) throws Exception {
        request.setMethod(verb);
        request.setParameter("docId", "42");

        String result = PageRequests.answer(action(), "execute", securityInfoManager, request, response);

        assertThat(result).isNull();
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);

        // The gate must precede authorisation and the service, or by the time the request is
        // refused a document write has already been attempted.
        verifyNoInteractions(service);
        verifyNoInteractions(persister);
        verifyNoInteractions(nioFileManager);
        verifyNoInteractions(securityInfoManager);
    }
}
