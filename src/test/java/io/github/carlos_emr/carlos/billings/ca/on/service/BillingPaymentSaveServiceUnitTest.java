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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.stream.IntStream;

import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.web.ThirdPartyPaymentForm;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONItemDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingOnItemPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingOnTransactionDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;
import io.github.carlos_emr.carlos.commn.model.BillingOnItemPayment;
import io.github.carlos_emr.carlos.commn.model.BillingOnTransaction;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link BillingPaymentSaveService} — the atomic
 * 10-write payment save service. Pins:
 * <ul>
 *   <li>BillingValidationException when bill row missing (concurrent delete)</li>
 *   <li>Happy-path delegation order: header merge → ext upserts → payment row → per-item rows</li>
 *   <li>Zero sums skip ext upserts BUT pay-method always upserts</li>
 *   <li>Unknown selection silently skipped (does NOT fail the whole batch)</li>
 *   <li>Per-item payment+discount=0 short-circuit</li>
 *   <li>The form of the payments window: what is refused, and which sum a row counts in</li>
 *   <li>Mid-loop DAO failure propagates so @Transactional rolls back</li>
 * </ul>
 */
@DisplayName("BillingPaymentSaveService")
@Tag("unit")
@Tag("billing")
class BillingPaymentSaveServiceUnitTest extends CarlosUnitTestBase {

    @Mock private BillingONCHeader1Dao bCh1Dao;
    @Mock private BillingONExtDao bExtDao;
    @Mock private BillingONItemDao bItemDao;
    @Mock private BillingONPaymentDao bPaymentDao;
    @Mock private BillingOnItemPaymentDao bItemPaymentDao;
    @Mock private BillingOnTransactionDao bTransactionDao;
    @Mock private BillingThirdPartyService thirdPartyService;

    private BillingPaymentSaveService svc;
    private AutoCloseable mockitoCloseable;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        svc = new BillingPaymentSaveService(bCh1Dao, bExtDao, bItemDao, bPaymentDao,
                bItemPaymentDao, bTransactionDao, thirdPartyService);
        // Default: ext lookups return zero (mimics no-prior-ext-row).
        when(bExtDao.getAccountVal(anyInt(), anyString()))
                .thenReturn(BigDecimal.ZERO);
        // Default: parent payment persist assigns a generated id (mimics Hibernate).
        doAnswer(inv -> {
            assignIdField(inv.getArgument(0), 9001);
            return null;
        }).when(bPaymentDao).persist(any(BillingONPayment.class));
    }

    @AfterEach
    void tearDown() throws Exception {
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    @Test
    void shouldThrowBillingValidationException_whenBillRowMissing() {
        when(bCh1Dao.findForUpdate(101)).thenReturn(null);
        BillingPaymentSaveService.Command cmd = sampleCommand(101, List.of());

        assertThatThrownBy(() -> svc.saveThirdPartyPayment(cmd))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("101");

        // No writes attempted on missing-bill path.
        verify(bCh1Dao, never()).merge(any());
        verify(bPaymentDao, never()).persist(any());
        verify(bItemPaymentDao, never()).persist(any());
    }

    @Test
    void shouldLockAndMergeHeader_whenStatusOnlyUpdateRequested() {
        BillingONCHeader1 ch1 = headerWithPaidAndDemo(BigDecimal.ZERO, 7);
        ch1.setStatus("O");
        when(bCh1Dao.findForUpdate(101)).thenReturn(ch1);

        svc.updateStatusOnly(101, "S");

        assertThat(ch1.getStatus()).isEqualTo("S");
        verify(bCh1Dao).findForUpdate(101);
        verify(bCh1Dao).merge(ch1);
        verify(bPaymentDao, never()).persist(any());
        verify(thirdPartyService, never()).keyExists(anyString(), anyString());
    }

    @Test
    void shouldDelegateInOrder_whenAllSumsPositive() {
        BillingONCHeader1 ch1 = headerWithPaidAndDemo(new BigDecimal("0.00"), 7);
        when(bCh1Dao.findForUpdate(101)).thenReturn(ch1);
        when(bExtDao.getAccountVal(eq(101), anyString())).thenReturn(BigDecimal.ZERO);
        BillingONItem item = itemForBill(101);
        when(bItemDao.find(11)).thenReturn(item);
        when(bTransactionDao.getTransTemplate(eq(ch1), eq(item), any(), anyString(), anyInt()))
                .thenReturn(new BillingOnTransaction());

        BillingPaymentSaveService.Line line = new BillingPaymentSaveService.Line(
                11, "payment", new BigDecimal("80.00"), new BigDecimal("0.00"));
        BillingPaymentSaveService.Command cmd = new BillingPaymentSaveService.Command(
                101, new Date(), "999998", 1, "1",
                new BigDecimal("80.00"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                null, List.of(line));

        svc.saveThirdPartyPayment(cmd);

        // Payment-key ext upsert + header.paid bumped + header merge happens before payment-row persist.
        InOrder order = inOrder(thirdPartyService, bCh1Dao, bPaymentDao, bItemPaymentDao, bTransactionDao);
        order.verify(thirdPartyService).keyExists("101", BillingONExtDao.KEY_PAYMENT);
        order.verify(bCh1Dao).merge(ch1);
        // Pay-method ext-key upsert is unconditional.
        order.verify(thirdPartyService).keyExists("101", BillingONExtDao.KEY_PAY_METHOD);
        order.verify(bPaymentDao).persist(any(BillingONPayment.class));
        order.verify(bItemPaymentDao).persist(any(BillingOnItemPayment.class));
        order.verify(bTransactionDao).persist(any(BillingOnTransaction.class));
    }

    @Test
    void shouldThrowBillingValidationException_beforeHeaderPaidChangesWhenItemRowMissing() {
        BillingONCHeader1 ch1 = headerWithPaidAndDemo(new BigDecimal("20.00"), 7);
        when(bCh1Dao.findForUpdate(101)).thenReturn(ch1);
        when(bItemDao.find(11)).thenReturn(null);

        BillingPaymentSaveService.Line line = new BillingPaymentSaveService.Line(
                11, "payment", new BigDecimal("80.00"), new BigDecimal("0.00"));
        BillingPaymentSaveService.Command cmd = new BillingPaymentSaveService.Command(
                101, new Date(), "999998", 1, "1",
                new BigDecimal("80.00"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                null, List.of(line));

        assertThatThrownBy(() -> svc.saveThirdPartyPayment(cmd))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("11");

        assertThat(ch1.getPaid()).isEqualByComparingTo("20.00");
        verify(bCh1Dao, never()).merge(any());
        verify(thirdPartyService, never()).keyExists(anyString(), anyString());
        verify(bPaymentDao, never()).persist(any());
        verify(bItemPaymentDao, never()).persist(any());
        verify(bTransactionDao, never()).persist(any());
    }

    @Test
    void shouldRecordNothing_whenAServiceOfTheFormWasTakenOffTheBill() {
        BillingONCHeader1 ch1 = headerWithPaidAndDemo(new BigDecimal("20.00"), 7);
        when(bCh1Dao.findForUpdate(101)).thenReturn(ch1);
        BillingONItem onTheBill = itemForBill(101);
        BillingONItem takenOff = itemForBill(101);
        takenOff.setServiceCode("A007A");
        takenOff.setStatus(BillingONItem.DELETED);
        when(bItemDao.find(11)).thenReturn(onTheBill);
        when(bItemDao.find(12)).thenReturn(takenOff);
        BillingPaymentSaveService.Command cmd = new BillingPaymentSaveService.Command(
                101, new Date(), "999998", 1, "1",
                new BigDecimal("120.00"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                null, List.of(new BillingPaymentSaveService.Line(11, "payment", new BigDecimal("80.00"), BigDecimal.ZERO),
                        new BillingPaymentSaveService.Line(12, "payment", new BigDecimal("40.00"), BigDecimal.ZERO)));

        assertThatThrownBy(() -> svc.saveThirdPartyPayment(cmd))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("Service A007A is not on bill 101 any more");

        assertThat(ch1.getPaid()).isEqualByComparingTo("20.00");
        verify(bCh1Dao, never()).merge(any());
        verify(bPaymentDao, never()).persist(any());
        verify(bItemPaymentDao, never()).persist(any());
        verify(bTransactionDao, never()).persist(any());
    }

    @Test
    void shouldThrowBillingValidationException_whenItemBelongsToDifferentBill() {
        BillingONCHeader1 ch1 = headerWithPaidAndDemo(new BigDecimal("20.00"), 7);
        when(bCh1Dao.findForUpdate(101)).thenReturn(ch1);
        when(bItemDao.find(11)).thenReturn(itemForBill(202));

        BillingPaymentSaveService.Line line = new BillingPaymentSaveService.Line(
                11, "payment", new BigDecimal("80.00"), new BigDecimal("0.00"));
        BillingPaymentSaveService.Command cmd = new BillingPaymentSaveService.Command(
                101, new Date(), "999998", 1, "1",
                new BigDecimal("80.00"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                null, List.of(line));

        assertThatThrownBy(() -> svc.saveThirdPartyPayment(cmd))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("does not belong to bill 101");

        assertThat(ch1.getPaid()).isEqualByComparingTo("20.00");
        verify(bCh1Dao, never()).merge(any());
        verify(thirdPartyService, never()).keyExists(anyString(), anyString());
        verify(bPaymentDao, never()).persist(any());
        verify(bItemPaymentDao, never()).persist(any());
        verify(bTransactionDao, never()).persist(any());
    }

    @Test
    void shouldSkipZeroSumExtUpserts_butAlwaysUpsertPayMethod() {
        BillingONCHeader1 ch1 = headerWithPaidAndDemo(BigDecimal.ZERO, 7);
        when(bCh1Dao.findForUpdate(101)).thenReturn(ch1);

        BillingPaymentSaveService.Command cmd = new BillingPaymentSaveService.Command(
                101, new Date(), "999998", 1, "1",
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                null, List.of());

        svc.saveThirdPartyPayment(cmd);

        // None of the 4 conditional ext upserts fire when their sum is zero.
        verify(thirdPartyService, never()).keyExists("101", BillingONExtDao.KEY_PAYMENT);
        verify(thirdPartyService, never()).keyExists("101", BillingONExtDao.KEY_DISCOUNT);
        verify(thirdPartyService, never()).keyExists("101", BillingONExtDao.KEY_REFUND);
        verify(thirdPartyService, never()).keyExists("101", BillingONExtDao.KEY_CREDIT);
        // Pay-method is unconditional.
        verify(thirdPartyService, times(1)).keyExists("101", BillingONExtDao.KEY_PAY_METHOD);
        // Header merge skipped because nothing changed.
        verify(bCh1Dao, never()).merge(any());
        // Parent payment row still persists (caller intent: this is the audit trail).
        verify(bPaymentDao, times(1)).persist(any(BillingONPayment.class));
    }

    @Test
    void shouldSilentlySkipUnknownSelection_andNotFailBatch() {
        BillingONCHeader1 ch1 = headerWithPaidAndDemo(BigDecimal.ZERO, 7);
        when(bCh1Dao.findForUpdate(101)).thenReturn(ch1);
        when(bItemDao.find(11)).thenReturn(new BillingONItem());

        BillingPaymentSaveService.Line unknownLine = new BillingPaymentSaveService.Line(
                11, "transfer", new BigDecimal("10.00"), BigDecimal.ZERO); // unknown selection
        BillingPaymentSaveService.Command cmd = new BillingPaymentSaveService.Command(
                101, new Date(), "999998", 1, "1",
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                null, List.of(unknownLine));

        svc.saveThirdPartyPayment(cmd);

        // Parent payment persists; the unknown-selection line is silently skipped.
        verify(bPaymentDao, times(1)).persist(any(BillingONPayment.class));
        verify(bItemPaymentDao, never()).persist(any());
        verify(bTransactionDao, never()).persist(any());
    }

    @Test
    void shouldSkipPaymentLine_whenAmountAndDiscountBothZero() {
        BillingONCHeader1 ch1 = headerWithPaidAndDemo(BigDecimal.ZERO, 7);
        when(bCh1Dao.findForUpdate(101)).thenReturn(ch1);
        when(bItemDao.find(11)).thenReturn(new BillingONItem());

        BillingPaymentSaveService.Line zeroLine = new BillingPaymentSaveService.Line(
                11, "payment", BigDecimal.ZERO, BigDecimal.ZERO);
        BillingPaymentSaveService.Command cmd = new BillingPaymentSaveService.Command(
                101, new Date(), "999998", 1, "1",
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                null, List.of(zeroLine));

        svc.saveThirdPartyPayment(cmd);

        // Both amount and discount zero on a "payment" line → no ItemPayment row.
        verify(bItemPaymentDao, never()).persist(any());
    }

    @Test
    void shouldPropagate_whenItemPaymentDaoThrowsMidLoop() {
        BillingONCHeader1 ch1 = headerWithPaidAndDemo(BigDecimal.ZERO, 7);
        when(bCh1Dao.findForUpdate(101)).thenReturn(ch1);
        when(bItemDao.find(11)).thenReturn(itemForBill(101));
        doThrow(new RuntimeException("ip-fail")).when(bItemPaymentDao).persist(any());

        BillingPaymentSaveService.Line line = new BillingPaymentSaveService.Line(
                11, "refund", new BigDecimal("5.00"), BigDecimal.ZERO);
        BillingPaymentSaveService.Command cmd = new BillingPaymentSaveService.Command(
                101, new Date(), "999998", 1, "1",
                BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("5.00"), BigDecimal.ZERO,
                null, List.of(line));

        assertThatThrownBy(() -> svc.saveThirdPartyPayment(cmd))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("ip-fail");

        // Parent payment DID persist before the throw — Spring's @Transactional
        // proxy rolls it back, NOT the service.
        verify(bPaymentDao, times(1)).persist(any(BillingONPayment.class));
    }

    @Test
    void shouldUpdateHeaderStatus_whenNewStatusDiffers() {
        BillingONCHeader1 ch1 = headerWithPaidAndDemo(BigDecimal.ZERO, 7);
        ch1.setStatus("O");
        when(bCh1Dao.findForUpdate(101)).thenReturn(ch1);

        BillingPaymentSaveService.Command cmd = new BillingPaymentSaveService.Command(
                101, new Date(), "999998", 1, "1",
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                "S", List.of());

        svc.saveThirdPartyPayment(cmd);

        assertThat(ch1.getStatus()).isEqualTo("S");
        verify(bCh1Dao, times(1)).merge(ch1);
    }

    private static BillingPaymentSaveService.Command statusCommand(String newStatus) {
        return new BillingPaymentSaveService.Command(
                101, new Date(), "999998", 1, "1",
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                newStatus, List.of());
    }

    private static BillingPaymentSaveService.Command paidCommand(String newStatus) {
        return new BillingPaymentSaveService.Command(
                101, new Date(), "999998", 1, "1",
                new BigDecimal("10.00"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                newStatus, List.of());
    }

    private BillingONCHeader1 billWith(String status, String payProgram) {
        BillingONCHeader1 ch1 = headerWithPaidAndDemo(BigDecimal.ZERO, 7);
        ch1.setStatus(status);
        ch1.setPayProgram(payProgram);
        when(bCh1Dao.findForUpdate(101)).thenReturn(ch1);
        return ch1;
    }

    @Test
    void shouldRefuseStatus_whenPostedStatusIsNotSettle() {
        BillingONCHeader1 ch1 = billWith("O", "PAT");

        assertThatThrownBy(() -> svc.saveThirdPartyPayment(statusCommand("D")))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("Only Settle");

        assertThat(ch1.getStatus()).isEqualTo("O");
        verify(bCh1Dao, never()).merge(any());
    }

    @Test
    void shouldRefuseSettle_whenBillStatusIsBilled() {
        BillingONCHeader1 ch1 = billWith("B", "PAT");

        assertThatThrownBy(() -> svc.saveThirdPartyPayment(statusCommand("S")))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("cannot be settled");

        assertThat(ch1.getStatus()).isEqualTo("B");
        verify(bCh1Dao, never()).merge(any());
    }

    @Test
    void shouldRefuseSettle_whenBillIsBadDebt() {
        BillingONCHeader1 ch1 = billWith("X", "PAT");

        assertThatThrownBy(() -> svc.saveThirdPartyPayment(statusCommand("S")))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("cannot be settled");

        assertThat(ch1.getStatus()).isEqualTo("X");
        verify(bCh1Dao, never()).merge(any());
    }

    @Test
    void shouldSettle_whenBillIsPatientBilled() {
        BillingONCHeader1 ch1 = billWith("P", "PAT");

        svc.saveThirdPartyPayment(statusCommand("S"));

        assertThat(ch1.getStatus()).isEqualTo("S");
        verify(bCh1Dao, times(1)).merge(ch1);
    }

    @Test
    void shouldSettle_whenBillHasNoStatus() {
        BillingONCHeader1 ch1 = billWith(null, "PAT");

        svc.saveThirdPartyPayment(statusCommand("S"));

        assertThat(ch1.getStatus()).isEqualTo("S");
    }

    @Test
    void shouldSettle_whenBillStatusIsBlank() {
        BillingONCHeader1 ch1 = billWith("", "PAT");

        svc.saveThirdPartyPayment(statusCommand("S"));

        assertThat(ch1.getStatus()).isEqualTo("S");
    }

    @Test
    void shouldRefuseWholeSave_whenSettleRefused() {
        BillingONCHeader1 ch1 = billWith("B", "PAT");

        assertThatThrownBy(() -> svc.saveThirdPartyPayment(paidCommand("S")))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("cannot be settled");

        verify(bPaymentDao, never()).persist(any(BillingONPayment.class));
        assertThat(ch1.getStatus()).isEqualTo("B");
    }

    @Test
    void shouldRefusePayment_whenBillIsOhip() {
        billWith("O", "HCP");

        assertThatThrownBy(() -> svc.saveThirdPartyPayment(paidCommand(null)))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("third-party");

        verify(bPaymentDao, never()).persist(any(BillingONPayment.class));
        verify(bCh1Dao, never()).merge(any());
    }

    @Test
    void shouldRefusePayment_whenBillIsWcb() {
        billWith("O", "WCB");

        assertThatThrownBy(() -> svc.saveThirdPartyPayment(paidCommand(null)))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("third-party");

        verify(bPaymentDao, never()).persist(any(BillingONPayment.class));
        verify(bCh1Dao, never()).merge(any());
    }

    @Test
    void shouldRefusePayment_whenBillIsDeleted() {
        billWith("D", "PAT");

        assertThatThrownBy(() -> svc.saveThirdPartyPayment(paidCommand(null)))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("third-party");

        verify(bPaymentDao, never()).persist(any(BillingONPayment.class));
        verify(bCh1Dao, never()).merge(any());
    }

    @Test
    void shouldRefuseStatusOnly_whenBillIsRmb() {
        billWith("O", "RMB");

        assertThatThrownBy(() -> svc.updateStatusOnly(101, "S"))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("third-party")
                .hasMessageContaining("status not updated");

        verify(bCh1Dao, never()).merge(any());
    }

    @Test
    void shouldRefuseStatusOnly_whenBillIsBilled() {
        BillingONCHeader1 ch1 = billWith("B", "PAT");

        assertThatThrownBy(() -> svc.updateStatusOnly(101, "S"))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("cannot be settled");

        assertThat(ch1.getStatus()).isEqualTo("B");
        verify(bCh1Dao, never()).merge(any());
    }

    @Test
    void shouldRefuseStatusOnly_whenPostedStatusIsNotSettle() {
        billWith("O", "PAT");

        assertThatThrownBy(() -> svc.updateStatusOnly(101, "D"))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("Only Settle");

        verify(bCh1Dao, never()).merge(any());
    }

    @Test
    void shouldSettleOpenBill_whenStatusOnlySettleRequested() {
        BillingONCHeader1 ch1 = billWith("O", "PAT");

        svc.updateStatusOnly(101, "S");

        assertThat(ch1.getStatus()).isEqualTo("S");
        verify(bCh1Dao, times(1)).merge(ch1);
    }

    @Test
    void shouldDoNothing_whenStatusOnlyRepeatsCurrentStatusOnThirdPartyBill() {
        billWith("S", "PAT");

        svc.updateStatusOnly(101, "S");

        verify(bCh1Dao, never()).merge(any());
    }

    @Test
    void shouldReduceHeaderPaid_whenRefundIsSaved() {
        BillingONCHeader1 ch1 = headerWithPaidAndDemo(new BigDecimal("100.00"), 7);
        when(bCh1Dao.findForUpdate(101)).thenReturn(ch1);
        when(bExtDao.getAccountVal(eq(101), anyString())).thenReturn(BigDecimal.ZERO);

        BillingPaymentSaveService.Command cmd = new BillingPaymentSaveService.Command(
                101, new Date(), "999998", 1, "1",
                BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("15.00"), BigDecimal.ZERO,
                null, List.of());

        svc.saveThirdPartyPayment(cmd);

        assertThat(ch1.getPaid()).isEqualByComparingTo("85.00");
        verify(bCh1Dao).merge(ch1);
        verify(thirdPartyService).keyExists("101", BillingONExtDao.KEY_PAYMENT);
        verify(thirdPartyService).add3rdBillExt("101", "7", BillingONExtDao.KEY_PAYMENT, "85.00");
        verify(thirdPartyService).keyExists("101", BillingONExtDao.KEY_REFUND);
        verify(thirdPartyService).add3rdBillExt("101", "7", BillingONExtDao.KEY_REFUND, "15.00");
    }

    @Test
    void shouldCarryForwardEveryOscar19Refund_whenInvoiceHasOnlyLinkedRefundRows() {
        // OSCAR 19 correction page: 100 paid, then refunds of 5 and 15, each on its own
        // zero-total payment with a linked refund row. Header paid 80.00, no invoice-level row.
        BillingONCHeader1 ch1 = headerWithPaidAndDemo(new BigDecimal("80.00"), 7);
        when(bCh1Dao.findForUpdate(101)).thenReturn(ch1);
        when(bPaymentDao.find3rdPartyPaymentsByBillingNoWithExtItems(101)).thenReturn(List.of(
                oscar19Payment(1, BillingONExtDao.KEY_PAYMENT, "100.00"),
                oscar19Payment(2, BillingONExtDao.KEY_REFUND, "5.00"),
                oscar19Payment(3, BillingONExtDao.KEY_REFUND, "15.00")));
        // The newest linked row: the last refund alone.
        when(bExtDao.getAccountVal(101, BillingONExtDao.KEY_REFUND)).thenReturn(new BigDecimal("15.00"));
        when(thirdPartyService.keyExists("101", BillingONExtDao.KEY_REFUND)).thenReturn(true);

        BillingPaymentSaveService.Command cmd = new BillingPaymentSaveService.Command(
                101, new Date(), "999998", 1, "1",
                BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("10.00"), BigDecimal.ZERO,
                null, List.of());

        svc.saveThirdPartyPayment(cmd);

        assertThat(ch1.getPaid()).isEqualByComparingTo("70.00");
        verify(thirdPartyService).updateKeyValue("101", BillingONExtDao.KEY_REFUND, "30.00");
    }

    private static BillingONPayment oscar19Payment(int id, String key, String value) {
        BillingONPayment row = new BillingONPayment();
        row.setId(id);
        row.setBillingNo(101);
        io.github.carlos_emr.carlos.commn.model.BillingONExt linked =
                new io.github.carlos_emr.carlos.commn.model.BillingONExt();
        linked.setId(500 + id);
        linked.setBillingNo(101);
        linked.setPaymentId(id);
        linked.setKeyVal(key);
        linked.setValue(value);
        row.getBillingONExtItems().add(linked);
        return row;
    }

    private static BillingONCHeader1 headerWithPaidAndDemo(BigDecimal paid, int demoNo) {
        BillingONCHeader1 h = new BillingONCHeader1();
        try {
            java.lang.reflect.Field paidField = BillingONCHeader1.class.getDeclaredField("paid");
            paidField.setAccessible(true);
            paidField.set(h, paid);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("BillingONCHeader1.paid field structure changed?", e);
        }
        h.setDemographicNo(demoNo);
        h.setPayProgram("PAT");
        return h;
    }

    @Test
    void shouldAddEachRowToTheSumOfItsKind_whenTheWindowIsSaved() {
        billWith("O", "PAT");
        when(bItemDao.find(anyInt())).thenReturn(itemForBill(101));
        when(bTransactionDao.getTransTemplate(any(), any(), any(), any(), anyInt()))
                .thenAnswer(unused -> new BillingOnTransaction());

        svc.save(window(" 2026-4-9 ", null, List.of("payment", "payment", "refund", "credit"),
                List.of(" 10.50 ", "20", "3", "4"), List.of("1", "", "9", "9")), "999998");

        ArgumentCaptor<BillingONPayment> payment = ArgumentCaptor.forClass(BillingONPayment.class);
        verify(bPaymentDao).persist(payment.capture());
        assertThat(payment.getValue().getTotal_payment()).isEqualByComparingTo("30.50");
        assertThat(payment.getValue().getTotal_discount()).as("only a payment has a discount").isEqualByComparingTo("1");
        assertThat(payment.getValue().getTotal_refund()).isEqualByComparingTo("3");
        assertThat(payment.getValue().getTotal_credit()).isEqualByComparingTo("4");
        assertThat(payment.getValue().getPaymentDateFormatted()).isEqualTo("2026-04-09");
        assertThat(payment.getValue().getPaymentTypeId()).isEqualTo(7);
        assertThat(payment.getValue().getCreator()).isEqualTo("999998");
        verify(bItemPaymentDao, times(4)).persist(any(BillingOnItemPayment.class));
    }

    @ParameterizedTest
    @CsvSource({
            "not-a-number, 0.00,  [not-a-number] is not a valid number",
            "12abc,        0.00,  [12abc] is not a valid number",
            "-5.00,        0.00,  [-5.00] cannot be negative",
            "10.00,        abc,   [abc] is not a valid number"})
    void shouldRefuseTheWholeForm_whenOneAmountIsWrong(String amount, String discount, String problem) {
        ThirdPartyPaymentForm form = window("2026-04-09", "S", List.of("payment", "payment", "payment"),
                List.of("10.00", amount, "5.00"), List.of("0.00", discount, "0.00"));

        assertRefused(form, "Invalid amount on row 1: " + problem + "; payment not saved");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"2026-02-31", "2026-06-31", "31-01-2026", "2026-13-01", " "})
    void shouldRefuseTheForm_whenItsDateDoesNotExist(String date) {
        assertRefused(window(date, "S", List.of("payment"), List.of("10.00"), List.of("0.00")),
                "Missing or unparseable 'paymentDate' parameter; payment not saved");
    }

    @Test
    void shouldRefuseTheForm_whenARowIsNotComplete() {
        assertRefused(window("2026-04-09", null, List.of("payment"), List.of("10.00"), List.of()),
                "The rows of the form are not complete; payment not saved");
        assertRefused(window("2026-04-09", null, List.of("gift"), List.of("10.00"), List.of("0.00")),
                "Row 0 of the form is not complete; payment not saved");
        assertRefused(new ThirdPartyPaymentForm(101, "2026-04-09", 7, null, Collections.singletonList(null),
                List.of("payment"), List.of("10.00"), List.of("0.00"), null),
                "Row 0 of the form is not complete; payment not saved");
        assertRefused(new ThirdPartyPaymentForm(null, "2026-04-09", 7, null, null, null, null, null, null),
                "Missing 'billingNo' parameter; payment not saved");
    }

    @Test
    void shouldOnlySettle_whenTheWindowHasNoAmounts() {
        BillingONCHeader1 invoice = billWith("O", "PAT");

        svc.save(window("2026-04-09", "S", List.of("payment"), List.of("0.00"), List.of("")), "999998");

        assertThat(invoice.getStatus()).isEqualTo("S");
        verify(bPaymentDao, never()).persist(any());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "S")
    void shouldAskForAnAmount_whenThereIsNothingToRecord(String status) {
        billWith("S", "PAT");

        var form = window("2026-04-09", status, List.of("credit"), List.of("0"), List.of("5"));

        assertThatThrownBy(() -> svc.save(form, "999998"))
                .isInstanceOf(BillingValidationException.class)
                .hasMessage("Payments, discounts and refunds can't be all zeros!!");

        verify(bCh1Dao, never()).merge(any());
        verify(bPaymentDao, never()).persist(any());
    }

    private void assertRefused(ThirdPartyPaymentForm form, String reason) {
        assertThatThrownBy(() -> svc.save(form, "999998"))
                .isInstanceOf(BillingValidationException.class).hasMessage(reason);
        verifyNoInteractions(bCh1Dao, bPaymentDao, bItemPaymentDao, bTransactionDao);
    }

    /** The payments window of bill 101, with a row for each kind. */
    private static ThirdPartyPaymentForm window(String date, String status, List<String> kinds, List<String> amounts,
                                                List<String> discounts) {
        List<Integer> items = IntStream.range(11, 11 + kinds.size()).boxed().toList();
        return new ThirdPartyPaymentForm(101, date, 7, status, items, kinds, amounts, discounts, null);
    }

    private static BillingONItem itemForBill(int billNo) {
        BillingONItem item = new BillingONItem();
        item.setCh1Id(billNo);
        return item;
    }

    private static void assignIdField(Object entity, int id) {
        try {
            java.lang.reflect.Field f = entity.getClass().getDeclaredField("id");
            f.setAccessible(true);
            f.set(entity, id);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("id field structure changed on " + entity.getClass(), e);
        }
    }

    private static BillingPaymentSaveService.Command sampleCommand(int billNo,
                                                                   List<BillingPaymentSaveService.Line> items) {
        return new BillingPaymentSaveService.Command(
                billNo, new Date(), "999998", 1, "1",
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                null, items);
    }
}
