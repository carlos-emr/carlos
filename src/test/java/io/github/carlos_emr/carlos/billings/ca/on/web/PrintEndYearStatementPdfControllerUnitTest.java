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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.util.Date;
import java.util.HashMap;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.PatientEndYearStatementSummary;
import io.github.carlos_emr.carlos.billings.ca.on.service.PatientEndYearStatementService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;

import java.util.List;
import java.util.Map;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.mockito.Mockito.never;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link PrintEndYearStatementPdfController}.
 *
 * @since 2026-04-27
 */
@DisplayName("PrintEndYearStatementPdfController")
@Tag("unit")
@Tag("billing")
class PrintEndYearStatementPdfControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private LoggedInInfo mockLoggedInInfo;
    @Mock private PatientEndYearStatementService mockService;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;
    /** The form of the controller that was made last. */
    private Map<String, Object> form;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();
        mockRequest.setMethod("POST");

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("r"), isNull()))
                .thenReturn(true);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    /** The statement page's form, as its Print PDF button posts it. */
    private PrintEndYearStatementPdfController formAction(PrintEndYearStatementPdfController action, String demographicNo) {
        form = new HashMap<>();
        form.put("demographicNoParam", demographicNo);
        form.put("fromDateParam", "2025-01-01");
        form.put("toDateParam", "2025-12-31");
        return action;
    }

    private PatientEndYearStatementSummary statementFor(String demographicNo) throws Exception {
        Demographic patient = new Demographic();
        patient.setDemographicNo(Integer.valueOf(demographicNo));
        PatientEndYearStatementSummary summary = PatientEndYearStatementSummary.builder()
                .patientNo(demographicNo).patientName("FAKE-" + demographicNo).build();
        when(mockService.findUniquePatient(any(), eq(demographicNo), any(), any())).thenReturn(patient);
        when(mockService.aggregateInvoices(eq(patient), any(), any()))
                .thenReturn(new PatientEndYearStatementService.Result(summary, List.of(), List.of()));
        return summary;
    }

    @Test
    void shouldStreamThisFormsPatientsStatement_whenAnotherWindowSearchedAnotherPatient() throws Exception {
        PatientEndYearStatementSummary thisPatient = statementFor("101");
        // What the old code printed: the statement another window had searched last.
        mockRequest.getSession(true).setAttribute("summary", statementFor("202"));

        PrintEndYearStatementPdfController action = formAction(
                new PrintEndYearStatementPdfController(mockSecurityInfoManager, mockService), "101");
        // NONE terminates direct-response processing after the binary write
        assertThat(action.execute(mockRequest, mockResponse, Forms.of(PrintEndYearStatementPdfForm.class, form), PageRequests.messages())).isEqualTo("none");

        verify(mockService, times(1)).writePdfResponse(any(), any(), org.mockito.ArgumentMatchers.argThat(value -> value.summary() == thisPatient), eq("2025-01-01"), eq("2025-12-31"));
    }

    @Test
    void shouldPrintTheStatementOnScreen_whenTheFieldsWereChangedSinceItWasCreated() throws Exception {
        PatientEndYearStatementSummary onScreen = statementFor("101");
        statementFor("202");
        PrintEndYearStatementPdfController action = new PrintEndYearStatementPdfController(mockSecurityInfoManager, mockService);
        Map<String, Object> actionForm = new HashMap<>();
        // The statement Create Statement showed...
        actionForm.put("statementDemographicNo", "101");
        actionForm.put("statementFromDate", "2025-01-01");
        actionForm.put("statementToDate", "2025-12-31");
        // ...and the fields above it, changed since without creating it again.
        actionForm.put("demographicNoParam", "202");
        actionForm.put("fromDateParam", "2024-01-01");
        actionForm.put("toDateParam", "2024-12-31");

        assertThat(action.execute(mockRequest, mockResponse, Forms.of(PrintEndYearStatementPdfForm.class, actionForm), PageRequests.messages())).isEqualTo("none");

        verify(mockService).findUniquePatient(any(), eq("101"), isNull(), isNull());
        verify(mockService, times(1)).writePdfResponse(any(), any(), org.mockito.ArgumentMatchers.argThat(value -> value.summary() == onScreen), eq("2025-01-01"), eq("2025-12-31"));
    }

    @Test
    void shouldSendBadRequest_whenTheShownStatementNamesNoChartNumber() throws Exception {
        PrintEndYearStatementPdfController action = formAction(
                new PrintEndYearStatementPdfController(mockSecurityInfoManager, mockService), "101");
        form.put("statementDemographicNo", "101 OR 1=1");

        assertThat(action.execute(mockRequest, mockResponse, Forms.of(PrintEndYearStatementPdfForm.class, form), PageRequests.messages())).isEqualTo("none");

        assertThat(mockResponse.getStatus()).isEqualTo(400);
        verifyNoInteractions(mockService);
    }

    @Test
    void shouldSendServerError_whenTotallingTheStatementFails() throws Exception {
        Demographic patient = new Demographic();
        patient.setDemographicNo(101);
        when(mockService.findUniquePatient(any(), eq("101"), any(), any())).thenReturn(patient);
        when(mockService.aggregateInvoices(eq(patient), any(), any()))
                .thenThrow(new PatientEndYearStatementService.Failure(
                        PatientEndYearStatementService.Reason.DATABASE_ERROR));
        PrintEndYearStatementPdfController action = formAction(
                new PrintEndYearStatementPdfController(mockSecurityInfoManager, mockService), "101");

        assertThat(action.execute(mockRequest, mockResponse, Forms.of(PrintEndYearStatementPdfForm.class, form), PageRequests.messages())).isEqualTo("none");

        // The server's failure, not a bad request.
        assertThat(mockResponse.getStatus()).isEqualTo(500);
        verify(mockService, never()).writePdfResponse(any(), any(), any(), any(), any());
    }

    @Test
    void shouldSendBadRequest_whenTheFormNamesNoSinglePatient() throws Exception {
        when(mockService.findUniquePatient(any(), any(), any(), any()))
                .thenThrow(new PatientEndYearStatementService.Failure(
                        PatientEndYearStatementService.Reason.PATIENT_NOT_FOUND));
        mockRequest.getSession(true).setAttribute("summary",
                PatientEndYearStatementSummary.builder().patientNo("202").build());
        PrintEndYearStatementPdfController action = formAction(
                new PrintEndYearStatementPdfController(mockSecurityInfoManager, mockService), "");

        assertThat(action.execute(mockRequest, mockResponse, Forms.of(PrintEndYearStatementPdfForm.class, form), PageRequests.messages())).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        verify(mockService, never()).writePdfResponse(any(), any(), any(), any(), any());
    }

    @Test
    void shouldSendBadRequest_whenADateIsMalformed() throws Exception {
        PrintEndYearStatementPdfController action = formAction(
                new PrintEndYearStatementPdfController(mockSecurityInfoManager, mockService), "101");
        form.put("toDateParam", "31/12/2025");

        assertThat(action.execute(mockRequest, mockResponse, Forms.of(PrintEndYearStatementPdfForm.class, form), PageRequests.messages())).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        verifyNoInteractions(mockService);
    }

    @Test
    void shouldSendServerError_whenWritePdfThrows() throws Exception {
        statementFor("101");
        doThrow(
                new PatientEndYearStatementService.Failure(
                        PatientEndYearStatementService.Reason.IO_ERROR))
                .when(mockService).writePdfResponse(any(), any(), any(), any(), any());

        PrintEndYearStatementPdfController action = formAction(
                new PrintEndYearStatementPdfController(mockSecurityInfoManager, mockService), "101");

        mockResponse.setContentType("application/pdf");
        mockResponse.setHeader("Content-Disposition", "attachment");
        assertThat(action.execute(mockRequest, mockResponse, Forms.of(PrintEndYearStatementPdfForm.class, form), PageRequests.messages())).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(500);
        assertThat(mockResponse.getHeader("Content-Disposition")).isNull();
        assertThat(mockResponse.getContentType()).isNull();
    }

    @Test
    void shouldAvoidAppendingAnErrorPage_whenOutputFailureOccursAfterCommit() throws Exception {
        statementFor("101");
        mockResponse.getOutputStream().write("%PDF-partial".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        mockResponse.flushBuffer();
        doThrow(new PatientEndYearStatementService.Failure(
                PatientEndYearStatementService.Reason.IO_ERROR))
                .when(mockService).writePdfResponse(any(), any(), any(), any(), any());

        var action = formAction(new PrintEndYearStatementPdfController(mockSecurityInfoManager, mockService), "101");
        assertThat(action.execute(mockRequest, mockResponse, Forms.of(PrintEndYearStatementPdfForm.class, form), PageRequests.messages())).isEqualTo("none");
        assertThat(mockResponse.getContentAsString()).isEqualTo("%PDF-partial");
        assertThat(mockResponse.getStatus()).isEqualTo(200);
    }

    @Test
    void shouldThrowSecurityException_whenLackingBillingReadPrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("r"), isNull()))
                .thenReturn(false);

        PrintEndYearStatementPdfController action =
                new PrintEndYearStatementPdfController(mockSecurityInfoManager, mockService);
        assertThatThrownBy(() -> action.execute(mockRequest, mockResponse, Forms.of(PrintEndYearStatementPdfForm.class, Map.of()), PageRequests.messages()))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_billing");
    }
}
