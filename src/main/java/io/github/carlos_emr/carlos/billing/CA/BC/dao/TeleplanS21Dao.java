/**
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.billing.CA.BC.dao;

import java.util.List;

import javax.sql.DataSource;
import jakarta.annotation.Resource;
import jakarta.persistence.Query;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS21;
import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import org.springframework.stereotype.Repository;

@Repository
public class TeleplanS21Dao extends AbstractDaoImpl<TeleplanS21> {

    @Resource(name = "dataSource")
    private DataSource dataSource;

    public TeleplanS21Dao() {
        super(TeleplanS21.class);
    }

    /**
     * Reserve the entire staged file before checking any S21 occurrence, including
     * standalone C12 headers. A unique payment/payee key would lose split totals.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockForImport(String filename) {
        TeleplanRemittanceLocks.acquire(entityManager, dataSource, "file:" + filename);
    }

    public List<TeleplanS21> findByFilenamePaymentPayeeNo(String filename, String payment, String payeeNo) {
        Query q = entityManager.createQuery("SELECT t from TeleplanS21 t WHERE t.fileName=?1 AND t.payment=?2 AND t.payeeNo=?3 ORDER BY t.payment");
        q.setParameter(1, filename);
        q.setParameter(2, payment);
        q.setParameter(3, payeeNo);

        @SuppressWarnings("unchecked")
        List<TeleplanS21> results = q.getResultList();

        return results;
    }

    public List<TeleplanS21> search_all_tahd(String excludeStatus) {
        if (excludeStatus == null || excludeStatus.length() != 1) {
            throw new IllegalArgumentException("Teleplan status must be exactly one character");
        }
        Query q = entityManager.createQuery("SELECT t from TeleplanS21 t WHERE t.status <> ?1 ORDER BY t.payment desc");
        // The mapped status is Character; keep the legacy String API at the boundary.
        q.setParameter(1, excludeStatus.charAt(0));


        @SuppressWarnings("unchecked")
        List<TeleplanS21> results = q.getResultList();

        return results;
    }
}
