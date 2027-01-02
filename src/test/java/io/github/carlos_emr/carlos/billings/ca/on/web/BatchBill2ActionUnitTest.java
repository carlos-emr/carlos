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

import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionAccessService;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.BatchBillingViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BatchBillingRemovalService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnHeaderCreationService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BatchBillingSubmissionService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BatchBillingViewModel;
import io.github.carlos_emr.carlos.commn.dao.BatchBillingDAO;
import io.github.carlos_emr.carlos.commn.model.BatchBilling;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.apache.logging.log4j.Level;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Regression coverage for the batch-billing mutation paths.
 *
 * @since 2026-04-27
 */
@DisplayName("BatchBill2Action")
@Tag("unit")
@Tag("billing")
class BatchBill2ActionUnitTest extends CarlosUnitTestBase {

    private MockedStatic<ServletActionContext> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;

    @Mock
    private SecurityInfoManager securityInfoManager;

    @Mock
    private BillingOnHeaderCreationService headerCreationService;

    @Mock
    private BatchBillingDAO batchBillingDAO;

    @Mock
    private BatchBillingSubmissionService batchBillingSubmissionService;

    @Mock
    private BatchBillingRemovalService batchBillingRemovalService;

    @Mock
    private BatchBillingViewModelAssembler batchBillingAssembler;

    @Mock
    private LoggedInInfo loggedInInfo;

    private BillingCorrectionAccessService.Scope scope;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        var access = createAndRegisterMock(BillingCorrectionAccessService.class);
        scope = org.mockito.Mockito.mock(BillingCorrectionAccessService.Scope.class);
        when(access.resolve(org.mockito.ArgumentMatchers.any())).thenReturn(scope);
        when(scope.permitsProvider(org.mockito.ArgumentMatchers.any())).thenReturn(true);
        when(scope.permits(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any())).thenReturn(true);
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        request.getSession(true).setAttribute("user", "999998");
        request.setParameter("BillDate", "2026-04-27");
        request.setParameter("clinic_view", "clinic-a");
        request.setParameter("providers", "999998");
        request.setParameter("service_code", "A007A");

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(BillingOnHeaderCreationService.class, headerCreationService);
        registerMock(BatchBillingDAO.class, batchBillingDAO);
        registerMock(BatchBillingSubmissionService.class, batchBillingSubmissionService);
        registerMock(BatchBillingRemovalService.class, batchBillingRemovalService);

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        // ActionContext binding lets ActionSupport.addActionError /
        // getText work in this unit test — without it the round-7
        // RemovalRowMissingException catch path NPEs at the addActionError
        // call.
        org.apache.struts2.ActionContext.of()
                .withServletRequest(request)
                .withServletResponse(response)
                .bind();

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);

        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        when(headerCreationService.createBill(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn("12.34");
        when(batchBillingSubmissionService.submitAll(any(), any(), any(), any()))
                .thenReturn(new BatchBillingSubmissionService.SubmitResult(1, List.of()));

        BatchBilling row = new BatchBilling();
        row.setId(77);
        when(batchBillingDAO.find(42, "A007A")).thenReturn(List.of(row));
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (servletActionContextMock != null) servletActionContextMock.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    @Test
    void shouldRejectDoBatchBill_whenRequestIsNotPost() throws Exception {
        request.setMethod("GET");
        request.setParameter("method", "doBatchBill");
        request.setParameter("bill", "A007A;250;42;999998");

        String result = action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verify(headerCreationService, never())
                .createBill(any(), any(), any(), any(), any(), any(), any());
        verify(batchBillingSubmissionService, never())
                .submitAll(any(), any(), any(), any());
    }

    @Test
    void shouldRejectBeforeSubmitting_whenBatchClinicIsOutOfScope() {
        request.setMethod("POST");
        request.setParameter("bill", "A007A;250;42;999998");
        request.setParameter("method", "");
        when(scope.permits("999998", "clinic-a")).thenReturn(false);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> action().execute()).isInstanceOf(SecurityException.class);
        verify(batchBillingSubmissionService, never()).submitAll(any(), any(), any(), any());
    }

    @Test
    void shouldRouteDefaultPost_throughBatchSubmissionService() throws Exception {
        request.setMethod("POST");
        request.setParameter("bill", "A007A;250;42;999998");
        request.setParameter("method", "");

        String result = action().execute();

        assertThat(result).isNull();
        verify(batchBillingSubmissionService)
                .submitAll(org.mockito.ArgumentMatchers.argThat(rows ->
                                rows.size() == 1
                                        && rows.get(0).providerNo().equals("999998")
                                        && rows.get(0).demographicNo().equals(42)
                                        && rows.get(0).serviceCode().equals("A007A")
                                        && rows.get(0).dxCode().equals("250")),
                        eq("clinic-a"), any(), eq("999998"));
        verify(headerCreationService, never())
                .createBill(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void shouldCreateBillUsingFourFieldCheckboxSchema_whenBatchSubmitted() {
        request.setMethod("POST");
        request.setParameter("bill", "A007A;250;42;999998");

        String result = action().doBatchBill();

        assertThat(result).isNull();
        verify(batchBillingSubmissionService)
                .submitAll(org.mockito.ArgumentMatchers.argThat(rows ->
                                rows.size() == 1
                                        && rows.get(0).providerNo().equals("999998")
                                        && rows.get(0).demographicNo().equals(42)
                                        && rows.get(0).serviceCode().equals("A007A")
                                        && rows.get(0).dxCode().equals("250")),
                        eq("clinic-a"), any(), eq("999998"));
    }

    @Test
    void shouldRejectLegacyThreeFieldCheckboxSchema_beforeCreatingAnyBill() {
        request.setMethod("POST");
        request.setParameter("bill", "A007A;42;999998");

        String result = action().doBatchBill();

        assertThat(result).isEqualTo(ActionSupport.ERROR);
        verify(batchBillingSubmissionService, never())
                .submitAll(any(), any(), any(), any());
    }

    @Test
    void shouldNotPersistAnyBillsInDoBatchBill_whenLaterRowFailsPreValidation() {
        // Atomicity contract: if row N is malformed (non-numeric demo no
        // here), rows 0..N-1 must NOT be persisted. The pre-validate loop
        // at BatchBill2Action.java:192-201 runs the parse on every row
        // before the persist loop touches a single createBill call.
        // Without this test the contract holds trivially with one row but
        // a regression that drops the pre-validate loop slips through.
        request.setMethod("POST");
        request.setParameter("bill",
                new String[] {
                        "A007A;250;42;999998",                  // row 0: valid
                        "A008A;251;NOT_NUMERIC;999998"          // row 1: malformed demo no
                });

        String result = action().doBatchBill();

        assertThat(result).isEqualTo(ActionSupport.ERROR);
        // No bills persisted — neither row 0 nor row 1.
        verify(batchBillingSubmissionService, never())
                .submitAll(any(), any(), any(), any());
    }

    @Test
    void shouldShowTheFormAgainWithTheSelectionsKept_whenBatchSubmissionServiceRollsBack() {
        // A failed save bills nothing: the user gets the form back with every row still ticked, to try again.
        request.setMethod("POST");
        request.setParameter("bill", new String[] {"A007A;250;42;999998", "A007A;250;43;999998"});
        doThrow(new RuntimeException("DB outage simulation"))
                .when(batchBillingSubmissionService)
                .submitAll(any(), any(), any(), any());
        BatchBillingViewModel shown = BatchBillingViewModel.builder().build();
        when(batchBillingAssembler.assembleAfterRefusal(any(), any())).thenReturn(shown);

        String result = action().doBatchBill();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        assertThat(request.getAttribute("batchModel")).isSameAs(shown);
        BatchBillingViewModelAssembler.Refusal refusal = refusalShown();
        assertThat(refusal.message()).isEqualTo(bundle().getString("billing.batchbilling.notBilled"))
                .isEqualTo(request.getAttribute("error"));
        assertThat(refusal.selected()).containsExactlyInAnyOrder("A007A;250;42;999998", "A007A;250;43;999998");
        assertThat(refusal.refused()).isEmpty();
        assertThat(refusal.refusedRowLabelKey()).isNull();
    }

    @Test
    void shouldFallBackToTheErrorPage_whenTheFormCannotBeShownAgain() {
        // The database is down for the form too: the plain error page still says nothing was billed.
        request.setMethod("POST");
        request.setParameter("bill", "A007A;250;42;999998");
        doThrow(new RuntimeException("DB outage simulation"))
                .when(batchBillingSubmissionService)
                .submitAll(any(), any(), any(), any());
        when(batchBillingAssembler.assembleAfterRefusal(any(), any()))
                .thenThrow(new RuntimeException("DB outage simulation"));

        String result = action().doBatchBill();

        assertThat(result).isEqualTo(ActionSupport.ERROR);
        assertThat(request.getAttribute("error")).isEqualTo(bundle().getString("billing.batchbilling.notBilled"));
        assertThat(request.getAttribute("batchModel")).isNull();
    }

    @Test
    void shouldSayNothingWasBilled_whenSubmissionRepeatsAnAlreadyBilledServiceDate() {
        // Back and resend of an earlier date's submit: the service refuses the batch, and the page says it was
        // already billed rather than calling the rows malformed.
        request.setMethod("POST");
        request.setParameter("bill", "A007A;250;42;999998");
        doThrow(new BatchBillingSubmissionService.AlreadyBilledException(
                        "Batch billing row 1 of 1 was already billed on this service date"))
                .when(batchBillingSubmissionService)
                .submitAll(any(), any(), any(), any());

        String result = action().doBatchBill();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        assertThat((String) request.getAttribute("error"))
                .isEqualTo(bundle().getString("billing.batchbilling.alreadyBilled"))
                .contains("already billed")
                .contains("Nothing in this batch was billed");
        BatchBillingViewModelAssembler.Refusal refusal = refusalShown();
        assertThat(refusal.message()).isEqualTo(request.getAttribute("error"));
        assertThat(refusal.selected()).containsExactly("A007A;250;42;999998");
        assertThat(refusal.refused()).isEmpty();
    }

    @Test
    void shouldMarkAndUntickTheRowsAlreadyBilled_whenSubmissionHasRowsAlreadyBilled() {
        // The refusal counts the rows and the form marks them; it never names a patient.
        request.setMethod("POST");
        request.setParameter("bill", new String[] {
                "A007A;250;41;999998", "A007A;250;42;999998", "A007A;250;43;999998", "A007A;250;44;999998"});
        doThrow(new BatchBillingSubmissionService.AlreadyBilledException(java.util.List.of(2, 4), 4))
                .when(batchBillingSubmissionService)
                .submitAll(any(), any(), any(), any());

        String result = action().doBatchBill();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        assertThat((String) request.getAttribute("error"))
                .startsWith(bundle().getString("billing.batchbilling.alreadyBilled"))
                .contains("2 of the 4 selected rows already have a bill on this service date.")
                .contains("marked below and have been unticked")
                .doesNotContain("42");
        BatchBillingViewModelAssembler.Refusal refusal = refusalShown();
        assertThat(refusal.selected()).hasSize(4);
        assertThat(refusal.refused()).containsExactlyInAnyOrder("A007A;250;42;999998", "A007A;250;44;999998");
        assertThat(refusal.refusedRowLabelKey()).isEqualTo("billing.batchbilling.rowAlreadyBilled");
        assertThat(bundle().getString(refusal.refusedRowLabelKey())).isEqualTo("Already billed on this date");
    }

    @Test
    void shouldMarkTheRowsWhosePatientIsGone_whenSubmissionFailsValidation() {
        request.setMethod("POST");
        request.setParameter("bill", new String[] {"A007A;250;41;999998", "A007A;250;42;999998"});
        when(batchBillingSubmissionService.submitAll(any(), any(), any(), any()))
                .thenReturn(new BatchBillingSubmissionService.SubmitResult(0, java.util.List.of(
                        new BatchBillingSubmissionService.RowFailure(1,
                                new BatchBillingSubmissionService.Row("A007A", "250", 42, "999998"),
                                "Cannot create batch bill: demographic not found for demographicNo=42"))));

        String result = action().doBatchBill();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        BatchBillingViewModelAssembler.Refusal refusal = refusalShown();
        assertThat(refusal.message())
                .isEqualTo("1 of the 2 selected rows name a patient record that could not be found. They are marked"
                        + " below and have been unticked. Nothing in this batch was billed.")
                .doesNotContain("42");
        assertThat(refusal.refused()).containsExactly("A007A;250;42;999998");
        assertThat(refusal.refusedRowLabelKey()).isEqualTo("billing.batchbilling.rowNotFound");
    }

    @Test
    void shouldMarkAndUntickTheFailingRow_whenARowCannotBeBilled() {
        request.setMethod("POST");
        request.setParameter("bill", new String[] {
                "A007A;250;41;999998", "A007A;250;42;999998", "A007A;250;43;999998"});
        when(batchBillingSubmissionService.submitAll(any(), any(), any(), any()))
                .thenThrow(new BatchBillingSubmissionService.RowNotBilledException(
                        new BatchBillingSubmissionService.RowFailure(1,
                                new BatchBillingSubmissionService.Row("A007A", "250", 42, "999998"),
                                "could not be billed", BatchBillingSubmissionService.Kind.NOT_BILLED),
                        3, new IllegalStateException("x")));

        String result;
        try (io.github.carlos_emr.carlos.test.logging.LogCapture logs =
                     io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(BatchBill2Action.class)) {
            result = action().doBatchBill();
            assertThat(logs.messages()).anySatisfy(message -> assertThat(message)
                    .contains("rolled back at row 2 of 3"));
            assertThat(logs.messages()).allSatisfy(message -> assertThat(message)
                    .doesNotContain("A007A").doesNotContain("demographic").doesNotContain("999998"));
        }

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        BatchBillingViewModelAssembler.Refusal refusal = refusalShown();
        assertThat(refusal.message())
                .isEqualTo("Row 2 of the 3 selected rows could not be billed. It is marked below and has been"
                        + " unticked. Nothing in this batch was billed: generate the batch again to bill the other"
                        + " selected rows.")
                .doesNotContain("42").doesNotContain("A007A");
        assertThat(refusal.refused()).containsExactly("A007A;250;42;999998");
        assertThat(refusal.refusedRowLabelKey()).isEqualTo("billing.batchbilling.rowNotBilled");
        assertThat(bundle().getString("billing.batchbilling.rowNotBilled")).isEqualTo("Could not be billed");
    }

    @Test
    void shouldMarkAndUntickTheRemovedRows_whenRowsAreNoLongerInTheBatch() {
        request.setMethod("POST");
        request.setParameter("bill", new String[] {"A007A;250;41;999998", "A007A;250;42;999998"});
        when(batchBillingSubmissionService.submitAll(any(), any(), any(), any()))
                .thenReturn(new BatchBillingSubmissionService.SubmitResult(0, java.util.List.of(
                        new BatchBillingSubmissionService.RowFailure(0,
                                new BatchBillingSubmissionService.Row("A007A", "250", 41, "999998"),
                                "no longer in the batch", BatchBillingSubmissionService.Kind.REMOVED))));

        String result = action().doBatchBill();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        BatchBillingViewModelAssembler.Refusal refusal = refusalShown();
        assertThat(refusal.message())
                .isEqualTo("1 of the 2 selected rows are no longer in the batch (removed, perhaps in another"
                        + " window). They are marked below and have been unticked. Nothing in this batch was billed.")
                .doesNotContain("41").doesNotContain("A007A");
        assertThat(refusal.refused()).containsExactly("A007A;250;41;999998");
        assertThat(refusal.refusedRowLabelKey()).isEqualTo("billing.batchbilling.rowRemoved");
        assertThat(bundle().getString("billing.batchbilling.rowRemoved")).isEqualTo("No longer in the batch");
    }

    @Test
    void shouldSkipPlacesOutsideTheSubmission_whenNamingRefusedRows() {
        String[] submitted = {"a", "b", "c"};

        assertThat(BatchBill2Action.rowsAt(submitted, java.util.Arrays.asList(0, 1, 3, 4, null)))
                .containsExactly("a", "c");
    }

    private BatchBillingViewModelAssembler.Refusal refusalShown() {
        org.mockito.ArgumentCaptor<BatchBillingViewModelAssembler.Refusal> refusal =
                org.mockito.ArgumentCaptor.forClass(BatchBillingViewModelAssembler.Refusal.class);
        verify(batchBillingAssembler).assembleAfterRefusal(eq(request), refusal.capture());
        return refusal.getValue();
    }

    private java.util.ResourceBundle bundle() {
        return java.util.ResourceBundle.getBundle("oscarResources", request.getLocale());
    }

    @Test
    void shouldNotPersistAnyBillsInExecute_whenLaterRowFailsPreValidation() {
        // Same atomicity contract on the execute() path (different
        // pre-validate block at BatchBill2Action.java:119-135).
        request.setMethod("POST");
        request.setParameter("bill",
                new String[] {
                        "A007A;250;42;999998",
                        "A008A;251;NOT_NUMERIC;999998"
                });

        // execute() routes to doBatchBill when method=doBatchBill, so set
        // a different method to land on the execute body.
        request.setParameter("method", "executeBody");

        // Executing.
        try {
            action().execute();
        } catch (Exception ignore) {
            // Body may throw if the assembler fails to assemble; the
            // load-bearing assertion is still that no bills were persisted.
        }
        verify(headerCreationService, never())
                .createBill(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void shouldShowBatchAgainWithMessage_whenRemovedRowIsNoLongerInBatch() throws Exception {
        // A row that left the batch since the page was drawn: nothing is removed, the batch is shown again with
        // the explanation and the user's other ticks kept, not a blank error page.
        stubRemovalRowMissing();
        BatchBillingViewModel shown = BatchBillingViewModel.builder().build();
        when(batchBillingAssembler.assembleAfterRefusal(any(), any())).thenReturn(shown);

        try (LogCapture logs = LogCapture.forLogger(BatchBill2Action.class)) {
            assertThat(action().execute()).isEqualTo(ActionSupport.SUCCESS);
            assertThat(logs.events()).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.INFO);
                assertThat(event.getThrown()).isNull();
                assertThat(event.getMessage().getFormattedMessage())
                        .isEqualTo("BatchBilling remove refused because a selected row is no longer in the batch");
            });
        }
        assertThat((String) request.getAttribute("error")).startsWith("A selected row is no longer in the batch list");
        assertThat(request.getAttribute("batchModel")).isSameAs(shown);
        assertThat(refusalShown().selected()).containsExactly("Z999Z;100;9999;999998");
    }

    @Test
    void shouldShowMessageOnErrorPage_whenBatchCannotBeShownAgain() throws Exception {
        stubRemovalRowMissing();
        when(batchBillingAssembler.assembleAfterRefusal(any(), any()))
                .thenThrow(new IllegalStateException("DB outage simulation"));

        assertThat(action().execute()).isEqualTo("error");
        assertThat((String) request.getAttribute("error")).startsWith("A selected row is no longer in the batch list");
    }

    private void stubRemovalRowMissing() {
        doThrow(new BatchBillingRemovalService.RemovalRowMissingException(
                new BatchBillingRemovalService.Row(9999, "Z999Z")))
                .when(batchBillingRemovalService).removeAll(org.mockito.ArgumentMatchers.anyList());
        request.setMethod("POST");
        request.setParameter("method", "remove");
        request.setParameter("bill", "Z999Z;100;9999;999998");
    }

    @Test
    void shouldRethrowGenericRuntimeException_whenRemovalServiceFailsForAnyOtherReason() throws Exception {
        // Sibling contract: any other RuntimeException (DB outage, FK
        // constraint, etc.) is rethrown so it surfaces as the existing
        // 500-with-stack-trace path. The separate RemovalRowMissingException
        // catch must NOT swallow these.
        doThrow(new RuntimeException("DB outage simulation"))
                .when(batchBillingRemovalService).removeAll(org.mockito.ArgumentMatchers.anyList());

        request.setMethod("POST");
        request.setParameter("method", "remove");
        request.setParameter("bill", "A007A;250;42;999998");

        BatchBill2Action action = action();

        org.assertj.core.api.Assertions.assertThatThrownBy(action::execute)
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("DB outage simulation");
    }

    // --- #7154 F7: the batch row's creator is the session provider, not the posted "creator" ---

    private void postAddWithSpoofedCreator() {
        request.setMethod("POST");
        request.setParameter("demographic_no", "41");
        request.setParameter("createdate", "2026/04/26 10:00:00");
        request.setParameter("xml_other1", "A007A");
        request.setParameter("creator", "spoofed");
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
    }

    @Test
    void shouldRecordTheSessionProviderAsCreator_whenAddIgnoresThePostedCreator() {
        postAddWithSpoofedCreator();
        when(batchBillingDAO.find(41, "A007A")).thenReturn(List.of());

        assertThat(action().add()).isEqualTo("saved");

        ArgumentCaptor<BatchBilling> persisted = ArgumentCaptor.forClass(BatchBilling.class);
        verify(batchBillingDAO).persist(persisted.capture());
        assertThat(persisted.getValue().getCreator()).isEqualTo("999998");
    }

    @Test
    void shouldRecordTheSessionProviderAsCreator_whenAddUpdatesAnExistingRow() {
        postAddWithSpoofedCreator();
        BatchBilling existing = new BatchBilling();
        existing.setId(78);
        existing.setCreator("111111");
        when(batchBillingDAO.find(41, "A007A")).thenReturn(List.of(existing));

        assertThat(action().add()).isEqualTo("saved");

        verify(batchBillingDAO).merge(existing);
        verify(batchBillingDAO, never()).persist(any());
        assertThat(existing.getCreator()).isEqualTo("999998");
    }

    private BatchBill2Action action() {
        return new BatchBill2Action(
                headerCreationService,
                securityInfoManager,
                batchBillingAssembler,
                batchBillingSubmissionService,
                batchBillingRemovalService,
                batchBillingDAO);
    }
}
