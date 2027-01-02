/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.text.NumberFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingHistoryDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BillingHistory;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Unit tests for {@link BillTransactionsViewModelAssembler}.
 *
 * @since 2026-12-31
 */
@Tag("unit")
@Tag("billing")
class BillTransactionsViewModelAssemblerUnitTest {

    private SecurityInfoManager securityInfoManager;
    private BillingHistoryDao billingHistoryDao;
    private ProviderDao providerDao;
    private LoggedInInfo user;
    private BillTransactionsViewModelAssembler assembler;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        billingHistoryDao = mock(BillingHistoryDao.class);
        providerDao = mock(ProviderDao.class);
        user = mock(LoggedInInfo.class);
        assembler = new BillTransactionsViewModelAssembler(securityInfoManager, billingHistoryDao, providerDao);
    }

    @Test
    void shouldReturnUnauthorizedWithoutQuerying_whenPrivilegeMissing() {
        BillTransactionsViewModel result = assembler.forBillMasterNo("41", user);

        assertThat(result.authorized()).isFalse();
        assertThat(result.transactions()).isEmpty();
        verifyNoInteractions(billingHistoryDao, providerDao);
    }

    @Test
    void shouldNegateInternalAdjustmentAndFormatUnknownAmount_whenAuthorizedByReportPrivilege() {
        when(securityInfoManager.hasPrivilege(user, "_report", SecurityInfoManager.READ, null)).thenReturn(true);
        Date created = new Date(1700000000000L);

        BillingHistory adjustment = history(1, 41, "R", created, "101", "MSP", "00012", "bad-amount", "25.00", 10);
        BillingPaymentType iaType = paymentType(10, "Internal Adjustment");
        BillingHistory payment = history(2, 41, "S", created, "101", "MSP", "00013", "50.00", "20.00", 1);
        BillingPaymentType cashType = paymentType(1, "Cash");
        Provider provider = new Provider("101", "FakeLast", "doctor", "F", "", "FakeFirst");
        when(providerDao.getProvider("101")).thenReturn(provider);
        when(billingHistoryDao.findByBillingMasterNo(41)).thenReturn(List.of(
                new Object[] {adjustment, iaType},
                new Object[] {payment, cashType}));

        BillTransactionsViewModel result = assembler.forBillMasterNo("41", user);
        NumberFormat currency = NumberFormat.getCurrencyInstance(Locale.CANADA);

        assertThat(result.authorized()).isTrue();
        assertThat(result.transactions()).hasSize(2);
        assertThat(result.transactions().get(0)).isEqualTo(new BillTransactionsViewModel.Row(
                "REJ", "00012", "MSP", "FF", "Unknown", "Internal Adjustment", currency.format(-25.0),
                String.valueOf(created)));
        assertThat(result.transactions().get(1)).isEqualTo(new BillTransactionsViewModel.Row(
                "SET", "00013", "MSP", "FF", currency.format(50.0), "Cash", currency.format(20.0),
                String.valueOf(created)));
    }

    @Test
    void shouldLoadByInvoiceNumber_whenForBillNoCalled() {
        when(securityInfoManager.hasPrivilege(user, "_admin", SecurityInfoManager.READ, null)).thenReturn(true);
        BillingHistory row = history(3, 41, "O", null, "", "WCB", "00001", "40.00", "0.00", 9);
        when(billingHistoryDao.findBillingHistoryByBillingNo(7)).thenReturn(
                List.<Object[]>of(new Object[] {new Object(), row, null}));

        BillTransactionsViewModel result = assembler.forBillNo("7", user);
        NumberFormat currency = NumberFormat.getCurrencyInstance(Locale.CANADA);

        assertThat(result.authorized()).isTrue();
        assertThat(result.transactions()).containsExactly(new BillTransactionsViewModel.Row(
                "NOSUB", "00001", "WCB", "", currency.format(40.0), "", currency.format(0.0), ""));
    }

    private static BillingHistory history(int id, int masterNo, String status, Date created, String providerNo,
                                          String type, String seq, String amount, String received, int paymentTypeId) {
        BillingHistory item = new BillingHistory();
        item.setId(id);
        item.setBillingMasterNo(masterNo);
        item.setStatus(status);
        item.setCreationDate(created);
        item.setPractitionerNo(providerNo);
        item.setBillingType(type);
        item.setSeqNum(seq);
        item.setAmount(amount);
        item.setAmountReceived(received);
        item.setPaymentTypeId(paymentTypeId);
        return item;
    }

    private static BillingPaymentType paymentType(int id, String label) {
        BillingPaymentType type = new BillingPaymentType();
        type.setId(id);
        type.setPaymentType(label);
        return type;
    }
}
