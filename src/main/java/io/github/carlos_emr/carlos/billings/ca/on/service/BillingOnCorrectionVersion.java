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

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.ParseException;
import java.util.Comparator;
import java.util.Date;
import java.util.HexFormat;

import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONExt;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;

/**
 * The version of an Ontario bill as the correction page edits it: a SHA-256 digest of every
 * stored value the page shows and its save writes (#7154 A18).
 *
 * <p>The correction page renders the digest into the form as {@code correctionVersion}, and
 * {@link BillingCorrectionService#updateInvoice} computes it again under the bill's row lock. A
 * difference means the bill was changed after the page was opened (another window, another user,
 * or an earlier click of Save), so the save is refused rather than overwrite that change.</p>
 *
 * <p>The digest covers the header fields the save writes, every line (deleted lines included, so
 * a restored line counts), in ascending id order so the order the lines were loaded in cannot
 * change it, and the bill-to, due-date and use-bill-to extension rows. It leaves out
 * {@code paid}: a payment recorded in the Payments window while the page is open is not a
 * conflict, and payment rows and payment extension rows are not read at all. Each field is
 * length-prefixed, as {@code BillingCorrectionSubmitService.rowState} does for BC, so no field's
 * text can be read as a boundary between two fields.</p>
 *
 * <p>The digest is derived from patient billing data; it is never logged.</p>
 *
 * @since 2026-12-10
 */
public final class BillingOnCorrectionVersion {

    private BillingOnCorrectionVersion() {
    }

    /**
     * Computes the version of a bill.
     *
     * @param billWithItems the bill, with its {@code billingItems} loaded
     * @param billTo        the active bill-to extension row, or {@code null}
     * @param dueDate       the active due-date extension row, or {@code null}
     * @param useBillTo     the active use-bill-to extension row, or {@code null}
     * @return 64 lowercase hexadecimal characters
     */
    public static String of(BillingONCHeader1 billWithItems, BillingONExt billTo, BillingONExt dueDate,
            BillingONExt useBillTo) {
        StringBuilder state = new StringBuilder();
        BillingONCHeader1 b = billWithItems;
        for (Object field : new Object[] {b.getStatus(), b.getPayProgram(), b.getPayee(), b.getRefNum(),
                b.getVisitType(), b.getFaciltyNum(), b.getManReview(), b.getBillingDate()}) {
            appendField(state, field);
        }
        try {
            appendField(state, b.getAdmissionDate());
        } catch (ParseException e) {
            // A legacy row can hold text that is not a date; it still has to give a stable version.
            appendField(state, "unparseable");
        }
        BigDecimal total = b.getTotal();
        for (Object field : new Object[] {b.getProviderNo(), b.getProviderOhipNo(), b.getProviderRmaNo(),
                b.getComment(), b.getClinic(), b.getProvince(), b.getLocation(),
                total == null ? null : total.stripTrailingZeros().toPlainString()}) {
            appendField(state, field);
        }
        b.getBillingItems().stream()
                .sorted(Comparator.comparing(BillingONItem::getId, Comparator.nullsFirst(Comparator.naturalOrder())))
                .forEach(item -> {
                    for (Object field : new Object[] {item.getId(), item.getServiceCode(), item.getServiceCount(),
                            item.getFee(), item.getDx(), item.getServiceDate(), item.getStatus(), item.correctionStatus()}) {
                        appendField(state, field);
                    }
                });
        for (BillingONExt ext : new BillingONExt[] {billTo, dueDate, useBillTo}) {
            if (ext == null) {
                appendField(state, null);
            } else {
                appendField(state, ext.getValue());
                appendField(state, ext.getStatus());
            }
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(state.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    /** Length-prefixed, so no field's text can be read as a boundary between two fields. */
    private static void appendField(StringBuilder state, Object field) {
        String text = field instanceof Date date ? Long.toString(date.getTime()) : field == null ? null : field.toString();
        if (text == null) {
            state.append("-;");
        } else {
            state.append(text.length()).append(':').append(text).append(';');
        }
    }
}
