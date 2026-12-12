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
import java.util.Objects;

import javax.sql.DataSource;
import jakarta.annotation.Resource;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanC12;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanResponseLog;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingHistoryDAO;
import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import org.springframework.stereotype.Repository;

@Repository
public class TeleplanC12Dao extends AbstractDaoImpl<TeleplanC12> {

    // A transferred refusal remains available by its original folio for manual review.
    // Match reports and corrections to the same owner as applyRefusal. Compare as text
    // so that a legacy non-numeric folio cannot be coerced to a different local ID.
    private static final String LOCAL_CLAIM = """
            exists (select 1 from Billingmaster b
                    where cast(b.billingmasterNo as string) = trim(leading '0' from t.officeFolioClaimNo)
                      and trim(b.payeeNo) = trim(t.payeeNo)
                      and trim(b.practitionerNo) = trim(t.practitionerNo))
            """;

    @Resource(name = "dataSource")
    private DataSource dataSource;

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
        TeleplanRemittanceLocks.acquire(entityManager, dataSource, refusal.getOfficeFolioClaimNo());
        Billingmaster claim = entityManager.find(Billingmaster.class, folio, LockModeType.PESSIMISTIC_WRITE);
        boolean eligible = claim != null && !MSPReconcile.SETTLED.equals(claim.getBillingstatus())
                && claim.getPayeeNo().strip().equals(refusal.getPayeeNo().strip())
                && claim.getPractitionerNo().strip().equals(refusal.getPractitionerNo().strip());
        List<Object[]> existing = entityManager.createQuery("""
                SELECT t, r.msgs FROM TeleplanC12 t
                 LEFT JOIN TeleplanResponseLog r ON r.transactionNo = concat('C12:', cast(t.id as string))
                    AND r.result = 'C12_RECORDED'
                 WHERE t.dataCentre = :centre AND t.dataSeq = :seq
                   AND t.payeeNo = :payee AND t.practitionerNo = :practitioner
                   AND t.officeFolioClaimNo = :folio
                """, Object[].class)
                .setParameter("centre", refusal.getDataCentre())
                .setParameter("seq", refusal.getDataSeq())
                .setParameter("payee", refusal.getPayeeNo())
                .setParameter("practitioner", refusal.getPractitionerNo())
                .setParameter("folio", refusal.getOfficeFolioClaimNo())
                .getResultList();
        boolean rejectClaim = existing.isEmpty() && eligible;
        String submission = submissionFor(refusal, folio, rejectClaim);
        // §1.12 vendor testing can return one C12 per error on the same claim sequence.
        // Keep each explanation set, but reject the original claim only once.
        List<String> codes = explanationCodes(refusal);
        for (Object[] row : existing) {
            TeleplanC12 previous = (TeleplanC12) row[0];
            if (row[1] == null) {
                // Older importers committed the detail before the rejection and history.
                // A corrected claim looks like an interrupted import without that archive.
                if (eligible && !hasArchivedRejection(folio, refusal.getDataSeq())) {
                    throw new UnconfirmedRefusalException();
                }
                recordReceipt(previous, submission);
            } else if (!"unlogged".equals(submission) && !submission.equals(row[1])) {
                // An older log may have been purged. Vendor testing can return several
                // explanations for one submission, so even a new code is ambiguous.
                throw new UnconfirmedRefusalException();
            }
            if (explanationCodes(previous).equals(codes)) {
                return;
            }
        }
        persist(refusal);
        recordReceipt(refusal, submission);
        // §3.2.5 C12 follows the payee to its current data centre, even if the local
        // folio belongs to another payee or practitioner.
        if (rejectClaim) {
            claim.setBillingstatus(MSPReconcile.REJECTED);
            entityManager.flush();
            new BillingHistoryDAO().createBillingHistoryArchive(Integer.toString(folio), refusal.getDataSeq());
        }
    }

    /**
     * P04 rolls over. Order submissions by log ID, excluding notes. The first
     * refusal for an older transmission must not reject a newer local claim.
     * A known replay can still be recognized after a later C02 was generated.
     */
    private String submissionFor(TeleplanC12 row, int folio, boolean rejectClaim) {
        String prefix = "C02" + row.getDataCentre() + row.getDataSeq() + row.getPayeeNo() + row.getPractitionerNo();
        // Get the newest C02 and the range of matching IDs in one read. A nonempty
        // range with different endpoints means several C02s match this refusal.
        // Older legacy exports saved only the C02 bytes. For absent metadata recover
        // P54 from columns 140–146 and P04 from the exact 25-byte prefix above.
        Object[] logs = (Object[]) entityManager.createNativeQuery("""
                SELECT MAX(log_no), MIN(matching_id), MAX(matching_id)
                FROM (SELECT log_no, CASE WHEN substring(claim, 1, 25) = :prefix
                                           AND (sequence_no = :seq OR coalesce(sequence_no, 0) = 0)
                                         THEN log_no END AS matching_id
                      FROM log_teleplantx
                      WHERE (billingmaster_no = :folio
                             OR (coalesce(billingmaster_no, 0) = 0 AND substring(claim, 140, 7) = :wireFolio))
                        AND substring(claim, 1, 3) = 'C02') transmissions
                """)
                .setParameter("folio", folio)
                .setParameter("wireFolio", row.getOfficeFolioClaimNo())
                .setParameter("seq", Integer.parseInt(row.getDataSeq()))
                .setParameter("prefix", prefix)
                .getSingleResult();
        Long newest = logId(logs[0]);
        Long match = logId(logs[1]);
        if (!Objects.equals(match, logId(logs[2])) || (rejectClaim && !Objects.equals(match, newest))) {
            throw new UnconfirmedRefusalException();
        }
        // With no archived C02, retain the existing legacy receipt policy.
        return match == null ? "unlogged" : "log_teleplantx:" + match;
    }

    // MariaDB can widen the CASE result relative to the underlying integer column.
    private static Long logId(Object value) {
        return value == null ? null : ((Number) value).longValue();
    }

    /** Link the detail to its transmission in the same transaction, without copying claim data. */
    private void recordReceipt(TeleplanC12 row, String submission) {
        var receipt = new TeleplanResponseLog();
        receipt.setTransactionNo("C12:" + row.getId());
        receipt.setResult("C12_RECORDED");
        receipt.setMsgs(submission);
        entityManager.persist(receipt);
    }

    private boolean hasArchivedRejection(int folio, String sequence) {
        return !entityManager.createQuery("""
                SELECT h.id FROM BillingHistory h WHERE h.billingMasterNo = :folio
                  AND h.seqNum = :seq AND h.status = :rejected
                """, Integer.class)
                .setParameter("folio", folio)
                .setParameter("seq", sequence)
                .setParameter("rejected", MSPReconcile.REJECTED)
                .setMaxResults(1).getResultList().isEmpty();
    }

    /** The available history cannot safely tie the refusal to a single rejection. */
    public static final class UnconfirmedRefusalException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    private static List<String> explanationCodes(TeleplanC12 refusal) {
        // MariaDB strips trailing spaces from CHAR(2) fields on read.
        return Arrays.stream(refusal.getExps()).map(String::stripTrailing).toList();
    }

    @SuppressWarnings("unchecked")
    public List<TeleplanC12> findCurrent() {
        Query query = createQuery("t", LOCAL_CLAIM + " and t.status <> 'E' order by t.id");
        return query.getResultList();
    }

    /** Preserve the report warning for malformed folios excluded by the ownership join. */
    public int countInvalidCurrentFolios() {
        return entityManager.createQuery("""
                select count(t) from TeleplanC12 t where t.status <> 'E'
                  and (t.officeFolioClaimNo is null or length(t.officeFolioClaimNo) = 0
                       or length(cast(function('regexp_replace', t.officeFolioClaimNo, '[0-9]', '') as string)) > 0)
                """, Long.class).getSingleResult().intValue();
    }

    /** Claim-specific history and explanations must never include another centre's folio. */
    public List<TeleplanC12> findByLocalClaimNo(String claimNo) {
        return entityManager.createQuery("select t from TeleplanC12 t where " + LOCAL_CLAIM
                        + " and t.officeFolioClaimNo = :claimNo order by t.id", TeleplanC12.class)
                .setParameter("claimNo", claimNo)
                .getResultList();
    }

    /** Raw refusal lookup, including unmatched records. */
    @SuppressWarnings("unchecked")
    public List<TeleplanC12> findByOfficeClaimNo(String claimNo) {
        Query query = createQuery("t", "t.officeFolioClaimNo = :claimNo");
        query.setParameter("claimNo", claimNo);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    public List<Object[]> findRejected() {
        String sql = "select t, ts from TeleplanC12 t, TeleplanS21 ts where t.s21Id = ts.id"
                + " and t.status <> 'E' and " + LOCAL_CLAIM + " order by t.id";
        Query query = entityManager.createQuery(sql);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    public List<TeleplanC12> select_c12_record(String status, String claimNo) {
        if (status == null || status.length() != 1) {
            throw new IllegalArgumentException("Teleplan status must be exactly one character");
        }
        Query query = createQuery("t", LOCAL_CLAIM + " and t.status = :status and "
                + "trim(leading '0' from t.officeFolioClaimNo) = trim(leading '0' from :claimNo)");
        query.setParameter("claimNo", claimNo);
        // The mapped status is Character; Hibernate 7 rejects a String binding.
        query.setParameter("status", status.charAt(0));
        return query.getResultList();
    }

}
