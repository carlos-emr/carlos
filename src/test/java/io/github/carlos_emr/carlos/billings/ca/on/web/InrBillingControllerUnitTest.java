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

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.billing.CA.model.BillingInr;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingInrReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.InrBillingUpdateViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingInrCreationService;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrBatchBillingService.BillWriter;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrBatchBillingService.SelectedRow;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrBatchBillingService;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrBillPersister;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrBillingRecordService;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrClaimPersister;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingInrReportViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.InrBillingUpdateViewModel;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard.Scope;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("billing")
@DisplayName("The bills for INR management")
class InrBillingControllerUnitTest {

    private static final String REPORT = "billing/CA/ON/inr/reportINR";

    private final BillingInrReportViewModelAssembler report = mock(BillingInrReportViewModelAssembler.class);
    private final InrBillingUpdateViewModelAssembler editForm = mock(InrBillingUpdateViewModelAssembler.class);
    private final BillingInrCreationService creation = mock(BillingInrCreationService.class);
    private final InrBatchBillingService batches = mock(InrBatchBillingService.class);
    private final InrBillPersister bills = mock(InrBillPersister.class);
    private final InrClaimPersister claims = mock(InrClaimPersister.class);
    private final InrBillingRecordService records = mock(InrBillingRecordService.class);
    private final InrBillingController controller =
            new InrBillingController(report, editForm, creation, batches, bills, claims, records);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final Model model = new ExtendedModelMap();

    @BeforeEach
    void setUp() {
        when(user.getLoggedInProviderNo()).thenReturn("999998");
    }

    @ParameterizedTest
    @CsvSource({"showReport,r,_billing", "create,w,_admin.billing", "showEditForm,w,_billing", "generate,w,_billing",
            "generateForOhip,w,_billing", "update,w,_admin.billing", "delete,w,_admin.billing"})
    void shouldNeedTheRightForBills_forEveryPage(String handler, String level, String object) {
        DeclaredRights.assertNeeds(controller, handler, level, object);
    }

    @Test
    void shouldShowTheReport_withItsModel() {
        BillingInrReportViewModel shown = BillingInrReportViewModel.builder().build();
        when(report.assemble(request, user)).thenReturn(shown);

        assertThat(controller.showReport(request, user, model)).isEqualTo(REPORT);

        assertThat(model.getAttribute("reportInrModel")).isSameAs(shown);
    }

    @Test
    void shouldShowTheEditForm_withItsModel() {
        InrBillingUpdateViewModel shown = InrBillingUpdateViewModel.builder().build();
        when(editForm.assemble(request)).thenReturn(shown);

        assertThat(controller.showEditForm(request, model)).isEqualTo("billing/CA/ON/inr/updateINRbilling");

        assertThat(model.getAttribute("inrUpdateModel")).isSameAs(shown);
    }

    @Nested
    @DisplayName("Adding a patient")
    class Adding {

        private String create(String patientNo) {
            return controller.create(new InrBillForm(patientNo, "FAKE, Jane", "9876543225", "19850615", "999997", "123456",
                    "RMA1", "401", "G271A", "INR management", "33.70", "1"), user, model);
        }

        @Test
        void shouldAddThePatient_inTheNameOfTheUser() {
            assertThat(create(" 1234 ")).isEqualTo("billing/CA/ON/inr/dbINRbilling");

            verify(creation).create(new BillingInrCreationService.Command(1234, "FAKE, Jane", "9876543225", "19850615",
                    "999997", "123456", "RMA1", "999998", "401", "G271A", "INR management", "33.70", "1"));
            assertThat(model.getAttribute("billSaved")).isEqualTo(true);
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = "not-a-number")
        void shouldAddNobody_whenTheFormNamesNoPatient(String patientNo) {
            assertThat(create(patientNo)).isEqualTo("billing/CA/ON/inr/dbINRbilling");

            verifyNoInteractions(creation);
            assertThat(model.asMap()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Changing a row")
    class Changing {

        private static final String ANSWER = "billing/CA/ON/inr/dbUpdateINRbilling";

        private final InrRowForm form = new InrRowForm(" 7 ", "9876543225", "19850615", "A007A", "250");

        @Test
        void shouldChangeTheRow_withTheValuesOfTheForm() {
            assertThat(controller.update(form, model)).isEqualTo(ANSWER);

            verify(records).update(7, new InrBillingRecordService.Change("9876543225", "19850615", "A007A", "250"));
            assertThat(model.asMap()).isEqualTo(Map.of("errorCode", "", "inraction", "update", "billinginr_no", "7"));
        }

        @Test
        void shouldSayWhatIsWrong_oneProblemOnEachLine() {
            when(records.update(anyInt(), any())).thenReturn(List.of("FAKE first.", "FAKE second."));

            controller.update(form, model);

            assertThat(model.getAttribute("errorCode")).isEqualTo("FAKE first.\nFAKE second.");
        }

        @Test
        void shouldDeleteTheRow_byItsNumberAlone() {
            when(records.delete(7)).thenReturn(List.of("FAKE problem."));

            assertThat(controller.delete("7", model)).isEqualTo(ANSWER);

            assertThat(model.asMap()).isEqualTo(Map.of("errorCode", "FAKE problem.", "inraction", "delete", "billinginr_no", "7"));
        }

        @ParameterizedTest
        @CsvSource({"'', Missing billing INR number.", "abc, Invalid billing INR number."})
        void shouldChangeNothing_withoutANumber(String rowNo, String problem) {
            assertThat(controller.update(new InrRowForm(rowNo, null, null, "A007A", "250"), model)).isEqualTo(ANSWER);
            assertThat(controller.delete(rowNo, model)).isEqualTo(ANSWER);

            verifyNoInteractions(records);
            assertThat(model.asMap()).isEqualTo(Map.of("errorCode", problem));
        }

        @Test
        void shouldNameNoValue_inTheTextOfTheForm() {
            assertThat(form).hasToString("InrRowForm");
        }
    }

    @Nested
    @DisplayName("Billing the chosen rows")
    class Generating {

        private final SelectedRow row = new SelectedRow(new BillingInr(), new Demographic());
        private final LocalDate serviceDate = LocalDate.of(2026, 4, 26);

        @BeforeEach
        void setUp() {
            request.setParameter(FormSubmissionGuard.PARAMETER,
                    FormSubmissionGuard.issue(request.getSession(), Scope.INR_BATCH, null));
            request.setParameter("xml_appointment_date", "2026-04-26");
            request.setParameter("inrbilling7", "on");
        }

        private String generate(HttpServletResponse answer) {
            return controller.generate(new InrBatchForm("12", "REF1", "2026/4/27"), user, Locale.CANADA, request, answer, model);
        }

        private String generateForOhip() {
            return controller.generateForOhip(new InrBatchForm("C1", "REF1", null), user, Locale.CANADA, request, response, model);
        }

        /** Writes the bill of a row as the batch would. */
        private void billTheRow() {
            ArgumentCaptor<BillWriter> writer = ArgumentCaptor.forClass(BillWriter.class);
            verify(batches).bill(any(), eq("2026-04-26"), eq(Locale.CANADA), any(), writer.capture());
            writer.getValue().bill(row, serviceDate);
        }

        @Test
        void shouldBillAndCloseTheWindow_whereTheOntarioBillingIsNotUsed() throws Exception {
            assertThat(generate(response)).isNull();

            assertThat(response.getContentAsString()).isEqualTo("<script>self.close();</script>");
            assertThat(response.getContentType()).startsWith("text/html");
            billTheRow();
            verify(bills).persist(row, serviceDate, "12", "REF1", "999998", "2026/4/27");
        }

        @Test
        void shouldReportNoFailure_whenTheBillsAreSavedAndTheWindowCannotBeClosed() throws Exception {
            HttpServletResponse disconnected = mock(HttpServletResponse.class);
            when(disconnected.getWriter()).thenThrow(new IOException("FAKE disconnect"));

            try (LogCapture logs = LogCapture.forLogger(InrBillingController.class)) {
                assertThat(generate(disconnected)).isNull();

                assertThat(logs.messages()).singleElement().asString().startsWith("The bills are saved");
            }
            verify(batches).bill(any(), any(), any(), any(), any());
            verify(disconnected, never()).sendError(anyInt());
        }

        @Test
        void shouldClaimAndGoBackToTheReport_forTheMinistry() {
            assertThat(generateForOhip()).isEqualTo("redirect:/billing/CA/ON/ViewInrReportINR?provider_no=all");

            billTheRow();
            verify(claims).persist(row, serviceDate, "C1", "REF1", "999998");
        }

        @Test
        void shouldBillTheRows_whoseBoxesAreTicked() {
            request.setParameter("inrbilling12", "on");
            request.setParameter("inrbilling3", "on");
            request.setParameter("inrbilling", "on");
            request.setParameter("inrbillingABC", "on");

            generateForOhip();

            verify(batches).bill(eq(new TreeSet<>(Set.of(3, 7, 12))), any(), any(), any(), any());
        }

        @Test
        void shouldEndAsTheFirstTime_whenThePageIsSentAgain() throws Exception {
            generate(response);
            MockHttpServletResponse second = new MockHttpServletResponse();

            assertThat(generate(second)).isNull();

            assertThat(second.getContentAsString()).isEqualTo("<script>self.close();</script>");
            verify(batches, times(1)).bill(any(), any(), any(), any(), any());
        }

        @Test
        void shouldShowTheReportAndTheReason_whenTheBatchIsRefused() throws Exception {
            BillingInrReportViewModel shown = BillingInrReportViewModel.builder().build();
            when(batches.bill(any(), any(), any(), any(), any())).thenReturn("Enter a service date");
            when(report.assembleAfterRefusal(request, user, "Enter a service date")).thenReturn(shown);

            assertThat(generate(response)).isEqualTo(REPORT);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(response.getContentAsString()).isEmpty();
            assertThat(model.getAttribute("reportInrModel")).isSameAs(shown);
        }

        @Test
        void shouldLetTheUserTryAgain_afterARefusal() {
            when(batches.bill(any(), any(), any(), any(), any())).thenReturn("Enter a service date", (String) null);

            assertThat(generateForOhip()).isEqualTo(REPORT);

            assertThat(generateForOhip()).startsWith("redirect:");
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = "not-issued")
        void shouldBillNothing_whenThePageIsUnknown(String token) {
            request.setParameter(FormSubmissionGuard.PARAMETER, token);

            assertThat(generateForOhip()).isEqualTo("common/formSubmissionRefused");

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
            assertThat(request.getAttribute("formSubmissionMessageKey")).isEqualTo("global.formSubmission.stale");
            verifyNoInteractions(batches);
        }

        @Test
        void shouldBillNothing_whenItIsUnknownWhatTheFirstTimeDid() {
            try (FormSubmissionGuard.Claim first = FormSubmissionGuard.attempt(request.getSession(),
                    request.getParameter(FormSubmissionGuard.PARAMETER), Scope.INR_BATCH, null, 0).claim()) {
                first.storageStarted();
            }

            assertThat(generateForOhip()).isEqualTo("common/formSubmissionRefused");

            assertThat(request.getAttribute("formSubmissionMessageKey")).isEqualTo("global.formSubmission.unconfirmed");
            verifyNoInteractions(batches);
        }
    }
}
