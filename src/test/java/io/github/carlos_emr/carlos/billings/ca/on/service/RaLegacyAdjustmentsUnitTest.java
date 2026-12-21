/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.util.stream.Stream;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@Tag("billing")
class RaLegacyAdjustmentsUnitTest {
    private static final String PAYMENT = row("Payment", "000010.00", "FAKE payment");
    private static final String RECOVERY = row("Recovery of Advance", "-000005.00", "FAKE recovery");
    private static final String BALANCES = RaLegacyAdjustments.balanceCells("000001.00", "00.00", "0.00", "0.00");

    @Test
    void shouldKeepTheMatchUncertain_whenOnlyDisplayTextOrTransactionOrderChanges() {
        String stored = storedTransactions(PAYMENT + RECOVERY + PAYMENT) + storedBalance(BALANCES);
        String equivalentPayment = row("Payment", "10.00", "FAKE &amp; note");
        String equivalentBalances = RaLegacyAdjustments.balanceCells("1.00", "0.00", "0.00", "0.00");

        assertThat(RaLegacyAdjustments.provesDistinct(stored, RECOVERY + equivalentPayment + equivalentPayment,
                equivalentBalances)).isFalse();
    }

    @ParameterizedTest
    @MethodSource("unusableContent")
    void shouldKeepTheMatchUncertain_whenTheArchivedAdjustmentEvidenceIsUnusable(String stored) {
        assertThat(RaLegacyAdjustments.provesDistinct(stored, RECOVERY, BALANCES)).isFalse();
    }

    private static Stream<String> unusableContent() {
        return Stream.of(null, "",
                RaLegacyAdjustments.TRANSACTION_OPEN + PAYMENT,
                storedTransactions(PAYMENT + "<tr><td>truncated"),
                "<xml_transaction><row><transaction>Payment</transaction></row></xml_transaction>",
                storedBalance(RaLegacyAdjustments.balanceCells("2.00", "0.00", "", "0.00")));
    }

    @Test
    void shouldKeepTheMatchUncertain_whenIncomingAdjustmentEvidenceIsMissing() {
        assertThat(RaLegacyAdjustments.provesDistinct(storedTransactions(PAYMENT) + storedBalance(BALANCES), "", ""))
                .isFalse();
    }

    private static String storedTransactions(String rows) {
        return RaLegacyAdjustments.TRANSACTION_OPEN + rows + RaLegacyAdjustments.TRANSACTION_CLOSE;
    }

    private static String storedBalance(String cells) {
        return RaLegacyAdjustments.BALANCE_OPEN + cells + RaLegacyAdjustments.BALANCE_CLOSE;
    }

    private static String row(String type, String amount, String message) {
        return "<tr><td width='14%'>" + type + "</td><td width='12%'>20261115</td>"
                + "<td width='17%'>Computer Cheque issued</td><td width='13%'>" + amount
                + "</td><td width='44%'>" + message + "</td></tr>";
    }
}
