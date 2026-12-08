/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.carlos.commn.dao.BatchBillingDAO;
import io.github.carlos_emr.carlos.commn.model.BatchBilling;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Unit coverage for {@code BatchBillingSubmissionService} batch-submit orchestration and validation paths. */
@DisplayName("BatchBillingSubmissionService")
@Tag("unit")
@Tag("billing")
class BatchBillingSubmissionServiceUnitTest {

    private BillingOnHeaderCreationService headerCreationService;
    private BatchBillingDAO batchBillingDAO;
    private BatchBillingSubmissionService service;
    private Date billingDate;

    @BeforeEach
    void setUp() {
        headerCreationService = mock(BillingOnHeaderCreationService.class);
        batchBillingDAO = mock(BatchBillingDAO.class);
        service = new BatchBillingSubmissionService(headerCreationService, batchBillingDAO);
        billingDate = new Date(1_777_430_400_000L);
    }

    @Test
    void shouldSubmitEveryRowAndUpdateBatchBillingAmounts_withBatchRows() {
        BatchBilling first = new BatchBilling();
        first.setId(1);
        BatchBilling second = new BatchBilling();
        second.setId(2);
        when(headerCreationService.createBill("999998", 42, "A007A", "250", "clinic-a", billingDate, "999998"))
                .thenReturn("12.34");
        when(headerCreationService.createBill("999999", 43, "K005A", "401", "clinic-a", billingDate, "999998"))
                .thenReturn("56.78");
        when(batchBillingDAO.findForUpdate(42, "A007A")).thenReturn(List.of(first));
        when(batchBillingDAO.findForUpdate(43, "K005A")).thenReturn(List.of(second));

        BatchBillingSubmissionService.SubmitResult result = service.submitAll(List.of(
                new BatchBillingSubmissionService.Row("A007A", "250", 42, "999998"),
                new BatchBillingSubmissionService.Row("K005A", "401", 43, "999999")),
                "clinic-a", billingDate, "999998");

        assertThat(result.submittedCount()).isEqualTo(2);
        assertThat(result.failures()).isEmpty();
        assertThat(first.getBillingAmount()).isEqualTo("12.34");
        assertThat(first.getLastBilledDate()).isEqualTo(billingDate);
        assertThat(second.getBillingAmount()).isEqualTo("56.78");
        assertThat(second.getLastBilledDate()).isEqualTo(billingDate);
        verify(batchBillingDAO).merge(first);
        verify(batchBillingDAO).merge(second);
    }

    @Test
    void shouldPropagateFailureAndStopProcessingLaterRows_whenCollaboratorFails() {
        BatchBilling first = new BatchBilling();
        first.setId(1);
        BatchBilling second = new BatchBilling();
        second.setId(2);
        when(headerCreationService.createBill("999998", 42, "A007A", "250", "clinic-a", billingDate, "999998"))
                .thenReturn("12.34");
        when(batchBillingDAO.findForUpdate(42, "A007A")).thenReturn(List.of(first));
        when(batchBillingDAO.findForUpdate(43, "K005A")).thenReturn(List.of(second));
        when(headerCreationService.createBill("999999", 43, "K005A", "401", "clinic-a", billingDate, "999998"))
                .thenThrow(new IllegalStateException("simulated create failure"));

        assertThatThrownBy(() -> service.submitAll(List.of(
                new BatchBillingSubmissionService.Row("A007A", "250", 42, "999998"),
                new BatchBillingSubmissionService.Row("K005A", "401", 43, "999999"),
                new BatchBillingSubmissionService.Row("G489A", "272", 44, "999997")),
                "clinic-a", billingDate, "999998"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("simulated create failure");

        verify(batchBillingDAO).merge(first);
        verify(batchBillingDAO).findForUpdate(43, "K005A");
        verify(batchBillingDAO, never()).findForUpdate(44, "G489A");
        verify(headerCreationService, never())
                .createBill(eq("999997"), eq(44), eq("G489A"), eq("272"), any(), any(), any());
    }

    @Test
    void shouldThrowBillingValidationException_whenBatchRowDisappearsAfterValidation() {
        when(headerCreationService.createBill("999998", 42, "A007A", "250", "clinic-a", billingDate, "999998"))
                .thenReturn("12.34");
        when(batchBillingDAO.findForUpdate(42, "A007A")).thenReturn(List.of());

        assertThatThrownBy(() -> service.submitAll(List.of(
                new BatchBillingSubmissionService.Row("A007A", "250", 42, "999998")),
                "clinic-a", billingDate, "999998"))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("42")
                .hasMessageContaining("A007A");

        verify(batchBillingDAO, never()).merge(any());
    }

    @Test
    void shouldThrowBillingValidationException_whenLockedBatchRowAlreadyBilledOnServiceDate() {
        Date serviceDay = startOf(LocalDate.of(2026, 4, 29));
        Date serviceDayAfternoon = at(LocalDate.of(2026, 4, 29), LocalTime.of(14, 30));
        BatchBilling first = new BatchBilling();
        first.setId(1);
        // The column is a DATE, so the stored value has no time; a submit without a
        // chosen date bills "now". Both name the same service day.
        first.setLastBilledDate(new java.sql.Date(serviceDay.getTime()));
        when(batchBillingDAO.findForUpdate(42, "A007A")).thenReturn(List.of(first));

        assertThatThrownBy(() -> service.submitAll(List.of(
                new BatchBillingSubmissionService.Row("A007A", "250", 42, "999998")),
                "clinic-a", serviceDayAfternoon, "999998"))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("already billed on this service date")
                .hasMessageContaining("42")
                .hasMessageContaining("A007A");

        verify(headerCreationService, never()).createBill(any(), any(), any(), any(), any(), any(), any());
        verify(batchBillingDAO, never()).merge(any());
    }

    @Test
    void shouldBillAgainAndMoveLastBilledDate_whenRowWasBilledOnEarlierServiceDate() {
        Date lastMonth = startOf(LocalDate.of(2026, 3, 30));
        Date serviceDay = startOf(LocalDate.of(2026, 4, 29));
        BatchBilling first = new BatchBilling();
        first.setId(1);
        first.setLastBilledDate(new java.sql.Date(lastMonth.getTime()));
        first.setBillingAmount("12.34");
        when(batchBillingDAO.findForUpdate(42, "A007A")).thenReturn(List.of(first));
        when(headerCreationService.createBill("999998", 42, "A007A", "250", "clinic-a", serviceDay, "999998"))
                .thenReturn("13.00");

        BatchBillingSubmissionService.SubmitResult result = service.submitAll(List.of(
                new BatchBillingSubmissionService.Row("A007A", "250", 42, "999998")),
                "clinic-a", serviceDay, "999998");

        assertThat(result.submittedCount()).isEqualTo(1);
        assertThat(result.failures()).isEmpty();
        assertThat(first.getLastBilledDate()).isEqualTo(serviceDay);
        assertThat(first.getBillingAmount()).isEqualTo("13.00");
        verify(headerCreationService)
                .createBill("999998", 42, "A007A", "250", "clinic-a", serviceDay, "999998");
        verify(batchBillingDAO).merge(first);
    }

    @Test
    void shouldBillRow_whenServiceDateIsBeforeLastBilledDate() {
        // A late entry for an earlier visit is a different service date, not a repeat.
        Date lastBilled = startOf(LocalDate.of(2026, 4, 29));
        Date earlierVisit = startOf(LocalDate.of(2026, 4, 22));
        BatchBilling first = new BatchBilling();
        first.setId(1);
        first.setLastBilledDate(new java.sql.Date(lastBilled.getTime()));
        when(batchBillingDAO.findForUpdate(42, "A007A")).thenReturn(List.of(first));
        when(headerCreationService.createBill("999998", 42, "A007A", "250", "clinic-a", earlierVisit, "999998"))
                .thenReturn("12.34");

        BatchBillingSubmissionService.SubmitResult result = service.submitAll(List.of(
                new BatchBillingSubmissionService.Row("A007A", "250", 42, "999998")),
                "clinic-a", earlierVisit, "999998");

        assertThat(result.submittedCount()).isEqualTo(1);
        verify(batchBillingDAO).merge(first);
    }

    @Test
    void shouldBillRow_whenServiceDateIsMissing() {
        BatchBilling first = new BatchBilling();
        first.setId(1);
        first.setLastBilledDate(startOf(LocalDate.of(2026, 4, 29)));
        when(batchBillingDAO.findForUpdate(42, "A007A")).thenReturn(List.of(first));
        when(headerCreationService.createBill("999998", 42, "A007A", "250", "clinic-a", null, "999998"))
                .thenReturn("12.34");

        BatchBillingSubmissionService.SubmitResult result = service.submitAll(List.of(
                new BatchBillingSubmissionService.Row("A007A", "250", 42, "999998")),
                "clinic-a", null, "999998");

        assertThat(result.submittedCount()).isEqualTo(1);
        verify(batchBillingDAO).merge(first);
    }

    private static Date startOf(LocalDate day) {
        return Date.from(day.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    private static Date at(LocalDate day, LocalTime time) {
        return Date.from(day.atTime(time).atZone(ZoneId.systemDefault()).toInstant());
    }

    @Test
    void shouldRejectMissingCurrentUser_beforeAnyWrites() {
        assertThatThrownBy(() -> service.submitAll(
                List.of(new BatchBillingSubmissionService.Row("A007A", "250", 42, "999998")),
                "clinic-a", billingDate, null))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("current user");

        verifyNoInteractions(headerCreationService, batchBillingDAO);
    }

    @Test
    void shouldReturnRowFailureAndNotMarkAnyRowsBilled_whenDemographicIsUnbillable() {
        BatchBilling first = new BatchBilling();
        first.setId(1);
        when(batchBillingDAO.findForUpdate(42, "A007A")).thenReturn(List.of(first));
        org.mockito.Mockito.doNothing()
                .when(headerCreationService).validateBillableDemographic(42);
        org.mockito.Mockito.doThrow(new BillingValidationException("Missing demographic for demographicNo=43"))
                .when(headerCreationService).validateBillableDemographic(43);

        BatchBillingSubmissionService.SubmitResult result = service.submitAll(List.of(
                new BatchBillingSubmissionService.Row("A007A", "250", 42, "999998"),
                new BatchBillingSubmissionService.Row("K005A", "401", 43, "999999")),
                "clinic-a", billingDate, "999998");

        assertThat(result.submittedCount()).isZero();
        assertThat(result.failures()).hasSize(1);
        assertThat(result.failures().get(0).rowIndex()).isEqualTo(1);
        assertThat(result.failures().get(0).message()).contains("demographicNo=43");
        verify(headerCreationService, never()).createBill(any(), any(), any(), any(), any(), any(), any());
        verify(batchBillingDAO, never()).merge(any());
        assertThat(first.getLastBilledDate()).isNull();
    }

    @Test
    void shouldLockBatchRowBeforeCreatingBill_whenSubmittingRow() {
        BatchBilling first = new BatchBilling();
        first.setId(1);
        when(batchBillingDAO.findForUpdate(42, "A007A")).thenReturn(List.of(first));
        when(headerCreationService.createBill("999998", 42, "A007A", "250", "clinic-a", billingDate, "999998"))
                .thenReturn("12.34");

        service.submitAll(List.of(new BatchBillingSubmissionService.Row("A007A", "250", 42, "999998")),
                "clinic-a", billingDate, "999998");

        org.mockito.InOrder order = org.mockito.Mockito.inOrder(batchBillingDAO, headerCreationService);
        order.verify(batchBillingDAO).findForUpdate(42, "A007A");
        order.verify(headerCreationService)
                .createBill("999998", 42, "A007A", "250", "clinic-a", billingDate, "999998");
        order.verify(batchBillingDAO).merge(first);
    }
}
