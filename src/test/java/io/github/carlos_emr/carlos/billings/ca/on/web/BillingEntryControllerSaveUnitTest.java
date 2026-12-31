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

import java.lang.reflect.Method;
import java.util.List;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingEditWithApptNoViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnFormViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnReviewViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingShortcutPg1ViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingClaimHeaderDto;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingClaimSubmissionService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingClaimSubmissionService.BillingClaimSubmission;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingClaimSubmissionService.Payment;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingClaimSubmissionService.SaveResult;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRecordService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRecordService.UnbillOutcome;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnReviewDiagPersister;
import io.github.carlos_emr.carlos.billings.ca.on.service.ReplacedBillRemovalService;
import io.github.carlos_emr.carlos.billings.ca.on.service.ReviewedBillService;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The four ways to save the bill of the review page, with the services that save it. */
@Tag("unit")
@Tag("billing")
@DisplayName("Saving a reviewed bill")
class BillingEntryControllerSaveUnitTest extends CarlosUnitTestBase {

    private static final String RESULT = "billing/CA/ON/billingONSave";
    private static final String PRINT = "billing/CA/ON/billingONSavePrintInvoice";
    private static final String REFUSED = "common/formSubmissionRefused";

    private final BillingClaimSubmissionService claims = mock(BillingClaimSubmissionService.class);
    private final BillingCorrectionRecordService corrections = mock(BillingCorrectionRecordService.class);
    private final UserPropertyDAO preferences = mock(UserPropertyDAO.class);
    private final RecordingTransactionManager transactions = new RecordingTransactionManager();
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final BillingEntryController controller = new BillingEntryController(mock(BillingOnFormViewModelAssembler.class),
            mock(BillingEditWithApptNoViewModelAssembler.class), mock(BillingShortcutPg1ViewModelAssembler.class),
            mock(BillingOnReviewDiagPersister.class), mock(BillingOnReviewViewModelAssembler.class),
            new ReviewedBillService(claims, new ReplacedBillRemovalService(mock(BillingDao.class), corrections), transactions),
            preferences);
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/billing/CA/ON/BillingONSave");
    private MockHttpServletResponse response = new MockHttpServletResponse();
    private Model model = new ExtendedModelMap();

    /** A review page of patient 42 whose bill is saved as number 4321. */
    @BeforeEach
    void review() {
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        request.setParameter("demographic_no", "42");
        request.setParameter("xml_billtype", "HCP");
        request.setParameter("payeename", "");
        request.setParameter("curBillForm", "ON");
        request.setParameter(FormSubmissionGuard.PARAMETER, FormSubmissionGuard.issue(request.getSession(),
                FormSubmissionGuard.Scope.BILLING_ON_SAVE, "42"));
        when(claims.getSubmission(any(HttpServletRequest.class), any(Payment.class)))
                .thenReturn(new BillingClaimSubmission(new BillingClaimHeaderDto(), List.of()));
        when(claims.saveBillingWithExtAndPayee(any(BillingClaimSubmission.class), any(), anyString(), any(), any()))
                .thenReturn(new SaveResult(true, 4321));
        when(claims.getApptStatus("880")).thenReturn("t");
        when(claims.updateApptStatus(eq("880"), any(), eq("999998"))).thenReturn(true);
    }

    private String save() {
        response = new MockHttpServletResponse();
        model = new ExtendedModelMap();
        return controller.save(request, response, user, model);
    }

    private void assertSaved(String page) {
        assertThat(page).isEqualTo(RESULT);
        assertThat(model.asMap()).containsEntry("billingNo", 4321).doesNotContainKeys("billingFailed", "billingFailureReason");
    }

    private void assertNotSaved(String page) {
        assertThat(page).isEqualTo(RESULT);
        assertThat(model.asMap()).containsEntry("billingFailed", true).doesNotContainKey("billingNo");
    }

    private void verifySaves(int times) {
        verify(claims, times(times)).saveBillingWithExtAndPayee(any(BillingClaimSubmission.class), any(), anyString(), any(), any());
    }

    // -- The four buttons

    @ParameterizedTest
    @ValueSource(strings = {"save", "saveAndAddAnother", "saveAndPrint", "settleAndPrint"})
    void shouldNeedTheRightToChangeBills_andAPost(String handler) {
        DeclaredRights.assertNeeds(controller, handler, "w", "_billing");
        Method method = Stream.of(BillingEntryController.class.getMethods()).filter(m -> m.getName().equals(handler)).findFirst().orElseThrow();
        assertThat(method.getAnnotation(PostMapping.class)).isNotNull();
    }

    @Test
    void shouldCloseTheWindow_afterSave() {
        assertSaved(save());

        verify(claims).saveBillingWithExtAndPayee(any(BillingClaimSubmission.class), eq(request), eq("HCP"), any(), eq(Payment.AS_ENTERED));
        assertThat(model.asMap()).doesNotContainKeys("addAnotherBill", "safeUrlBack");
    }

    @Test
    void shouldGoBackToTheForm_afterSaveAndAddAnother() {
        request.setParameter("url_back", "/carlos/billing/CA/ON/billingON?billRegion=ON");

        assertSaved(controller.saveAndAddAnother(request, response, user, model));

        verify(claims).getSubmission(request, Payment.AS_ENTERED);
        assertThat(model.asMap()).containsEntry("addAnotherBill", true)
                .containsEntry("safeUrlBack", "/carlos/billing/CA/ON/billingON?billRegion=ON");
    }

    @Test
    void shouldPrintTheInvoice_afterSaveAndPrint() {
        assertThat(controller.saveAndPrint(request, response, user, model)).isEqualTo(PRINT);

        assertThat(model.getAttribute("billingNo")).isEqualTo(4321);
        verify(claims).getSubmission(request, Payment.AS_ENTERED);
        verify(claims).saveBillingWithExtAndPayee(any(BillingClaimSubmission.class), eq(request), eq("HCP"), any(), eq(Payment.AS_ENTERED));
    }

    @Test
    void shouldRecordThePaymentInFull_whenSettling() {
        assertThat(controller.settleAndPrint(request, response, user, model)).isEqualTo(PRINT);

        assertThat(model.getAttribute("billingNo")).isEqualTo(4321);
        verify(claims).getSubmission(request, Payment.IN_FULL);
        verify(claims).saveBillingWithExtAndPayee(any(BillingClaimSubmission.class), eq(request), eq("HCP"), any(), eq(Payment.IN_FULL));
    }

    /** The page of an earlier version names what to do in a field; Back to Edit must not save. */
    @Test
    void shouldNotAnswer_whenAFieldNamesTheOperation() throws NoSuchMethodException {
        PostMapping mapping = BillingEntryController.class.getMethod("save", HttpServletRequest.class,
                jakarta.servlet.http.HttpServletResponse.class, LoggedInInfo.class, Model.class).getAnnotation(PostMapping.class);

        assertThat(mapping.params()).containsExactly("!billingAction");
    }

    // -- The form for the workload management

    @Test
    void shouldGoOnToTheChosenForm_whenTheUserHasOneForTheWorkload() {
        request.setParameter("url_back", "/carlos/billing/CA/ON/billingON?billRegion=ON&curBillForm=ON");
        chooseWorkloadForm("PRI");

        assertThat(save()).isEqualTo("billing/CA/ON/billingONSaveWorkloadRedirect");

        assertThat(String.valueOf(model.getAttribute("workloadUrlBack")))
                .isEqualTo("/carlos/billing/CA/ON/billingON?billRegion=ON&curBillForm=ON&curBillForm=PRI");
    }

    @Test
    void shouldNameNoAddress_whenTheFormGaveNoneThatIsSafe() {
        request.setParameter("url_back", "https://example.org");
        chooseWorkloadForm("PRI");

        assertThat(save()).isEqualTo("billing/CA/ON/billingONSaveWorkloadRedirect");

        assertThat(model.asMap()).doesNotContainKey("workloadUrlBack");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "ON"})
    void shouldCloseTheWindow_whenTheFormOfTheWorkloadIsTheSame(String form) {
        chooseWorkloadForm(form);

        assertSaved(save());
    }

    @Test
    void shouldPrint_whateverFormIsChosenForTheWorkload() {
        chooseWorkloadForm("PRI");

        assertThat(controller.saveAndPrint(request, response, user, model)).isEqualTo(PRINT);
    }

    private void chooseWorkloadForm(String form) {
        UserProperty chosen = new UserProperty();
        chosen.setValue(form);
        when(preferences.getProp("999998", UserProperty.WORKLOAD_MANAGEMENT)).thenReturn(chosen);
    }

    // -- Where the window goes back to

    @ParameterizedTest
    @ValueSource(strings = {
            "//example.org/x",         // another host
            "https://example.org",
            "/path/../../etc/passwd",
            "/path\\with\\backslash",
            "/path\rwith\rcr",
            "/path\nwith\nlf"
    })
    void shouldGoBackNowhere_whenTheAddressIsNotOneOfThisServer(String address) {
        request.setParameter("url_back", address);

        assertSaved(controller.saveAndAddAnother(request, response, user, model));

        assertThat(model.getAttribute("safeUrlBack")).isEqualTo("");
    }

    // -- One bill for each review page (#4225)

    @Test
    void shouldSaveOnce_whenOneReviewIsSentTwice() {
        request.setParameter("appointment_no", "880");

        assertSaved(save());
        assertSaved(save());

        verifySaves(1);
        verify(claims, times(1)).updateApptStatus(eq("880"), any(), eq("999998"));
        assertThat(transactions.commits).isEqualTo(1);
        logActionMock.verify(() -> LogAction.addLog(user, LogConst.ADD, LogConst.CON_BILLING, "4321", "42", null), times(1));
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    void shouldPrintTheFirstBill_whenSaveAndPrintIsSentTwice() {
        controller.saveAndPrint(request, response, user, model);
        model = new ExtendedModelMap();

        assertThat(controller.saveAndPrint(request, response, user, model)).isEqualTo(PRINT);

        assertThat(model.getAttribute("billingNo")).isEqualTo(4321);
        verifySaves(1);
    }

    @Test
    void shouldSaveOneBill_whenTwoButtonsOfOneReviewArePressed() {
        assertSaved(save());

        assertThat(controller.settleAndPrint(request, response, user, model)).isEqualTo(PRINT);

        verifySaves(1);
    }

    @Test
    void shouldRefuse_whenTheTokenIsForAnotherPatient() {
        request.setParameter("demographic_no", "43");

        assertThat(save()).isEqualTo(REFUSED);

        assertThat(response.getStatus()).isEqualTo(409);
        verifyNoInteractions(claims);
    }

    @Test
    void shouldSave_withoutAToken() {
        request.removeParameter(FormSubmissionGuard.PARAMETER);

        assertSaved(save());
    }

    // -- All or nothing, and once more after a failure

    @Test
    @Tag("release-review")
    void shouldSaveAllOfIt_whenTheSecondAttemptFollowsAFailedAppointment() {
        request.setParameter("appointment_no", "880");
        when(claims.updateApptStatus(eq("880"), any(), eq("999998")))
                .thenThrow(new IllegalStateException("no database")).thenReturn(true);

        assertThatThrownBy(this::save).isInstanceOf(IllegalStateException.class);

        assertSaved(save());
        verify(claims, times(2)).updateApptStatus(eq("880"), any(), eq("999998"));
        assertThat(transactions.rollbacks).isEqualTo(1);
        assertThat(transactions.commits).isEqualTo(1);
    }

    @Test
    void shouldSayWhy_andLeaveTheReviewUsable() {
        when(claims.saveBillingWithExtAndPayee(any(BillingClaimSubmission.class), any(), anyString(), any(), any()))
                .thenThrow(new BillingValidationException("third-party ext write failed")).thenReturn(new SaveResult(true, 4321));

        assertNotSaved(save());
        assertThat(model.getAttribute("billingFailureReason")).isEqualTo("third-party ext write failed");
        assertThat(transactions.rollbacks).isEqualTo(1);
        logActionMock.verifyNoInteractions();

        assertSaved(save());
    }

    /** The old bill is written back whole, so what a colleague changed in it during the save has to be seen. */
    @Test
    void shouldReadWhatOthersStoredDuringTheSave_inItsTransaction() {
        assertSaved(save());

        assertThat(transactions.lastIsolationLevel).isEqualTo(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    @Test
    void shouldRollBackWithoutAReason_whenNothingWasSaved() {
        when(claims.saveBillingWithExtAndPayee(any(BillingClaimSubmission.class), any(), anyString(), any(), any()))
                .thenReturn(new SaveResult(false, 0)).thenReturn(new SaveResult(true, 4321));

        assertNotSaved(save());
        assertThat(model.asMap()).doesNotContainKey("billingFailureReason");
        assertThat(transactions.rollbacks).isEqualTo(1);
        assertThat(transactions.commits).isZero();
        logActionMock.verifyNoInteractions();

        assertSaved(save());
    }

    @Test
    void shouldSaveNothing_whenTheFormCannotBeRead() {
        when(claims.getSubmission(request, Payment.AS_ENTERED)).thenThrow(new BillingValidationException("malformed xml_provider [999998]"));

        assertNotSaved(save());

        assertThat(model.getAttribute("billingFailureReason")).isEqualTo("malformed xml_provider [999998]");
        verifySaves(0);
        assertThat(transactions.rollbacks + transactions.commits).isZero();
    }

    @Test
    void shouldSaveNothing_whenTheAppointmentIsNotUpdated() {
        request.setParameter("appointment_no", "880");
        when(claims.updateApptStatus(eq("880"), any(), eq("999998"))).thenReturn(false);

        assertNotSaved(save());

        assertThat(model.getAttribute("billingFailureReason")).isEqualTo("The appointment could not be updated. The bill was not saved.");
        assertThat(transactions.rollbacks).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({"NOT_FOUND", "REFUSED_BILLED_OR_SETTLED"})
    void shouldSaveNothing_whenTheOldBillCannotBeReplaced(UnbillOutcome outcome) {
        request.setParameter("billNo_old", "9");
        request.setParameter("billStatus_old", "O");
        when(corrections.unbillClaim(9, "999998")).thenReturn(outcome, UnbillOutcome.DELETED);
        CarlosProperties settings = mock(CarlosProperties.class);
        when(settings.getProperty("isNewONbilling", "")).thenReturn("true");
        try (MockedStatic<CarlosProperties> clinic = mockStatic(CarlosProperties.class)) {
            clinic.when(CarlosProperties::getInstance).thenReturn(settings);

            assertNotSaved(save());
            assertThat(model.getAttribute("billingFailureReason"))
                    .isEqualTo("The original bill could not be replaced. The new bill was not saved.");
            assertThat(transactions.rollbacks).isEqualTo(1);

            assertSaved(save());
            assertThat(transactions.commits).isEqualTo(1);
            verify(corrections, times(2)).unbillClaim(9, "999998");
        }
    }

    @Test
    void shouldSave_whenTheFormNamesNoOldBill() {
        request.setParameter("billNo_old", "");
        request.setParameter("billStatus_old", "");

        assertSaved(save());

        verifyNoInteractions(corrections);
    }

    // -- What is handed on

    @Test
    void shouldLockTheAppointment_beforeTheClaimIsStored() {
        request.setParameter("appointment_no", "880");

        assertSaved(save());

        // The schedule takes the same lock before it reads the claims of the appointment, so it cannot miss this one and
        // reopen the appointment.
        InOrder order = inOrder(claims);
        order.verify(claims).lockAppointment("880");
        order.verify(claims).saveBillingWithExtAndPayee(any(BillingClaimSubmission.class), any(), anyString(), any(), any());
        order.verify(claims).getApptStatus("880");
        order.verify(claims).updateApptStatus(eq("880"), any(), eq("999998"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0"})
    void shouldLockNoAppointment_whenTheBillIsNotForOne(String appointmentNo) {
        request.setParameter("appointment_no", appointmentNo);

        assertSaved(save());

        verify(claims, never()).lockAppointment(anyString());
        verify(claims, never()).updateApptStatus(anyString(), any(), anyString());
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {"FAKE Payee,FAKE Other,FAKE Payee", "'',FAKE Other,FAKE Other", "' ',FAKE Other,FAKE Other",
            "-,FAKE Other,FAKE Other", "'',-,-"})
    void shouldUseThePayeeOfThePage_whenNoneIsTyped(String typed, String shown, String payee) {
        request.removeParameter("payeename");
        if (typed != null) {
            request.setParameter("payeename", typed);
        }
        if (shown != null) {
            request.setParameter("payeename1", shown);
        }
        request.setParameter("xml_billtype", "PAT");

        assertSaved(save());

        verify(claims).saveBillingWithExtAndPayee(any(BillingClaimSubmission.class), eq(request), eq("PAT"), eq(payee), eq(Payment.AS_ENTERED));
    }

    @Test
    void shouldRecordTheBillWithItsPatient_andNothingOfTheBill() {
        request.setParameter("hin", "9876543217");
        request.setParameter("dxCode", "250");

        assertSaved(save());

        logActionMock.verify(() -> LogAction.addLog(user, LogConst.ADD, LogConst.CON_BILLING, "4321", "42", null));
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    void shouldRecordTheBillWithoutAPatient_whenTheNumberIsNoNumber() {
        request.setParameter("demographic_no", "42x");
        request.setParameter(FormSubmissionGuard.PARAMETER, FormSubmissionGuard.issue(request.getSession(),
                FormSubmissionGuard.Scope.BILLING_ON_SAVE, "42x"));

        assertSaved(save());

        logActionMock.verify(() -> LogAction.addLog(user, LogConst.ADD, LogConst.CON_BILLING, "4321", null, null));
    }
}
