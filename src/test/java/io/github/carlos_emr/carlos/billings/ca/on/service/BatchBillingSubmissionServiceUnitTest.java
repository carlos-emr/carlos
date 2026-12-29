/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.carlos.commn.dao.BatchBillingDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingONItemDao;
import io.github.carlos_emr.carlos.commn.model.BatchBilling;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.Month;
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
    private BillingONItemDao billingOnItemDao;
    private BatchBillingSubmissionService service;
    private Date billingDate;

    @BeforeEach
    void setUp() {
        headerCreationService = mock(BillingOnHeaderCreationService.class);
        // A patient record exists unless a test says otherwise; an unstubbed mock would answer false.
        when(headerCreationService.isBillableDemographic(any())).thenReturn(true);
        batchBillingDAO = mock(BatchBillingDAO.class);
        billingOnItemDao = mock(BillingONItemDao.class);
        service = new BatchBillingSubmissionService(headerCreationService, batchBillingDAO, billingOnItemDao);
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
        BatchBilling third = new BatchBilling();
        third.setId(3);
        when(headerCreationService.createBill("999998", 42, "A007A", "250", "clinic-a", billingDate, "999998"))
                .thenReturn("12.34");
        when(batchBillingDAO.findForUpdate(42, "A007A")).thenReturn(List.of(first));
        when(batchBillingDAO.findForUpdate(43, "K005A")).thenReturn(List.of(second));
        when(batchBillingDAO.findForUpdate(44, "G489A")).thenReturn(List.of(third));
        when(headerCreationService.createBill("999999", 43, "K005A", "401", "clinic-a", billingDate, "999998"))
                .thenThrow(new IllegalStateException("simulated create failure"));

        assertThatThrownBy(() -> service.submitAll(List.of(
                new BatchBillingSubmissionService.Row("A007A", "250", 42, "999998"),
                new BatchBillingSubmissionService.Row("K005A", "401", 43, "999999"),
                new BatchBillingSubmissionService.Row("G489A", "272", 44, "999997")),
                "clinic-a", billingDate, "999998"))
                .isInstanceOfSatisfying(BatchBillingSubmissionService.RowNotBilledException.class, failed -> {
                    assertThat(failed.failure().rowIndex()).isEqualTo(1);
                    assertThat(failed.failure().kind()).isEqualTo(BatchBillingSubmissionService.Kind.NOT_BILLED);
                    assertThat(failed.rowCount()).isEqualTo(3);
                    assertThat(failed.getCause()).isInstanceOf(IllegalStateException.class)
                            .hasMessage("simulated create failure");
                    assertThat(failed.getMessage()).isEqualTo("Batch billing row 2 of 3 could not be billed")
                            .doesNotContain("43").doesNotContain("K005A");
                });

        verify(batchBillingDAO).merge(first);
        // Every row is locked before the first bill; the rows after the failure are never billed.
        verify(batchBillingDAO).findForUpdate(44, "G489A");
        verify(headerCreationService, never())
                .createBill(eq("999997"), eq(44), eq("G489A"), eq("272"), any(), any(), any());
        verify(batchBillingDAO, never()).merge(third);
    }

    @Test
    void shouldReturnRemovedRowFailure_whenBatchRowIsNoLongerInTheBatch() {
        when(batchBillingDAO.findForUpdate(42, "A007A")).thenReturn(List.of());

        BatchBillingSubmissionService.SubmitResult result = service.submitAll(List.of(
                new BatchBillingSubmissionService.Row("A007A", "250", 42, "999998")),
                "clinic-a", billingDate, "999998");

        assertThat(result.submittedCount()).isZero();
        assertThat(result.failures()).hasSize(1).first().satisfies(failure -> {
            assertThat(failure.rowIndex()).isZero();
            assertThat(failure.kind()).isEqualTo(BatchBillingSubmissionService.Kind.REMOVED);
            assertThat(failure.message()).contains("no longer in the batch")
                    .doesNotContain("42").doesNotContain("A007A");
        });
        verify(headerCreationService, never()).createBill(any(), any(), any(), any(), any(), any(), any());
        verify(batchBillingDAO, never()).merge(any());
    }

    @Test
    void shouldNameEveryRemovedRow_inSubmissionOrder() {
        BatchBilling kept = new BatchBilling();
        kept.setId(2);
        when(batchBillingDAO.findForUpdate(42, "A007A")).thenReturn(List.of());
        when(batchBillingDAO.findForUpdate(43, "K005A")).thenReturn(List.of(kept));
        when(batchBillingDAO.findForUpdate(44, "G489A")).thenReturn(List.of());

        BatchBillingSubmissionService.SubmitResult result = service.submitAll(List.of(
                new BatchBillingSubmissionService.Row("A007A", "250", 42, "999998"),
                new BatchBillingSubmissionService.Row("K005A", "401", 43, "999999"),
                new BatchBillingSubmissionService.Row("G489A", "272", 44, "999997")),
                "clinic-a", billingDate, "999998");

        assertThat(result.submittedCount()).isZero();
        assertThat(result.failures()).extracting(BatchBillingSubmissionService.RowFailure::rowIndex)
                .containsExactly(0, 2);
        assertThat(result.failures()).extracting(BatchBillingSubmissionService.RowFailure::kind)
                .containsOnly(BatchBillingSubmissionService.Kind.REMOVED);
        verify(headerCreationService, never()).isBillableDemographic(any());
        verify(batchBillingDAO, never()).merge(any());
    }

    @Test
    void shouldNameBothAppearances_whenARemovedRowIsSelectedTwice() {
        when(batchBillingDAO.findForUpdate(42, "A007A")).thenReturn(List.of());
        BatchBillingSubmissionService.Row row = new BatchBillingSubmissionService.Row("A007A", "250", 42, "999998");

        BatchBillingSubmissionService.SubmitResult result =
                service.submitAll(List.of(row, row), "clinic-a", billingDate, "999998");

        assertThat(result.failures()).extracting(BatchBillingSubmissionService.RowFailure::rowIndex)
                .containsExactly(0, 1);
        verify(batchBillingDAO).findForUpdate(42, "A007A");
    }

    @Test
    void shouldKeepPatientNotFoundKind_whenPatientRecordIsMissing() {
        BatchBilling first = new BatchBilling();
        first.setId(1);
        when(batchBillingDAO.findForUpdate(42, "A007A")).thenReturn(List.of(first));
        when(headerCreationService.isBillableDemographic(42)).thenReturn(false);

        BatchBillingSubmissionService.SubmitResult result = service.submitAll(List.of(
                new BatchBillingSubmissionService.Row("A007A", "250", 42, "999998")),
                "clinic-a", billingDate, "999998");

        assertThat(result.failures()).extracting(BatchBillingSubmissionService.RowFailure::kind)
                .containsExactly(BatchBillingSubmissionService.Kind.PATIENT_NOT_FOUND);
    }

    @Test
    void shouldDefaultThreeArgumentRowFailureToPatientNotFound_forCompatibility() {
        BatchBillingSubmissionService.RowFailure failure = new BatchBillingSubmissionService.RowFailure(
                0, new BatchBillingSubmissionService.Row("A007A", "250", 42, "999998"), "x");

        assertThat(failure.kind()).isEqualTo(BatchBillingSubmissionService.Kind.PATIENT_NOT_FOUND);
    }

    @Test
    void shouldRollBackTheWholeBatch_whenARowCannotBeBilled() throws Exception {
        BatchBillingSubmissionService.RowFailure failure = new BatchBillingSubmissionService.RowFailure(
                0, new BatchBillingSubmissionService.Row("A007A", "250", 42, "999998"), "could not be billed",
                BatchBillingSubmissionService.Kind.NOT_BILLED);

        var attribute = new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource()
                .getTransactionAttribute(BatchBillingSubmissionService.class.getMethod("submitAll", List.class,
                        String.class, Date.class, String.class), BatchBillingSubmissionService.class);

        assertThat(attribute).isNotNull();
        assertThat(attribute.rollbackOn(new BatchBillingSubmissionService.RowNotBilledException(
                failure, 1, new IllegalStateException()))).isTrue();
    }

    @Test
    void shouldThrowBillingValidationException_whenLockedBatchRowAlreadyBilledOnServiceDate() {
        Date serviceDay = startOf(LocalDate.of(2026, Month.APRIL, 29));
        Date serviceDayAfternoon = at(LocalDate.of(2026, Month.APRIL, 29), LocalTime.of(14, 30));
        BatchBilling first = new BatchBilling();
        first.setId(1);
        // The column is a DATE, so the stored value has no time; a submit without a
        // chosen date bills "now". Both name the same service day.
        first.setLastBilledDate(new java.sql.Date(serviceDay.getTime()));
        when(batchBillingDAO.findForUpdate(42, "A007A")).thenReturn(List.of(first));

        assertThatThrownBy(() -> service.submitAll(List.of(
                new BatchBillingSubmissionService.Row("A007A", "250", 42, "999998")),
                "clinic-a", serviceDayAfternoon, "999998"))
                .isInstanceOf(BatchBillingSubmissionService.AlreadyBilledException.class)
                .hasMessageContaining("already billed on this service date")
                .hasMessageContaining("row 1 of 1")
                .satisfies(refused -> assertThat(refused.getMessage()).doesNotContain("42").doesNotContain("A007A"));

        verify(headerCreationService, never()).createBill(any(), any(), any(), any(), any(), any(), any());
        verify(batchBillingDAO, never()).merge(any());
    }

    @Test
    void shouldBillAgainAndMoveLastBilledDate_whenRowWasBilledOnEarlierServiceDate() {
        Date lastMonth = startOf(LocalDate.of(2026, Month.MARCH, 30));
        Date serviceDay = startOf(LocalDate.of(2026, Month.APRIL, 29));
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
        Date lastBilled = startOf(LocalDate.of(2026, Month.APRIL, 29));
        Date earlierVisit = startOf(LocalDate.of(2026, Month.APRIL, 22));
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
        verify(billingOnItemDao).hasActiveBillForServiceDate(42, "A007A", LocalDate.of(2026, Month.APRIL, 22));
        verify(batchBillingDAO).merge(first);
        // The list keeps showing the later visit; a late entry never moves the date backwards.
        assertThat(toDay(first.getLastBilledDate())).isEqualTo(LocalDate.of(2026, Month.APRIL, 29));
    }

    @Test
    void shouldRefuseWholeBatch_whenPatientAlreadyHasBillForCodeOnServiceDate() {
        // Bill 2026-04-22, then 2026-04-29, then send the 2026-04-22 submit again (Back, or a second tab):
        // the last-billed date is the later day, so only the existing bill can show it is a repeat.
        Date earlierVisit = startOf(LocalDate.of(2026, Month.APRIL, 22));
        BatchBilling first = new BatchBilling();
        first.setId(1);
        first.setLastBilledDate(new java.sql.Date(startOf(LocalDate.of(2026, Month.APRIL, 29)).getTime()));
        BatchBilling second = new BatchBilling();
        second.setId(2);
        when(batchBillingDAO.findForUpdate(42, "A007A")).thenReturn(List.of(first));
        when(batchBillingDAO.findForUpdate(43, "K005A")).thenReturn(List.of(second));
        when(billingOnItemDao.hasActiveBillForServiceDate(43, "K005A", LocalDate.of(2026, Month.APRIL, 22))).thenReturn(true);

        assertThatThrownBy(() -> service.submitAll(List.of(
                new BatchBillingSubmissionService.Row("A007A", "250", 42, "999998"),
                new BatchBillingSubmissionService.Row("K005A", "401", 43, "999999")),
                "clinic-a", earlierVisit, "999998"))
                .isInstanceOf(BatchBillingSubmissionService.AlreadyBilledException.class)
                .hasMessageContaining("row 2 of 2")
                .satisfies(refused -> assertThat(refused.getMessage()).doesNotContain("43").doesNotContain("K005A"))
                .satisfies(refused -> {
                    var alreadyBilled = (BatchBillingSubmissionService.AlreadyBilledException) refused;
                    assertThat(alreadyBilled.rowNumbers()).containsExactly(2);
                    assertThat(alreadyBilled.rowCount()).isEqualTo(2);
                });

        // Every row is checked before any is billed, so the first row is not billed either.
        verify(headerCreationService, never()).createBill(any(), any(), any(), any(), any(), any(), any());
        verify(batchBillingDAO, never()).merge(any());
        assertThat(second.getLastBilledDate()).isNull();
    }

    @Test
    void shouldNameEveryAlreadyBilledRow_whenSeveralWereBilledBefore() {
        // The page names the rows to untick. Naming only the first sent the user back for each of the others.
        LocalDate day = LocalDate.of(2026, Month.APRIL, 29);
        BatchBilling first = new BatchBilling();
        first.setId(1);
        first.setLastBilledDate(new java.sql.Date(startOf(day).getTime()));
        BatchBilling second = new BatchBilling();
        second.setId(2);
        BatchBilling third = new BatchBilling();
        third.setId(3);
        when(batchBillingDAO.findForUpdate(42, "A007A")).thenReturn(List.of(first));
        when(batchBillingDAO.findForUpdate(43, "K005A")).thenReturn(List.of(second));
        when(batchBillingDAO.findForUpdate(44, "A007A")).thenReturn(List.of(third));
        when(billingOnItemDao.hasActiveBillForServiceDate(44, "A007A", day)).thenReturn(true);

        assertThatThrownBy(() -> service.submitAll(List.of(
                new BatchBillingSubmissionService.Row("A007A", "250", 42, "999998"),
                new BatchBillingSubmissionService.Row("K005A", "401", 43, "999998"),
                new BatchBillingSubmissionService.Row("A007A", "250", 44, "999998")),
                "clinic-a", startOf(day), "999998"))
                .isInstanceOf(BatchBillingSubmissionService.AlreadyBilledException.class)
                .hasMessage("Batch billing rows 1, 3 of 3 were already billed on this service date")
                .satisfies(refused -> {
                    var alreadyBilled = (BatchBillingSubmissionService.AlreadyBilledException) refused;
                    assertThat(alreadyBilled.rowNumbers()).containsExactly(1, 3);
                    assertThat(alreadyBilled.rowCount()).isEqualTo(3);
                });

        verify(headerCreationService, never()).createBill(any(), any(), any(), any(), any(), any(), any());
        verify(batchBillingDAO, never()).merge(any());
    }

    @Test
    void shouldLockEveryRowInPatientOrder_beforeReadingAnythingElse() {
        BatchBilling first = new BatchBilling();
        first.setId(1);
        BatchBilling second = new BatchBilling();
        second.setId(2);
        when(batchBillingDAO.findForUpdate(42, "A007A")).thenReturn(List.of(first));
        when(batchBillingDAO.findForUpdate(43, "K005A")).thenReturn(List.of(second));
        when(headerCreationService.createBill(any(), any(), any(), any(), any(), any(), any())).thenReturn("1.00");

        service.submitAll(List.of(
                new BatchBillingSubmissionService.Row("K005A", "401", 43, "999999"),
                new BatchBillingSubmissionService.Row("A007A", "250", 42, "999998")),
                "clinic-a", billingDate, "999998");

        // Locks first, in one order whatever the page's order, so two batches sharing rows cannot deadlock and
        // the existing-bill check reads after any earlier submit of these rows committed.
        org.mockito.InOrder order = org.mockito.Mockito.inOrder(batchBillingDAO, headerCreationService, billingOnItemDao);
        order.verify(batchBillingDAO).findForUpdate(42, "A007A");
        order.verify(batchBillingDAO).findForUpdate(43, "K005A");
        order.verify(headerCreationService).isBillableDemographic(43);
        order.verify(billingOnItemDao).hasActiveBillForServiceDate(eq(43), eq("K005A"), any());
        order.verify(headerCreationService).createBill(eq("999999"), eq(43), eq("K005A"), any(), any(), any(), any());
    }

    @Test
    void shouldRefuseSecondCopy_whenSameRowIsSelectedTwiceInOneSubmission() {
        BatchBilling first = new BatchBilling();
        first.setId(1);
        when(batchBillingDAO.findForUpdate(42, "A007A")).thenReturn(List.of(first));
        BatchBillingSubmissionService.Row row = new BatchBillingSubmissionService.Row("A007A", "250", 42, "999998");

        assertThatThrownBy(() -> service.submitAll(List.of(row, row), "clinic-a", billingDate, "999998"))
                .isInstanceOf(BatchBillingSubmissionService.AlreadyBilledException.class)
                .hasMessageContaining("row 2 of 2")
                .extracting(e -> ((BatchBillingSubmissionService.AlreadyBilledException) e).rowNumbers())
                .isEqualTo(List.of(2));

        verify(batchBillingDAO).findForUpdate(42, "A007A");
        // Refused before anything is billed: the first copy is not billed and then rolled back.
        verify(headerCreationService, never()).createBill(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void shouldRefuseSecondCopy_whenSameEntryIsSelectedTwiceWithAnotherDiagnosis() {
        // Two rows for one patient and fee code are one batch entry, whatever diagnosis each carries.
        BatchBilling first = new BatchBilling();
        first.setId(1);
        when(batchBillingDAO.findForUpdate(42, "A007A")).thenReturn(List.of(first));

        assertThatThrownBy(() -> service.submitAll(List.of(
                new BatchBillingSubmissionService.Row("A007A", "250", 42, "999998"),
                new BatchBillingSubmissionService.Row("A007A", "401", 42, "999998")),
                "clinic-a", billingDate, "999998"))
                .isInstanceOf(BatchBillingSubmissionService.AlreadyBilledException.class)
                .extracting(e -> ((BatchBillingSubmissionService.AlreadyBilledException) e).rowNumbers())
                .isEqualTo(List.of(2));

        verify(headerCreationService, never()).createBill(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void shouldRefuseSubmission_whenServiceDateIsMissing() {
        // Without a date the same-date check could not refuse a repeat, and the bill would have no service date.
        assertThatThrownBy(() -> service.submitAll(List.of(
                new BatchBillingSubmissionService.Row("A007A", "250", 42, "999998")),
                "clinic-a", null, "999998"))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("service date");

        verifyNoInteractions(headerCreationService, batchBillingDAO);
    }

    private static Date startOf(LocalDate day) {
        return Date.from(day.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    private static LocalDate toDay(Date date) {
        return java.time.Instant.ofEpochMilli(date.getTime()).atZone(ZoneId.systemDefault()).toLocalDate();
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
        BatchBilling second = new BatchBilling();
        second.setId(2);
        when(batchBillingDAO.findForUpdate(42, "A007A")).thenReturn(List.of(first));
        when(batchBillingDAO.findForUpdate(43, "K005A")).thenReturn(List.of(second));
        when(headerCreationService.isBillableDemographic(42)).thenReturn(true);
        when(headerCreationService.isBillableDemographic(43)).thenReturn(false);

        BatchBillingSubmissionService.SubmitResult result = service.submitAll(List.of(
                new BatchBillingSubmissionService.Row("A007A", "250", 42, "999998"),
                new BatchBillingSubmissionService.Row("K005A", "401", 43, "999999")),
                "clinic-a", billingDate, "999998");

        assertThat(result.submittedCount()).isZero();
        assertThat(result.failures()).hasSize(1);
        assertThat(result.failures().get(0).rowIndex()).isEqualTo(1);
        assertThat(result.failures().get(0).message()).isEqualTo("patient record not found");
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
