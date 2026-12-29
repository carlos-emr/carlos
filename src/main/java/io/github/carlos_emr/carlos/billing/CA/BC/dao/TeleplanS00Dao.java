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

import java.util.ArrayList;
import java.util.List;

import javax.sql.DataSource;
import jakarta.annotation.Resource;
import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS00;
import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import org.springframework.stereotype.Repository;

@Repository
public class TeleplanS00Dao extends AbstractDaoImpl<TeleplanS00> {

    // §3.2.5. A moved payee's S00 folio belongs to another data centre. Keep it for
    // manual review, but never match it to a local claim. Older local rows may lack a type.
    private static final String LOCAL_FOLIO = "(t.s00Type IS NULL OR t.s00Type <> 'S00')";

    @Resource(name = "dataSource")
    private DataSource dataSource;

    public TeleplanS00Dao() {
        super(TeleplanS00.class);
    }

    /**
     * A renamed S21 starts a new summary, but cannot authorize a second posting.
     * Serialize on the office folio before checking the original detail, including
     * details stored before this check existed. A different amount or explanation
     * for the same record requires reconciliation, not a second automatic credit.
     */
    public void importDetail(TeleplanS00 row) {
        TeleplanRemittanceLocks.acquire(entityManager, dataSource, row.getOfficeNo());
        boolean recorded = !entityManager.createQuery("""
                select t.id from TeleplanS00 t
                 where t.officeNo = :folio and t.s00Type = :type
                   and t.dataCentre = :centre and t.dataSeq = :seq
                   and t.payment = :payment and t.mspCtlNo = :control
                   and t.payeeNo = :payee and t.practitionerNo = :practitioner
                """, Integer.class)
                .setParameter("folio", row.getOfficeNo())
                .setParameter("type", row.getS00Type())
                .setParameter("centre", row.getDataCentre())
                .setParameter("seq", row.getDataSeq())
                .setParameter("payment", row.getPayment())
                .setParameter("control", row.getMspCtlNo())
                .setParameter("payee", row.getPayeeNo())
                .setParameter("practitioner", row.getPractitionerNo())
                .setMaxResults(1).getResultList().isEmpty();
        if (recorded) throw new DuplicateDetailException();
        persist(row);
    }

    /** A payment detail with these identifiers is already recorded. */
    public static final class DuplicateDetailException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    @SuppressWarnings("unchecked")
    public List<TeleplanS00> findAll() {
        Query query = createQuery("x", null);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    public List<TeleplanS00> findByBillingNo(String mspCtlNo) {
        Query q = createQuery("t", LOCAL_FOLIO + " AND t.mspCtlNo = :no");
        q.setParameter("no", mspCtlNo);
        return q.getResultList();
    }

    public List<TeleplanS00> findByOfficeNumber(String officeNumber) {
        List<String> numbers = new ArrayList<String>();
        numbers.add(officeNumber);
        return findByOfficeNumbers(numbers);
    }

    @SuppressWarnings("unchecked")
    public List<TeleplanS00> findByOfficeNumbers(List<String> officeNumbers) {
        if (officeNumbers.isEmpty()) {
            return new ArrayList<TeleplanS00>();
        }

        Query q = createQuery("t", LOCAL_FOLIO + " AND t.officeNo IN (:no)");
        q.setParameter("no", officeNumbers);
        return q.getResultList();
    }

    @SuppressWarnings("unchecked")
    public List<TeleplanS00> findBgs() {
        Query q = createQuery("t", LOCAL_FOLIO + " AND (t.exp1 = :s OR t.exp2 = :s OR t.exp3 = :s OR t.exp4 = :s OR t.exp5 = :s OR t.exp6 = :s OR t.exp7 = :s)");
        q.setParameter("s", "BG");
        return q.getResultList();
    }

    @SuppressWarnings("unchecked")
    public List<Object[]> search_taprovider(Integer s21Id) {
        Query q = entityManager.createQuery("select r.practitionerNo, p.lastName,p.firstName from TeleplanS00 r, Provider p where p.ohipNo=r.practitionerNo and r.s21Id=?1 group by r.practitionerNo");
        q.setParameter(1, s21Id);
        return q.getResultList();
    }

    /** The remittance's lines of every other type than this one; {@link #search_taS01} lists that type. */
    @SuppressWarnings("unchecked")
    public List<TeleplanS00> search_taS00(Integer s21Id, String type, String practitionerNo) {
        Query q = entityManager.createQuery("select t from TeleplanS00 t where t.s21Id=?1 and t.s00Type<>?2 and t.practitionerNo like ?3 order by t.id");
        q.setParameter(1, s21Id);
        q.setParameter(2, type);
        q.setParameter(3, practitionerNo);
        return q.getResultList();
    }

    /** The remittance's lines of this type only. */
    @SuppressWarnings("unchecked")
    public List<TeleplanS00> search_taS01(Integer s21Id, String type, String practitionerNo) {
        Query q = entityManager.createQuery("select t from TeleplanS00 t where t.s21Id=?1 and t.s00Type=?2 and t.practitionerNo like ?3 order by t.id");
        q.setParameter(1, s21Id);
        q.setParameter(2, type);
        q.setParameter(3, practitionerNo);
        return q.getResultList();
    }
}
