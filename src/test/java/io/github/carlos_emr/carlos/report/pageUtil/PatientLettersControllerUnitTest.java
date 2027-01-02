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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.mockito.stubbing.OngoingStubbing;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.data.DemographicNameAgeString;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.PatientLetterBatchService;
import io.github.carlos_emr.carlos.report.letter.PatientLetterRenderException;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateService;
import io.github.carlos_emr.carlos.report.service.PatientEnvelopePdfService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Letters and envelopes for the ticked patients: an empty selection never reaches the generators (issue #3963), and
 * after a failure the page says whether letters may have been filed.
 */
@DisplayName("PatientLettersController")
@Tag("unit")
@Tag("report")
class PatientLettersControllerUnitTest {

    private static final String PAGE = "/WEB-INF/jsp/report/GenerateLetters.jsp";
    private static final byte[] PDF = "%PDF-fixture".getBytes(StandardCharsets.US_ASCII);

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final PatientLetterTemplateService templates = mock(PatientLetterTemplateService.class);
    private final PatientLetterBatchService letters = mock(PatientLetterBatchService.class);
    private final PatientEnvelopePdfService envelopes = mock(PatientEnvelopePdfService.class);
    private final PatientLettersController controller =
            new PatientLettersController(templates, letters, envelopes, rights);
    private PageServletFixture pages;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<DemographicNameAgeString> demographicNames;

    @BeforeEach
    void setUp() {
        DemographicNameAgeString lookup = mock(DemographicNameAgeString.class);
        when(lookup.getNameAgeSexHashtable(any(), any())).thenReturn(Map.of());
        demographicNames = mockStatic(DemographicNameAgeString.class);
        demographicNames.when(DemographicNameAgeString::getInstance).thenReturn(lookup);
        pages = PageServletFixture.with(rights, PatientLettersController.class, () -> controller);
        when(rights.hasPrivilege(any(), eq("_report"), eq("r"), any())).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        if (demographicNames != null) {
            demographicNames.close();
        }
        pages.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"open", "generate", "printEnvelopes"})
    void shouldNeedTheRightToReports_forEachAddress(String handler) {
        DeclaredRights.assertNeeds(controller, handler, "r", "_report");
    }

    @ParameterizedTest
    @CsvSource({"POST,GenerateLetters", "GET,GenerateEnvelopes", "GET,ViewGenerateLetters"})
    void shouldRefuse_withoutTheRightToReports(String method, String address) throws Exception {
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(false);

        assertThat(send(method, address, "demos", "1", "reportLetter", "7").getStatus()).isEqualTo(403);
        verifyNoInteractions(letters, envelopes, templates);
    }

    @ParameterizedTest
    @CsvSource({"GET,GenerateLetters", "HEAD,GenerateLetters", "POST,GenerateEnvelopes"})
    void shouldReturn405_beforeAnyLetterWork(String method, String address) throws Exception {
        assertThat(send(method, address, "demos", "1", "reportLetter", "7").getStatus()).isEqualTo(405);
        verifyNoInteractions(letters, envelopes, templates);
    }

    @ParameterizedTest
    @CsvSource({"POST,GenerateLetters", "GET,GenerateEnvelopes"})
    void shouldSayThatNobodyIsSelected_withoutPatients(String method, String address) throws Exception {
        assertPage(send(method, address, "reportLetter", "1"), 200, "noPatientsSelected");
        verifyNoInteractions(letters);
        verify(envelopes, never()).print(any(), any());
    }

    @Test
    void shouldStreamCompleteBatch_whenGenerationSucceeds() throws Exception {
        generates().thenReturn(PDF);

        send("POST", "GenerateLetters", "demos", "1", "demos", "2", "reportLetter", "7", "addFollowUp", "ON",
                "followupType", "FLUF", "followupValue", "L1", "message", "FAKE, comment");

        assertThat(response.getContentType()).isEqualTo("application/pdf;charset=UTF-8");
        assertThat(response.getContentAsByteArray()).isEqualTo(PDF);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getDateHeader("Expires")).isZero();
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Content-Disposition")).isEqualTo("inline; filename=GeneratedLetters.pdf");
        verify(letters).generate(any(), eq("7"), aryEq(new String[]{"1", "2"}), eq(true), eq("FLUF"), eq("L1"),
                eq("FAKE, comment"));
    }

    @Test
    void shouldRecordNoFollowUp_whenItsBoxIsNotTicked() throws Exception {
        generates().thenReturn(PDF);

        send("POST", "GenerateLetters", "demos", "1", "reportLetter", "7");

        verify(letters).generate(any(), eq("7"), aryEq(new String[]{"1"}), eq(false), isNull(), isNull(), isNull());
    }

    @ParameterizedTest
    @CsvSource({"BUSY,503", "NOT_PRINTABLE,500", "TOO_MANY_PAGES,500"})
    void shouldMapRenderReasonToHttpStatus_whenRenderingFails(PatientLetterRenderException.Reason reason, int status)
            throws Exception {
        generates().thenThrow(new PatientLetterRenderException(reason));

        assertPage(send("POST", "GenerateLetters", "demos", "1", "reportLetter", "7"), status, "letterGenerationFailed");
    }

    @Test
    void shouldShowFailure_whenTheBatchCannotBeMade() throws Exception {
        generates().thenThrow(new IllegalArgumentException("Invalid selection"), new IOException("injected failure"));

        assertPage(send("POST", "GenerateLetters", "demos", "../../etc"), 400, "letterGenerationFailed");
        assertPage(send("POST", "GenerateLetters", "demos", "1"), 500, "letterGenerationFailed");
    }

    @Test
    void shouldExplainUncertainCommit_withoutClaimingThatNothingWasSaved() throws Exception {
        generates().thenThrow(new PatientLetterBatchService.OutcomeUncertainException(new IllegalStateException()));

        assertPage(send("POST", "GenerateLetters", "demos", "1"), 500, "letterGenerationUncertain");
    }

    /** The right to file a document in the chart of a patient is asked for by the batch. */
    @Test
    void shouldLetARefusedRightGo_toThePageForIt() throws Exception {
        generates().thenThrow(new SecurityException("missing required sec object (_edoc)"));

        assertThat(send("POST", "GenerateLetters", "demos", "1").getStatus()).isEqualTo(403);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldWarnWithoutRetryingBatch_whenDownloadFails(boolean committed) throws Exception {
        generates().thenReturn(PDF);
        ExtendedModelMap model = new ExtendedModelMap();
        response = brokenDownload(committed);

        String page = controller.generate(new PatientLettersForm(List.of("1"), "7", null, null, null, null),
                mock(LoggedInInfo.class), new MockHttpServletRequest(), model, response);

        assertBroken(page, committed, model, "letterGenerationUncertain");
        assertThat(model).doesNotContainKey("letterGenerationFailed");
        verify(letters).generate(any(), eq("7"), any(), eq(false), isNull(), isNull(), isNull());
    }

    @Test
    void shouldStreamEnvelopes_forEveryTickedPatient() throws Exception {
        List<Demographic> addressees = List.of(new Demographic(), new Demographic());
        when(envelopes.find(any(), eq(List.of("1", "2")))).thenReturn(addressees);
        when(envelopes.print(any(), eq(addressees))).thenReturn(PDF);

        send("GET", "GenerateEnvelopes", "demos", "1", "demos", "2");

        assertThat(response.getContentType()).isEqualTo("application/pdf;charset=UTF-8");
        assertThat(response.getContentAsByteArray()).isEqualTo(PDF);
        assertThat(response.getContentLength()).isEqualTo(PDF.length);
        assertThat(response.getHeader("Content-Disposition"))
                .matches("filename=\"envelopePDF-\\d{4}-\\d\\d-\\d\\d\\.\\d\\d\\.\\d\\d\\.\\d\\d\\.pdf\"");
    }

    @Test
    void shouldPrintNoEnvelope_whenOnePatientGetsNone() throws Exception {
        when(envelopes.find(any(), any())).thenReturn(List.of(new Demographic()));

        assertPage(send("GET", "GenerateEnvelopes", "demos", "1", "demos", "abc"), 400, "letterSelectionIncomplete");
        verify(envelopes, never()).print(any(), any());
    }

    @Test
    void shouldShowFailure_whenAnAddressCannotBePrinted() throws Exception {
        when(envelopes.find(any(), any())).thenReturn(List.of(new Demographic()));
        when(envelopes.print(any(), any())).thenThrow(new IllegalArgumentException("FAKE"));

        assertPage(send("GET", "GenerateEnvelopes", "demos", "1"), 500, "envelopeGenerationFailed");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRenderFailureOnlyBeforeCommit_whenEnvelopeDownloadFails(boolean committed) {
        when(envelopes.find(any(), any())).thenReturn(List.of(new Demographic()));
        when(envelopes.print(any(), any())).thenReturn(PDF);
        ExtendedModelMap model = new ExtendedModelMap();
        response = brokenDownload(committed);

        String page = controller.printEnvelopes(new PatientLettersForm(List.of("1"), null, null, null, null, null),
                mock(LoggedInInfo.class), new MockHttpServletRequest(), model, response);

        assertBroken(page, committed, model, "envelopeGenerationFailed");
    }

    private void assertBroken(String page, boolean committed, ExtendedModelMap model, String notice) {
        assertThat(page).isEqualTo(committed ? null : "report/GenerateLetters");
        assertThat(response.getStatus()).isEqualTo(committed ? 200 : 500);
        assertThat(model.get(notice)).isEqualTo(committed ? null : true);
        if (!committed) {
            assertThat(response.getContentType()).isNull();
            assertThat(response.getHeader("Content-Disposition")).isNull();
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        }
    }

    private void assertPage(MockHttpServletResponse answer, int status, String notice) {
        assertThat(answer.getForwardedUrl()).isEqualTo(PAGE);
        assertThat(answer.getStatus()).isEqualTo(status);
        assertThat(answer.getContentType()).isNull();
        assertThat(answer.getContentAsByteArray()).isEmpty();
        assertThat(List.of("noPatientsSelected", "letterGenerationFailed", "letterGenerationUncertain",
                "letterSelectionIncomplete", "envelopeGenerationFailed"))
                .filteredOn(name -> request.getAttribute(name) != null).containsExactly(notice);
        assertThat(request.getAttribute("letterTemplates")).isNotNull();
    }

    private OngoingStubbing<byte[]> generates() throws Exception {
        return when(letters.generate(any(), any(), any(), anyBoolean(), any(), any(), any()));
    }

    private static MockHttpServletResponse brokenDownload(boolean committed) {
        return new MockHttpServletResponse() {
            @Override
            public ServletOutputStream getOutputStream() {
                return new ServletOutputStream() {
                    @Override
                    public boolean isReady() {
                        return true;
                    }

                    @Override
                    public void setWriteListener(WriteListener listener) {
                        throw new UnsupportedOperationException("the letters are written at once");
                    }

                    @Override
                    public void write(int value) throws IOException {
                        setCommitted(committed);
                        throw new IOException("injected download failure");
                    }
                };
            }
        };
    }

    private MockHttpServletResponse send(String method, String address, String... fields) throws Exception {
        request = pages.signedIn(method, "/report/" + address);
        for (int i = 0; i < fields.length; i += 2) {
            request.addParameter(fields[i], fields[i + 1]);
        }
        response = pages.send(request);
        return response;
    }
}
