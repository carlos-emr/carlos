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

import java.util.Arrays;
import java.util.List;

import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanC12;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingHistoryDAO;
import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import org.springframework.stereotype.Repository;

@Repository
public class TeleplanC12Dao extends AbstractDaoImpl<TeleplanC12> {

    public TeleplanC12Dao() {
        super(TeleplanC12.class);
    }

    /**
     * A header is not a receipt for a C12. Serialize on the claim, then commit the refusal,
     * rejection and history together. A replay must not reject a subsequently corrected claim.
     * Orphan and settled refusals remain available for manual review.
     */
    @Transactional
    public void applyRefusal(TeleplanC12 refusal) {
        int folio = Integer.parseInt(refusal.getOfficeFolioClaimNo());
        Billingmaster claim = entityManager.find(Billingmaster.class, folio, LockModeType.PESSIMISTIC_WRITE);
        List<TeleplanC12> existing = entityManager.createQuery("""
                SELECT t FROM TeleplanC12 t
                 WHERE t.fileName = :file AND t.dataCentre = :centre AND t.dataSeq = :seq
                   AND t.payeeNo = :payee AND t.practitionerNo = :practitioner
                   AND t.officeFolioClaimNo = :folio
                """, TeleplanC12.class)
                .setParameter("file", refusal.getFileName())
                .setParameter("centre", refusal.getDataCentre())
                .setParameter("seq", refusal.getDataSeq())
                .setParameter("payee", refusal.getPayeeNo())
                .setParameter("practitioner", refusal.getPractitionerNo())
                .setParameter("folio", refusal.getOfficeFolioClaimNo())
                .getResultList();
        // §1.12 vendor testing can return one C12 per error on the same claim sequence.
        // Keep each explanation set, but reject the original claim only once.
        List<String> codes = explanationCodes(refusal);
        if (existing.stream().anyMatch(row -> explanationCodes(row).equals(codes))) {
            return;
        }
        persist(refusal);
        // §3.2.5 C12 follows the payee to its current data centre. The local folio can
        // belong to a different payee or practitioner, so check both original identifiers.
        if (existing.isEmpty() && claim != null && !MSPReconcile.SETTLED.equals(claim.getBillingstatus())
                && claim.getPayeeNo().strip().equals(refusal.getPayeeNo().strip())
                && claim.getPractitionerNo().strip().equals(refusal.getPractitionerNo().strip())) {
            claim.setBillingstatus(MSPReconcile.REJECTED);
            entityManager.flush();
            new BillingHistoryDAO().createBillingHistoryArchive(Integer.toString(folio));
        }
    }

    private static List<String> explanationCodes(TeleplanC12 refusal) {
        // MariaDB strips trailing spaces from CHAR(2) fields on read.
        return Arrays.stream(refusal.getExps()).map(String::stripTrailing).toList();
    }

    @SuppressWarnings("unchecked")
    public List<TeleplanC12> findCurrent() {
        Query query = createQuery("t", "t.status <> 'E'");
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    public List<TeleplanC12> findByOfficeClaimNo(String claimNo) {
        Query query = createQuery("t", "t.officeFolioClaimNo = :claimNo");
        query.setParameter("claimNo", claimNo);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    public List<Object[]> findRejected() {
        String sql = "SELECT tc, ts FROM TeleplanC12 tc, TeleplanS21 ts WHERE tc.s21Id = ts.id AND tc.status != 'E'";
        Query query = entityManager.createQuery(sql);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    public List<TeleplanC12> select_c12_record(String status, String claimNo) {
        if (status == null || status.length() != 1) {
            throw new IllegalArgumentException("Teleplan status must be exactly one character");
        }
        Query query = createQuery("t", "t.status = :status and t.officeFolioClaimNo = :claimNo");
        query.setParameter("claimNo", claimNo);
        // The mapped status is Character; Hibernate 7 rejects a String binding.
        query.setParameter("status", status.charAt(0));
        return query.getResultList();
    }

}
