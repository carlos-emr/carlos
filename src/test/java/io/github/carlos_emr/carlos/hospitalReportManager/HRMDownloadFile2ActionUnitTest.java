/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.http.ContentDisposition;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Content-Disposition contract for the HRM report body.
 *
 * <p>The report viewer frames this endpoint to show the report in place. An attachment
 * disposition makes the browser download it from that frame instead of rendering it, leaving
 * the preview blank and starting a download nobody asked for — so the frame opts in to inline.
 * Everything else must keep downloading, and HTML must never go inline: served from the
 * application's own origin it would execute there. Filenames derived from report metadata are
 * sanitized and encoded via RFC 6266 / RFC 5987 so quotes, backslashes, semicolons, and control
 * characters cannot inject header parameters.</p>
 */
@DisplayName("HRMDownloadFile2Action Content-Disposition")
@Tag("unit")
@Tag("hrm")
@Tag("security")
class HRMDownloadFile2ActionUnitTest {

    @ParameterizedTest
    @ValueSource(strings = {"application/pdf", "image/tiff", "image/jpeg", "image/gif", "image/png"})
    @DisplayName("should serve inline when the frame asks and the type renders as data")
    void shouldServeInline_forRequestedRenderableTypes(String contentType) {
        assertThat(HRMDownloadFile2Action.dispositionFor("inline", contentType)).isEqualTo("inline");
    }

    /**
     * The security property: inline HTML from this origin would execute in it.
     */
    @ParameterizedTest
    @ValueSource(strings = {"text/html", "application/octet-stream", "text/enriched"})
    @DisplayName("should keep downloading types that are unsafe to render inline")
    void shouldForceAttachment_forTypesUnsafeInline(String contentType) {
        assertThat(HRMDownloadFile2Action.dispositionFor("inline", contentType)).isEqualTo("attachment");
    }

    @ParameterizedTest
    @ValueSource(strings = {"attachment", "INLINE", "inline ", "", "anything"})
    @DisplayName("should keep downloading unless inline is asked for exactly")
    void shouldForceAttachment_unlessInlineRequestedExactly(String requested) {
        assertThat(HRMDownloadFile2Action.dispositionFor(requested, "application/pdf")).isEqualTo("attachment");
    }

    @Test
    @DisplayName("should keep downloading when no disposition is requested")
    void shouldForceAttachment_whenNoDispositionRequested() {
        assertThat(HRMDownloadFile2Action.dispositionFor(null, "application/pdf")).isEqualTo("attachment");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Doe\"; filename*=UTF-8''evil.exe",
            "O\\Neil;bad=1",
            "Smith\r\nX-Injected: yes"
    })
    @DisplayName("should prevent Content-Disposition parameter injection when HRM patient name contains delimiters")
    void shouldPreventHeaderInjection_whenHrmMetadataContainsDelimiters(String hostileLastName) throws Exception {
        MockHttpServletResponse response = executeHrmDownload(hostileLastName, "Jane", "Consult", ".pdf");

        String header = response.getHeader("Content-Disposition");
        assertThat(header).isNotNull().doesNotContain("\r").doesNotContain("\n");
        ContentDisposition parsed = ContentDisposition.parse(header);
        assertThat(parsed.getType()).isEqualTo("attachment");
        assertThat(parsed.getName()).isNull();
        assertThat(parsed.getFilename())
                .endsWith(".pdf")
                .doesNotContain("\"")
                .doesNotContain("\\")
                .doesNotContain(";");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
    }

    @Test
    @DisplayName("should preserve legitimate international Unicode patient names via RFC 5987")
    void shouldPreserveUnicodeFilename_whenHrmMetadataHasAccents() throws Exception {
        MockHttpServletResponse response = executeHrmDownload("Müller", "Zoë", "Résumé", ".pdf");

        String header = response.getHeader("Content-Disposition");
        ContentDisposition parsed = ContentDisposition.parse(header);
        assertThat(parsed.getType()).isEqualTo("attachment");
        assertThat(parsed.getFilename()).isEqualTo("Müller-Zoë-Résumé.pdf");
    }

    @ParameterizedTest
    @CsvSource({
            ".pdf, application/pdf",
            ".tiff, image/tiff",
            ".rtf, text/enriched",
            ".jpg, image/jpeg",
            ".gif, image/gif",
            ".png, image/png",
            ".html, text/html",
            ".bin, application/octet-stream"
    })
    @DisplayName("should map every HRM file extension to its expected Content-Type with safe attachment headers")
    void shouldMapContentType_forEachHrmFileExtension(String extension, String expectedContentType) throws Exception {
        MockHttpServletResponse response = executeHrmDownload("Synthetic", "Patient", "Report", extension);

        assertThat(response.getContentType()).isEqualTo(expectedContentType);
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        ContentDisposition parsed = ContentDisposition.parse(response.getHeader("Content-Disposition"));
        assertThat(parsed.getType()).isEqualTo("attachment");
        assertThat(parsed.getFilename()).isEqualTo("Synthetic-Patient-Report" + extension);
    }

    @Test
    @DisplayName("should serve octet-stream with no suffix when the HRM report has no file extension")
    void shouldServeOctetStream_whenHrmReportHasNoExtension() throws Exception {
        MockHttpServletResponse response = executeHrmDownload("Synthetic", "Patient", "Report", null);

        assertThat(response.getContentType()).isEqualTo("application/octet-stream");
        assertThat(ContentDisposition.parse(response.getHeader("Content-Disposition")).getFilename())
                .isEqualTo("Synthetic-Patient-Report");
    }

    @Test
    @DisplayName("should strip surrounding whitespace from the HRM file extension before mapping it")
    void shouldMapContentType_whenHrmExtensionHasSurroundingWhitespace() throws Exception {
        MockHttpServletResponse response = executeHrmDownload("Synthetic", "Patient", "Report", " .PDF\t");

        assertThat(response.getContentType()).isEqualTo("application/pdf");
        assertThat(ContentDisposition.parse(response.getHeader("Content-Disposition")).getFilename())
                .isEqualTo("Synthetic-Patient-Report.PDF");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @DisplayName("should answer 404 with no download headers when the HRM report has no content")
    void shouldAnswerNotFound_whenHrmReportHasNoContent(byte[] content) throws Exception {
        MockHttpServletResponse response = executeHrmDownload("Synthetic", "Patient", "Report", ".pdf", content);

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    private MockHttpServletResponse executeHrmDownload(String lastName, String firstName,
                                                       String reportClass, String extension) throws Exception {
        return executeHrmDownload(lastName, firstName, reportClass, extension,
                "%PDF-1.4".getBytes(StandardCharsets.US_ASCII));
    }

    private MockHttpServletResponse executeHrmDownload(String lastName, String firstName, String reportClass,
                                                       String extension, byte[] content) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/hospitalReportManager/HRMDownloadFile");
        request.setParameter("hash", "abc123");
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoggedInInfo login = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);

        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(eq(login), eq("_hrm"), eq("r"), isNull())).thenReturn(true);
        HRMDocumentDao docDao = mock(HRMDocumentDao.class);
        HRMDocument doc = new HRMDocument();
        doc.setReportFile("synthetic.xml");
        when(docDao.findByHash("abc123")).thenReturn(List.of(42));
        when(docDao.find(Integer.valueOf(42))).thenReturn(doc);
        HRMDocumentToDemographicDao linkDao = mock(HRMDocumentToDemographicDao.class);
        when(linkDao.findByHrmDocumentId(eq(42))).thenReturn(List.of());

        HRMReport report = mock(HRMReport.class);
        when(report.isBinary()).thenReturn(true);
        when(report.getBinaryContent()).thenReturn(content);
        when(report.getLegalLastName()).thenReturn(lastName);
        when(report.getLegalFirstName()).thenReturn(firstName);
        when(report.getFirstReportClass()).thenReturn(reportClass);
        when(report.getFileExtension()).thenReturn(extension);

        try (MockedStatic<ServletActionContext> servlet = mockStatic(ServletActionContext.class);
             MockedStatic<SpringUtils> spring = mockStatic(SpringUtils.class);
             MockedStatic<HRMReportParser> parser = mockStatic(HRMReportParser.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
            spring.when(() -> SpringUtils.getBean(HRMDocumentDao.class)).thenReturn(docDao);
            spring.when(() -> SpringUtils.getBean(HRMDocumentToDemographicDao.class)).thenReturn(linkDao);
            parser.when(() -> HRMReportParser.parseReport(eq(login), eq("synthetic.xml"))).thenReturn(report);

            assertThat(new HRMDownloadFile2Action().execute()).isEqualTo(ActionSupport.NONE);
        }
        return response;
    }
}
