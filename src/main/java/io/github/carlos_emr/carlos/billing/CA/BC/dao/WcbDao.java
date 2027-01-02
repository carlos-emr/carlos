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
import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.billing.CA.BC.model.Wcb;
import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import org.springframework.stereotype.Repository;

@Repository
public class WcbDao extends AbstractDaoImpl<Wcb> {

    public WcbDao() {
        super(Wcb.class);
    }

    /**
     * Loads a WCB report row under a pessimistic write lock.
     *
     * @param id int the report primary key
     * @return Wcb the locked report row, or null when absent
     */
    public Wcb findForUpdate(int id) {
        return entityManager.find(Wcb.class, id, LockModeType.PESSIMISTIC_WRITE);
    }

    public List<Wcb> findByBillingNo(int billingNo) {
        Query q = entityManager.createQuery("SELECT x FROM Wcb x WHERE x.billingNo=?1");
        q.setParameter(1, billingNo);

        @SuppressWarnings("unchecked")
        List<Wcb> results = q.getResultList();

        return results;

    }

    public List<Wcb> findByDemographic(Integer demoNo) {
        Query q = createQuery("w", "w.demographicNo = :demoNo");
        q.setParameter("demoNo", demoNo);
        return q.getResultList();
    }
}
