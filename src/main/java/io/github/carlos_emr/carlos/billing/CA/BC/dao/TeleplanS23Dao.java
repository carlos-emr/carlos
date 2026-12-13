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

import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS23;
import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import org.springframework.stereotype.Repository;

@Repository
public class TeleplanS23Dao extends AbstractDaoImpl<TeleplanS23> {

    @Resource(name = "dataSource")
    private DataSource dataSource;

    public TeleplanS23Dao() {
        super(TeleplanS23.class);
    }

    /**
     * S23/S24 have no claim folio. Serialize adjustments for this payment and payee
     * across filenames. Preserve occurrences within one file, including split S21s.
     * Older imports stored the payee only on the parent summary.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void importAdjustment(TeleplanS23 row) {
        String payee = row.getPayeeNo().strip();
        TeleplanRemittanceLocks.acquire(entityManager, dataSource, "adjustment:" + row.getPayment() + ":" + payee);
        boolean recorded = !entityManager.createQuery("""
                select t.id from TeleplanS23 t left join TeleplanS21 s on s.id = t.s21Id
                 where t.payment = :payment and coalesce(nullif(trim(t.payeeNo), ''), trim(s.payeeNo)) = :payee
                   and t.dataCentre = :centre and t.dataSeq = :seq and t.mspCtlNo = :control
                   and t.s23Type = :type and t.ajc = :code and t.aji = :identifier
                   and (t.fileName is null or t.fileName <> :filename)
                """, Integer.class)
                .setParameter("payment", row.getPayment())
                .setParameter("payee", payee)
                .setParameter("centre", row.getDataCentre())
                .setParameter("seq", row.getDataSeq())
                .setParameter("control", row.getMspCtlNo())
                .setParameter("type", row.getS23Type())
                .setParameter("code", row.getAjc())
                .setParameter("identifier", row.getAji())
                .setParameter("filename", row.getFileName())
                .setMaxResults(1).getResultList().isEmpty();
        if (recorded) throw new DuplicateAdjustmentException();
        persist(row);
    }

    /** A matching adjustment was already imported from a different file. */
    public static final class DuplicateAdjustmentException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    @SuppressWarnings("unchecked")
    public List<TeleplanS23> search_taS23(Integer s21Id, String type, String aji) {
        Query q = entityManager.createQuery("select t from TeleplanS23 t where t.s21Id=?1 and t.s23Type<>?2 and t.aji like ?3 order by t.id");
        q.setParameter(1, s21Id);
        q.setParameter(2, type);
        q.setParameter(3, aji);
        return q.getResultList();
    }
}
