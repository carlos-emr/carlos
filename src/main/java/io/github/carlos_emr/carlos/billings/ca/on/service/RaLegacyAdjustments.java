/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Reads accounting evidence from the original RA importer's stored tables. */
final class RaLegacyAdjustments {
    static final String TRANSACTION_OPEN = "<xml_transaction><table width='100%' border='0' cellspacing='0' cellpadding='0'>"
            + "<tr><td colspan='5'>Accounting Transaction Record</td></tr><tr><td width='14%'>Transaction</td>"
            + "<td width='12%'>Transaction Date</td><td width='17%'>Cheque Issued</td><td width='13%'>Amount</td>"
            + "<td width='44%'>Message</td></tr>";
    static final String TRANSACTION_CLOSE = "</table></xml_transaction>";
    static final String BALANCE_OPEN = "<xml_balancefwd><table width='100%' border='0' cellspacing='0' cellpadding='0'>"
            + "<tr><td colspan='4'>Balance Forward Record - Amount Brought Forward (ABF)</td></tr>"
            + "<tr><td>Claims Adjustment</td><td>Advances</td><td>Reductions</td><td>Deductions</td></tr><tr>";
    static final String BALANCE_CLOSE = "</tr></table></xml_balancefwd>";

    private static final String AMOUNT = "(-?[0-9]{1,7}\\.[0-9]{2})";
    private static final String TRANSACTION_TYPE = "(Recovery of Advance|Reduction|Unused|Payment|"
            + "Estimated Payment for Unprocessed Claims|[0-9]{2})";
    private static final String CHEQUE_ISSUED = "(Manual Cheque issued|Computer Cheque issued|"
            + "Interim payment Cheque/Direct Bank Deposit issued|[A-Z0-9 ])";
    private static final Pattern TRANSACTION_ROW = Pattern.compile(
            "<tr><td width='14%'>" + TRANSACTION_TYPE + "</td><td width='12%'>([0-9]{8})</td>"
                    + "<td width='17%'>" + CHEQUE_ISSUED + "</td><td width='13%'>" + AMOUNT
                    + "</td><td width='44%'>[^<>]{0,512}</td></tr>");
    private static final Pattern BALANCE_ROW = Pattern.compile(("<td>" + AMOUNT + "</td>").repeat(4));

    private RaLegacyAdjustments() {
    }

    static String balanceCells(String claimsAdjustment, String advances, String reductions, String deductions) {
        return "<td>" + claimsAdjustment + "</td><td>" + advances + "</td><td>" + reductions + "</td><td>" + deductions + "</td>";
    }

    static boolean provesDistinct(String storedContent, String transactionRows, String balanceCells) {
        if (storedContent == null) {
            return false;
        }
        return differs(transactions(tableBody(storedContent, TRANSACTION_OPEN, TRANSACTION_CLOSE)), transactions(transactionRows))
                || differs(balance(tableBody(storedContent, BALANCE_OPEN, BALANCE_CLOSE)), balance(balanceCells));
    }

    private static <T> boolean differs(T stored, T incoming) {
        return stored != null && incoming != null && !stored.equals(incoming);
    }

    private static String tableBody(String content, String opening, String closing) {
        int start = content.indexOf(opening);
        if (start < 0) {
            return "";
        }
        int body = start + opening.length();
        int end = content.indexOf(closing, body);
        return end < 0 ? "" : content.substring(body, end);
    }

    private static Map<Transaction, Integer> transactions(String rows) {
        if (rows.isEmpty()) {
            return null;
        }
        Map<Transaction, Integer> transactions = new HashMap<>();
        var matcher = TRANSACTION_ROW.matcher(rows);
        for (int start = 0; start < rows.length(); start = matcher.end()) {
            if (!matcher.region(start, rows.length()).lookingAt()) {
                return null;
            }
            var transaction = new Transaction(matcher.group(1).trim(), matcher.group(2), matcher.group(3).trim(),
                    amount(matcher.group(4)));
            transactions.merge(transaction, 1, Integer::sum);
        }
        return transactions;
    }

    private static List<BigDecimal> balance(String cells) {
        var matcher = BALANCE_ROW.matcher(cells);
        return matcher.matches() ? List.of(amount(matcher.group(1)), amount(matcher.group(2)),
                amount(matcher.group(3)), amount(matcher.group(4))) : null;
    }

    private static BigDecimal amount(String text) {
        return new BigDecimal(text).stripTrailingZeros();
    }

    private record Transaction(String type, String date, String cheque, BigDecimal amount) {
    }
}
