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
package io.github.carlos_emr.carlos.report.pageUtil;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.LogLettersDao;
import io.github.carlos_emr.carlos.commn.dao.ReportLettersDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for the request guards in {@link GeneratePatientLettersController} (issue #3963):
 * POST-only, the empty-selection notice, and numeric demographic validation. Letter rendering
 * itself is covered by the browser check in {@code scripts/patient-letters-envelopes-playwright-checks.js}.
 */
@DisplayName("GeneratePatientLettersController")
@Tag("unit")
@Tag("report")
class GeneratePatientLettersControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    private SecurityInfoManager securityInfoManager;
    private ReportLettersDao reportLettersDao;
    private LogLettersDao logLettersDao;
    private io.github.carlos_emr.carlos.report.data.PatientLetterBatchService batches;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        reportLettersDao = mock(ReportLettersDao.class);
        logLettersDao = mock(LogLettersDao.class);
        batches = mock(io.github.carlos_emr.carlos.report.data.PatientLetterBatchService.class);
        registerMock(io.github.carlos_emr.carlos.report.data.PatientLetterBatchService.class, batches);
        loggedInInfo = mock(LoggedInInfo.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(ReportLettersDao.class, reportLettersDao);
        registerMock(LogLettersDao.class, logLettersDao);

        request = new MockHttpServletRequest("POST", "/carlos/report/GenerateLetters");
        request.getSession().setAttribute("user", "999998");
        response = new MockHttpServletResponse();

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);

        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_report"), eq("r"), isNull()))
                .thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    @Test
    @DisplayName("should redisplay the letters page before loading the template when no patient is selected")
    void shouldReturnInput_whenNoPatientsSelected() {
        request.addParameter("reportLetter", "1");

        String result = newController(GeneratePatientLettersController.class).execute();

        assertThat(result).isEqualTo(PageSupport.INPUT);
        assertThat(request.getAttribute(GenerateEnvelopesController.NO_PATIENTS_SELECTED_ATTRIBUTE))
                .isEqualTo(Boolean.TRUE);
        assertThat(response.getContentAsByteArray()).isEmpty();
        verifyNoInteractions(reportLettersDao, logLettersDao, batches);
    }

    @Test
    @DisplayName("should reject GET with 405 before any letter work")
    void shouldReturn405_whenMethodIsGet() {
        request.setMethod("GET");
        request.addParameter("demos", "1");
        request.addParameter("reportLetter", "1");

        String result = newController(GeneratePatientLettersController.class).execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verifyNoInteractions(reportLettersDao, logLettersDao, batches);
    }

    @Test
    @DisplayName("should reject a non-numeric demographic number before loading the template")
    void shouldShowFailure_forInvalidSelection() throws Exception {
        request.addParameter("demos", "1", "../../etc");
        request.addParameter("reportLetter", "1");

        when(batches.generate(eq(loggedInInfo), eq("1"), any(), eq(false), isNull(), isNull(), isNull()))
                .thenThrow(new IllegalArgumentException("Invalid selection"));
        assertThat(newController(GeneratePatientLettersController.class).execute()).isEqualTo(PageSupport.INPUT);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("letterGenerationFailed")).isEqualTo(Boolean.TRUE);
        verifyNoInteractions(reportLettersDao, logLettersDao);
    }

    @Test
    void shouldShowFailure_whenBatchRenderingFails() throws Exception {
        request.addParameter("demos", "1");
        request.addParameter("reportLetter", "7");
        when(batches.generate(eq(loggedInInfo), eq("7"), any(), eq(false), isNull(), isNull(), isNull()))
                .thenThrow(new java.io.IOException("injected failure"));
        assertThat(newController(GeneratePatientLettersController.class).execute()).isEqualTo(PageSupport.INPUT);
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(request.getAttribute("letterGenerationFailed")).isEqualTo(Boolean.TRUE);
        assertThat(response.getContentType()).isNull();
    }

    @Test
    void shouldExplainUncertainCommit_withoutClaimingThatNothingWasSaved() throws Exception {
        request.addParameter("demos", "1");
        request.addParameter("reportLetter", "7");
        when(batches.generate(eq(loggedInInfo), eq("7"), any(), eq(false), isNull(), isNull(), isNull()))
                .thenThrow(new io.github.carlos_emr.carlos.report.data.PatientLetterBatchService.OutcomeUncertainException(new IllegalStateException()));
        assertThat(newController(GeneratePatientLettersController.class).execute()).isEqualTo(PageSupport.INPUT);
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(request.getAttribute("letterGenerationUncertain")).isEqualTo(Boolean.TRUE);
        assertThat(request.getAttribute("letterGenerationFailed")).isNull();
    }

    @Test
    void shouldStreamCompleteBatch_whenGenerationSucceeds() throws Exception {
        request.addParameter("demos", "1");
        request.addParameter("reportLetter", "7");
        byte[] pdf = "%PDF-fixture".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        when(batches.generate(eq(loggedInInfo), eq("7"), any(), eq(false), isNull(), isNull(), isNull())).thenReturn(pdf);
        assertThat(newController(GeneratePatientLettersController.class).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getContentType()).isEqualTo("application/pdf");
        assertThat(response.getContentAsByteArray()).isEqualTo(pdf);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldWarnWithoutRetryingBatch_whenDownloadFails(boolean committed) throws Exception {
        response = new MockHttpServletResponse() {
            @Override public jakarta.servlet.ServletOutputStream getOutputStream() {
                return new jakarta.servlet.ServletOutputStream() {
                    @Override public boolean isReady() { return true; }
                    @Override public void setWriteListener(jakarta.servlet.WriteListener listener) { }
                    @Override public void write(int value) throws java.io.IOException {
                        setCommitted(committed);
                        throw new java.io.IOException("injected download failure");
                    }
                };
            }
        };
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        request.addParameter("demos", "1");
        request.addParameter("reportLetter", "7");
        when(batches.generate(eq(loggedInInfo), eq("7"), any(), eq(false), isNull(), isNull(), isNull()))
                .thenReturn("%PDF-fixture".getBytes(java.nio.charset.StandardCharsets.US_ASCII));

        assertThat(newController(GeneratePatientLettersController.class).execute()).isEqualTo(committed ? PageSupport.NONE : PageSupport.INPUT);
        assertThat(response.getStatus()).isEqualTo(committed ? 200 : 500);
        assertThat(request.getAttribute("letterGenerationUncertain")).isEqualTo(committed ? null : Boolean.TRUE);
        assertThat(request.getAttribute("letterGenerationFailed")).isNull();
        if (!committed) {
            assertThat(response.getContentType()).isNull();
            assertThat(response.getHeader("Content-Disposition")).isNull();
        }
        org.mockito.Mockito.verify(batches).generate(eq(loggedInInfo), eq("7"), any(), eq(false), isNull(), isNull(), isNull());
    }

    @Test
    @DisplayName("should throw SecurityException without _report read")
    void shouldThrowSecurityException_whenReportPrivilegeMissing() {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_report"), eq("r"), isNull()))
                .thenReturn(false);

        var action = newController(GeneratePatientLettersController.class);
        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_report)");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "BUSY, 503",
            "NOT_PRINTABLE, 500",
            "TOO_MANY_PAGES, 500"
    })
    void shouldMapRenderReasonToHttpStatus_whenRenderingFails(
            io.github.carlos_emr.carlos.report.letter.PatientLetterRenderException.Reason reason,
            int expectedStatus) throws Exception {
        request.addParameter("demos", "1");
        request.addParameter("reportLetter", "7");
        when(batches.generate(eq(loggedInInfo), eq("7"), any(), eq(false), isNull(), isNull(), isNull()))
                .thenThrow(new io.github.carlos_emr.carlos.report.letter.PatientLetterRenderException(reason));

        assertThat(newController(GeneratePatientLettersController.class).execute()).isEqualTo(PageSupport.INPUT);
        assertThat(response.getStatus()).isEqualTo(expectedStatus);
        assertThat(request.getAttribute("letterGenerationFailed")).isEqualTo(Boolean.TRUE);
        assertThat(response.getContentType()).isNull();
    }
}
