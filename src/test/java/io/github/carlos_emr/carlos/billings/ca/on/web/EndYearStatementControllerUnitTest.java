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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;
import org.springframework.web.bind.MethodArgumentNotValidException;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.billings.ca.on.service.PatientEndYearStatementService.Failure;
import io.github.carlos_emr.carlos.billings.ca.on.service.PatientEndYearStatementService.Reason;
import io.github.carlos_emr.carlos.billings.ca.on.service.PatientEndYearStatementService.Result;
import io.github.carlos_emr.carlos.billings.ca.on.service.PatientEndYearStatementService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.PatientEndYearStatementSummary;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("billing")
@DisplayName("The end-of-year statement of a patient")
class EndYearStatementControllerUnitTest {

    private static final String PAGE = "billing/CA/ON/endYearStatement";

    private final PatientEndYearStatementService statements = mock(PatientEndYearStatementService.class);
    private final EndYearStatementController controller = new EndYearStatementController(statements);
    private final LoggedInInfo user = new LoggedInInfo();
    private final PageMessages messages = PageRequests.messages();
    private final Model model = new ExtendedModelMap();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    private static EndYearStatementForm form(Map<String, Object> fields) {
        return Forms.of(EndYearStatementForm.class, fields);
    }

    /** The form as the page sends it, with the year 2025. */
    private static EndYearStatementForm formOf(String patientNo) {
        return form(Map.of("demographicNoParam", patientNo, "fromDateParam", "2025-01-01",
                "toDateParam", "2025-12-31"));
    }

    private Result statementOf(int patientNo) {
        Demographic patient = new Demographic();
        patient.setDemographicNo(patientNo);
        Result statement = new Result(PatientEndYearStatementSummary.builder()
                .patientNo(String.valueOf(patientNo)).patientName("FAKE-" + patientNo).build(), List.of(), List.of());
        when(statements.findUniquePatient(any(), eq(String.valueOf(patientNo)), any(), any())).thenReturn(patient);
        when(statements.aggregateInvoices(eq(patient), any(), any())).thenReturn(statement);
        return statement;
    }

    private void refuseThePatient(Reason reason) {
        when(statements.findUniquePatient(any(), any(), any(), any())).thenThrow(new Failure(reason));
    }

    @ParameterizedTest
    @ValueSource(strings = {"show", "findPatient", "search", "print"})
    void shouldNeedTheRightToReadBills_forEveryPage(String handler) {
        DeclaredRights.assertNeeds(controller, handler, "r", "_billing");
    }

    @Test
    void shouldFillInThePatientAgain_whenThePageIsShown() {
        assertThat(controller.show(form(Map.of("firstNameParam", "FAKE-Jane", "lastNameParam", "FAKE-Doe",
                "demographic_no", "1")), model)).isEqualTo(PAGE);

        assertThat(model.asMap()).containsOnly(entry("firstNameParamEcho", "FAKE-Jane"),
                entry("lastNameParamEcho", "FAKE-Doe"), entry("patientNameDisplay", "FAKE-Jane FAKE-Doe"),
                entry("demographicNoParamEcho", "1"));
    }

    @Test
    void shouldShowNoName_whenThePageKnowsOnlyHalfOfIt() {
        controller.show(form(Map.of("firstNameParam", "FAKE-Jane")), model);

        assertThat(model.getAttribute("patientNameDisplay")).isEqualTo("");
    }

    @Nested
    @DisplayName("The patient who was chosen on the page of the search")
    class ChosenPatient {

        @Test
        void shouldBeShownWithoutBills_whenThereIsOne() {
            Demographic patient = new Demographic();
            patient.setChartNo("CHART1");
            patient.setHin("9876543225");
            patient.setAddress("1 Main");
            patient.setCity("Hamilton");
            patient.setProvince("CA-ON");
            when(statements.findUniquePatient(user, "1", null, null)).thenReturn(patient);

            assertThat(controller.findPatient(form(Map.of("demographic_no", "1")), user, messages, model))
                    .isEqualTo(PAGE);

            assertThat(model.getAttribute("summary")).extracting("patientNo", "hin", "address")
                    .containsExactly("CHART1", "9876543225", "1 Main Hamilton ON");
        }

        @Test
        void shouldBeReportedAsUnclear_whenThereAreSeveral() {
            refuseThePatient(Reason.PATIENT_NOT_UNIQUE);

            assertThat(controller.findPatient(form(Map.of("lastNameParam", "FAKE-Doe")), user, messages, model))
                    .isEqualTo(PAGE);

            assertThat(messages.errors()).hasSize(1);
            assertThat(model.containsAttribute("summary")).isFalse();
        }
    }

    @Nested
    @DisplayName("The statement on the page")
    class Shown {

        @Test
        void shouldBeNamedForThePrint_whenItIsCreated() {
            Result statement = statementOf(101);

            assertThat(controller.search(formOf("101"), user, messages, model)).isEqualTo(PAGE);

            assertThat(model.asMap()).contains(entry("summary", statement.summary()), entry("result", List.of()),
                    entry("statementDemographicNo", "101"), entry("statementFromDate", "2025-01-01"),
                    entry("statementToDate", "2025-12-31"));
        }

        @Test
        void shouldBeRefused_whenADateIsNoDate() {
            assertThat(controller.search(form(Map.of("fromDateParam", "2025-01-01x")), user, messages, model))
                    .isEqualTo(PAGE);

            assertThat(messages.errors()).containsExactly("Invalid from date. Use yyyy-MM-dd.");
            verifyNoInteractions(statements);
        }

        @Test
        void shouldBeRefused_whenThePatientIsNotFound() {
            refuseThePatient(Reason.PATIENT_NOT_FOUND);

            assertThat(controller.search(formOf(""), user, messages, model)).isEqualTo(PAGE);

            assertThat(messages.errors()).containsExactly("Can't find patient by name.");
        }

        @Test
        void shouldBeReportedAsFailed_whenTheBillsCannotBeRead() {
            statementOf(101);
            when(statements.aggregateInvoices(any(), any(), any())).thenThrow(new Failure(Reason.DATABASE_ERROR));

            assertThat(controller.search(formOf("101"), user, messages, model)).isEqualTo(PAGE);

            assertThat(messages.errors()).singleElement().asString().contains("Error accessing database");
        }
    }

    @Nested
    @DisplayName("The printed statement")
    class Printed {

        @Test
        void shouldBeTheOneOfTheForm_whenThePageShowsNone() throws Exception {
            Result statement = statementOf(101);

            controller.print(formOf("101"), user, messages, response);

            verify(statements).writePdfResponse(any(), any(), same(statement), eq("2025-01-01"), eq("2025-12-31"));
        }

        @Test
        void shouldBeTheOneOnTheScreen_whenTheFormWasChangedSince() throws Exception {
            Result onTheScreen = statementOf(101);
            statementOf(202);

            controller.print(form(Map.of("statementDemographicNo", "101", "statementFromDate", "2025-01-01",
                    "statementToDate", "2025-12-31", "demographicNoParam", "202", "firstNameParam", "FAKE-Jane",
                    "fromDateParam", "2024-01-01", "toDateParam", "2024-12-31")), user, messages, response);

            verify(statements).findUniquePatient(user, "101", null, null);
            verify(statements).writePdfResponse(any(), any(), same(onTheScreen), eq("2025-01-01"), eq("2025-12-31"));
        }

        @Test
        void shouldBeRefused_whenADateIsNoDate() throws Exception {
            controller.print(form(Map.of("toDateParam", "31/12/2025")), user, messages, response);

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getErrorMessage()).isEqualTo("Invalid to date. Use yyyy-MM-dd.");
            verifyNoInteractions(statements);
        }

        @Test
        void shouldBeRefused_whenTheShownStatementHasNoNumberOfAPatient() {
            assertThatThrownBy(() -> PageRequests.call(controller, "print", new MockHttpServletRequest(), response,
                    form(Map.of("statementDemographicNo", "101 OR 1=1")), user, messages))
                    .isInstanceOfSatisfying(MethodArgumentNotValidException.class,
                            failure -> assertThat(failure.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
            verifyNoInteractions(statements);
        }

        @Test
        void shouldBeRefused_whenTheFormNamesNoSinglePatient() throws Exception {
            refuseThePatient(Reason.PATIENT_NOT_FOUND);

            controller.print(formOf(""), user, messages, response);

            assertThat(response.getStatus()).isEqualTo(400);
            verify(statements, never()).writePdfResponse(any(), any(), any(), any(), any());
        }

        @Test
        void shouldBeAnsweredAsAFailureOfTheServer_whenTheBillsCannotBeRead() throws Exception {
            statementOf(101);
            when(statements.aggregateInvoices(any(), any(), any())).thenThrow(new Failure(Reason.DATABASE_ERROR));

            controller.print(formOf("101"), user, messages, response);

            assertThat(response.getStatus()).isEqualTo(500);
            verify(statements, never()).writePdfResponse(any(), any(), any(), any(), any());
        }

        @Test
        void shouldLeaveNoHeaderOfADownload_whenItCannotBeWritten() throws Exception {
            statementOf(101);
            doAnswer(call -> {
                response.setContentType("application/pdf");
                response.setHeader("Content-Disposition", "attachment");
                throw new Failure(Reason.IO_ERROR);
            }).when(statements).writePdfResponse(any(), any(), any(), any(), any());

            controller.print(formOf("101"), user, messages, response);

            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getHeader("Content-Disposition")).isNull();
            assertThat(response.getContentType()).isNull();
        }

        @Test
        void shouldNotBeFollowedByAnErrorPage_whenPartOfItIsSent() throws Exception {
            statementOf(101);
            doAnswer(call -> {
                response.getOutputStream().write("%PDF-partial".getBytes(StandardCharsets.US_ASCII));
                response.flushBuffer();
                throw new Failure(Reason.IO_ERROR);
            }).when(statements).writePdfResponse(any(), any(), any(), any(), any());

            controller.print(formOf("101"), user, messages, response);

            assertThat(response.getContentAsString()).isEqualTo("%PDF-partial");
            assertThat(response.getStatus()).isEqualTo(200);
        }
    }

    @ParameterizedTest
    @EnumSource(value = Reason.class, names = {"DATABASE_ERROR", "IO_ERROR", "PDF_ERROR"})
    void shouldKeepTheValuesOfTheQueryOutOfTheLog_whenTheDatabaseFails(Reason reason) {
        SQLException cause = new SQLException("SELECT FAKE_value FROM FAKE_table");
        cause.addSuppressed(new IllegalStateException("FAKE_patient"));
        when(statements.findUniquePatient(any(), any(), any(), any())).thenThrow(new Failure(reason, cause));

        try (LogCapture logs = LogCapture.forLogger(EndYearStatementController.class)) {
            controller.search(formOf("5692"), user, messages, model);

            assertThat(logs.events()).singleElement().satisfies(event -> assertThat(event.getThrown()).isNull());
            assertThat(logs.messages()).singleElement().asString()
                    .contains("5692", reason.name(), "SQLException", "IllegalStateException")
                    .doesNotContain("FAKE");
        }
    }
}
