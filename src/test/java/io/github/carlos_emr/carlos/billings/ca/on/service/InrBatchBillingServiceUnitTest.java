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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.TreeSet;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.springframework.transaction.TransactionDefinition;

import io.github.carlos_emr.carlos.billing.CA.dao.BillingInrDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillingInr;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrBatchBillingService.BillWriter;
import io.github.carlos_emr.carlos.billings.ca.on.validator.InrBillingServiceDateValidator;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("billing")
@DisplayName("Billing the chosen INR rows")
class InrBatchBillingServiceUnitTest {

    private static final String TODAY = "2026-04-26";

    private final BillingInrDao inrRows = mock(BillingInrDao.class);
    private final RecordingTransactionManager transactions = new RecordingTransactionManager();
    private final InrBatchBillingService service = new InrBatchBillingService(inrRows, transactions);
    private final FormSubmissionGuard.Claim claim = InrRowFixture.claim();
    private final List<Integer> billed = new ArrayList<>();

    private String bill(String serviceDate, Integer... ids) {
        return bill(serviceDate, (row, day) -> billed.add(row.billing().getId()), ids);
    }

    private String bill(String serviceDate, BillWriter writer, Integer... ids) {
        return service.bill(new TreeSet<>(List.of(ids)), serviceDate, Locale.CANADA, claim, writer);
    }

    /** @param lastBilled the day on which the row was last billed, or {@code null} */
    private BillingInr store(int id, String status, String lastBilled) {
        BillingInr row = new BillingInr();
        row.setId(id);
        row.setStatus(status);
        row.setCreateDateTime(ConversionUtils.fromDateString(lastBilled));
        when(inrRows.findForUpdate(id)).thenReturn(row);
        when(inrRows.search_inrbilling_dt_billno(id))
                .thenReturn(Collections.singletonList(new Object[] {row, new Demographic()}));
        return row;
    }

    @Test
    void shouldBillTheRows_inAscendingOrder() {
        BillingInr lastMonth = store(12, "A", "2026-03-26");
        BillingInr fresh = store(3, "O", null);

        assertThat(bill(TODAY, 12, 3)).isNull();

        assertThat(billed).containsExactly(3, 12);
        InOrder locks = inOrder(inrRows);
        locks.verify(inrRows).findForUpdate(3);
        locks.verify(inrRows).findForUpdate(12);
        for (BillingInr row : List.of(fresh, lastMonth)) {
            verify(inrRows).merge(row);
            assertThat(InrBillingServiceDateValidator.lastBilledDay(row)).isEqualTo(LocalDate.of(2026, 4, 26));
        }
    }

    @Test
    void shouldBillThemAll_inOneTransaction() {
        store(3, "O", null);
        store(12, "O", null);

        bill(TODAY, 3, 12);

        assertThat(transactions.begun).isEqualTo(1);
        assertThat(transactions.commits).isEqualTo(1);
        assertThat(transactions.lastIsolationLevel).isEqualTo(TransactionDefinition.ISOLATION_READ_COMMITTED);
        assertThat(claim.canRetry()).isFalse();
    }

    @Test
    void shouldBillOnTheTypedDay_whenItsMonthHasOneDigit() {
        store(7, "O", null);
        List<LocalDate> days = new ArrayList<>();

        bill("2026-5-7", (row, day) -> days.add(day), 7);

        assertThat(days).containsExactly(LocalDate.of(2026, 5, 7));
    }

    @Test
    void shouldKeepTheEarlierDate_whenARowIsBilledAgain() {
        store(7, "A", "2026-03-26");

        bill(TODAY, 7);

        verify(inrRows).recordBilledDate(7, LocalDate.of(2026, 3, 26));
        verify(inrRows).recordBilledDate(7, LocalDate.of(2026, 4, 26));
    }

    @Test
    void shouldWriteNothing_whenNoRowIsChosen() {
        assertThat(bill(TODAY)).isNull();

        assertThat(billed).isEmpty();
        verifyNoInteractions(inrRows);
    }

    @Test
    void shouldRollBackEverything_whenABillCannotBeWritten() {
        store(7, "O", null);

        assertThatThrownBy(() -> bill(TODAY, (row, day) -> {
            throw new IllegalStateException("no space");
        }, 7)).isInstanceOf(IllegalStateException.class).hasMessage("no space");

        assertThat(transactions.rollbacks).isEqualTo(1);
        assertThat(claim.canRetry()).isTrue();
    }

    @Nested
    @DisplayName("Refusing them all")
    class Refusing {

        private void assertRefused(String refusal, String reason) {
            assertThat(refusal).isEqualTo(reason);
            assertThat(billed).isEmpty();
            verify(inrRows, never()).recordBilledDate(anyInt(), any());
            assertThat(transactions.rollbacks).isEqualTo(1);
            assertThat(claim.canRetry()).isTrue();
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"2026-2-30", "tomorrow"})
        void shouldAskForADate_whenThereIsNone(String serviceDate) {
            store(7, "O", null);

            assertRefused(bill(serviceDate, 7),
                    "Enter a service date before generating INR billing. Nothing was billed.");
        }

        @Test
        void shouldSayWhy_inTheLanguageOfThePage() {
            String refusal = service.bill(new TreeSet<>(List.of(7)), "", Locale.CANADA_FRENCH, claim, (row, day) -> { });

            assertRefused(refusal, ResourceBundle.getBundle("oscarResources", Locale.CANADA_FRENCH)
                    .getString("billing.inr.serviceDateMissing"));
        }

        @Test
        void shouldCountTheRows_thatWereLastBilledOnThatDate() {
            store(3, "O", null);
            store(7, "A", TODAY);

            assertRefused(bill(TODAY, 3, 7), "1 of the 2 selected INR rows were already billed on this service date."
                    + " Nothing was billed. Select the rows still to bill and generate again.");
        }

        @Test
        void shouldCountTheRows_thatWereBilledOnThatDateAndLater() {
            store(7, "A", "2026-05-26");
            when(inrRows.hasBilledDate(7, LocalDate.of(2026, 4, 26))).thenReturn(true);

            assertRefused(bill(TODAY, 7), "1 of the 1 selected INR rows were already billed on this service date."
                    + " Nothing was billed. Select the rows still to bill and generate again.");
        }

        @Test
        void shouldNameTheRows_thatWereDeletedMeanwhile() {
            store(3, "O", null);
            store(5, "D", null);

            assertRefused(bill(TODAY, 3, 5, 7), "The selected INR rows with these numbers are no longer available: 5, 7."
                    + " Nothing was billed. Review the selection and try again.");
        }

        @Test
        void shouldNameTheRows_whosePatientHasNoChart() {
            store(3, "O", null);
            store(9, "O", null);
            when(inrRows.search_inrbilling_dt_billno(9)).thenReturn(List.of());

            assertRefused(bill(TODAY, 3, 9), "The selected INR rows with these numbers are no longer available: 9."
                    + " Nothing was billed. Review the selection and try again.");
        }
    }
}
