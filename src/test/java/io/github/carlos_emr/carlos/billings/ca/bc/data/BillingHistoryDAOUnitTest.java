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
package io.github.carlos_emr.carlos.billings.ca.bc.data;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillRecipientsDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingHistoryDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanC12Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS00Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BillingHistory;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanC12;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS00;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The BC billing history archive that every reprocess save writes (#4343).
 *
 * <p>The current-state lookup used a JPA-style {@code ?1} with no value through plain JDBC, so it
 * never found the bill and every archive, and with it every save from the adjust bill page and the
 * Bill Status mass edit, failed with "Archive Not Created".</p>
 *
 * @since 2026-10-07
 */
@DisplayName("BillingHistoryDAO (BC billing history archive)")
@Tag("unit")
@Tag("dao")
@Tag("create")
@Tag("billing")
class BillingHistoryDAOUnitTest extends CarlosUnitTestBase {

    private AutoCloseable mockitoCloseable;

    @Mock private BillingHistoryDao mockBillingHistoryDao;
    @Mock private BillRecipientsDao mockBillRecipientsDao;
    @Mock private BillingDao mockBillingDao;
    @Mock private BillingmasterDAO mockBillingmasterDao;
    @Mock private PlatformTransactionManager transactions;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        registerMock(BillingHistoryDao.class, mockBillingHistoryDao);
        // The lookup builds an MSPReconcile, whose fields fetch these.
        registerMock(BillRecipientsDao.class, mockBillRecipientsDao);
        registerMock(BillingDao.class, mockBillingDao);
        registerMock(BillingmasterDAO.class, mockBillingmasterDao);
        registerMock(PlatformTransactionManager.class, transactions);
        when(mockBillingmasterDao.lockForRemittance(41)).thenReturn(new Billingmaster());
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
    }

    @AfterEach
    void tearDown() throws Exception {
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    @ParameterizedTest
    @CsvSource({"0000042, 0000041", "0000041, 0000042", "0000042,"})
    void shouldUseGreatestSequence_whenArchivingOutsideAnImport(String refusalSequence, String paymentSequence) {
        when(mockBillingmasterDao.findCurrentBillState("41"))
                .thenReturn(new BillingmasterDAO.BillStateRow("999998", "MSP", "O", "27.90", "1"));
        var refusals = createAndRegisterMock(TeleplanC12Dao.class);
        var payments = createAndRegisterMock(TeleplanS00Dao.class);
        var payment = new TeleplanS00();
        payment.setDataSeq(paymentSequence);
        when(payments.findByOfficeNumber("0000041")).thenReturn(List.of(payment));
        var refusal = new TeleplanC12();
        refusal.setDataSeq(refusalSequence);
        when(refusals.findByLocalClaimNo("0000041")).thenReturn(List.of(refusal));

        new BillingHistoryDAO().createBillingHistoryArchive("41");

        var archived = ArgumentCaptor.forClass(BillingHistory.class);
        var order = inOrder(transactions, mockBillingmasterDao, refusals, payments, mockBillingHistoryDao);
        order.verify(transactions).getTransaction(any());
        order.verify(mockBillingmasterDao).lockForRemittance(41);
        order.verify(mockBillingmasterDao).findCurrentBillState("41");
        order.verify(refusals).findByLocalClaimNo("0000041");
        order.verify(payments).findByOfficeNumber("0000041");
        order.verify(mockBillingHistoryDao).persist(archived.capture());
        order.verify(transactions).commit(any());
        assertThat(archived.getValue().getSeqNum()).isEqualTo("0000042");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"abc", "2147483648"})
    void shouldRejectInvalidMasterNumber_beforeStartingAnArchive(String masterNo) {
        var history = new BillingHistoryDAO();

        assertThatThrownBy(() -> history.createBillingHistoryArchive(masterNo))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Invalid billing master number");
        assertThatThrownBy(() -> history.createBillingHistoryArchive(masterNo, "0000001"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Invalid billing master number");
        verifyNoInteractions(transactions, mockBillingmasterDao, mockBillingHistoryDao);
    }

    @Test
    void shouldKeepIncomingSequence_whenArchivingAfterRollover() {
        var refusals = createAndRegisterMock(TeleplanC12Dao.class);
        var payments = createAndRegisterMock(TeleplanS00Dao.class);
        when(mockBillingmasterDao.findCurrentBillState("41"))
                .thenReturn(new BillingmasterDAO.BillStateRow("999998", "MSP", "R", "27.90", "1"));

        new BillingHistoryDAO().createBillingHistoryArchive("41", "0000001");

        var archived = ArgumentCaptor.forClass(BillingHistory.class);
        verify(mockBillingHistoryDao).persist(archived.capture());
        assertThat(archived.getValue().getSeqNum()).isEqualTo("0000001");
        verifyNoInteractions(refusals, payments, transactions);
    }

    @Test
    void shouldKeepTheRecordedSequenceAndAmount_whenReadingHistory() {
        var history = new BillingHistory();
        history.setId(1);
        history.setBillingMasterNo(41);
        history.setSeqNum("0000045");
        history.setAmount("27.90");
        history.setAmountReceived("0.00");
        var payment = new BillingPaymentType();
        payment.setId(1);
        when(mockBillingHistoryDao.findByBillingMasterNo(41))
                .thenReturn(List.<Object[]>of(new Object[]{history, payment}));

        var result = new BillingHistoryDAO().getBillHistory("41").getFirst();
        assertThat(result.getSeqNum()).isEqualTo("0000045");
        assertThat(result.getAmountText()).isEqualTo("27.90");
    }

    @Test
    @DisplayName("should look the bill up by a bound ? parameter and archive its current state")
    void shouldArchiveCurrentState_byBoundBillingmasterNo() {
        // A private bill skips the Teleplan sequence-number lookup, which is not under test here.
        when(mockBillingmasterDao.findCurrentBillState("41"))
                .thenReturn(new BillingmasterDAO.BillStateRow("999998", "Pri", "O", "27.90", "0"));

        new BillingHistoryDAO().createBillingHistoryArchive("41");

        verify(mockBillingmasterDao).findCurrentBillState("41");
        ArgumentCaptor<BillingHistory> archived = ArgumentCaptor.forClass(BillingHistory.class);
        verify(mockBillingHistoryDao).persist(archived.capture());
        assertThat(archived.getValue().getBillingMasterNo()).isEqualTo(41);
        assertThat(archived.getValue().getStatus()).isEqualTo("O");
        assertThat(archived.getValue().getAmount()).isEqualTo("27.90");
    }

    @Test
    @DisplayName("should archive a received payment with its amount and payment type")
    void shouldArchivePayment_withAmountAndPaymentType() {
        // The payment form (PrivatePaymentController) used to find no bill here and archive nothing.
        when(mockBillingmasterDao.findCurrentBillState("41"))
                .thenReturn(new BillingmasterDAO.BillStateRow("999998", "Pri", "P", "27.90", "0"));

        new BillingHistoryDAO().createBillingHistoryArchive("41", 12.5, "3");

        ArgumentCaptor<BillingHistory> archived = ArgumentCaptor.forClass(BillingHistory.class);
        var order = inOrder(transactions, mockBillingmasterDao, mockBillingHistoryDao);
        order.verify(transactions).getTransaction(any());
        order.verify(mockBillingmasterDao).lockForRemittance(41);
        order.verify(mockBillingmasterDao).findCurrentBillState("41");
        order.verify(mockBillingHistoryDao).persist(archived.capture());
        order.verify(transactions).commit(any());
        assertThat(archived.getValue().getBillingMasterNo()).isEqualTo(41);
        assertThat(archived.getValue().getAmountReceived()).isEqualTo("12.5");
        assertThat(archived.getValue().getPaymentTypeId()).isEqualTo(3);
    }

    /** The packaged server cuts text that is too long for its column without an error, and the balance is then wrong. */
    @ParameterizedTest
    @CsvSource({"-1234.56, -1234.56", "-99999.99, -99999.99", "99999.99, 99999.99", "-0.01, -0.01",
            "1.0E7, 10000000.0", "-0.0, 0.0"})
    void shouldArchiveAnAmountTheColumnHolds_forEveryClaimAmount(double amount, String stored) throws Exception {
        when(mockBillingmasterDao.findCurrentBillState("41"))
                .thenReturn(new BillingmasterDAO.BillStateRow("999998", "Pri", "P", "27.90", "0"));

        new BillingHistoryDAO().createBillingHistoryArchive("41", amount, "10");

        var archived = ArgumentCaptor.forClass(BillingHistory.class);
        verify(mockBillingHistoryDao).persist(archived.capture());
        assertThat(archived.getValue().getAmountReceived()).isEqualTo(stored)
                .hasSizeLessThanOrEqualTo(amountReceivedWidth());
    }

    @ParameterizedTest
    @ValueSource(doubles = {-1234567.25, 12345678.25, -1.23456789E8, -1.0E7, 1.0E8,
            Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void shouldRefuseAnAmount_thatTheColumnWouldCut(double amount) {
        when(mockBillingmasterDao.findCurrentBillState("41"))
                .thenReturn(new BillingmasterDAO.BillStateRow("999998", "Pri", "P", "27.90", "0"));
        var history = new BillingHistoryDAO();

        assertThatThrownBy(() -> history.createBillingHistoryArchive("41", amount, "10"))
                .isInstanceOf(IllegalArgumentException.class);

        verify(mockBillingHistoryDao, never()).persist(any());
    }

    @Test
    void shouldRefuseSubCentScientificNotation_inAmountReceivedTextDirectly() {
        assertThatThrownBy(() -> BillingHistoryDAO.amountReceivedText(1.0E-10))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** The width of {@code billing_history.amount_received} that the BC migrations end in. */
    private static int amountReceivedWidth() throws Exception {
        var columns = new ObjectMapper().readTree(Files.readString(Path.of("database/mysql/schema-contract/bc.json")))
                .path("schema").path("columns");
        for (var column : columns) {
            if ("billing_history".equals(column.path(0).asText()) && "amount_received".equals(column.path(1).asText())) {
                return Integer.parseInt(column.path(2).asText().replaceAll("^varchar\\((\\d+)\\)$", "$1"));
            }
        }
        throw new AssertionError("billing_history.amount_received is not in the BC schema contract");
    }

    @Test
    @DisplayName("should keep the invoice amount distinct from the signed refund on readback")
    void shouldPreserveInvoiceAmount_whenReadingRefundHistory() {
        BillingHistory history = new BillingHistory();
        history.setId(19);
        history.setBillingMasterNo(41);
        history.setAmount("27.90");
        history.setAmountReceived("-12.50");
        BillingPaymentType method = new BillingPaymentType();
        method.setId(3);
        when(mockBillingHistoryDao.findByBillingMasterNo(41))
                .thenReturn(List.<Object[]>of(new Object[]{history, method}));

        assertThat(new BillingHistoryDAO().getBillHistory("41")).singleElement().satisfies(row -> {
            assertThat(row.getAmountText()).isEqualTo("27.90");
            assertThat(row.getAmountReceived()).isEqualTo(-12.50);
            assertThat(row.getPaymentTypeId()).isEqualTo("3");
        });
    }

    @Test
    @DisplayName("should fail a payment if the line disappears before archiving")
    void shouldRefusePayment_whenLineDisappearsBeforeArchiving() {
        when(mockBillingmasterDao.lockForRemittance(41)).thenReturn(null);
        BillingHistoryDAO dao = new BillingHistoryDAO();

        assertThatThrownBy(() -> dao.createBillingHistoryArchive("41", 12.5, "3"))
                .isInstanceOf(BillingHistoryDAO.MissingBillingLineException.class)
                .hasMessageContaining("Archive Not Created");
        verify(transactions).rollback(any());
        verify(mockBillingmasterDao, never()).findCurrentBillState("41");
        verify(mockBillingHistoryDao, never()).persist(any());
    }

    @Test
    @DisplayName("should still refuse to archive a bill that does not exist")
    void shouldThrow_whenBillDoesNotExist() {
        when(mockBillingmasterDao.findCurrentBillState("41"))
                .thenReturn(null);

        BillingHistoryDAO dao = new BillingHistoryDAO();

        assertThatThrownBy(() -> dao.createBillingHistoryArchive("41"))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Archive Not Created");
        verify(mockBillingHistoryDao, never()).persist(any());
    }
}
