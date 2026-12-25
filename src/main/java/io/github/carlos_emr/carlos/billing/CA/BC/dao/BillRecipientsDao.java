/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billing.CA.BC.dao;

import java.util.List;

import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.billing.CA.BC.model.BillRecipients;
import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import org.springframework.stereotype.Repository;

@Repository
public class BillRecipientsDao extends AbstractDaoImpl<BillRecipients> {

    public BillRecipientsDao() {
        super(BillRecipients.class);
    }

    /**
     * Finds the recipients stored for a bill, newest first. The table has no unique key on the bill,
     * so a bill can have more than one row; readers that need one recipient take the first, the same
     * row the private billing statement uses.
     *
     * @param billingNo the bill's number
     * @return the stored recipients, newest first; empty when there are none
     */
    public List<BillRecipients> findByBillingNo(int billingNo) {
        Query q = entityManager.createQuery("SELECT b FROM BillRecipients b WHERE b.billingNo=?1 ORDER BY b.id DESC");

        q.setParameter(1, billingNo);

        @SuppressWarnings("unchecked")
        List<BillRecipients> results = q.getResultList();

        return results;
    }
}
