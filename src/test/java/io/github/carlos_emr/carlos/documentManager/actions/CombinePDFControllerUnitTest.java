/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.util.ConcatPDF;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Response framing of {@link CombinePDFController}, the Document Browser's combined preview and the
 * Document Report's Combine PDF download.
 *
 * <p>The inline preview used to set {@code Transfer-Encoding: chunked} by hand. Tomcat frames the
 * body itself, so the response carried the header twice and nginx refused it with a 502
 * ("upstream sent duplicate header line"), leaving the preview empty behind the packaged front
 * door (issue #4131). The action now sends an exact {@code Content-Length} instead.
 *
 * @since 2026-10-01
 */
@Tag("unit")
@Tag("documentManager")
@DisplayName("CombinePDFController response framing")
class CombinePDFControllerUnitTest extends CarlosUnitTestBase {

    private static final byte[] PDF = "%PDF-1.4 combined fixture".getBytes(StandardCharsets.US_ASCII);

    @TempDir
    Path documentDir;

    private MockedStatic<LoggedInInfo> loggedInInfo;
    private MockedStatic<CarlosProperties> carlosProperties;
    private MockedStatic<ConcatPDF> concatPdf;
    private MockedStatic<io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse> access;
    private MockedConstruction<EDocUtil> eDocUtil;
    private final DocumentDao documents = mock(DocumentDao.class);

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() throws Exception {
        request = new MockHttpServletRequest("GET", "/documentManager/combinePDFs");
        response = new MockHttpServletResponse();

        LoggedInInfo user = mock(LoggedInInfo.class);
        loggedInInfo = mockStatic(LoggedInInfo.class);
        loggedInInfo.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(jakarta.servlet.http.HttpServletRequest.class)))
                .thenReturn(user);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_edoc"), eq("w"), isNull())).thenReturn(true);
        registerMock(SecurityInfoManager.class, security);
        registerMock(org.springframework.transaction.PlatformTransactionManager.class,
                new io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager());
        registerMock(DocumentDao.class, documents);
        registerMock(io.github.carlos_emr.carlos.documentManager.DocumentReportViewModelAssembler.class,
                mock(io.github.carlos_emr.carlos.documentManager.DocumentReportViewModelAssembler.class));
        when(documents.findForPageMutation(org.mockito.ArgumentMatchers.anyInt())).thenReturn(new Document());
        access = mockStatic(io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse.class);
        access.when(() -> io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse.positiveId(
                org.mockito.ArgumentMatchers.anyString())).thenCallRealMethod();

        Files.write(documentDir.resolve("a.pdf"), PDF);
        Files.write(documentDir.resolve("b.pdf"), PDF);
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documentDir.toString());
        carlosProperties = mockStatic(CarlosProperties.class);
        carlosProperties.when(CarlosProperties::getInstance).thenReturn(properties);

        eDocUtil = mockConstruction(EDocUtil.class, (mock, context) -> {
            when(mock.getDocumentName("1")).thenReturn("a.pdf");
            when(mock.getDocumentName("2")).thenReturn("b.pdf");
        });
        concatPdf = mockStatic(ConcatPDF.class);
        concatPdf.when(() -> ConcatPDF.concat(anyList(), any(OutputStream.class))).thenAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            invocation.getArgument(1, OutputStream.class).write(PDF);
            return 0;
        });
    }

    @AfterEach
    void tearDown() {
        access.close();
        concatPdf.close();
        eDocUtil.close();
        carlosProperties.close();
        loggedInInfo.close();
    }

    @Test
    @DisplayName("should frame the inline preview with Content-Length and no manual Transfer-Encoding")
    void shouldFrameInlinePreview_withContentLengthAndNoTransferEncoding() throws Exception {
        request.addParameter("ContentDisposition", "inline");
        request.addParameter("docNo", "1", "2");

        String result = newController(CombinePDFController.class).execute(request, response);

        assertThat(result).isNull();
        assertThat(response.getHeader("Transfer-Encoding")).isNull();
        assertThat(response.getContentLengthLong()).isEqualTo(PDF.length);
        assertThat(response.getContentAsByteArray()).isEqualTo(PDF);
        assertThat(response.getContentType()).isEqualTo("application/pdf");
        assertThat(response.getHeader("Content-Disposition")).startsWith("inline;");
    }

    @Test
    @DisplayName("should frame the download the same way")
    void shouldFrameDownload_withContentLength() throws Exception {
        request.setMethod("POST");
        request.addParameter("docNo", "1", "2");

        String result = newController(CombinePDFController.class).execute(request, response);

        assertThat(result).isNull();
        assertThat(response.getHeader("Transfer-Encoding")).isNull();
        assertThat(response.getContentLengthLong()).isEqualTo(PDF.length);
        assertThat(response.getHeader("Content-Disposition")).startsWith("attachment;");
        assertThat(response.getContentType()).isEqualTo("application/pdf");
        assertThat(response.getContentAsByteArray()).isEqualTo(PDF);
    }

    @Test
    void shouldNotStartMerging_whenAnyDocumentIsRestricted() {
        request.setParameter("docNo", "1", "2");
        access.when(() -> io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse
                .requireStoredDocumentReadAccess(any(), any(), eq(2))).thenThrow(new SecurityException());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> newController(CombinePDFController.class).execute(request, response))
                .isInstanceOf(SecurityException.class);
        concatPdf.verifyNoInteractions();
        assertThat(response.getContentType()).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldRejectInvalidDocumentNumbers_beforeLookingUpPaths() {
        request.setParameter("docNo", "x");
        assertThat(newController(CombinePDFController.class).execute(request, response)).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        concatPdf.verifyNoInteractions();
    }

    @Test
    void shouldLockInNumericOrder_whenSelectionIsReversed() {
        request.setParameter("docNo", "2", "1");
        newController(CombinePDFController.class).execute(request, response);
        var ordered = org.mockito.Mockito.inOrder(documents);
        ordered.verify(documents).findForPageMutation(1);
        ordered.verify(documents).findForPageMutation(2);
        concatPdf.verify(() -> ConcatPDF.concat(eq(java.util.List.of(
                documentDir.resolve("b.pdf").toString(), documentDir.resolve("a.pdf").toString())), any(OutputStream.class)));
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
    }

    @Test
    void shouldReturnNotFound_whenSelectedDocumentNoLongerExists() {
        when(documents.findForPageMutation(2)).thenReturn(null);
        request.setParameter("docNo", "1", "2");
        newController(CombinePDFController.class).execute(request, response);
        assertThat(response.getStatus()).isEqualTo(404);
        concatPdf.verifyNoInteractions();
    }

    @Test
    @DisplayName("should render documentReport view when no document numbers are supplied")
    void shouldRenderDocumentReport_whenNoDocNumbersSupplied() {
        String result = newController(CombinePDFController.class).execute(request, response);

        assertThat(result).isEqualTo("documentManager/documentReport");
        concatPdf.verifyNoInteractions();
    }
}
