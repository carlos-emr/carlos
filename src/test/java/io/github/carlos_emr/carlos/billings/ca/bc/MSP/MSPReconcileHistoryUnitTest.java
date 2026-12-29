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
package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanC12Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanC12;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillRecipientsDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingHistoryDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS00Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BillingHistory;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS00;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillingRows.BillRow;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillingRows.PaymentRow;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillingRows.PrivatePaymentRow;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.entities.MSPBill;
import io.github.carlos_emr.carlos.entities.Provider;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Regression coverage for report-local payment history batching (#3967). */
@Tag("unit")
@Tag("billing-bc")
@DisplayName("MSP reconcile report payment history")
@ExtendWith(MockInvocationReleaseExtension.class)
class MSPReconcileHistoryUnitTest extends CarlosUnitTestBase {
    private BillingHistoryDao historyDao;
    private TeleplanS00Dao teleplanDao;
    private MSPReconcile reconcile;
    private BillingmasterDAO billingmasterDao;
    private BillingDao invoices;

    @BeforeEach
    void setUp() throws Exception {
        createAndRegisterMock(BillRecipientsDao.class);
        invoices = createAndRegisterMock(BillingDao.class);
        billingmasterDao = createAndRegisterMock(BillingmasterDAO.class);
        historyDao = createAndRegisterMock(BillingHistoryDao.class);
        teleplanDao = createAndRegisterMock(TeleplanS00Dao.class);
        reconcile = spy(new MSPReconcile());
        doReturn(new Properties()).when(reconcile).currentC12Records();
        doReturn("").when(reconcile).getS00String(anyString());
        Provider provider = new Provider();
        provider.setFirstName("Test");
        provider.setLastName("Provider");
        doReturn(provider).when(reconcile).getProvider(anyString(), anyInt());
    }

    @Test
    void shouldReturnGreatestSequence_regardlessOfLookupOrder() {
        doReturn(new ArrayList<>(List.of("0000102", "0000101")),
                new ArrayList<>(List.of("0000101", "0000102"))).when(reconcile).getSequenceNumbers("41");

        assertThat(reconcile.getMaxSeqNum("41")).isEqualTo("0000102");
        assertThat(reconcile.getMaxSeqNum("41")).isEqualTo("0000102");
    }

    @Test
    void shouldIgnoreMissingSequences_whenReadingLegacyRemittances() {
        doReturn(new ArrayList<String>(), new ArrayList<>(List.of("0000101")),
                new ArrayList<>(Arrays.asList(null, "", "  ")),
                new ArrayList<>(Arrays.asList(null, "0000102", ""))).when(reconcile).getSequenceNumbers("41");

        assertThat(reconcile.getMaxSeqNum("41")).isEmpty();
        assertThat(reconcile.getMaxSeqNum("41")).isEqualTo("0000101");
        assertThat(reconcile.getMaxSeqNum("41")).isEmpty();
        assertThat(reconcile.getMaxSeqNum("41")).isEqualTo("0000102");
    }

    @Test
    void shouldShowGreatestSequenceOnInvoiceList_whenSomeRemittanceRowsAreMissingSequences() {
        Object[] row = new Object[23];
        row[19] = 41;
        when(invoices.findByManyThings("O", "ALL", "", "", null, false, false, false, false))
                .thenReturn(List.<Object[]>of(row));
        var refusal = new TeleplanC12();
        refusal.setDataSeq("0000102");
        refusal.setExp1("AA");
        refusal.setExp2("");
        var refusals = createAndRegisterMock(TeleplanC12Dao.class);
        when(refusals.findByLocalClaimNo("0000041")).thenReturn(List.of(refusal));
        var payment = new TeleplanS00();
        payment.setDataSeq("0000101");
        payment.setExp1("BB");
        payment.setExp2("");
        when(teleplanDao.findByOfficeNumber("0000041")).thenReturn(List.of(new TeleplanS00(), payment));

        var bills = reconcile.getBills("O", "ALL", "", "");

        assertThat(bills.list).singleElement().isInstanceOfSatisfying(MSPReconcile.Bill.class,
                bill -> assertThat(bill.seqNum).isEqualTo("0000102"));
        // The adjustment page must still identify each explanation by its own sequence.
        assertThat(reconcile.getAllC12Records("41")).singleElement().asString().startsWith("0000102&nbsp;&nbsp;AA");
        assertThat(reconcile.getAllS00Records("41")).singleElement().asString().startsWith("0000101&nbsp;&nbsp;BB");
    }

    @Test
    void shouldArchiveOnlyTheIncomingSequence_whenAnOpenClaimIsSettledAfterRollover() {
        var claim = new Billingmaster();
        claim.setBillingstatus(MSPReconcile.SUBMITTED);
        when(billingmasterDao.lockForRemittance(41)).thenReturn(claim);
        when(billingmasterDao.findCurrentBillState("41")).thenReturn(
                new BillingmasterDAO.BillStateRow("999998", "MSP", MSPReconcile.SETTLED, "27.90", "1"));

        reconcile.applyRemittanceStatus(MSPReconcile.SETTLED, "41", "0000001");
        assertThat(claim.getBillingstatus()).isEqualTo(MSPReconcile.SETTLED);
        reconcile.applyRemittanceStatus(MSPReconcile.REFUSED, "41", "9999999");
        reconcile.applyRemittanceStatus(MSPReconcile.REFUSED, "42", "0000002");

        assertThat(claim.getBillingstatus()).isEqualTo(MSPReconcile.SETTLED);
        var archived = ArgumentCaptor.forClass(BillingHistory.class);
        verify(historyDao).persist(archived.capture());
        assertThat(archived.getValue().getSeqNum()).isEqualTo("0000001");
        verifyNoInteractions(teleplanDao);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldApplyTheSameSettlementRules_toLockedAndStandaloneClaims(boolean privateBill) {
        var claim = new Billingmaster();
        var invoice = new io.github.carlos_emr.carlos.commn.model.Billing();
        invoice.setBillingtype(privateBill ? MSPReconcile.BILLTYPE_PRI : "WCB");
        claim.setBillAmount("25.00");
        when(invoices.findByBillingMasterNo(41)).thenReturn(List.<Object[]>of(new Object[]{claim, invoice}));
        doReturn(1.0, 0.0, 0.0).when(reconcile).getAmountOwing("41", "25.00", invoice.getBillingtype());
        String expected = privateBill ? MSPReconcile.PAIDPRIVATE : MSPReconcile.SETTLED;
        claim.setBillingstatus("O");
        reconcile.settleIfBalanced("41", claim::setBillingstatus);
        assertThat(claim.getBillingstatus()).isEqualTo("O");
        reconcile.settleIfBalanced("41", claim::setBillingstatus);
        assertThat(claim.getBillingstatus()).isEqualTo(expected);
        verifyNoInteractions(billingmasterDao);

        when(billingmasterDao.getBillingmaster(41)).thenReturn(claim);
        claim.setBillingstatus("O");
        reconcile.settleIfBalanced("41");
        verify(billingmasterDao).update(claim);
        assertThat(claim.getBillingstatus()).isEqualTo(expected);
    }

    @Test
    void shouldIncreaseOutstandingBalance_whenPaymentIsNegative() {
        assertThat(reconcile.getAmountOwing("7", "100.00", MSPReconcile.BILLTYPE_PRI,
                new BillingHistoryDao.PaymentTotals(-25, -25))).isEqualTo(125.0);
    }

    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void shouldRefuseUnknownPrivateBalances_beforeTreatingTheBillAsSettled(double paid) {
        doReturn(paid).when(reconcile).getAmountPaid("41", MSPReconcile.BILLTYPE_PRI);
        assertThatThrownBy(() -> reconcile.isPrivateBillItemOutstanding("41", 12.50))
                .isInstanceOf(IllegalStateException.class).hasMessage("Private bill balance is unavailable");
    }

    @Test
    void shouldRetainUnparsedZeroPayment_withoutAnAdjustmentInTheSummary() {
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao.class);
        var reader = spy(new MSPReconcile(true));
        doReturn(new Provider()).when(reader).getProvider(anyString(), anyInt());
        when(billingmasterDao.findBcPayments(any(), any(), any(), any(), any(), anyBoolean(), anyBoolean(), anyBoolean(), anyBoolean()))
                .thenReturn(List.of(paymentRow("bad", "", "", ""), paymentRow("001250", "", "", "")));
        var result = reader.getPayments("ALL", "ALL", "ALL", "", "", false, false, true, false, MSPReconcile.REP_PAYREF_SUM);
        assertThat(result.list).hasSize(2);
        MSPBill unknown = (MSPBill) result.list.getFirst();
        assertThat(unknown.getAmount()).isEqualTo("0.00");
        assertThat(unknown.getUnparsedAmounts()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"REP_PAYREF", "REP_PAYREF_SUM"})
    void shouldDropBlankAmountRowsWithoutFlaggingThem_forHeldRemittanceLines(String reportType) {
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao.class);
        // The reader the Payments/Refunds PDFs and CSVs use.
        var reader = spy(new MSPReconcile(true));
        doReturn(new Provider()).when(reader).getProvider(anyString(), anyInt());
        // GenTaController stores every S04 (held) remittance line with an empty paid amount and no adjustment.
        when(billingmasterDao.findBcPayments(any(), any(), any(), any(), any(), anyBoolean(), anyBoolean(), anyBoolean(), anyBoolean()))
                .thenReturn(List.of(paymentRow("", "", "", ""), paymentRow("       ", "", "", ""), paymentRow(null, "", "", ""),
                        paymentRow("001250", "", "", ""), paymentRow("0000000", "", "", ""), paymentRow("12.5", "", "", "")));

        var result = reader.getPayments("ALL", "ALL", "ALL", "", "", false, false, true, false, reportType);

        // As before #6097: zero rows are left out, so a normal date range lists only its payments ...
        var bills = result.list.stream().map(MSPBill.class::cast).toList();
        assertThat(bills).hasSize(2);
        assertThat(bills.get(0).getAmount()).isEqualTo("12.50");
        assertThat(bills.get(0).getType()).isEqualTo("PMT");
        assertThat(bills.get(0).getUnparsedAmounts()).isZero();
        // ... while a field that really is malformed is still listed and counted.
        assertThat(bills.get(1).getAmount())
                .isEqualTo(MSPReconcile.REP_PAYREF_SUM.equals(reportType) ? "0.00" : "Unparsed Teleplan amount: 12.5");
        assertThat(bills.get(1).getUnparsedAmounts()).isEqualTo(1);
        // The count the PDFs print as "Known amounts only. Unparsed amount fields excluded: N".
        assertThat(bills.stream().mapToInt(MSPBill::getUnparsedAmounts).sum()).isEqualTo(1);
    }

    @Test
    void shouldLeaveNoUnparsedCount_whenOnlyBlankAndValidAmountsAreStored() {
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao.class);
        var reader = spy(new MSPReconcile(true));
        doReturn(new Provider()).when(reader).getProvider(anyString(), anyInt());
        doReturn("Adjustment").when(reader).getAdjustmentCodeDesc(anyString());
        when(billingmasterDao.findBcPayments(any(), any(), any(), any(), any(), anyBoolean(), anyBoolean(), anyBoolean(), anyBoolean()))
                .thenReturn(List.of(paymentRow("", "", "", ""), paymentRow("001250", "", "", ""),
                        paymentRow("00050}", "", "", ""), paymentRow("", "AA", "000075", "")));

        var bills = reader.getPayments("ALL", "ALL", "ALL", "", "", false, false, true, false, MSPReconcile.REP_PAYREF)
                .list.stream().map(MSPBill.class::cast).toList();

        // The payment, the refund, and the zero payment that carries an adjustment; nothing is "unparsed".
        assertThat(bills).extracting(MSPBill::getAmount).containsExactly("12.50", "-5.00", "0.00");
        assertThat(bills).extracting(MSPBill::getType).containsExactly("PMT", "RFD", "");
        assertThat(bills.get(2).getAdjustmentCodeAmt()).isEqualTo("0.75");
        assertThat(bills.stream().mapToInt(MSPBill::getUnparsedAmounts).sum()).isZero();
    }

    @Test
    void shouldPreserveZeroOutputWithoutLoggingErrors_forSpacePaddedUnpaidAmounts() {
        try (LogCapture logs = LogCapture.forLogger(MSPReconcile.class)) {
            assertThat(MSPReconcile.convCurValue("       ")).isEqualTo("0");
            assertThat(MSPReconcile.convCurValue("")).isEqualTo("0.0");
            assertThat(MSPReconcile.convCurValue(null)).isEqualTo("0.0");
            assertThat(MSPReconcile.convCurValue("000123M")).isEqualTo("-12.34");
            assertThat(logs.events()).isEmpty();
        }
    }

    @Test
    void shouldPropagatePersistenceFailure_whenLookupCannotReadDatabase() {
        var dao = new BillingmasterDAO();
        var persistence = mock(jakarta.persistence.EntityManager.class);
        org.springframework.test.util.ReflectionTestUtils.setField(dao, "entityManager", persistence);
        when(persistence.isJoinedToTransaction()).thenThrow(new jakarta.persistence.PersistenceException("synthetic patient detail"));
        try (LogCapture logs = LogCapture.forLogger(BillingmasterDAO.class)) {
            assertThatThrownBy(() -> dao.findBcPayments("ALL", "ALL", "missing", "", "", false, false, true, false))
                    .isInstanceOf(jakarta.persistence.PersistenceException.class);
            assertThat(logs.messages()).isEmpty();
            assertThat(logs.events()).allSatisfy(event -> assertThat(event.getThrown()).isNull());
        }
    }

    @Test
    void shouldPreserveProviderValidationFailure_forLegacyPayments() {
        when(billingmasterDao.findBcPayments(any(), any(), any(), any(), any(), anyBoolean(), anyBoolean(), anyBoolean(), anyBoolean()))
                .thenThrow(new BillingmasterDAO.MissingBcPaymentProviderException());
        assertThatThrownBy(() -> reconcile.getPayments("ALL", "ALL", "missing", "", "", false, false, true, false))
                .isInstanceOf(BillingmasterDAO.MissingBcPaymentProviderException.class)
                .hasMessage("Provider must have ohip no!").hasNoCause();
        var strict = new MSPReconcile(true);
        assertThatThrownBy(() -> strict.getPayments("ALL", "ALL", "missing", "", "", false, false, true, false))
                .isInstanceOf(BillingmasterDAO.MissingBcPaymentProviderException.class)
                .hasMessage("Provider must have ohip no!").hasNoCause();
    }

    @Test
    void shouldPropagateReadFailures_withoutPatientDetailsForAtomicExports() throws Exception {
        var strict = new MSPReconcile(true);
        when(billingmasterDao.findBcBills(any(), any(), any(), any(), any(), anyBoolean(), anyBoolean(), anyBoolean(), anyBoolean(), any()))
                .thenThrow(new IllegalStateException("synthetic patient detail"));
        when(billingmasterDao.findBcPayments(any(), any(), any(), any(), any(), anyBoolean(), anyBoolean(), anyBoolean(), anyBoolean()))
                .thenThrow(new IllegalStateException("synthetic patient detail"));
        assertThatThrownBy(() -> strict.getBillsByType("ALL", "ALL", "ALL", "", "", false, false, false, false,
                MSPReconcile.REP_ACCOUNT_REC)).isInstanceOf(IllegalStateException.class)
                .hasMessage("Billing export data could not be read").hasCauseInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> strict.getPayments("ALL", "ALL", "ALL", "", "", false, false, true, false))
                .isInstanceOf(IllegalStateException.class).hasMessage("Billing export data could not be read").hasCauseInstanceOf(RuntimeException.class);
    }

    private void reportRows(String... types) throws Exception {
        List<BillRow> bills = new ArrayList<>();
        for (int i = 0; i < types.length; i++) {
            bills.add(new BillRow(types[i], String.valueOf(41 + i), "", "", "", "", "O", "", "", "", String.valueOf(41 + i), "100.00", "", "", "", "", "", "", "", "", "12345", "12345", "", ""));
        }
        when(billingmasterDao.findBcBills(any(), any(), any(), any(), any(), anyBoolean(), anyBoolean(), anyBoolean(), anyBoolean(), any()))
                .thenReturn(bills);
    }

    private MSPReconcile.BillSearch report(String type) {
        return reconcile.getBillsByType("all", "all", "all", "", "", false, false, false, false, type);
    }

    @ParameterizedTest
    @ValueSource(strings = {MSPReconcile.REP_WO, MSPReconcile.REP_INVOICE,
            MSPReconcile.REP_ACCOUNT_REC, MSPReconcile.REP_REJ})
    void shouldPopulateAccountInitials_fromEachBillsAccountProvider(String type) throws Exception {
        reportRows("MSP");
        Provider account = new Provider();
        account.setFirstName("FAKE Account");
        account.setLastName("Owner");
        Provider appointment = new Provider();
        appointment.setFirstName("FAKE Treating");
        appointment.setLastName("Clinician");
        doReturn(account).when(reconcile).getProvider("12345", 0);
        doReturn(appointment).when(reconcile).getProvider("12345", 1);
        TeleplanS00 explanation = new TeleplanS00();
        explanation.setExp1("FAKE-EXPLANATION");
        explanation.setExp2("");
        when(teleplanDao.findByOfficeNumber("0000041")).thenReturn(List.of(explanation));
        doCallRealMethod().when(reconcile).getS00String(anyString());
        if (MSPReconcile.REP_INVOICE.equals(type)) {
            TeleplanC12 current = new TeleplanC12();
            current.setOfficeFolioClaimNo("41");
            current.setExp1("FAKE-INVOICE-REASON");
            TeleplanC12Dao explanations = createAndRegisterMock(TeleplanC12Dao.class);
            when(explanations.findCurrent()).thenReturn(List.of(current));
            doCallRealMethod().when(reconcile).currentC12Records();
        }
        if (MSPReconcile.REP_REJ.equals(type)) {
            TeleplanC12Dao rejections = createAndRegisterMock(TeleplanC12Dao.class);
            when(rejections.findRejected()).thenReturn(List.of());
            when(billingmasterDao.findReportPhones(anyCollection())).thenReturn(
                    Map.of("", new BillingmasterDAO.PatientPhones("+14165550100;ext=22", "+14165550101")));
        }

        MSPReconcile.BillSearch report = report(type);

        assertThat(report.list).hasSize(1);
        MSPBill bill = (MSPBill) report.list.getFirst();
        assertThat(bill.getAcctInit()).isEqualTo(account.getInitials()).isNotEmpty();
        assertThat(bill.getProvName()).isEqualTo(appointment.getInitials());
        assertThat(bill.getExpString()).contains("FAKE-EXPLANATION");
        if (MSPReconcile.REP_INVOICE.equals(type)) assertThat(bill.getReason()).contains("FAKE-INVOICE-REASON");
        if (MSPReconcile.REP_REJ.equals(type)) {
            assertThat(bill.getDemoPhone()).isEqualTo("416-555-0100 ext. 22");
            assertThat(bill.getDemoPhone2()).isEqualTo("416-555-0101");
            var csv = new java.io.ByteArrayOutputStream();
            io.github.carlos_emr.carlos.report.export.BcBillingCsv.write(csv, type, List.of(bill));
            assertThat(csv.toString(java.nio.charset.StandardCharsets.UTF_8))
                    .contains("416-555-0100 ext. 22", "416-555-0101").doesNotContain(";ext=");
            assertThat(RejectionReportTemplateUnitTest.render("pdf", bill))
                    .contains("416-555-0100", "416-555-0101").doesNotContain(";ext=");
        }
        if (MSPReconcile.REP_WO.equals(type)) {
            var output = new java.io.ByteArrayOutputStream();
            io.github.carlos_emr.carlos.report.export.BcBillingCsv.write(output, type, List.of(bill));
            try (var csv = org.apache.commons.csv.CSVFormat.DEFAULT.builder().setHeader()
                    .setSkipHeaderRecord(true).get().parse(new java.io.StringReader(
                            output.toString(java.nio.charset.StandardCharsets.UTF_8)))) {
                assertThat(csv.getRecords().getFirst().get("Account")).isEqualTo(account.getInitials());
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRetainAccountInitials_whenWcbMetadataIsPresentOrMissing(boolean detailsPresent) throws Exception {
        reportRows("WCB");
        var details = detailsPresent
                ? new io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillingRows.WcbRow("456.78", "FAKE-FEE", "FAKE-DX")
                : null;
        when(billingmasterDao.findBcWcb("41")).thenReturn(details);

        MSPReconcile.BillSearch report = report(MSPReconcile.REP_WO);

        assertThat(report.list).hasSize(1);
        MSPBill bill = (MSPBill) report.list.getFirst();
        assertThat(bill.getAcctInit()).isEqualTo("TP");
        assertThat(bill.getAmount()).isEqualTo(detailsPresent ? "456.78" : "100.00");
    }

    @ParameterizedTest
    @ValueSource(strings = {"REP_INVOICE", "REP_ACCOUNT_REC"})
    void shouldRetainLegacyRows_whenCsvAmountsCannotBeCalculated(String type) throws Exception {
        var csv = spy(new MSPReconcile(true));
        doReturn(new Properties()).when(csv).currentC12Records();
        doReturn("").when(csv).getS00String(anyString());
        doReturn(new Provider()).when(csv).getProvider(anyString(), anyInt());
        for (String amount : Arrays.asList(null, "", " ", "bad amount", "NaN", "1e309")) {
            var malformed = new BillRow("Pri", "41", "1", "1", "FAKE-Patient", "", "O", "", "", "", "41",
                    amount, "00100", "", null, "", "", "", "", "", "12345", "12345", "", "");
            var valid = new BillRow("Pri", "42", "1", "1", "FAKE-Patient", "", "O", "", "", "", "42",
                    "100.00", "00100", "", "20261001", "", "", "", "", "", "12345", "12345", "", "");
            when(billingmasterDao.findBcBills(any(), any(), any(), any(), any(), anyBoolean(), anyBoolean(), anyBoolean(), anyBoolean(), any()))
                    .thenReturn(List.of(malformed, valid));
            var result = csv.getBillsByType("ALL", "ALL", "ALL", "", "", false, false, false, false, type);
            assertThat(result.list).hasSize(2);
            assertThat(((MSPBill) result.list.getFirst()).getAmount()).isEqualTo(amount);
            assertThat(((MSPBill) result.list.getFirst()).getServiceDate()).isNull();
            assertThat(((MSPBill) result.list.getFirst()).getAmtOwing()).isEmpty();
            assertThat(((MSPBill) result.list.get(1)).getAmtOwing()).isEqualTo("100.0");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"bad", "12.3", "1e3", "+123"})
    void shouldRetainValidPaymentsAndAdjustments_whenTeleplanFieldsAreMalformed(String malformedAmount) throws Exception {
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao.class);
        var csv = spy(new MSPReconcile(true));
        Provider provider = new Provider(); provider.setFirstName("Test"); provider.setLastName("Provider");
        doReturn(provider).when(csv).getProvider(anyString(), anyInt());
        doReturn("Adjustment").when(csv).getAdjustmentCodeDesc(anyString());
        when(billingmasterDao.findBcPayments(any(), any(), any(), any(), any(), anyBoolean(), anyBoolean(), anyBoolean(), anyBoolean()))
                .thenReturn(List.of(paymentRow(malformedAmount, "AA", "bad adjustment", "000225"),
                        paymentRow("001250", "", "", ""), paymentRow("00050}", "", "", ""),
                        paymentRow("", "AA", "000075", "")));

        for (String type : List.of(MSPReconcile.REP_PAYREF, MSPReconcile.REP_PAYREF_SUM)) {
            var result = csv.getPayments("ALL", "ALL", "ALL", "", "", false, false, true, false, type);
            assertThat(result.list).hasSize(4);
            var first = (MSPBill) result.list.getFirst();
            if (MSPReconcile.REP_PAYREF.equals(type)) {
                assertThat(first.getAmount()).isEqualTo("Unparsed Teleplan amount: " + malformedAmount);
                assertThat(first.getType()).isEmpty();
                var detail = new java.io.ByteArrayOutputStream();
                io.github.carlos_emr.carlos.report.export.BcBillingCsv.write(detail,type,
                        result.list.stream().map(MSPBill.class::cast).toList());
                assertThat(detail.toString(java.nio.charset.StandardCharsets.UTF_8))
                        .contains("Unparsed Teleplan amount: " + malformedAmount);
                assertThat(first.getAdjustmentCodeAmt()).contains("bad adjustment", "2.25");
                assertThat(((MSPBill) result.list.get(1)).getType()).isEqualTo("PMT");
                assertThat(((MSPBill) result.list.get(2)).getType()).isEqualTo("RFD");
            } else {
                assertThat(first.getAmount()).isEqualTo("0.00");
                assertThat(first.getAdjustmentCodeAmt()).isEqualTo("2.25");
                var output = new java.io.ByteArrayOutputStream();
                io.github.carlos_emr.carlos.report.export.BcBillingCsv.write(output, type,
                        result.list.stream().map(MSPBill.class::cast).toList());
                var rows = org.apache.commons.csv.CSVFormat.DEFAULT.parse(new java.io.StringReader(
                        output.toString(java.nio.charset.StandardCharsets.UTF_8))).getRecords();
                assertThat(rows.get(1).toList()).containsExactly("Cash", "7.50", "-5.00");
                assertThat(rows.get(6).toList()).containsExactly("Electronic", "3.00", "0.00");
                assertThat(rows.get(9).toList()).containsExactly("Total (known amounts only)", "10.50", "-5.00");
            }
        }
    }

    private PaymentRow paymentRow(String paid, String adjustment, String first, String second) {
        return new PaymentRow("MSP", "20261101", "1", "1", "FAKE-Patient", paid, "41", "00000000", "1", "", "",
                "12345", "12345", "12345", adjustment, first, second, "", "", "", "", "");
    }

    @ParameterizedTest
    @ValueSource(strings = {"REP_INVOICE", "REP_ACCOUNT_REC"})
    void shouldRetainUnknownBalance_whenS00PaymentCannotBeDecoded(String type) throws Exception {
        var csv = spy(new MSPReconcile(true));
        doReturn(new Properties()).when(csv).currentC12Records();
        doReturn("").when(csv).getS00String(anyString());
        doReturn(new Provider()).when(csv).getProvider(anyString(), anyInt());
        reportRows("MSP", "Pri");
        for (String amount : List.of("bad", "12.3")) {
            var payment = new TeleplanS00(); payment.setPaidAmount(amount);
            when(teleplanDao.findByOfficeNumber("0000041")).thenReturn(List.of(payment));
            var result = csv.getBillsByType("ALL", "ALL", "ALL", "", "", false, false, false, false, type);
            assertThat(result.list).hasSize(2);
            assertThat(((MSPBill) result.list.getFirst()).getAmtOwing()).isEmpty();
            assertThat(((MSPBill) result.list.get(1)).getAmtOwing()).isEqualTo("100.0");
        }
        when(teleplanDao.findByOfficeNumber("0000041")).thenThrow(new jakarta.persistence.PersistenceException("synthetic read failure"));
        assertThatThrownBy(() -> csv.getBillsByType("ALL", "ALL", "ALL", "", "", false, false, false, false, type))
                .isInstanceOf(IllegalStateException.class).hasMessage("Billing export data could not be read").hasCauseInstanceOf(RuntimeException.class);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"bad"})
    void shouldKeepPrivatePaymentExports_whenLegacyAmountsAreMissingOrMalformed(String amount) {
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao.class);
        var csv = spy(new MSPReconcile(true));
        Provider provider = new Provider(); provider.setFirstName("Test"); provider.setLastName("Provider");
        doReturn(provider).when(csv).getProvider(anyString(), anyInt());
        when(billingmasterDao.findBcPrivatePayments(any(), any(), any(), any(), any()))
                .thenReturn(List.of(new PrivatePaymentRow("41", "Pri", "1", "FAKE-Patient", "00000000", "12345", "12345", "12345",
                                amount, null, "1"),
                        new PrivatePaymentRow("42", "Pri", "1", "FAKE-Patient", "20261101", "12345", "12345", "12345",
                                "12.50", java.time.LocalDate.of(2026, 11, 1), "1")));
        var result = csv.getPayments("ALL", "ALL", "ALL", "", "", false, false, false, false);
        assertThat(result.list).hasSize(2);
        assertThat(((MSPBill) result.list.getFirst()).getAmount()).isEqualTo(amount == null ? "" : amount);
        assertThat(((MSPBill) result.list.getFirst()).getPaymentDate()).isEmpty();
        assertThat(((MSPBill) result.list.get(1)).getAmount()).isEqualTo("12.50");
    }

    @Test
    void shouldBatchTotalsAndKeepOrder_forInvoiceReport() throws Exception {
        reportRows("Pri", "MSP", "Pri");
        TeleplanS00 payment = new TeleplanS00();
        payment.setPaidAmount("002500");
        when(teleplanDao.findByOfficeNumber("0000042")).thenReturn(List.of(payment));
        when(historyDao.getTotalPaidFromHistoryByBillingMasterNos(Set.of(41, 42, 43)))
                .thenAnswer(call -> {
                    return Map.of(41, 30.0, 42, 5.0);
                });

        MSPReconcile.BillSearch result = report(MSPReconcile.REP_INVOICE);

        assertThat(result.count).isEqualTo(3);
        assertThat(result.justBillingMaster).containsExactly("41", "42", "43");
        assertThat(result.list).extracting(b -> ((MSPBill) b).amtOwing)
                .containsExactly("70.0", "70.0", "100.0");
        verify(historyDao).getTotalPaidFromHistoryByBillingMasterNos(Set.of(41, 42, 43));
        verify(historyDao, never()).getTotalPaidFromHistory(anyInt(), anyBoolean());
    }

    @Test
    void shouldExcludeBalancedBillsAndKeepNegativePayments_forAccountsReceivable() throws Exception {
        reportRows("Pri", "Pri", "Pri");
        when(historyDao.getTotalPaidFromHistoryByBillingMasterNos(anyCollection()))
                .thenReturn(Map.of(41, 100.0, 42, -12.345));

        MSPReconcile.BillSearch result = report(MSPReconcile.REP_ACCOUNT_REC);

        assertThat(result.count).isEqualTo(2);
        assertThat(result.justBillingMaster).containsExactly("42", "43");
        assertThat(result.list).extracting(b -> ((MSPBill) b).amtOwing)
                .containsExactly("112.34", "100.0");
        verify(historyDao, never()).getTotalPaidFromHistory(anyInt(), anyBoolean());
    }

    @Test
    void shouldReloadTotals_forEachReportRequest() throws Exception {
        when(historyDao.getTotalPaidFromHistoryByBillingMasterNos(anyCollection()))
                .thenReturn(Map.of(41, 10.0), Map.of(41, 40.0));
        reportRows("Pri");
        assertThat(((MSPBill) report(MSPReconcile.REP_INVOICE).list.getFirst()).amtOwing).isEqualTo("90.0");
        reportRows("Pri");
        assertThat(((MSPBill) report(MSPReconcile.REP_INVOICE).list.getFirst()).amtOwing).isEqualTo("60.0");
        verify(historyDao, times(2)).getTotalPaidFromHistoryByBillingMasterNos(Set.of(41));
    }

    @Test
    void shouldUseOneHistoryLookup_forLargeReport() throws Exception {
        String[] types = new String[2000];
        Arrays.fill(types, "Pri");
        reportRows(types);
        when(historyDao.getTotalPaidFromHistoryByBillingMasterNos(anyCollection())).thenReturn(Map.of());

        assertThat(report(MSPReconcile.REP_INVOICE).count).isEqualTo(2000);

        verify(historyDao).getTotalPaidFromHistoryByBillingMasterNos(argThat(ids -> ids.size() == 2000));
        verify(historyDao, never()).getTotalPaidFromHistory(anyInt(), anyBoolean());
    }

    @Test
    void shouldKeepHsHandling_withBatchedHistoryTotal() throws Exception {
        reportRows("MSP");
        TeleplanS00 alreadyPaid = new TeleplanS00();
        alreadyPaid.setExp1("HS");
        when(teleplanDao.findByOfficeNumber("0000041")).thenReturn(List.of(alreadyPaid));
        when(historyDao.getTotalPaidFromHistoryByBillingMasterNos(Set.of(41))).thenReturn(Map.of(41, 5.0));

        assertThat(((MSPBill) report(MSPReconcile.REP_INVOICE).list.getFirst()).amtOwing).isEqualTo("-5.0");
        verify(historyDao, never()).getTotalPaidFromHistory(anyInt(), anyBoolean());
    }

    @Test
    void shouldPreserveHsAndSingleBillLookup_forStandaloneAmountOwing() {
        TeleplanS00 alreadyPaid = new TeleplanS00();
        alreadyPaid.setExp1("HS");
        when(teleplanDao.findByOfficeNumber("0000041")).thenReturn(List.of(alreadyPaid));
        when(historyDao.getTotalPaidFromHistory(41, false)).thenReturn(0.0);
        assertThat(reconcile.getAmountOwing("41", "100", "MSP")).isZero();
        verify(historyDao).getTotalPaidFromHistory(41, false);
        verify(historyDao, never()).getTotalPaidFromHistoryByBillingMasterNos(anyCollection());
    }

    @Test
    void shouldSkipHistoryQuery_forEmptyReport() throws Exception {
        reportRows();
        assertThat(report(MSPReconcile.REP_INVOICE).list).isEmpty();
        verifyNoInteractions(historyDao);
    }

    @Test
    void shouldSkipHistoryQuery_forWriteOffReport() throws Exception {
        reportRows("Pri");
        assertThat(report(MSPReconcile.REP_WO).count).isEqualTo(1);
        verifyNoInteractions(historyDao);
    }

    @Test
    void shouldRefuseReport_whenDaoReadFails() throws Exception {
        when(billingmasterDao.findBcBills(any(), any(), any(), any(), any(), anyBoolean(), anyBoolean(), anyBoolean(), anyBoolean(), any()))
                .thenThrow(new IllegalStateException("Synthetic read failure"));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> report(MSPReconcile.REP_INVOICE))
                .isInstanceOf(IllegalStateException.class).hasMessage("Billing export data could not be read");
        verifyNoInteractions(historyDao);
    }

    @Test
    void shouldRefuseReport_whenTotalsFail() throws Exception {
        reportRows("Pri");
        when(historyDao.getTotalPaidFromHistoryByBillingMasterNos(anyCollection()))
                .thenThrow(new IllegalStateException("Synthetic aggregation failure"));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> report(MSPReconcile.REP_INVOICE))
                .isInstanceOf(IllegalStateException.class).hasMessage("Billing export data could not be read");
    }
    @Test
    void shouldBatchPaidAndOwing_forLargeBulkSettleList() {
        MSPReconcile.BillSearch bills = reconcile.new BillSearch();
        bills.justBillingMaster = new ArrayList<>();
        for (int id = 41; id < 2041; id++) bills.justBillingMaster.add(String.valueOf(id));
        BillingHistoryDao.PaymentTotals first = new BillingHistoryDao.PaymentTotals(35.0, 30.0);
        when(historyDao.getPaymentTotalsByBillingMasterNos(anyCollection())).thenReturn(Map.of(41, first));

        Map<Integer, BillingHistoryDao.PaymentTotals> totals = reconcile.getPaymentHistoryTotals(bills);
        for (String id : bills.justBillingMaster) {
            BillingHistoryDao.PaymentTotals history = totals.getOrDefault(Integer.valueOf(id), BillingHistoryDao.PaymentTotals.ZERO);
            assertThat(reconcile.getAmountPaid(id, "Pri", history)).isEqualTo("41".equals(id) ? 30.0 : 0.0);
            assertThat(reconcile.getAmountOwing(id, "100", "Pri", history)).isEqualTo("41".equals(id) ? 65.0 : 100.0);
        }

        verify(historyDao).getPaymentTotalsByBillingMasterNos(argThat(ids -> ids.size() == 2000));
        verify(historyDao, never()).getTotalPaidFromHistory(anyInt(), anyBoolean());
        verifyNoInteractions(teleplanDao);
    }

    @Test
    void shouldReloadBothTotals_forAnotherBulkSettleRequest() {
        MSPReconcile.BillSearch bills = reconcile.new BillSearch();
        bills.justBillingMaster = new ArrayList<>(List.of("41"));
        when(historyDao.getPaymentTotalsByBillingMasterNos(Set.of(41)))
                .thenReturn(Map.of(41, new BillingHistoryDao.PaymentTotals(35.0, 30.0)),
                        Map.of(41, new BillingHistoryDao.PaymentTotals(45.0, 40.0)));
        assertThat(reconcile.getPaymentHistoryTotals(bills).get(41).includingAdjustments()).isEqualTo(35.0);
        assertThat(reconcile.getPaymentHistoryTotals(bills).get(41).includingAdjustments()).isEqualTo(45.0);
        verify(historyDao, times(2)).getPaymentTotalsByBillingMasterNos(Set.of(41));
    }

    @Test
    void shouldKeepTeleplanPayments_forNonPrivateBulkSettleRows() {
        TeleplanS00 payment = new TeleplanS00();
        payment.setPaidAmount("002500");
        when(teleplanDao.findByOfficeNumber("0000041")).thenReturn(List.of(payment));
        BillingHistoryDao.PaymentTotals history = new BillingHistoryDao.PaymentTotals(9.0, 3.0);
        assertThat(reconcile.getAmountPaid("41", "MSP", history)).isEqualTo(25.0);
        assertThat(reconcile.getAmountOwing("41", "100", "MSP", history)).isEqualTo(66.0);
        verifyNoInteractions(historyDao);
    }

    @Test
    void shouldSkipHistoryQuery_forEmptyBulkSettleList() {
        MSPReconcile.BillSearch bills = reconcile.new BillSearch();
        bills.justBillingMaster = new ArrayList<>();
        assertThat(reconcile.getPaymentHistoryTotals(bills)).isEmpty();
        verifyNoInteractions(historyDao);
    }

    @Test
    void shouldKeepIaExclusion_forStandalonePrivatePaymentLookup() {
        when(historyDao.getTotalPaidFromHistory(41, true)).thenReturn(30.0);
        assertThat(reconcile.getAmountPaid("41", "Pri")).isEqualTo(30.0);
        verify(historyDao).getTotalPaidFromHistory(41, true);
        verify(historyDao, never()).getPaymentTotalsByBillingMasterNos(anyCollection());
    }

    @Test
    void shouldKeepValidExplanationsAndCountBadFolios_withoutStubbingTheC12Reader() {
        var dao = createAndRegisterMock(TeleplanC12Dao.class);
        var valid = new TeleplanC12();
        valid.setOfficeFolioClaimNo("0000041");
        valid.setExp1("AA");
        var invalid = new TeleplanC12();
        invalid.setOfficeFolioClaimNo("bad");
        var missing = new TeleplanC12();
        when(dao.findCurrent()).thenReturn(java.util.List.of(valid, invalid, missing));
        var reader = new MSPReconcile(true);
        assertThat(reader.currentC12Records()).containsEntry("41", "AA ");
        assertThat(reader.getSkippedC12Count()).isEqualTo(2);
    }

}
