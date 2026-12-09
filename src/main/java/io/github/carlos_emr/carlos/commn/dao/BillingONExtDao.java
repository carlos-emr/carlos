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

    public String getPayMethodDesc(BillingONExt bExt);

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

    public List<BillingONExt> find(Integer billingNo, String key, Date start, Date end);

    public List<BillingONExt> findByBillingNoAndPaymentNo(int billingNo, int paymentId);

    public List<BillingONExt> getClaimExtItems(int billingNo);

    public List<BillingONExt> getBillingExtItems(String billingNo);

    public List<BillingONExt> getInactiveBillingExtItems(String billingNo);

    public BigDecimal getAccountVal(int billingNo, String key);

    public BillingONExt getClaimExtItem(Integer billingNo, Integer demographicNo, String keyVal);

    public void setExtItem(int billingNo, int demographicNo, String keyVal, String value, Date dateTime, char status);

    /**
     * The invoice-level account keys ({@code payment}, {@code refund}, {@code discount},
     * {@code credit}, {@code total}, {@code payDate}, {@code payMethod}) that an invoice holds
     * in more than one row.
     *
     * <p>CARLOS keeps one row per key per invoice, and {@link #getAccountVal},
     * {@link #getClaimExtItem} and {@link #setExtItem} read them as single rows. OSCAR 19's
     * correction page added a row per payment instead; the OSCAR 19 import folds them into one
     * and reports any invoice it could not fold.</p>
     *
     * @param billingNo the invoice
     * @return the keys held more than once, sorted; empty when the invoice is in CARLOS's shape
     */
    public List<String> findAccountKeysHeldMoreThanOnce(int billingNo);

    /**
     * The {@code payment} and {@code refund} values linked (by {@code payment_id}) to payment
     * rows of the invoice whose own totals are all zero.
     *
     * <p>OSCAR 19's correction page recorded a payment as a zero-total {@code billing_on_payment}
     * row with the amount on a linked {@code billing_on_ext} row. CARLOS sums the payment rows'
     * totals, so a non-zero value here is a payment CARLOS would count as nothing. CARLOS itself
     * never links account rows to a payment.</p>
     *
     * @param billingNo the invoice
     * @return the raw stored values, possibly blank or zero; empty when there are none
     */
    public List<String> findAmountsOnZeroTotalPayments(int billingNo);

    // public static boolean isNumberKey(String key);
    public boolean isNumberKey(String key);
}
