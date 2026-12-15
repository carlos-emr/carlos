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
import java.util.List;
import jakarta.persistence.NoResultException;
import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.model.BillingOnItemPayment;
import org.springframework.stereotype.Repository;

@Repository
public class BillingOnItemPaymentDaoImpl extends AbstractDaoImpl<BillingOnItemPayment> implements BillingOnItemPaymentDao {
    public BillingOnItemPaymentDaoImpl() {
        super(BillingOnItemPayment.class);
    }

    @Override
    public BillingOnItemPayment findByPaymentIdAndItemId(int paymentId, int itemId) {
        Query query = entityManager.createQuery("select boip from BillingOnItemPayment boip where boip.billingOnPaymentId = ?1 and boip.billingOnItemId = ?2");
        query.setParameter(1, paymentId);
        query.setParameter(2, itemId);
        return getSingleResultOrNull(query);
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<BillingOnItemPayment> getAllByItemId(int itemId) {
        Query query = entityManager.createQuery("select boip from BillingOnItemPayment boip where boip.billingOnItemId =?1");
        query.setParameter(1, itemId);
        return query.getResultList();
    }

    @Override
    public boolean hasUnownedAllocationForPayment(int paymentId, int billingNo) {
        return !entityManager.createQuery("""
                select allocation.id from BillingOnItemPayment allocation
                where allocation.billingOnPaymentId = :paymentId
                    and (
                        (coalesce(allocation.ch1Id, 0) <> 0 and allocation.ch1Id <> :billingNo)
                        or (coalesce(allocation.billingOnItemId, 0) <> 0 and not exists (
                            select item.id from BillingONItem item
                            where item.id = allocation.billingOnItemId and item.ch1Id = :billingNo
                        ))
                        or (coalesce(allocation.ch1Id, 0) = 0 and coalesce(allocation.billingOnItemId, 0) = 0)
                    )
                """, Integer.class)
                .setParameter("paymentId", paymentId)
                .setParameter("billingNo", billingNo)
                .setMaxResults(1)
                .getResultList().isEmpty();
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<BillingOnItemPayment> getItemsByPaymentId(int paymentId) {
        Query query = entityManager.createQuery("select boip from BillingOnItemPayment boip where boip.billingOnPaymentId = ?1");
        query.setParameter(1, paymentId);
        return query.getResultList();
    }

    @Override
    public int deleteByPaymentId(int paymentId) {
        Query query = entityManager.createQuery(
                "delete from BillingOnItemPayment boip where boip.billingOnPaymentId = ?1");
        query.setParameter(1, paymentId);
        return query.executeUpdate();
    }

    @Override
    public BigDecimal getNetAmountPaidByItemId(int itemId) {
        Query query = entityManager.createQuery(
                "select sum(boip.paid), sum(boip.refund) from BillingOnItemPayment boip where boip.billingOnItemId = ?1");
        query.setParameter(1, itemId);
        BigDecimal paid = BigDecimal.ZERO;
        BigDecimal refund = BigDecimal.ZERO;
        try {
            Object[] sums = (Object[]) query.getSingleResult();
            if (sums[0] != null) {
                paid = (BigDecimal) sums[0];
            }
            if (sums[1] != null) {
                refund = (BigDecimal) sums[1];
            }
        } catch (NoResultException e) {
            // no payment rows: both sums stay zero
        }
        return paid.subtract(refund).setScale(2, java.math.RoundingMode.HALF_UP);
    }

    @Override
    public List<BillingOnItemPayment> getItemPaymentByInvoiceNoItemId(Integer ch1_id, Integer item_id) {
        String sql = "select bPay from BillingOnItemPayment bPay where bPay.ch1Id= ?1 and bPay.billingOnItemId = ?2 ";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, ch1_id);
        query.setParameter(2, item_id);

        @SuppressWarnings("unchecked")
        List<BillingOnItemPayment> results = query.getResultList();

        return results;
    }


    @Override
    public List<BillingOnItemPayment> findByBillingNo(int billingNo) {
        Query query = entityManager.createQuery("select boip from BillingOnItemPayment boip where boip.ch1Id = ?1");
        query.setParameter(1, billingNo);
        return query.getResultList();
    }

    @Override
    public List<BillingOnItemPayment> findByBillingNos(List<Integer> billingNos) {
        if (billingNos == null || billingNos.isEmpty()) {
            return java.util.Collections.emptyList();
        }
        Query query = entityManager.createQuery(
                "select boip from BillingOnItemPayment boip where boip.ch1Id in (?1) order by boip.ch1Id, boip.billingOnItemId");
        query.setParameter(1, billingNos);
        return query.getResultList();
    }
}
