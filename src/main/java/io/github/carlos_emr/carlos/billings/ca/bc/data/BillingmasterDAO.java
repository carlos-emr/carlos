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

package io.github.carlos_emr.carlos.billings.ca.bc.data;

import io.github.carlos_emr.carlos.billings.ca.service.LegacyBillingCorrectionVersion;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.phone.PhoneColumn;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import io.github.carlos_emr.carlos.util.UtilMisc;
import java.util.ArrayList;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BcBillingConstants;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillingRows.*;
import java.util.Date;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.NativeSql;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * @author jay
 */
@Repository
@SuppressWarnings("unchecked")
@Transactional(propagation = Propagation.REQUIRES_NEW)
public class BillingmasterDAO {
    private static final LocalDate MAX_MYSQL_DATE = LocalDate.of(9999, 12, 31);

    public record PatientPhones(String phone, String phone2) {
        public PatientPhones {
            phone = PhoneColumn.shown(phone);
            phone2 = PhoneColumn.shown(phone2);
        }
    }

    /** Only the two report fields are hydrated; database errors propagate to the report owner. */
    @Transactional(propagation = Propagation.REQUIRED, readOnly = true)
    public java.util.Map<String, PatientPhones> findReportPhones(java.util.Collection<String> ids) {
        java.util.Map<String, PatientPhones> phones = new java.util.HashMap<>();
        java.util.Set<Integer> validIds = new java.util.LinkedHashSet<>();
        for (String id : ids) {
            if (id == null || !id.matches("[0-9]+")) continue;
            try { validIds.add(Integer.valueOf(id)); }
            catch (NumberFormatException invalid) { /* A legacy orphan has no demographic phone. */ }
        }
        java.util.List<Integer> unique = new java.util.ArrayList<>(validIds);
        for (int offset = 0; offset < unique.size(); offset += 500) {
            java.util.List<Object[]> rows = entityManager.createQuery(
                    "SELECT d.demographicNo, d.phone, d.phone2 FROM Demographic d WHERE d.demographicNo IN :ids", Object[].class)
                    .setParameter("ids", unique.subList(offset, Math.min(offset + 500, unique.size()))).getResultList();
            for (Object[] row : rows) phones.put(String.valueOf(row[0]), new PatientPhones((String) row[1], (String) row[2]));
        }
        return phones;
    }

    public record BillStateRow(String practitionerNo, String billingType, String status, String amount, String paymentMethod) { }

    @Transactional(propagation = Propagation.REQUIRED, readOnly = true)
    public BillStateRow findCurrentBillState(String billMasterNo) {
        List<Object[]> rows = entityManager.createNativeQuery("SELECT b.provider_no,b.billingtype,bm.billingstatus,bm.bill_amount,bm.paymentMethod"
                        + " FROM billing b,billingmaster bm WHERE b.billing_no=bm.billing_no AND bm.billingmaster_no=?1", Object[].class)
                .setParameter(1, billMasterNo).setMaxResults(1).getResultList();
        if (rows.isEmpty()) return null;
        Object[] row = rows.get(0);
        String[] text = new String[row.length];
        for (int i = 0; i < row.length; i++) {
            String value = io.github.carlos_emr.carlos.util.NativeQueryValues.asString(row[i]);
            text[i] = i == 3 ? java.util.Objects.toString(value, "")
                    : org.apache.commons.lang3.StringUtils.trimToEmpty(value);
        }
        return new BillStateRow(text[0], text[1], text[2], text[3], text[4]);
    }

    @Transactional(propagation = Propagation.REQUIRED, readOnly = true)
    public String findBillStatus(String billMasterNo) {
        List<?> rows = entityManager.createNativeQuery("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?1")
                .setParameter(1, billMasterNo).setMaxResults(1).getResultList();
        return rows.isEmpty() ? null : org.apache.commons.lang3.StringUtils.trimToEmpty(
                io.github.carlos_emr.carlos.util.NativeQueryValues.asString(rows.get(0)));
    }
    private static Logger log = MiscUtils.getLogger();
    private static final String BILLING_TYPE_COLUMN = "b.billingtype";
    private static final String DEMOGRAPHIC_NO_PARAMETER = "demographicNo";

    /**
     * Signals the legacy payment-provider validation failure separately from report-read failures.
     * Carries no provider or patient values, so callers can preserve the legacy error safely.
     *
     * @since 2026-11-03
     */
    public static final class MissingBcPaymentProviderException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        /** Creates the existing, value-free provider validation error. */
        public MissingBcPaymentProviderException() {
            super("Provider must have ohip no!");
        }
    }

    @PersistenceContext(unitName = "entityManagerFactory")
    protected EntityManager entityManager = null;

    /**
     * Creates a new instance of BillingmasterDAO
     */
    public BillingmasterDAO() {
    }

    /**
     * Typed values from one of the diagnosis picker's selected bills.
     * All components preserve nullable legacy column values and original whitespace.
     *
     * @param firstCode String first diagnosis code, or null
     * @param secondCode String second diagnosis code, or null
     * @param thirdCode String third diagnosis code, or null
     * @param serviceDate String unparsed legacy service date, or null
     */
    public record DiagnosisRow(String firstCode, String secondCode, String thirdCode, String serviceDate) { }

    /**
     * The limit applies to bills before their diagnosis codes are expanded or deduplicated.
     * Keep the native comparison and string binding used by the legacy query, including
     * MariaDB's handling of demographic numbers. The service owns the transaction;
     * inheriting this DAO's REQUIRES_NEW would hide the caller's uncommitted bills.
     *
     * @param demographicNo String patient identifier bound using legacy database comparison semantics
     * @return {@code List<DiagnosisRow>} of up to ten non-deleted bills in descending service-date order
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<DiagnosisRow> findRecentDiagnosisRows(String demographicNo) {
        List<Object[]> rows = entityManager.createNativeQuery(
                "SELECT dx_code1, dx_code2, dx_code3, service_date FROM billingmaster "
                        + "WHERE demographic_no = :demographicNo AND billingstatus != 'D' "
                        + "ORDER BY service_date DESC LIMIT 10", Object[].class)
                .setParameter(DEMOGRAPHIC_NO_PARAMETER, demographicNo).getResultList();
        return rows.stream().map(row -> new DiagnosisRow((String) row[0], (String) row[1],
                (String) row[2], (String) row[3])).toList();
    }

    public List<Billingmaster> getBillingMasterWithStatus(String billingmasterNo, String status) {
        log.debug("WHAT IS NULL ? " + billingmasterNo + "  status " + status + "   " + entityManager);
        Query query = entityManager.createQuery("select b from Billingmaster b where b.billingNo = (:billingNo) and b.billingstatus = (:status)");
        query.setParameter("billingNo", Integer.parseInt(billingmasterNo));
        query.setParameter("status", status);
        List<Billingmaster> list = query.getResultList();
        return list;
    }

    /** Only generation holds these locks. The regular DAO reads start independent transactions. */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<Billing> lockTeleplanInvoices(String practitioner, int recordLimit) {
        // VS1 takes one record. Fetch at most one additional eligible invoice to detect overflow.
        return entityManager.createQuery("select b from Billing b where b.providerOhipNo = :practitioner "
                        + "and b.status in ('O','W') and b.billingtype in ('MSP','ICBC','WCB') "
                        + "and exists (select m.billingmasterNo from Billingmaster m where m.billingNo = b.id "
                        + "and m.billingstatus in ('O','W')) order by b.id", Billing.class)
                .setParameter("practitioner", practitioner).setMaxResults(recordLimit)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultList();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public List<Billingmaster> lockTeleplanClaims(int invoice, int recordLimit) {
        List<Billingmaster> lines = entityManager.createQuery("select b from Billingmaster b where b.billingNo = :invoice "
                        + "and b.billingstatus in ('O','W') order by b.billingmasterNo", Billingmaster.class)
                .setParameter("invoice", invoice).setMaxResults(recordLimit)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultList();
        // The writer sets the transmission data centre on its copy. Detaching keeps this out
        // of the database without releasing the transaction's row locks.
        lines.forEach(entityManager::detach);
        return lines;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public WCB lockTeleplanForm(int invoice, Integer formId) {
        if (formId != null && formId != 0) {
            return entityManager.find(WCB.class, formId, LockModeType.PESSIMISTIC_WRITE);
        }
        return singleOpenWcbForm(invoice, LockModeType.PESSIMISTIC_WRITE);
    }

    /**
     * Loads every Teleplan line of one invoice, whatever its status, in line order, and holds a
     * write lock on each until the caller's transaction commits. An unbill decides from these
     * stored statuses and writes the lines under the same lock, so a Teleplan submission or a
     * remittance cannot move a line on between the check and the write.
     *
     * @param invoice the invoice number ({@code billing_no})
     * @return the locked lines, managed by the caller's transaction; empty when there are none
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<Billingmaster> lockClaimLines(int invoice) {
        return entityManager.createQuery("select b from Billingmaster b where b.billingNo = :invoice "
                        + "order by b.billingmasterNo", Billingmaster.class)
                .setParameter("invoice", invoice)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultList();
    }

    public List<Billingmaster> getBillingMasterByBillingNo(String billingNo) {
        return loadBillingmastersByBillingNo(Integer.parseInt(billingNo));
    }

    public List<Billingmaster> getBillingmasterByBillingNo(int billingNo) {
        return loadBillingmastersByBillingNo(billingNo);
    }

    // Overloads share query code, while each public entry retains its own Spring boundary.
    private List<Billingmaster> loadBillingmastersByBillingNo(int billingNo) {
        Query query = entityManager.createQuery("select b from Billingmaster b where b.billingNo = (:billingNo)");
        query.setParameter("billingNo", billingNo);
        List<Billingmaster> list = query.getResultList();
        return list;
    }

    public List<Billing> getPrivateBillings(String demographicNo) {
        Query query = entityManager.createQuery("select b from Billing b where b.billingtype = 'Pri' and b.demographicNo = (:demographicNo)");
        query.setParameter(DEMOGRAPHIC_NO_PARAMETER, Integer.parseInt(demographicNo));
        return query.getResultList();
    }

    /**
     * Same as {@link #getBillingmaster(int)}
     */
    public Billingmaster getBillingmaster(String billingmasterNo) {
        return loadBillingmaster(Integer.parseInt(billingmasterNo));
    }

    /**
     * Read only the parent key. Loading the entity here would cache its pre-lock state.
     * A save asks inside its own transaction and has to see what that transaction wrote.
     * Opening a bill only reads and asks without a transaction, so the method then starts one.
     */
    @Transactional(propagation = Propagation.REQUIRED, readOnly = true)
    public Integer invoiceNumberForClaim(int claimNumber) {
        return entityManager.createQuery("select b.billingNo from Billingmaster b where b.billingmasterNo = :id", Integer.class)
                .setParameter("id", claimNumber).getSingleResultOrNull();
    }

    /** Lock the local payment target until the remittance import or WCB correction commits. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Billingmaster lockForRemittance(int billingmasterNo) {
        return entityManager.find(Billingmaster.class, billingmasterNo, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
    }

    public Billingmaster getBillingmaster(int billingmasterNo) {
        return loadBillingmaster(billingmasterNo);
    }

    private Billingmaster loadBillingmaster(int billingmasterNo) {
        Query query = entityManager.createQuery("select b from Billingmaster b where b.billingmasterNo = (:billingmasterNo)");
        query.setParameter("billingmasterNo", billingmasterNo);
        List<Billingmaster> list = query.getResultList();
        if (list.size() > 0) {
            return list.get(0);
        }
        MiscUtils.getLogger().info("Unable to retrieve a billingmaster record with billingmasterNo = " + billingmasterNo);
        return null;
    }

    /**
     * Stores a new claim line within the caller's transaction (issue #7115). The BC Save Bill writes
     * a bill's headers, claim lines, archive rows and notes as one unit; an independent commit here
     * would leave the earlier lines stored when a later one fails, and the retry would bill them again.
     *
     * @param bm the new claim line
     * @throws org.springframework.transaction.IllegalTransactionStateException if called through Spring without an active transaction
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void save(Billingmaster bm) {
        entityManager.persist(bm);
    }

    /**
     * Insert a validated report in the same transaction as the native release and command receipt.
     * No date is inferred here. The existing save method has a legacy default for a missing injury date.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int appendReport(WCB report) {
        if (report.getId() != 0 || report.getW_doi() == null || report.getW_servicedate() == null) {
            throw new IllegalArgumentException("A new WCB report requires injury and service dates");
        }
        entityManager.persist(report);
        return report.getId();
    }

    /** Join the original form table lock transaction so the claim observes the report insert and its rollback. */
    @Transactional(propagation = Propagation.REQUIRED)
    public void save(WCB wcb, FormSubmissionGuard.Claim claim) {
        claim.storageStarted();
        persistWcb(wcb);
    }

    public void save(WCB wcb) {
        persistWcb(wcb);
    }

    // Each public entry point selects its transaction. The insert must not start a second one.
    private void persistWcb(WCB wcb) {
        if (wcb.getId() == 0 && wcb.getW_doi() == null) {
            wcb.setW_doi(new Date()); //Fixes SF ID : 2962864
        }
        entityManager.persist(wcb);
    }

    /**
     * Stores a new invoice header within the caller's transaction, for the reason given on
     * {@link #save(Billingmaster)}.
     *
     * @param billing the new invoice header
     * @throws org.springframework.transaction.IllegalTransactionStateException if called through Spring without an active transaction
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void save(Billing billing) {
        entityManager.persist(billing);
    }

    public void update(Billingmaster bm) {
        entityManager.merge(bm);
    }

    public void update(Billing billing) {
        entityManager.merge(billing);
    }

    public Billing getBilling(int billingNo) {
        return entityManager.find(Billing.class, billingNo);
    }

    public List<WCB> getWCBForms(int demographic) {
        return loadWcbForms(demographic);
    }

    private List<WCB> loadWcbForms(int demographic) {
        Query query = entityManager.createQuery("select wcb from WCB wcb where wcb.demographic_no = (:demographicNo) order by wcb.id desc");
        query.setParameter(DEMOGRAPHIC_NO_PARAMETER, demographic);
        List<WCB> list = query.getResultList();
        return list;
    }

    public List<WCB> getWCBForms(String demographic) {
        return loadWcbForms(Integer.parseInt(demographic));
    }

    /** Before wcb_id was recorded on the claim, forms were linked from the invoice. */
    public WCB findSingleOpenWcbForm(int invoice) {
        return singleOpenWcbForm(invoice, LockModeType.NONE);
    }

    private WCB singleOpenWcbForm(int invoice, LockModeType lockMode) {
        List<WCB> forms = entityManager.createQuery(
                "select w from WCB w where w.billing_no = :invoice and w.status in ('O','W')", WCB.class)
                .setParameter("invoice", invoice).setLockMode(lockMode).setMaxResults(2).getResultList();
        return forms.size() == 1 ? forms.getFirst() : null;
    }

    public WCB getWCBForm(String formID) {
        if (formID == null) {
            return null;
        }
        MiscUtils.getLogger().debug("\nFORM ID " + formID);
        return entityManager.find(WCB.class, Integer.parseInt(formID));
    }

    public Billingmaster getBillingMasterByBillingMasterNo(String billingNo) {
        return loadBillingmaster(Integer.parseInt(billingNo));
    }

    public int markListAsBilled(List<String> list) { //TODO: Should be set form CONST var
        if (list.size() == 0) {
            return 0;
        }
        Query query = entityManager.createQuery("UPDATE Billingmaster b set b.billingstatus = 'B' where b.billingmasterNo in (:billingNumbers)");
        query.setParameter("billingNumbers", ConversionUtils.toIntList(list));
        return query.executeUpdate();
    }

    /**
     * Sets the specified billing unit for the billing master with the specified number.
     *
     * @param billingUnit Billing unit to be set on the billing master
     * @param billingNo   Number of the billing master to be updated
     * @return Returns the total number of rows affected by the operation
     */
    public int updateBillingUnitForBillingNumber(String billingUnit, Integer billingNo) {
        return updateInvoiceUnits(billingUnit, billingNo);
    }

    /** A WCB correction must roll back unit changes if the form or its history cannot be saved. */
    @Transactional(propagation = Propagation.MANDATORY)
    public int updateWcbCorrectionUnits(String billingUnit, int billingNo) {
        return updateInvoiceUnits(billingUnit, billingNo);
    }

    private int updateInvoiceUnits(String billingUnit, Integer billingNo) {
        Query query = entityManager.createQuery("UPDATE " + Billingmaster.class.getSimpleName() + " b SET b.billingUnit = :billingUnit WHERE b.billingNo = :billingNo");
        query.setParameter("billingUnit", billingUnit);
        query.setParameter("billingNo", billingNo);
        return query.executeUpdate();
    }


    public WCB getWcbByBillingNo(Integer billing_no) {
        return loadWcbByBillingNo(billing_no);
    }

    private WCB loadWcbByBillingNo(Integer billingNo) {
        List<WCB> forms = entityManager.createQuery("FROM WCB w WHERE w.billing_no = :billingNo", WCB.class)
                .setParameter("billingNo", billingNo).setMaxResults(1).getResultList();
        return forms.isEmpty() ? null : forms.getFirst();
    }


    public List<Object[]> findByStatus(String status) {
        Query query = entityManager.createQuery("SELECT b, bm FROM Billing b, Billingmaster bm " +
                "WHERE b.id = bm.billingNo " +
                "AND bm.billingstatus = :st");
        query.setParameter("st", status);
        return query.getResultList();
    }


    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @NativeSql({"billingmaster", "billing"})
    public List<Object[]> getBillingMasterByVariousFields(String statusType, String providerNo, String startDate, String endDate) {
        StringBuilder sb = new StringBuilder(" select "
                + "b.billing_no, "
                + "b.demographic_no, "
                + "b.demographic_name, "
                + "b.update_date, "
                + "b.status, "
                + "b.apptProvider_no, "
                + "b.appointment_no, "
                + "b.billing_date, "
                + "b.billing_time, "
                + "bm.billingstatus, "
                + "bm.bill_amount, "
                + "bm.billing_code, "
                + "bm.dx_code1, "
                + "bm.dx_code2, "
                + "bm.dx_code3,"
                + "b.provider_no, "
                + "b.visitdate, "
                + "b.visittype,"
                + "bm.billingmaster_no "
                + "from billing b, "
                + " billingmaster bm where b.billing_no= bm.billing_no");

        boolean hasStatusType = statusType != null && !statusType.trim().isEmpty();
        boolean hasProviderNo = providerNo != null && !providerNo.trim().equalsIgnoreCase("all");

        if (hasStatusType) {
            sb.append(" and bm.billingstatus = :statusType");
        }

        if (hasProviderNo) {
            sb.append(" and b.provider_no = :providerNo");
        }

        List<String> serviceDates = new ArrayList<>();
        sb.append(BcBillingDates.serviceDateCondition("bm.service_date", "b.billing_date", startDate, endDate, false, value -> {
            serviceDates.add(value);
            return ":serviceDate" + serviceDates.size();
        }));

        // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string -- fixed clauses only; every value is bound below.
        Query query = entityManager.createNativeQuery(sb.toString());

        if (hasStatusType) {
            query.setParameter("statusType", statusType.trim());
        }

        if (hasProviderNo) {
            query.setParameter("providerNo", providerNo.trim());
        }

        for (int i = 0; i < serviceDates.size(); i++) {
            query.setParameter("serviceDate" + (i + 1), serviceDates.get(i));
        }

        return query.getResultList();
    }

    // Use the same form on display and save. The explicit link can predate the invoice
    // backlink. Legacy invoices can also have a closed report alongside the open one.
    // Keep a single closed report correctable, but never pick between multiple candidates.
    private static final String CORRECTION_FORM = """
             b.billingmaster_no=? AND w.demographic_no=b.demographic_no
               AND (w.billing_no=b.billing_no OR w.billing_no=0)
               AND w.id=COALESCE(NULLIF(b.wcb_id,0), (
                    SELECT CASE WHEN COUNT(*)=1 THEN MIN(f.id)
                                WHEN COUNT(CASE WHEN f.status IN ('O','W') THEN 1 END)=1
                                  THEN MIN(CASE WHEN f.status IN ('O','W') THEN f.id END) END
                      FROM wcb f WHERE f.billing_no=b.billing_no))
            """;

    /** Resolve and lock the target on the correction transaction's connection. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Integer lockWcbCorrectionFormId(int masterNo) {
        List<Number> ids = entityManager.createNativeQuery(
                        "SELECT w.id FROM billingmaster b, wcb w WHERE " + CORRECTION_FORM + " FOR UPDATE")
                .setParameter(1, masterNo).getResultList();
        return ids.isEmpty() ? null : ids.getFirst().intValue();
    }

    // Share the native projection so the version sees the same SQL nulls, dates and numeric
    // codes on both reads. Widen TINYINT(1) duration so the driver preserves codes 1, 2 and 9.
    private static final String CORRECTION_SOURCE =
            " FROM billingmaster b LEFT JOIN billing i ON i.billing_no=b.billing_no ";
    private static final String CORRECTION_KEYS = "b.demographic_no, b.billingmaster_no";
    private static final String CORRECTION_LINE = """
            b.practitioner_no, b.billing_code, b.bill_amount, b.billing_unit, b.service_date, b.billing_no
            """;
    // Each save appends history under the claim lock. Its generated ID distinguishes two
    // adjustment-only saves even if formEdited has the same second and the balance stays open.
    private static final String CORRECTION_REPORT = """
            w.w_servicelocation, w.w_icd9 AS w_icd9_1, w.w_reporttype, w.w_mname, w.w_gender, w.w_doi,
            w.w_area, w.w_phone, w.w_empname, w.w_emparea, w.w_empphone, w.w_wcbno, w.w_opaddress,
            w.w_opcity, w.w_rphysician, w.w_duration + 0 AS w_duration, w.w_ftreatment, w.w_problem,
            w.w_servicedate, w.w_diagnosis, w.w_icd9 AS w_icd9_2, w.w_bp, w.w_side, w.w_noi, w.w_work,
            w.w_workdate, w.w_clinicinfo, w.w_capability, w.w_capreason, w.w_estimate, w.w_rehab,
            w.w_rehabtype, w.w_estimatedate, w.w_tofollow, w.w_wcbadvisor, w.w_feeitem, w.w_extrafeeitem,
            b.billingstatus, w.formNeeded, w.provider_no, w.w_payeeno, w.w_pracno, w.id AS correction_form_id,
            b.dx_code1, b.service_location, b.payee_no, w.status, w.bill_amount AS report_amount,
            w.w_fname, w.w_lname, CAST(w.w_dob AS CHAR(10)) AS report_dob, w.w_address, w.w_city, w.w_postal, w.w_phn,
            CAST(w.formEdited AS CHAR(30)) AS report_edited, i.status AS invoice_status,
            i.provider_no AS invoice_provider, i.provider_ohip_no AS invoice_practitioner,
            (SELECT MAX(h.id) FROM billing_history h WHERE h.billingmaster_no=b.billingmaster_no) AS last_history_id
            """;

    /** Includes the backing claim codes and report state overwritten when the displayed values are saved. */
    public record WcbCorrection(int formId, String version) {
        // correction_form_id is column 61 of the display row, minus ten chart values and one sequence.
        private static final int FORM_ID = 61 - 10 - 1;

        /** Exclude chart details (2–11) and remittance sequence (18), which the correction does not save. */
        public static WcbCorrection fromDisplay(Object[] row) {
            List<Object> display = Arrays.asList(row);
            List<Object> fields = new ArrayList<>(display.subList(0, 2));
            fields.addAll(display.subList(12, 18));
            fields.addAll(display.subList(19, display.size()));
            return fromFields(fields);
        }

        private static WcbCorrection fromFields(List<Object> fields) {
            return new WcbCorrection(((Number) fields.get(FORM_ID)).intValue(),
                    LegacyBillingCorrectionVersion.bcWcbCorrection(fields));
        }
    }

    /** Lock the linked report in the same transaction that already holds the invoice and claim locks. */
    @Transactional(propagation = Propagation.MANDATORY)
    public WcbCorrection lockWcbCorrection(int masterNo) {
        List<Object[]> rows = entityManager.createNativeQuery("SELECT " + CORRECTION_KEYS + ", "
                        + CORRECTION_LINE + ", " + CORRECTION_REPORT
                        + CORRECTION_SOURCE + ", wcb w WHERE " + CORRECTION_FORM + " FOR UPDATE")
                .setParameter(1, masterNo).getResultList();
        return rows.isEmpty() ? null : WcbCorrection.fromFields(Arrays.asList(rows.getFirst()));
    }

    public List<Object[]> select_user_bill_report_wcb(Integer billingMasterNo) {
        Query q = entityManager.createNativeQuery("SELECT " + CORRECTION_KEYS +
                ", d.first_name, d.last_name, d.address, d.city, d.province, d.postal," +
                " d.hin, d.month_of_birth, d.date_of_birth, d.year_of_birth, " + CORRECTION_LINE +
                ", t.t_dataseq, " + CORRECTION_REPORT + CORRECTION_SOURCE +
                " LEFT JOIN teleplanC12 t ON TRIM(LEADING '0' FROM t.t_officefolioclaimno)=CONCAT('', b.billingmaster_no)" +
                " AND TRIM(t.t_payeeno)=TRIM(b.payee_no) AND TRIM(t.t_practitioner_no)=TRIM(b.practitioner_no), demographic d, wcb w " +
                "WHERE b.demographic_no=d.demographic_no AND " + CORRECTION_FORM);

        q.setParameter(1, billingMasterNo);

        @SuppressWarnings("unchecked")
        List<Object[]> results = q.getResultList();

        return results;
    }

    public List<Billing> search_teleplanbill(Integer billingmasterNo) {
        Query q = entityManager.createQuery("select b from Billing b, Billingmaster bm where b.id= bm.billingNo and bm.billingmasterNo=?1");
        q.setParameter(1, billingmasterNo);

        @SuppressWarnings("unchecked")
        List<Billing> results = q.getResultList();

        return results;
    }

    public List<Billingmaster> findByDemoNoCodeAndStatuses(Integer demoNo, String billingCode, List<String> statuses) {
        Query query = entityManager.createQuery("FROM Billingmaster bm " +
                "WHERE bm.demographicNo = :demoNo " +
                "AND bm.billingCode = :billingCode " +
                "AND bm.billingstatus NOT IN (:statuses)");
        query.setParameter("demoNo", demoNo);
        query.setParameter("billingCode", billingCode);
        query.setParameter("statuses", statuses);
        return query.getResultList();
    }

    /** Raw service date and the same patient's invoice date for a CDM reminder. */
    public record ReminderDates(String serviceDate, String invoiceDate) {}

    /**
     * Read dates as text. Legacy partial-zero dates can fail during JDBC date conversion, even
     * in unrelated columns of either entity. Keep lines without a corresponding invoice.
     */
    @Transactional(propagation = Propagation.REQUIRED, readOnly = true)
    public List<ReminderDates> findReminderDates(int demographicNo, String code) {
        List<Object[]> rows = entityManager.createNativeQuery("""
                select bm.service_date, cast(b.billing_date as char(10))
                from billingmaster bm
                left join billing b on b.billing_no = bm.billing_no and b.demographic_no = bm.demographic_no
                where bm.demographic_no = ?1 and bm.billing_code = ?2
                and bm.billingstatus not in ('D', 'R', 'F')
                """).setParameter(1, demographicNo).setParameter(2, code).getResultList();
        return rows.stream().map(row -> new ReminderDates(
                io.github.carlos_emr.carlos.util.NativeQueryValues.asString(row[0]),
                io.github.carlos_emr.carlos.util.NativeQueryValues.asString(row[1]))).toList();
    }

    public List<Billingmaster> findByDemoNoCodeStatusesAndYear(Integer demoNo, Date date, String billingCode) {
        // serviceDate is stored as String in yyyyMMdd format; prefix LIKE is sargable on service_date
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.setTime(date);
        String yearPrefix = cal.get(java.util.Calendar.YEAR) + "%";

        Query query = entityManager.createQuery(
                "FROM Billingmaster bm WHERE bm.demographicNo = :demoNo AND bm.billingCode = :billingCode AND bm.serviceDate LIKE :yearPrefix AND bm.billingstatus != 'D'");
        query.setParameter("demoNo", demoNo);
        query.setParameter("yearPrefix", yearPrefix);
        query.setParameter("billingCode", billingCode);
        return query.getResultList();
    }

    public List<Object[]> getRecentReferralDoctors(Integer demographicNo) {
        Query query = entityManager.createQuery("SELECT b.referralNo1, b.referralNo2 FROM Billingmaster b WHERE b.demographicNo = ?1 AND (b.referralNo1!='' OR b.referralNo2!='') ORDER BY b.billingmasterNo DESC");
        query.setParameter(1, demographicNo);
        return query.setMaxResults(3).getResultList();
    }

    public List<Billingmaster> findBillingsByChronicCodes(Integer demographic_no, String chroniccodes) {
        String sql = "select bm from Billingmaster bm where bm.demographicNo = :demographic and bm.billingCode in (:chroniccodes)";
        Query query = entityManager.createQuery(sql);

        List<String> codeList = Arrays.asList(chroniccodes.split(","));

        query.setParameter("chroniccodes", codeList);
        query.setParameter("demographic", demographic_no);

        @SuppressWarnings("unchecked")
        List<Billingmaster> billings = query.getResultList();
        return billings;
    }

    /**
     * Reads detached invoice/report rows on the caller transaction with legacy native filters and order.
     *
     * @param account String billing-account filter using SQL LIKE; null or ALL omits it
     * @param payeeNo String payee filter using SQL LIKE; null or ALL omits it
     * @param providerNo String appointment-provider identifier; null or ALL omits it
     * @param startDate String inclusive native TO_DAYS boundary; null/empty omits it
     * @param endDate String inclusive native TO_DAYS boundary; null/empty omits it
     * @param excludeWCB boolean whether to omit WCB billing rows
     * @param excludeMSP boolean whether to omit MSP billing rows
     * @param excludePrivate boolean whether to omit private billing rows
     * @param exludeICBC boolean whether to omit ICBC billing rows
     * @param type String legacy report selector controlling status exclusions and ordering
     * @return {@code List<BillRow>} values in the selected report order; empty when nothing matches
     * @since 2026-11-02
     */
    @Transactional(propagation = Propagation.REQUIRED, readOnly = true)
    public List<BillRow> findBcBills(String account, String payeeNo, String providerNo,
            String startDate, String endDate, boolean excludeWCB, boolean excludeMSP,
            boolean excludePrivate, boolean exludeICBC, String type) {
        List<Object> criteriaParams = new ArrayList<>();
        String criteriaQry = createBcCriteriaString(account, payeeNo, providerNo, startDate, endDate, excludeWCB, excludeMSP, excludePrivate, exludeICBC, type, "", criteriaParams);
        String orderByClause = "order by billingstatus";

        if (BcBillingConstants.REP_ACCOUNT_REC.equals(type)) {
            orderByClause = "order by bs.sortOrder, bm.paymentMethod, b.demographic_name, bm.service_date";
        } else if (BcBillingConstants.REP_INVOICE.equals(type)) {
            orderByClause = "order by b.provider_no, bt.sortOrder, bm.service_date, b.demographic_name";
        }
        String sql = """
                SELECT provider.first_name, provider.last_name, b.billingtype, b.update_date,
                       bm.billingmaster_no, b.billing_no, b.demographic_name, b.demographic_no,
                       bm.billing_unit, bm.billing_code, bm.bill_amount, bm.billingstatus,
                       bm.mva_claim_code, bm.service_location, bm.phn, bm.service_end_time,
                       service_start_time, bm.service_to_day, bm.service_date, b.billing_date, bm.oin_sex_code,
                       b.dob, dx_code1, b.provider_no, apptProvider_no, bt.sortOrder
                FROM demographic, provider,
                     billing AS b LEFT JOIN billingtypes bt ON b.billingtype = bt.billingtype,
                     billingmaster AS bm LEFT JOIN billingstatus_types bs ON bm.billingstatus = bs.billingstatus
                WHERE bm.billing_no = b.billing_no AND b.provider_no = provider.provider_no
                  AND demographic.demographic_no = b.demographic_no
                """ + criteriaQry + " " + orderByClause;
        return readBcRows(sql, criteriaParams.toArray(), rs -> new BillRow(
                rs.getString(BILLING_TYPE_COLUMN),
                rs.getString("billing_no"),
                rs.getString("demographic_no"),
                rs.getString("billing_unit"),
                rs.getString("demographic_name"),
                rs.getString("update_date"),
                rs.getString("billingstatus"),
                rs.getString("service_end_time"),
                rs.getString("service_start_time"),
                rs.getString("service_to_day"),
                rs.getString("billingmaster_no"),
                rs.getString("bill_amount"),
                rs.getString("billing_code"),
                rs.getString("dx_code1"),
                BcBillingDates.reportDay(rs.getString("service_date"), rs.getString("billing_date")),
                rs.getString("mva_claim_code"),
                rs.getString("phn"),
                rs.getString("service_location"),
                rs.getString("dob"),
                rs.getString("oin_sex_code"),
                rs.getString("apptProvider_no"),
                rs.getString("b.provider_no"),
                rs.getString("first_name"),
                rs.getString("last_name")));
    }

    /**
     * Reads detached MSP payment/refund rows ordered by native payment date.
     *
     * @param account String billing-account filter using SQL LIKE; null or ALL omits it
     * @param payeeNo String payee filter using SQL LIKE; null or ALL omits it
     * @param providerNo String provider identifier resolved to an OHIP number; null or ALL omits it
     * @param startDate String inclusive payment-date boundary; dashed/compact dates accepted, null/empty omits it
     * @param endDate String inclusive payment-date boundary; dashed/compact dates accepted, null/empty omits it
     * @param excludeWCB boolean whether to omit WCB billing rows
     * @param excludeMSP boolean whether to omit MSP billing rows
     * @param excludePrivate boolean whether to omit private billing rows
     * @param exludeICBC boolean whether to omit ICBC billing rows
     * @return {@code List<PaymentRow>} values with raw Teleplan amounts; deleted claims are excluded
     * @throws MissingBcPaymentProviderException if the provider lookup fails or has no OHIP-number row
     * @since 2026-11-02
     */
    @Transactional(propagation = Propagation.REQUIRED, readOnly = true)
    public List<PaymentRow> findBcPayments(String account, String payeeNo, String providerNo,
            String startDate, String endDate, boolean excludeWCB, boolean excludeMSP,
            boolean excludePrivate, boolean exludeICBC) {
        List<Object> criteriaParams = new ArrayList<>();
        String criteriaQry = createBcCriteriaString(account, payeeNo, providerNo, UtilMisc.replace(startDate, "-", ""), UtilMisc.replace(endDate, "-", ""), excludeWCB, excludeMSP, excludePrivate, exludeICBC, BcBillingConstants.REP_PAYREF, "", criteriaParams);
        String sql = """
                SELECT teleplanS00.t_payment, b.billingtype, b.demographic_name, apptProvider_no,
                       provider_no, payee_no, b.demographic_no, teleplanS00.t_paidamt,
                       t_exp1, t_exp2, t_dataseq, bm.service_date, b.billing_date, bm.paymentMethod,
                       teleplanS00.t_ajc1, teleplanS00.t_aja1, teleplanS00.t_aja2,
                       teleplanS00.t_aja3, teleplanS00.t_aja4, teleplanS00.t_aja5,
                       teleplanS00.t_aja6, teleplanS00.t_aja7, bm.billingmaster_no,
                       teleplanS00.t_practitionerno
                FROM teleplanS00 LEFT JOIN billingmaster AS bm ON teleplanS00.t_officeno = bm.billingmaster_no
                     AND (teleplanS00.t_s00type IS NULL OR teleplanS00.t_s00type <> 'S00'),
                     billing AS b
                WHERE b.billing_no = bm.billing_no
                """ + criteriaQry + " and bm.billingstatus != 'D' order by t_payment";
        return readBcRows(sql, criteriaParams.toArray(), rs -> new PaymentRow(
                rs.getString(BILLING_TYPE_COLUMN),
                rs.getString("t_payment"),
                rs.getString("paymentMethod"),
                rs.getString("demographic_no"),
                rs.getString("demographic_name"),
                rs.getString("t_paidamt"),
                rs.getString("bm.billingmaster_no"),
                BcBillingDates.reportDay(rs.getString("service_date"), rs.getString("billing_date")),
                rs.getString("t_dataseq"),
                rs.getString("t_exp1"),
                rs.getString("t_exp2"),
                rs.getString("t_practitionerno"),
                rs.getString("provider_no"),
                rs.getString("payee_no"),
                rs.getString("teleplanS00.t_ajc1"),
                rs.getString("teleplanS00.t_aja1"),
                rs.getString("teleplanS00.t_aja2"),
                rs.getString("teleplanS00.t_aja3"),
                rs.getString("teleplanS00.t_aja4"),
                rs.getString("teleplanS00.t_aja5"),
                rs.getString("teleplanS00.t_aja6"),
                rs.getString("teleplanS00.t_aja7")));
    }

    /**
     * Reads signed private-payment history on the caller transaction; excludes internal adjustments.
     *
     * @param account String billing-account filter using SQL LIKE; null or ALL omits it
     * @param payeeNo String payee filter using SQL LIKE; null or ALL omits it
     * @param providerNo String appointment-provider identifier; null or ALL omits it
     * @param startDate String inclusive native TO_DAYS boundary; null/empty omits it
     * @param endDate String inclusive native TO_DAYS boundary; null/empty omits it
     * @return {@code List<PrivatePaymentRow>} values with decimal-dollar amounts and calendar creation dates
     * @since 2026-11-02
     */
    @Transactional(propagation = Propagation.REQUIRED, readOnly = true)
    public List<PrivatePaymentRow> findBcPrivatePayments(String account, String payeeNo, String providerNo,
            String startDate, String endDate) {
        List<Object> criteriaParams = new ArrayList<>();
        String criteriaQry = createBcCriteriaString(account, payeeNo, providerNo, startDate, endDate, true, true, false, true, "", "creation_date", criteriaParams);
        String sql = """
                SELECT b.billingtype, bm.billingmaster_no, b.demographic_no, b.demographic_name,
                       bm.service_date, b.billing_date, b.apptProvider_no, b.provider_no, bm.payee_no,
                       CASE WHEN CAST(bh.creation_date AS CHAR(30)) LIKE '0000-00-00%' THEN NULL ELSE bh.creation_date END AS creation_date,
                       bh.amount_received, payment_type_id
                FROM billing_history bh LEFT JOIN billingmaster bm ON bh.billingmaster_no = bm.billingmaster_no,
                     billing b
                WHERE bm.billing_no = b.billing_no AND bh.payment_type_id != 10
                """ + criteriaQry + " and bm.billingstatus != 'D'";
        return readBcRows(sql, criteriaParams.toArray(), rs -> new PrivatePaymentRow(
                rs.getString("bm.billingmaster_no"),
                rs.getString(BILLING_TYPE_COLUMN),
                rs.getString("demographic_no"),
                rs.getString("demographic_name"),
                BcBillingDates.reportDay(rs.getString("service_date"), rs.getString("billing_date")),
                rs.getString("apptProvider_no"),
                rs.getString("provider_no"),
                rs.getString("payee_no"),
                rs.getString("amount_received"),
                rs.getObject("creation_date", java.time.LocalDate.class),
                rs.getString("payment_type_id")));
    }

    // FindSecBugs IMPROPER_UNICODE: the legacy ALL report sentinel is case-insensitive, not an authorization decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive legacy ALL report sentinel; not an authorization decision")
    String createBcCriteriaString(String account, String payeeNo, String providerNo, String startDate, String endDate, boolean excludeWCB, boolean excludeMSP, boolean excludePrivate, boolean exludeICBC, String repType, String dateFieldOption, List<Object> criteriaParams) {
        String criteriaQry = "";
        String dateField = BcBillingConstants.REP_PAYREF.equals(repType) ? "t_payment" : "service_date";

        // The native date field is chosen only from these fixed report columns.

        if ("creation_date".equals(dateFieldOption)) {
            dateField = "creation_date";
        }
        if (providerNo != null && !providerNo.trim().equalsIgnoreCase("all")) {
            if (BcBillingConstants.REP_PAYREF.equals(repType)) {
                List<String> providers;
                providers = readBcRows("select ohip_no from provider where provider_no = ?", new Object[]{providerNo}, rs -> rs.getString(1));
                String[] row = providers.isEmpty() ? null : new String[]{providers.getFirst()};
                if (row != null && row.length > 0 && row[0] != null && !row[0].isBlank()) {
                    String ohip_no = row[0];
                    criteriaQry += " and t_practitionerno = ?";
                    criteriaParams.add(ohip_no);
                } else {
                    throw new MissingBcPaymentProviderException();
                }
            } else {
                criteriaQry += " and b.apptProvider_no = ?";
                criteriaParams.add(providerNo);
            }
        }

        if (payeeNo != null && !payeeNo.trim().equalsIgnoreCase("all")) {
            criteriaQry += " and bm.payee_no LIKE ?";
            criteriaParams.add(payeeNo);
        }
        if (account != null && !account.trim().equalsIgnoreCase("all")) {
            criteriaQry += " and b.provider_no LIKE ?";
            criteriaParams.add(account);
        }
        boolean hasStartDate = startDate != null && !startDate.trim().isEmpty();
        boolean hasEndDate = endDate != null && !endDate.trim().isEmpty();
        if ("service_date".equals(dateField)) {
            criteriaQry += BcBillingDates.serviceDateCondition(dateField, "b.billing_date", startDate, endDate, true, value -> {
                criteriaParams.add(value);
                return "?";
            });
        } else {
            if (hasStartDate || hasEndDate) {
                // The range alone also matches impossible dates such as 20260230 and partial zero dates.
                criteriaQry += " and to_days(" + dateField + ") is not null ";
            }
            if (hasStartDate) {
                criteriaQry += reportDateBound(dateField, startDate, true, criteriaParams);
            }
            if (hasEndDate) {
                criteriaQry += reportDateBound(dateField, endDate, false, criteriaParams);
            }
        }
        //put this crap in a Map and use an 'in' clause instead
        if (excludeWCB) {
            criteriaQry += " and b.billingType != 'WCB' ";
        }

        if (excludeMSP) {
            criteriaQry += " and b.billingType != 'MSP' ";
        }

        if (excludePrivate) {
            criteriaQry += " and b.billingType != 'Pri' ";
        }

        if (exludeICBC) {
            criteriaQry += " and b.billingType != 'ICBC' ";
        }

        if (repType.equals(BcBillingConstants.REP_REJ)) {
            criteriaQry += " and bm.billingstatus = '" + BcBillingConstants.REJECTED + "'";
        } else if (repType.equals(BcBillingConstants.REP_INVOICE)) {
            criteriaQry += " and bm.billingstatus != '" + BcBillingConstants.DELETED + "'";
        } else if (repType.equals(BcBillingConstants.REP_ACCOUNT_REC)) {
            criteriaQry += " and bm.billingstatus not in('" + BcBillingConstants.DELETED + "','" + BcBillingConstants.BADDEBT + "')";
        } else if (repType.equals(BcBillingConstants.REP_WO)) {
            criteriaQry += " and bm.billingstatus = '" + BcBillingConstants.BADDEBT + "'";
        }
        return criteriaQry;
    }

    private static String reportDateBound(String field, String raw, boolean lowerBound, List<Object> params) {
        LocalDate date = BcBillingDates.parseOrNull(raw);
        boolean timestamp = "creation_date".equals(field);
        String operator = lowerBound ? " >= " : " <= ";
        if (date == null || (timestamp && !lowerBound && date.equals(MAX_MYSQL_DATE))) {
            params.add(raw);
            return " and to_days(" + field + ")" + operator + "to_days(?) ";
        }
        if (timestamp) {
            // Include the whole final day, including payments with fractional seconds.
            LocalDate midnight = lowerBound ? date : date.plusDays(1);
            params.add(java.sql.Timestamp.valueOf(midnight.atStartOfDay()));
            return " and creation_date" + (lowerBound ? " >= ? " : " < ? ");
        }
        params.add(date.format(DateTimeFormatter.BASIC_ISO_DATE));
        return " and " + field + operator + "? ";
    }

    /**
     * Reads the report fields from the first existing WCB mapping for an invoice.
     *
     * @param billingNo String decimal invoice identifier
     * @return WcbRow containing raw fee/code values, or null when no form matches
     * @throws NumberFormatException if billingNo is not a decimal integer
     * @since 2026-11-02
     */
    @Transactional(propagation = Propagation.REQUIRED, readOnly = true)
    public WcbRow findBcWcb(String billingNo) {
        WCB wcb = loadWcbByBillingNo(Integer.parseInt(billingNo));
        if (wcb == null) return null;
        return new WcbRow(wcb.getBill_amount(), wcb.getW_feeitem(), wcb.getW_icd9());
    }

    @FunctionalInterface
    private interface BcRowMapper<T> {
        T map(java.sql.ResultSet rows) throws java.sql.SQLException;
    }

    // Keep MariaDB TO_DAYS, decimal coercion, LIKE, NULL and ordering semantics. The
    // connection belongs to the persistence context; only our statement/cursor is closed here.
    // FindSecBugs SQL_INJECTION_JDBC: this private helper accepts only DAO-owned static SQL or
    // fully allowlisted column/operator/placeholder fragments. Runtime values use setObject below.
    @SuppressFBWarnings(value = "SQL_INJECTION_JDBC", justification = "private DAO callers use static SQL or fully allowlisted syntax; all runtime values are bound JDBC parameters")
    private <T> List<T> readBcRows(String sql, Object[] params, BcRowMapper<T> mapper) {
        if (entityManager.isJoinedToTransaction()) entityManager.flush();
        return entityManager.unwrap(org.hibernate.Session.class).doReturningWork(connection -> {
            try (var statement = connection.prepareStatement(sql)) {
                for (int i = 0; i < params.length; i++) statement.setObject(i + 1, params[i]);
                try (var rows = statement.executeQuery()) {
                    List<T> result = new java.util.ArrayList<>();
                    while (rows.next()) result.add(mapper.map(rows));
                    return result;
                }
            }
        });
    }


    /**
     * Marks a claim B within the active service transaction; does not create an independent commit.
     *
     * @param id int billingmaster primary key
     * @throws org.springframework.transaction.IllegalTransactionStateException if called through Spring without an active transaction
     * @since 2026-11-02
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void markBcMasterBilled(int id) {
        int changed = entityManager.createQuery("update Billingmaster b set b.billingstatus = 'B' where b.billingmasterNo = :id AND b.billingstatus IN ('O','W')")
                .setParameter("id", id).executeUpdate();
        if (changed != 1) throw new IllegalStateException("Claim changed during Teleplan generation");
    }

    /**
     * Marks an invoice B without hydrating nullable legacy columns; requires an active service transaction.
     *
     * @param id int billing primary key
     * @throws org.springframework.transaction.IllegalTransactionStateException if called through Spring without an active transaction
     * @since 2026-11-02
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void markBcBillBilled(int id) {
        int changed = entityManager.createQuery("update Billing b set b.status = 'B' where b.id = :id AND b.status IN ('O','W')")
                .setParameter("id", id).executeUpdate();
        if (changed != 1) throw new IllegalStateException("Invoice changed during Teleplan generation");
    }

    /**
     * Reads the detached Jasper remittance fields in provider/service-date/patient order.
     *
     * @param payeeNo String payee SQL LIKE pattern, preserving caller-supplied wildcards
     * @param s21Id String S21 remittance identifier bound to the native query
     * @return {@code List<RemittanceRow>} values with unchanged Jasper field names, nulls and raw amount strings
     * @since 2026-11-02
     */
    @Transactional(propagation = Propagation.REQUIRED, readOnly = true)
    public List<RemittanceRow> findBcRemittance(String payeeNo, String s21Id) {
        String qry = "SELECT billing_code, provider.first_name, provider.last_name, t_practitionerno, t_s00type, billingmaster.service_date as 't_servicedate', billing.billing_date, t_payment," + "t_datacenter, billing.demographic_name, billing.demographic_no, teleplanS00.t_paidamt, t_exp1, t_exp2, t_exp3, t_exp4, t_exp5, t_exp6, t_dataseq " + " from teleplanS00, billing, billingmaster, provider " + " where teleplanS00.t_officeno = billingmaster.billingmaster_no "
                + " and (teleplanS00.t_s00type IS NULL or teleplanS00.t_s00type <> 'S00') and teleplanS00.s21_id = ?"
                + " and billingmaster.billing_no = billing.billing_no " + " and provider.ohip_no= teleplanS00.t_practitionerno " + " and teleplanS00.t_practitionerno NOT LIKE '' and teleplanS00.t_payeeno LIKE ? order by provider.first_name, t_servicedate, billing.demographic_name";
        return readBcRows(qry, new Object[]{s21Id, payeeNo}, rs -> new RemittanceRow(
                rs.getString("billing_code"),
                rs.getString("first_name"),
                rs.getString("last_name"),
                rs.getString("t_practitionerno"),
                rs.getString("t_s00type"),
                BcBillingDates.reportDay(rs.getString("t_servicedate"), rs.getString("billing_date")),
                rs.getString("t_payment"),
                rs.getString("t_datacenter"),
                rs.getString("demographic_name"),
                rs.getObject("demographic_no", Integer.class),
                rs.getString("t_paidamt"),
                rs.getString("t_exp1"),
                rs.getString("t_exp2"),
                rs.getString("t_exp3"),
                rs.getString("t_exp4"),
                rs.getString("t_exp5"),
                rs.getString("t_exp6"),
                rs.getString("t_dataseq")));
    }

}
