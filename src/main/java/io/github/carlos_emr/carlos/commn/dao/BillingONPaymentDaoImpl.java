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
import java.sql.Connection;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.text.NumberFormat;
import jakarta.persistence.NoResultException;
import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import org.hibernate.Session;
import org.springframework.stereotype.Repository;


/**
 * Hibernate-backed implementation of {@link BillingONPaymentDao}.
 */
@Repository
public class BillingONPaymentDaoImpl extends AbstractDaoImpl<BillingONPayment> implements BillingONPaymentDao {
    public BillingONPaymentDaoImpl() {
        super(BillingONPayment.class);
    }

    @Override
    public void requireReadCommittedForDeletion() {
        int isolation = entityManager.unwrap(Session.class).doReturningWork(Connection::getTransactionIsolation);
        if (isolation != Connection.TRANSACTION_READ_COMMITTED) {
            throw new BillingValidationException(
                    "Payment deletion could not obtain a current view of the invoice. It was not deleted.");
        }
    }

    public List<BillingONPayment> listPaymentsByBillingNo(Integer billingNo) {
        Query query = entityManager.createQuery("select bp from BillingONPayment bp where bp.billingNo = ?1");
        query.setParameter(1, billingNo);
        List<BillingONPayment> payments = query.getResultList();
        return payments;
    }

    @Override
    public BillingONPayment findWithExtItems(Integer paymentId) {
        if (paymentId == null) {
            return null;
        }
        // LEFT JOIN FETCH eagerly initializes the LAZY billingONExtItems
        // collection in a single query. Mirrors BillingONCHeader1Dao.findWithItems.
        Query query = entityManager.createQuery(
                "SELECT DISTINCT bp FROM BillingONPayment bp LEFT JOIN FETCH bp.billingONExtItems WHERE bp.id = ?1");
        query.setParameter(1, paymentId);
        List<BillingONPayment> rows = query.getResultList();
        return rows.isEmpty() ? null : rows.get(0);
    }

    @Override
    public List<BillingONPayment> find3rdPartyPaymentsByBillingNoWithExtItems(Integer billingNo) {
        // DISTINCT keeps the parent count correct when LEFT JOIN FETCH produces
        // one row per child ext item; the ext-items collection is still
        // populated correctly in each returned entity.
        Query query = entityManager.createQuery(
                "SELECT DISTINCT bp FROM BillingONPayment bp "
                        + "LEFT JOIN FETCH bp.billingONExtItems "
                        + "LEFT JOIN FETCH bp.billingONCheader1 "
                        + "WHERE bp.billingNo = ?1 ORDER BY bp.id ASC");
        query.setParameter(1, billingNo);

        @SuppressWarnings("unchecked")
        List<BillingONPayment> results = query.getResultList();
        return results;
    }

    @Override
    public List<BillingONPayment> find3rdPartyPaymentsByBillingNosWithExtItems(List<Integer> billingNos) {
        if (billingNos == null || billingNos.isEmpty()) {
            return java.util.Collections.emptyList();
        }
        // DISTINCT for the same reason as the single-invoice variant: one result row per ext item.
        Query query = entityManager.createQuery(
                "SELECT DISTINCT bp FROM BillingONPayment bp "
                        + "LEFT JOIN FETCH bp.billingONExtItems "
                        + "WHERE bp.billingNo IN (?1) ORDER BY bp.billingNo ASC, bp.id ASC");
        query.setParameter(1, billingNos);

        @SuppressWarnings("unchecked")
        List<BillingONPayment> results = query.getResultList();
        return results;
    }

    public List<BillingONPayment> listPaymentsByBillingNoDesc(Integer billingNo) {
        Query query = entityManager.createQuery("select bp from BillingONPayment bp where bp.billingNo = ?1 order by bp.id desc");
        query.setParameter(1, billingNo);
        List<BillingONPayment> payments = query.getResultList();
        return payments;
    }

    public BigDecimal getPaymentsSumByBillingNo(Integer billingNo) {
        Query query = entityManager.createQuery("select sum(bp.total_payment) from BillingONPayment bp where bp.billingNo = ?1 and bp.total_payment>0 group by bp.billingONCheader1");
        query.setParameter(1, billingNo);
        BigDecimal paymentsSum = null;
        try {
            paymentsSum = (BigDecimal) query.getSingleResult();
        } catch (NoResultException _) {
            paymentsSum = new BigDecimal(0);
        }
        return paymentsSum;
    }

    public BigDecimal getPaymentsRefundByBillingNo(Integer billingNo) {
        Query query = entityManager.createQuery("select sum(bp.total_refund) from BillingONPayment bp where bp.billingNo = ?1 and bp.total_refund>0 group by bp.billingONCheader1");
        query.setParameter(1, billingNo);
        BigDecimal paymentsSum = null;
        try {
            paymentsSum = (BigDecimal) query.getSingleResult();
        } catch (NoResultException _) {
            paymentsSum = new BigDecimal(0);
        }
        return paymentsSum;
    }

    public BigDecimal getPaymentsDiscountByBillingNo(Integer billingNo) {
        Query query = entityManager.createQuery("select sum(bp.total_discount) from BillingONPayment bp where bp.billingNo = ?1 and bp.total_discount>0 group by bp.billingONCheader1");
        query.setParameter(1, billingNo);
        BigDecimal paymentsSum = null;
        try {
            paymentsSum = (BigDecimal) query.getSingleResult();
        } catch (NoResultException _) {
            paymentsSum = new BigDecimal(0);
        }
        return paymentsSum;
    }

    public String getTotalSumByBillingNoWeb(String billingNo) {
        Query query = entityManager.createQuery("select sum(bp.total_payment) from BillingONPayment bp where bp.billingNo = ?1 group by bp.billingONCheader1");
        BigDecimal paymentsSum;
        try {
            query.setParameter(1, Integer.parseInt(billingNo));
            paymentsSum = (BigDecimal) query.getSingleResult();
        } catch (NoResultException _) {
            // Expected: a billing row with no payments yet — return zero formatted as currency.
            paymentsSum = new BigDecimal(0);
        } catch (NumberFormatException ex) {
            MiscUtils.getLogger().error("Non-numeric billingNo {} passed to getTotalSumByBillingNoWeb",
                    LogSafe.sanitize(billingNo), ex);
            paymentsSum = new BigDecimal(0);
        }
        NumberFormat currency = NumberFormat.getCurrencyInstance(Locale.US);
        return currency.format(paymentsSum);
    }

    public String getPaymentsRefundByBillingNoWeb(String billingNo) {
        Query query = entityManager.createQuery("select -sum(bp.total_payment) from BillingONPayment bp where bp.billingNo = ?1 and bp.total_payment<0 group by bp.billingONCheader1");
        BigDecimal paymentsSum;
        try {
            query.setParameter(1, Integer.parseInt(billingNo));
            paymentsSum = (BigDecimal) query.getSingleResult();
        } catch (NoResultException _) {
            // Expected: no refund rows on this bill — render zero.
            paymentsSum = new BigDecimal(0);
        } catch (NumberFormatException ex) {
            MiscUtils.getLogger().error("Non-numeric billingNo {} passed to getPaymentsRefundByBillingNoWeb",
                    LogSafe.sanitize(billingNo), ex);
            paymentsSum = new BigDecimal(0);
        }
        NumberFormat currency = NumberFormat.getCurrencyInstance();
        return currency.format(paymentsSum);
    }

    public int getPaymentIdByBillingNo(int billingNo) {
        Query query = entityManager.createQuery("select bp.id from BillingONPayment bp where bp.billingNo = ?1");
        try {
            query.setParameter(1, Integer.valueOf(billingNo));
            return (Integer) query.getSingleResult();
        } catch (NoResultException _) {
            // Expected: bill has no payment row yet — caller treats 0 as "no payment".
            return 0;
        }
    }

    public int getCountOfPaymentByPaymentTypeId(int paymentTypeId) {
        Query query = entityManager.createQuery("select count(bp.id) from BillingONPayment bp where bp.paymentTypeId = ?1");
        query.setParameter(1, paymentTypeId);
        Number countResult = (Number) query.getSingleResult();
        return countResult.intValue();
    }

    public String getPaymentTypeById(int paymentTypeId) {
        Query query = entityManager.createQuery("select bp.paymentType from BillingPaymentType bp where bp.id = ?1");
        query.setParameter(1, paymentTypeId);
        List<String> types = query.getResultList();
        if (types != null && types.size() > 0)
            return types.get(0);
        else
            return null;
    }


    public List<BillingONPayment> find3rdPartyPayRecordsByBill(BillingONCHeader1 bCh1) {
        String sql = "select bPay from BillingONPayment bPay where bPay.billingNo= ?1";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, bCh1.getId());

        @SuppressWarnings("unchecked")
        List<BillingONPayment> results = query.getResultList();

        Collections.sort(results, BillingONPayment.BILLING_ON_PAYMENT_COMPARATOR);
        return results;
    }

    public List<Integer> find3rdPartyPayments(Integer billingNo) {
        String sql = "select bPay.id from BillingONPayment bPay where bPay.billingNo = ?1";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, billingNo);

        @SuppressWarnings("unchecked")
        List<Integer> results = query.getResultList();

        return results;
    }

    public List<BillingONPayment> find3rdPartyPaymentsByBillingNo(Integer billingNo) {
        String sql = "select bPay from BillingONPayment bPay "
                + "left join fetch bPay.billingONCheader1 "
                + "where bPay.billingNo = ?1 order by bPay.id asc";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, billingNo);

        @SuppressWarnings("unchecked")
        List<BillingONPayment> results = query.getResultList();
        return results;
    }

    public List<BillingONPayment> find3rdPartyPayRecordsByBill(BillingONCHeader1 bCh1, Date startDate, Date endDate) {
        String sql = "select bPay from BillingONPayment bPay where bPay.billingNo = ?1 and bPay.paymentdate >= ?2 and bPay.paymentdate < ?3 order by bPay.paymentdate";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, bCh1.getId());
        query.setParameter(2, startDate);
        query.setParameter(3, BillingPaymentDateRange.endExclusive(endDate));

        @SuppressWarnings("unchecked")
        List<BillingONPayment> results = query.getResultList();

        Collections.sort(results, BillingONPayment.BILLING_ON_PAYMENT_COMPARATOR);
        return results;
    }

    @Override
    public List<BillingONPayment> find3rdPartyPayRecordsByBills(List<Integer> billingNos, Date startDate, Date endDate) {
        if (billingNos == null || billingNos.isEmpty()) {
            return java.util.Collections.emptyList();
        }
        String sql = "select bPay from BillingONPayment bPay where bPay.billingNo in (?1) and bPay.paymentdate >= ?2 and bPay.paymentdate < ?3 order by bPay.billingNo, bPay.paymentdate";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, billingNos);
        query.setParameter(2, startDate);
        query.setParameter(3, BillingPaymentDateRange.endExclusive(endDate));

        @SuppressWarnings("unchecked")
        List<BillingONPayment> results = query.getResultList();

        Collections.sort(results, BillingONPayment.BILLING_ON_PAYMENT_COMPARATOR);
        return results;
    }

    /**
     * Records one payment or refund on an invoice and adjusts the invoice's running paid total.
     *
     * <p>The row carries everything the payments window and the statements read from it: who
     * recorded it, its payment type ({@code payMethod}, a {@code billing_payment_type} id, or 0
     * when none was chosen), and the amount as {@code total_payment} or {@code total_refund}.
     * Without them the payments window failed on the null payment type, and the amount counted
     * as nothing, so settling the invoice again collected it twice.</p>
     *
     * <p>No {@code billing_on_ext} rows are written here. An invoice keeps one row per key holding
     * running totals, and a second {@code payment} row made every later single-row lookup of that
     * key fail; the caller updates those rows ({@code BillingCorrectionService}).</p>
     *
     * @param payType {@link BillingONPayment#PAYMENT} or {@link BillingONPayment#REFUND}
     * @param payMethod the {@code billing_payment_type} id as text; blank when none was chosen
     */
    public void createPayment(BillingONCHeader1 bCh1, Locale locale, String payType, BigDecimal paidAmt, String payMethod, String providerNo) {
        boolean refund = BillingONPayment.REFUND.equals(payType);
        BillingONPayment newPayment = new BillingONPayment();
        newPayment.setBillingNo(bCh1.getId());
        newPayment.setBillingOnCheader1(bCh1);
        newPayment.setPaymentDate(new Date());
        newPayment.setCreator(providerNo);
        newPayment.setPaymentTypeId(paymentTypeId(payMethod));
        if (refund) {
            newPayment.setTotal_refund(paidAmt);
        } else {
            newPayment.setTotal_payment(paidAmt);
        }
        this.persist(newPayment);

        //update billing claim header's total paid amount to reflect new payment
        BigDecimal amtPaid = bCh1.getPaid();
        bCh1.setPaid(refund ? amtPaid.subtract(paidAmt) : amtPaid.add(paidAmt));
    }

    /** The {@code billing_payment_type} id a pay method names, or 0 when it names none. */
    private static int paymentTypeId(String payMethod) {
        if (payMethod == null || !payMethod.trim().matches("\\d{1,9}")) {
            return 0;
        }
        return Integer.parseInt(payMethod.trim());
    }
}
