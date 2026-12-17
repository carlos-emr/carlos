/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

package io.github.carlos_emr.carlos.commn.dao;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONExt;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;

/**
 * @author mweston4
 */
public interface BillingONExtDao extends AbstractDao<BillingONExt> {
    /** Whether a linked extension has no invoice owner or names a different invoice. */
    boolean hasUnownedExtensionForPayment(int paymentId, int billingNo);


    public final static String KEY_PAYMENT = "payment";
    public final static String KEY_REFUND = "refund";
    public final static String KEY_DISCOUNT = "discount";
    public final static String KEY_CREDIT = "credit";
    public final static String KEY_PAY_DATE = "payDate";
    public final static String KEY_PAY_METHOD = "payMethod";
    public final static String KEY_TOTAL = "total";
    public final static String KEY_GST = "gst";

    public List<BillingONExt> find(String key, String value);

    public List<BillingONExt> findByBillingNoAndKey(Integer billingNo, String key);

    public List<BillingONExt> findByBillingNoAndPaymentIdAndKey(Integer billingNo, Integer paymentId, String key);

    /**
     * @param bExt a {@code payMethod} row
     * @return the payment type's name, or {@code null} when the row's value is not a number or
     *         names a payment type that no longer exists
     */
    public String getPayMethodDesc(BillingONExt bExt);

    /**
     * Whether any ext row, of any status, has this key and value; used to refuse removing a
     * payment type that a bill still records as its {@code payMethod}.
     */
    public boolean existsByKeyAndValue(String key, String value);

    /**
     * @param paymentRecord the payment record whose associated ext "payment"
     *                      row carries the persisted currency value
     * @return the parsed payment amount, or {@code 0.00} when no ext row exists
     * @throws io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException
     *         when the persisted value is not a valid {@link BigDecimal} —
     *         the caller's transaction must roll back rather than render an
     *         understated total. See logs for the offending paymentId/billingNo.
     */
    public BigDecimal getPayment(BillingONPayment paymentRecord);

    /**
     * @param paymentRecord the payment record whose associated ext "refund"
     *                      row carries the persisted currency value
     * @return the parsed refund amount, or {@code 0.00} when no ext row exists
     * @throws io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException
     *         when the persisted value is not a valid {@link BigDecimal}.
     */
    public BigDecimal getRefund(BillingONPayment paymentRecord);

    public BillingONExt getRemitTo(BillingONCHeader1 bCh1);

    public BillingONExt getBillTo(BillingONCHeader1 bCh1);

    public BillingONExt getBillToInactive(BillingONCHeader1 bCh1);

    public BillingONExt getDueDate(BillingONCHeader1 bCh1);

    public BillingONExt getUseBillTo(BillingONCHeader1 bCh1);

    /**
     * Finds the ext rows of one bill and key dated in a window: {@code start} inclusive,
     * {@code end} exclusive. Pass the day after the last reported day.
     */
    public List<BillingONExt> find(Integer billingNo, String key, Date start, Date end);

    public List<BillingONExt> findByBillingNoAndPaymentNo(int billingNo, int paymentId);

    public List<BillingONExt> getClaimExtItems(int billingNo);

    public List<BillingONExt> getBillingExtItems(String billingNo);

    public List<BillingONExt> getInactiveBillingExtItems(String billingNo);

    /**
     * The invoice's value for an amount key ({@code total}, {@code payment}, {@code discount},
     * {@code refund}, {@code credit}, {@code gst}); zero for any other key or when the invoice has none.
     * Reads the newest invoice-level row, or, when the invoice has only rows linked to payments
     * (an OSCAR 19 invoice), the newest of those.
     */
    public BigDecimal getAccountVal(int billingNo, String key);

    /**
     * One ext row by invoice, patient and key. For an {@linkplain #ACCOUNT_KEYS account key} with
     * a billing number this is the row {@link #getAccountVal} reads; for any other lookup it
     * expects at most one row and throws {@link jakarta.persistence.NonUniqueResultException}
     * on more.
     */
    public BillingONExt getClaimExtItem(Integer billingNo, Integer demographicNo, String keyVal);

    /**
     * Stores an invoice value. For an {@linkplain #ACCOUNT_KEYS account key} this updates the
     * invoice-level rows (adding one when there are none) and leaves rows linked to payments as
     * they are; for any other key it updates the single row {@link #getClaimExtItem} finds.
     */
    public void setExtItem(int billingNo, int demographicNo, String keyVal, String value, Date dateTime, char status);

    /**
     * Keys that hold an invoice's running account values. An invoice can hold several rows of
     * each: invoice creation ({@code BillingOnClaimPersister#add3rdBillExt}) links its rows to
     * the creation payment, OSCAR 19 linked a set to every payment, and the first later write
     * adds an invoice-level row (no {@code payment_id}) beside them, which later writes update.
     * Read these keys through {@link #getAccountVal} or {@link #getClaimExtItem}, which take the
     * newest invoice-level row, else the newest linked row; never take the oldest row, or the
     * sum of the rows, as the invoice's value. Writes change the invoice-level row and never
     * rewrite a payment's own rows.
     */
    public static final List<String> ACCOUNT_KEYS = List.of(KEY_PAYMENT, KEY_REFUND, KEY_DISCOUNT,
            KEY_CREDIT, KEY_TOTAL, KEY_PAY_DATE, KEY_PAY_METHOD);

    /** Whether {@code key} is one of {@link #ACCOUNT_KEYS}. */
    public static boolean isAccountKey(String key) {
        return key != null && ACCOUNT_KEYS.contains(key);
    }

    /**
     * The invoice-level rows of one key: those not linked to a payment ({@code payment_id} null
     * or 0), newest first.
     *
     * @param billingNo the invoice
     * @param key       the key
     * @return the rows, possibly empty
     */
    public List<BillingONExt> findInvoiceRows(int billingNo, String key);

    // public static boolean isNumberKey(String key);
    public boolean isNumberKey(String key);
}
