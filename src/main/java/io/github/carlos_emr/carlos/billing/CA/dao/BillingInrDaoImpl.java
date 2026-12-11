/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.billing.CA.dao;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.billing.CA.model.BillingInr;
import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.commn.model.ResourceStorage;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class BillingInrDaoImpl extends AbstractDaoImpl<BillingInr> implements BillingInrDao {

    // Both INR writers share these operational receipts. The indexed UUID is a lookup aid:
    // the exact type and source/date name are also compared, independent of either invoice sequence.
    private static final String RECEIPT_TYPE = "ON_INR_BILLED_DATE_V1";

    public BillingInrDaoImpl() {
        super(BillingInr.class);
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Object[]> search_inrbilling_dt_billno(Integer billingInrNo) {
        String sql = "select b, d from BillingInr b, Demographic d where d.demographicNo=b.demographicNo and b.id=?1 and b.status<>'D'";
        Query q = entityManager.createQuery(sql);
        q.setParameter(1, billingInrNo);

        List<Object[]> results = q.getResultList();

        return results;
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<BillingInr> findCurrentByProviderNo(String providerNo) {
        String sql = "select b from BillingInr b where b.providerNo like ?1 and b.status<>'D'";
        Query q = entityManager.createQuery(sql);
        q.setParameter(1, providerNo);

        List<BillingInr> results = q.getResultList();

        return results;
    }

    @SuppressWarnings("unchecked")
    @Override
    public BillingInr findForUpdate(Integer id) {
        if (id == null) {
            return null;
        }
        Query query = entityManager.createNativeQuery(
                "SELECT * FROM billinginr WHERE billinginr_no = ?1 FOR UPDATE", BillingInr.class);
        query.setParameter(1, id);
        List<BillingInr> rows = query.getResultList();
        return rows.isEmpty() ? null : rows.get(0);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean hasBilledDate(int id, LocalDate serviceDate) {
        String name = receiptName(id, serviceDate);
        return !entityManager.createQuery("select r.id from ResourceStorage r where r.uuid = :uuid"
                        + " and r.resourceType = :type and r.resourceName = :name", Integer.class)
                .setParameter("uuid", receiptUuid(name)).setParameter("type", RECEIPT_TYPE)
                .setParameter("name", name).setMaxResults(1).getResultList().isEmpty();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordBilledDate(int id, LocalDate serviceDate) {
        String name = receiptName(id, serviceDate);
        ResourceStorage receipt = new ResourceStorage();
        receipt.setResourceType(RECEIPT_TYPE);
        receipt.setResourceName(name);
        receipt.setUuid(receiptUuid(name));
        entityManager.persist(receipt);
    }

    private static String receiptName(int id, LocalDate serviceDate) {
        return "billinginr/" + id + "/" + serviceDate;
    }

    private static String receiptUuid(String name) {
        return UUID.nameUUIDFromBytes((RECEIPT_TYPE + "/" + name).getBytes(StandardCharsets.UTF_8)).toString();
    }
}
