/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * <p>
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Set;

import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;

import org.apache.commons.lang3.StringUtils;
import io.github.carlos_emr.carlos.commn.NativeSql;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.DrugReason;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.prescript.dto.DrugListItemDTO;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class DrugDaoImpl extends AbstractDaoImpl<Drug> implements DrugDao {

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column> readCdsExportReceiptColumns() {
        return CdsExportNativeMetadataReadSupport.read(entityManager, CdsExportNativeMetadataReadSupport.Table.DRUGS);
    }


    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportSourceSchema() {
        return CdsExportPatientTableReadSupport.schema(entityManager, CdsExportPatientTableReadSupport.Plan.DRUGS);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long countCdsExportRows(int patient) {
        return CdsExportPatientTableReadSupport.count(entityManager, CdsExportPatientTableReadSupport.Plan.DRUGS, patient);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto> findCdsExportRowsAfter(int patient, Long afterId, int limit) {
        return CdsExportExactNumericReadSupport.drugs(entityManager, patient,
                CdsExportPatientTableReadSupport.page(entityManager, CdsExportPatientTableReadSupport.Plan.DRUGS, patient, afterId, limit));
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public byte[] readCdsExportValueChunk(int patient, long rowId, String column, long offset, int length) {
        return CdsExportPatientTableReadSupport.chunk(entityManager, CdsExportPatientTableReadSupport.Plan.DRUGS, patient, rowId, column, offset, length);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportDrugReferenceInputDto>
            readCdsExportDrugReferenceInputs(int patient) {
        if (patient < 1)
            throw new IllegalArgumentException("CDS_EXPORT_DRUG_REFERENCE_SCOPE_INVALID");
        @SuppressWarnings("unchecked")
        // The read waits for its answer; a statement the server ends at its deadline is sent again
        // in the same transaction (CdsExportStatementWaitReadSupport), never failed for its time.
        java.util.List<Object[]> rows = CdsExportStatementWaitReadSupport.waiting(entityManager, entityManager.createNativeQuery(
                "SELECT drugid, GCN_SEQNO, regional_identifier FROM drugs WHERE demographic_no=:patient ORDER BY drugid", Object[].class))
                .setParameter("patient", patient)
                .getResultList();
        var result = new java.util.ArrayList<io.github.carlos_emr.carlos.commn.dto.CdsExportDrugReferenceInputDto>();
        Long previous = null;
        for (var row : rows) {
            if (!(row[0] instanceof Number id) || !(row[1] instanceof Number)
                    || row[2] != null && !(row[2] instanceof String))
                throw new IllegalStateException("CDS_EXPORT_DRUG_REFERENCE_INPUT_INVALID");
            long key = id.longValue();
            if (previous != null && key <= previous) throw new IllegalStateException("CDS_EXPORT_DRUG_REFERENCE_INPUT_INVALID");
            previous = key;
            result.add(new io.github.carlos_emr.carlos.commn.dto.CdsExportDrugReferenceInputDto(key,
                    new java.math.BigDecimal(row[1].toString()).toBigIntegerExact(), (String) row[2]));
        }
        return java.util.List.copyOf(result);
    }

    private static final Set<String> FIND_BY_PARAMETER_ALLOWED_COLUMNS =
            Set.of("customName", "regional_identifier", "BN");

    public DrugDaoImpl() {
        super(Drug.class);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public boolean discontinueIfActive(int drugId, int demographicNo, Date date, String reason) {
        // Bulk updates bypass Drug's lifecycle callback, so advance lastUpdateDate explicitly.
        return entityManager.createQuery("update Drug d set d.archived=true, d.archivedDate=:date, d.lastUpdateDate=:date, d.archivedReason=:reason "
                        + "where d.id=:id and d.demographicId=:patient and d.archived=false")
                .setParameter("date", date).setParameter("reason", StringUtils.trimToNull(reason))
                .setParameter("id", drugId).setParameter("patient", demographicNo)
                .executeUpdate() == 1;
    }

    @Override
    public int archiveIfActive(int drugId, int demographicNo, String reason, Date archivedDate) {
        return archiveIfActive(drugId, demographicNo, reason, archivedDate, archivedDate);
    }

    @Override
    public int archiveIfActive(int drugId, int demographicNo, String reason, Date archivedDate, Date updatedAt) {
        // A bulk update bypasses @PreUpdate, so preserve the sync timestamp explicitly.
        int changed = entityManager.createQuery("update Drug d set"
                + " d.archivedDateBeforeLifecycle = case when d.archivedBeforeLifecycle is null"
                + " then d.archivedDate else d.archivedDateBeforeLifecycle end,"
                + " d.archivedReasonBeforeLifecycle = case when d.archivedBeforeLifecycle is null"
                + " then d.archivedReason else d.archivedReasonBeforeLifecycle end,"
                + " d.archivedBeforeLifecycle = coalesce(d.archivedBeforeLifecycle, d.archived),"
                + " d.archived = true, d.archivedReason = :reason,"
                + " d.archivedDate = :date, d.lastUpdateDate = :updated, d.rowVersion = d.rowVersion + 1"
                + " where d.id = :id and d.demographicId = :patient and d.archived = false")
                .setParameter("reason", org.apache.commons.lang3.StringUtils.trimToNull(reason)).setParameter("date", archivedDate)
                .setParameter("updated", updatedAt)
                .setParameter("id", drugId).setParameter("patient", demographicNo).executeUpdate();
        if (changed == 1) entityManager.refresh(entityManager.getReference(Drug.class, drugId));
        return changed;
    }

    @Override
    public void copyVersionDetails(int sourceId, int replacementId, boolean sameWrittenDate, boolean sameStartDate) {
        Drug source = find(sourceId);
        Drug replacement = find(replacementId);
        if (source == null || replacement == null || source.getDemographicId() == null
                || !source.getDemographicId().equals(replacement.getDemographicId()) || !replacement.hasSameProduct(source)) return;
        for (DrugReason reason : entityManager.createQuery(
                "from DrugReason where drugId = :source and demographicNo = :patient and archivedFlag = false order by id", DrugReason.class)
                .setParameter("source", sourceId).setParameter("patient", source.getDemographicId()).getResultList()) {
            DrugReason copy = new DrugReason();
            org.springframework.beans.BeanUtils.copyProperties(reason, copy, "id", "drugId");
            copy.setDrugId(replacementId);
            entityManager.persist(copy);
        }
        if (!sameWrittenDate && !sameStartDate) return;
        for (PartialDate date : entityManager.createQuery("from PartialDate where tableName = :table and tableId = :source", PartialDate.class)
                .setParameter("table", PartialDate.DRUGS).setParameter("source", sourceId).getResultList()) {
            if ((sameWrittenDate && PartialDate.DRUGS_WRITTENDATE.equals(date.getFieldName()))
                    || (sameStartDate && PartialDate.DRUGS_STARTDATE.equals(date.getFieldName()))) {
                entityManager.persist(new PartialDate(PartialDate.DRUGS, replacementId, date.getFieldName(), date.getFormat()));
            }
        }
    }

    @Override
    public boolean addNewDrug(Drug d) {
        entityManager.persist(d);
        return true;
    }

    @Override
    public List<Drug> findByPrescriptionId(Integer prescriptionId) {

        String sqlCommand = "select x from Drug x where x.scriptNo=?1";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, prescriptionId);

        @SuppressWarnings("unchecked")
        List<Drug> results = query.getResultList();

        return (results);
    }

    @Override
    public List<Drug> findByDemographicId(Integer demographicId) {
        return findByDemographicId(demographicId, null);
    }

    @Override
    // Only fixed HQL fragments and the literal alias x are composed; patient and archived values are bound.
    @SuppressWarnings("java:S2077")
    public List<Drug> findByDemographicId(Integer demographicId, Boolean archived) {

        String sqlCommand = "select x from Drug x where x.demographicId=?1 "
                + (archived == null ? "" : "and x.archived=?2 ")
                + currentImportClause("x", archived) + " order by x.createDate DESC";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);
        if (archived != null) {
            query.setParameter(2, archived);
        }

        @SuppressWarnings("unchecked")
        List<Drug> results = query.getResultList();
        return (results);
    }

    @Override
    public List<Drug> findByScriptNo(Integer scriptNo, Boolean archived) {

        String sqlCommand = "select x from Drug x where x.scriptNo=?1" + (archived == null ? "" : " and x.archived=?2");

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, scriptNo);
        if (archived != null)
            query.setParameter(2, archived);

        @SuppressWarnings("unchecked")
        List<Drug> results = query.getResultList();
        return (results);
    }

    /**
     * @param archived can be null for both archived and non archived entries
     * @deprecated ordering should be done after in java not on the db when all
     * items are returns, use the findByDemographicId() instead.
     */
    @Deprecated
    @Override
    // Only fixed HQL fragments and the literal alias x are composed; patient and archived values are bound.
    @SuppressWarnings("java:S2077")
    public List<Drug> findByDemographicIdOrderByDate(Integer demographicId, Boolean archived) {
        // build sql string
        String sqlCommand = "select x from Drug x where x.demographicId=?1 "
                + (archived == null ? "" : "and x.archived=?2")
                + currentImportClause("x", archived) + " order by x.rxDate desc, x.id desc";

        // set parameters
        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);
        if (archived != null) {
            query.setParameter(2, archived);
        }
        // run query
        @SuppressWarnings("unchecked")
        List<Drug> results = query.getResultList();

        return (results);
    }

    /**
     * deprecated ordering should be done after in java not on the db when all items
     * are returns, use the findByDemographicId() instead.
     * <p>
     * undeprecated Sorting on multiple fields in the java adds complexity unless
     * special tools are used for sorting
     */
    @Override
    public List<Drug> findByDemographicIdOrderByPositionForExport(Integer demographicId, Boolean archived) {
        // build sql string
        String sqlCommand = "select x from Drug x where x.demographicId=?1 "
                + (archived == null ? "" : "and x.archived=?2 and x.archivedReason != ?3")
                + " order by x.position desc, x.rxDate desc, x.id desc";

        // set parameters
        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);
        if (archived != null) {
            query.setParameter(2, archived);
            query.setParameter(3, "deleted");
        }
        // run query
        @SuppressWarnings("unchecked")
        List<Drug> results = query.getResultList();

        return (results);
    }

    @Override
    // Only fixed HQL fragments and the literal alias x are composed; patient and archived values are bound.
    @SuppressWarnings("java:S2077")
    public List<Drug> findByDemographicIdOrderByPosition(Integer demographicId, Boolean archived) {
        // build sql string
        String sqlCommand = "select x from Drug x where x.demographicId=?1 "
                + (archived == null ? "" : "and x.archived=?2")
                + currentImportClause("x", archived) + " order by x.position desc, x.rxDate desc, x.id desc";
        // set parameters
        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);
        if (archived != null) {
            query.setParameter(2, archived);
        }
        // run query
        @SuppressWarnings("unchecked")
        List<Drug> results = query.getResultList();

        return (results);
    }

    @Override
    public List<Drug> findByDemographicIdSimilarDrugOrderByDate(Integer demographicId, String regionalIdentifier,
                                                                String customName) {
        // build sql string
        String sqlCommand = "select x from Drug x where x.demographicId=?1 and x."
                + (regionalIdentifier != null ? "regionalIdentifier" : "customName")
                + "=?2 order by x.rxDate desc, x.id desc";

        // set parameters
        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);
        if (regionalIdentifier != null) {
            query.setParameter(2, regionalIdentifier);
        } else {
            query.setParameter(2, customName);
        }
        // run query
        @SuppressWarnings("unchecked")
        List<Drug> results = query.getResultList();

        return (results);
    }

    @Override
    public List<Drug> findByDemographicIdSimilarDrugOrderByDate(Integer demographicId, String regionalIdentifier,
                                                                String customName, String brandName) {
        return findByDemographicIdSimilarDrugOrderByDate(demographicId, regionalIdentifier, customName, brandName,
                null);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @Override
    public List<Drug> findByDemographicIdSimilarDrugOrderByDate(Integer demographicId, String regionalIdentifier,
                                                                String customName, String brandName, String atc) {
        // build sql string
        String sqlCommand = "";
        if (atc != null && !atc.equalsIgnoreCase("null") && atc.trim().length() != 0)
            sqlCommand = "select x from Drug x where x.demographicId=?1 and x.atc=?2 order by x.rxDate desc, x.id desc";
        else if (regionalIdentifier != null && !regionalIdentifier.equalsIgnoreCase("null")
                && regionalIdentifier.trim().length() != 0)
            sqlCommand = "select x from Drug x where x.demographicId=?1 and x.regionalIdentifier=?2 order by x.rxDate desc, x.id desc";
        else if (customName != null && !customName.equalsIgnoreCase("null") && customName.trim().length() != 0)
            sqlCommand = "select x from Drug x where x.demographicId=?1 and x.customName=?2 order by x.rxDate desc, x.id desc";
        else
            sqlCommand = "select x from Drug x where x.demographicId=?1 and x.brandName=?2 order by x.rxDate desc, x.id desc";
        // set parameters
        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);
        if (atc != null && !atc.equalsIgnoreCase("null") && atc.trim().length() != 0)
            query.setParameter(2, atc);
        else if (regionalIdentifier != null && !regionalIdentifier.equalsIgnoreCase("null")
                && regionalIdentifier.trim().length() != 0)
            query.setParameter(2, regionalIdentifier);
        else if (customName != null && !customName.equalsIgnoreCase("null") && customName.trim().length() != 0)
            query.setParameter(2, customName);
        else
            query.setParameter(2, brandName);
        // run query
        @SuppressWarnings("unchecked")
        List<Drug> results = query.getResultList();

        return (results);
    }

    // /////
    @Override
    public List<Drug> getUniquePrescriptions(String demographic_no) {

        List<Drug> rs = findByDemographicIdOrderByPosition(Integer.valueOf(demographic_no), false);

        List<Drug> rt = new ArrayList<Drug>();
        for (Drug drug : rs) {
            // Drug prescriptDrug = new PrescriptDrug();

            boolean b = true;
            for (int i = 0; i < rt.size(); i++) {
                Drug p2 = rt.get(i);
                if (p2.getGcnSeqNo() != null && p2.getGcnSeqNo().equals(drug.getGcnSeqNo())) {

                    if (! "0".equals(p2.getGcnSeqNo())) { // not custom - safe GCN

                        b = false;
                    } else {// custom

                        if (p2.getCustomName() != null && drug.getCustomName() != null) {

                            if (p2.getCustomName().equals(drug.getCustomName())) { // same custom

                                b = false;
                            }
                        }
                    }
                }
            }
            if (b) {
                rt.add(drug);
            }
        }

        return rt;
    }

    @Override
    public List<Drug> getPrescriptions(String demographic_no) {
        List<Drug> rs = findByDemographicIdOrderByDate(Integer.valueOf(demographic_no), null);
        return rs;

    }

    @Override
    public List<Drug> getPrescriptions(String demographic_no, boolean all) {
        if (all) {
            return getPrescriptions(demographic_no);
        }
        return getUniquePrescriptions(demographic_no);
    }

    @Override
    public int getNumberOfDemographicsWithRxForProvider(String providerNo, Date startDate, Date endDate,
                                                        boolean distinct) {
        String distinctStr = "distinct";
        if (distinct == false) {
            distinctStr = StringUtils.EMPTY;
        }

        Query query = entityManager.createNativeQuery("select count(" + distinctStr
                + " demographic_no)from drugs x where x.provider_no = ? and x.written_date >= ? and x.written_date <= ?");
        query.setParameter(1, providerNo);
        query.setParameter(2, startDate);
        query.setParameter(3, endDate);
        Number bint = (Number) query.getSingleResult();
        return bint.intValue();
    }

    @Override
    public List<Drug> findByDemographicIdUpdatedAfterDate(Integer demographicId, Date updatedAfterThisDate) {
        String sqlCommand = "select x from Drug x where x.demographicId=?1 and x.lastUpdateDate>?2";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);
        query.setParameter(2, updatedAfterThisDate);

        @SuppressWarnings("unchecked")
        List<Drug> results = query.getResultList();

        return (results);
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Drug> findByAtc(String atc) {
        Query query = entityManager.createQuery("select d from Drug d where d.atc LIKE :atc");
        query.setParameter("atc", atc);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Drug> findByAtc(List<String> atc) {
        Query query = entityManager.createQuery("select d from Drug d where d.atc in (:atc)");
        query.setParameter("atc", atc);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Drug> findByDemographicIdAndAtc(int demographicNo, String atc) {
        Query query = createQuery("d",
                "d.demographicId = :demoId AND d.atc = :atc ORDER BY d.position, d.rxDate DESC, d.id DESC");
        query.setParameter("demoId", demographicNo);
        query.setParameter("atc", atc);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Drug> findByDemographicIdAndRegion(int demographicNo, String regionalIdentifier) {
        Query query = createQuery("d",
                "d.demographicId = :demoId AND d.regionalIdentifier = :regionalIdentifier ORDER BY d.position, d.rxDate DESC, d.id DESC");
        query.setParameter("demoId", demographicNo);
        query.setParameter("regionalIdentifier", regionalIdentifier);
        return query.getResultList();
    }

    @Override
    public List<Drug> findSelectedForPatient(int demographicNo, Collection<Integer> drugIds) {
        var selected = new ArrayList<>(new java.util.LinkedHashSet<>(drugIds));
        var drugs = new ArrayList<Drug>();
        for (var ids : com.google.common.collect.Lists.partition(selected, 500)) {
            drugs.addAll(entityManager.createQuery(
                    "SELECT d FROM Drug d WHERE d.demographicId = :patient AND d.id IN :ids", Drug.class)
                    .setParameter("patient", demographicNo).setParameter("ids", ids).getResultList());
        }
        return drugs;
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<Drug> findByDemographicIdAndDrugId(int demographicNo, Integer drugId) {
        Query query = createQuery("d",
                "d.demographicId = :demoId AND d.id = :drugId ORDER BY d.position, d.rxDate DESC, d.id DESC");
        query.setParameter("demoId", demographicNo);
        query.setParameter("drugId", drugId);
        return query.getResultList();
    }

    /**
     * Finds all drugs and prescriptions for the specified demographic number
     *
     * @param demographicNo Demographic number to search entities for
     * @return Returns the list of arrays, where first element is of type Drug and
     * the second is of type Prescription
     */
    @SuppressWarnings("unchecked")
    @Override
    public List<Object[]> findDrugsAndPrescriptions(int demographicNo) {
        Query query = entityManager.createQuery(
                "SELECT d, p FROM Drug d, Prescription p WHERE d.scriptNo = p.id "
                        + "AND d.demographicId = :demoId AND p.demographicId = :demoId "
                        + "ORDER BY d.position DESC, d.rxDate DESC, d.id ASC");
        query.setParameter("demoId", demographicNo);
        return query.getResultList();
    }

    /**
     * Finds all drugs and prescriptions for the specified id
     *
     * @param scriptNumber Script number of a prescription to be found
     * @return Returns the list of arrays, where first element is of type Drug and
     * the second is of type Prescription.
     */
    @SuppressWarnings("unchecked")
    @Override
    public List<Object[]> findDrugsAndPrescriptionsByScriptNumber(int scriptNumber) {
        Query query = entityManager.createQuery(
                "SELECT d, p FROM Drug d, Prescription p WHERE d.scriptNo = p.id AND d.scriptNo = :scriptNo ORDER BY d.position DESC, d.rxDate DESC, d.id ASC");
        query.setParameter("scriptNo", scriptNumber);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Object[]> findDrugsAndPrescriptionsByScriptNumber(int scriptNumber, int demographicNo) {
        Query query = entityManager.createQuery(
                "SELECT d, p FROM Drug d, Prescription p WHERE d.scriptNo = p.id AND d.scriptNo = :scriptNo "
                        + "AND d.demographicId = :demographicNo AND p.demographicId = :demographicNo "
                        + "ORDER BY d.position DESC, d.rxDate DESC, d.id ASC");
        query.setParameter("scriptNo", scriptNumber);
        query.setParameter("demographicNo", demographicNo);
        return query.getResultList();
    }

    @Override
    public int getMaxPosition(int demographicNo) {
        Query query = entityManager.createQuery(
                "SELECT MAX(d.position) FROM " + modelClass.getSimpleName() + " d WHERE d.demographicId = :id");
        query.setParameter("id", demographicNo);
        Integer result = (Integer) query.getSingleResult();
        if (result == null)
            return 0;
        return result;
    }

    @Override
    public Drug findByEverything(String providerNo, int demographicNo, Date rxDate, Date endDate, Date writtenDate,
                                 String brandName, String gcn_SEQNO, String customName, float takeMin, float takeMax, String frequencyCode,
                                 String duration, String durationUnit, String quantity, String unitName, int repeat, Date lastRefillDate,
                                 boolean nosubs, boolean prn, String escapedSpecial, String outsideProviderName, String outsideProviderOhip,
                                 boolean customInstr, Boolean longTerm, boolean customNote, Boolean pastMed,
                                 Boolean patientCompliance, String specialInstruction, String comment, boolean startDateUnknown) {

        Query query = entityManager.createQuery("FROM " + modelClass.getSimpleName()
                + " d WHERE (d.archived = false OR d.archived IS NULL) AND "
                + "d.providerNo = :providerNo AND d.demographicId = :demographicNo AND d.rxDate = :rxDate AND d.endDate = :endDate AND d.writtenDate = :writtenDate AND d.brandName = :brandName AND "
                + "d.gcnSeqNo = :gcnSeqNo AND d.customName = :customName AND d.takeMin = :takemin AND d.takeMax = :takemax AND d.freqCode = :freqCode AND d.duration = :duration AND d.durUnit = :durunit AND d.quantity = :quantity AND d.unitName = :unitName AND d.repeat = :repeat AND "
                + "d.lastRefillDate = :lastRefillDate AND d.noSubs = :nosubs AND d.prn = :prn AND d.special = :special AND d.outsideProviderName = :outsideProviderName AND d.outsideProviderOhip = :outsideProviderOhip AND d.customInstructions = :customInstructions AND d.longTerm = :longTerm AND "
                + "d.customNote = :customNote AND d.pastMed = :pastMed AND d.patientCompliance = :patientCompliance AND d.special_instruction = :specialInstruction AND d.comment = :comment AND d.startDateUnknown = :startDateUnknown");

        query.setParameter("providerNo", providerNo);
        query.setParameter("demographicNo", demographicNo);
        query.setParameter("rxDate", rxDate);
        query.setParameter("endDate", endDate);
        query.setParameter("writtenDate", writtenDate);
        query.setParameter("brandName", brandName);
        query.setParameter("gcnSeqNo", gcn_SEQNO);
        query.setParameter("customName", customName);
        query.setParameter("takemin", takeMin);
        query.setParameter("takemax", takeMax);
        query.setParameter("freqCode", frequencyCode);
        query.setParameter("duration", duration);
        query.setParameter("durunit", durationUnit);
        query.setParameter("quantity", quantity);
        query.setParameter("unitName", unitName);
        query.setParameter("repeat", repeat);
        query.setParameter("lastRefillDate", lastRefillDate);
        query.setParameter("nosubs", nosubs);
        query.setParameter("prn", prn);
        query.setParameter("special", escapedSpecial);
        query.setParameter("outsideProviderName", outsideProviderName);
        query.setParameter("outsideProviderOhip", outsideProviderOhip);
        query.setParameter("customInstructions", customInstr);
        query.setParameter("longTerm", longTerm);
        query.setParameter("customNote", customNote);
        query.setParameter("pastMed", pastMed);
        query.setParameter("patientCompliance", patientCompliance);
        query.setParameter("specialInstruction", specialInstruction);
        query.setParameter("comment", comment);
        query.setParameter("startDateUnknown", startDateUnknown);

        query.setMaxResults(1);
        return getSingleResultOrNull(query);
    }

    /**
     * Selects special and special_instruction fields from drugs table ordered by
     * grugid.
     *
     * @param parameter Name of the column to be queried
     * @param value     Value of the column to be queried
     * @return Returns the drugs found
     */
    @NativeSql("drugs")
    @SuppressWarnings("unchecked")
    @Override
    public List<Object[]> findByParameter(String parameter, String value) {
        if (!FIND_BY_PARAMETER_ALLOWED_COLUMNS.contains(parameter)) {
            throw new IllegalArgumentException("Unsupported parameter: " + parameter);
        }
        String sql = "select special, special_instruction from drugs where " + parameter + " = :value order by drugid desc";
        Query query = entityManager.createNativeQuery(sql);
        query.setParameter("value", value);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Drug> findByRegionBrandDemographicAndProvider(String regionalIdentifier, String brandName,
                                                              int demographicNo, String providerNo) {
        // HQL/JPQL must order by the entity PROPERTY (Drug.id, mapped to column
        // "drugid"), not the raw column name. Hibernate 7's stricter HQL parser
        // rejects the bare "drugid" path with SemanticException "Could not interpret
        // path expression 'drugid'", which propagated up through
        // RxUtil.setSpecialQuantityRepeat and blanked the Rx staging pane whenever a
        // clinician picked a drug. (Contrast the native-SQL query above, where the
        // raw column name "drugid" is correct.)
        Query query = createQuery("d",
                "d.regionalIdentifier = :ri and d.brandName = :bn and d.demographicId = :dn and d.providerNo = :pn order by d.id desc");
        query.setParameter("ri", regionalIdentifier);
        query.setParameter("bn", brandName);
        query.setParameter("dn", demographicNo);
        query.setParameter("pn", providerNo);
        return query.getResultList();
    }

    /**
     * Finds drug by the specified brand name, demographic id and providers number.
     *
     * @param brandName     Brand name to look for
     * @param demographicNo Demographic ID to look for
     * @param providerNo    Provider number to look for
     * @return Returns the drug or null if it's not found.
     */
    @Override
    public Drug findByBrandNameDemographicAndProvider(String brandName, int demographicNo, String providerNo) {
        Query query = createQuery("d",
                "d.brandName = :bn AND d.demographicId = :dn AND d.providerNo = :pn order by d.id desc"); // most recent
        // is the
        // first.);
        query.setParameter("bn", brandName);
        query.setParameter("dn", demographicNo);
        query.setParameter("pn", providerNo);
        query.setMaxResults(1);
        return getSingleResultOrNull(query);
    }

    /**
     * Finds drug by the specified custom drug name, demographic id and providers
     * number.
     *
     * @param customName    Custom drug name to look for
     * @param demographicNo Demographic ID to look for
     * @param providerNo    Provider number to look for
     * @return Returns the drug or null if it's not found.
     */
    @Override
    public Drug findByCustomNameDemographicIdAndProviderNo(String customName, int demographicNo, String providerNo) {
        Query query = createQuery("d",
                "d.customName = :cn AND d.demographicId = :dn AND d.providerNo = :pn order by d.id desc"); // most
        // recent is
        // the first.
        query.setParameter("cn", customName);
        query.setParameter("dn", demographicNo);
        query.setParameter("pn", providerNo);
        query.setMaxResults(1);
        return getSingleResultOrNull(query);
    }

    @SuppressWarnings("unchecked")
    @Override
    public Integer findLastNotArchivedId(String brandName, String genericName, int demographicNo) {
        Query query = entityManager.createQuery(
                "SELECT max(d.id) from Drug d where d.archived = false AND (d.archivedReason IS NULL OR d.archivedReason='')"
                        + " AND d.brandName = :bn AND d.genericName = :gn AND d.demographicId = :dn");
        query.setParameter("bn", brandName);
        query.setParameter("gn", genericName);
        query.setParameter("dn", demographicNo);
        List<Integer> result = query.getResultList();
        if (result.isEmpty())
            return 0;
        return result.get(0);
    }

    @Override
    public Drug findByDemographicIdRegionalIdentifierAndAtcCode(String atcCode, String regionalIdentifier,
                                                                int demographicNo) {
        Query query = createQuery("d",
                "d.archived = true AND d.archivedReason != '' AND d.regionalIdentifier = :rid AND d.demographicId = :dn AND d.atc = :atc ORDER BY d.id DESC");
        query.setParameter("dn", demographicNo);
        query.setParameter("atc", atcCode);
        query.setParameter("rid", regionalIdentifier);
        query.setMaxResults(1);
        return getSingleResultOrNull(query);
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<String> findSpecialInstructions() {
        Query query = entityManager.createQuery(
                "SELECT DISTINCT d.special_instruction from Drug d where d.special_instruction IS NOT NULL");
        return query.getResultList();
    }

    @Override
    public List<Integer> findDemographicIdsUpdatedAfterDate(Date updatedAfterThisDate) {
        String sqlCommand = "select x.demographicId from Drug x where x.lastUpdateDate>?1";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, updatedAfterThisDate);

        @SuppressWarnings("unchecked")
        List<Integer> results = query.getResultList();

        return (results);
    }

    @NativeSql("drugs")
    @Override
    public List<Integer> findNewDrugsSinceDemoKey(String keyName) {

        String sql = "select distinct dr.demographic_no from drugs dr,demographic d,demographicExt e where dr.demographic_no = d.demographic_no and d.demographic_no = e.demographic_no and e.key_val=? and dr.lastUpdateDate > e.value";
        Query query = entityManager.createNativeQuery(sql);
        query.setParameter(1, keyName);
        return query.getResultList();
    }

    @Override
    public List<Drug> findLongTermDrugsByDemographic(Integer demographicId) {
        String sqlCommand = "select x from Drug x where x.demographicId=?1 and x.archived = false and x.longTerm = true"
                + " and (x.cdsCurrentness is null or x.cdsCurrentness = 'CURRENT')";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);

        @SuppressWarnings("unchecked")
        List<Drug> results = query.getResultList();
        return (results);

    }

    /** Legacy rows keep their existing selection; uncertain imported history is never labeled active. */
    private static String currentImportClause(String alias, Boolean archived) {
        return Boolean.FALSE.equals(archived)
                ? " and (" + alias + ".cdsCurrentness is null or " + alias + ".cdsCurrentness = 'CURRENT') " : "";
    }

    /**
     * Finds special instructions that match a given query string.
     *
     * @param spInstructQuery The query string to search for within special instructions.
     *                        The search is case-insensitive and matches substrings.
     * @return A list of special instruction strings that match the query.
     *         Returns an empty list if no matching special instructions are found.
     *         Returns a list of all special instructions if the query is null or empty.
     */
    @Override
    public List<String> findSpecialInstructionsMatching(String spInstructQuery) {
        String query = "SELECT x.special_instruction FROM Drug x WHERE " +
                "x.special_instruction IS NOT NULL AND x.special_instruction LIKE :searchString";

        TypedQuery<String> typedQuery = super.entityManager.createQuery(query, String.class);
        typedQuery.setParameter("searchString", "%" + spInstructQuery + "%");

        return typedQuery.getResultList();
    }

    /**
     * Returns lightweight drug/prescription list DTOs for a demographic, ordered by
     * prescription date descending. Carries 20 fields vs 101 on the full Drug entity.
     *
     * @param demographicId Integer the patient demographic identifier
     * @return List&lt;DrugListItemDTO&gt; ordered by rxDate descending; empty if none found
     * @throws jakarta.persistence.PersistenceException if the underlying query fails
     * @since 2026-04-11
     */
    @Override
    public List<DrugListItemDTO> findDrugDTOsByDemographicId(Integer demographicId) {
        TypedQuery<DrugListItemDTO> query = entityManager.createQuery("""
                SELECT NEW io.github.carlos_emr.carlos.prescript.dto.DrugListItemDTO(
                    d.id, d.demographicId, d.brandName, d.genericName, d.customName,
                    d.dosage, d.route, d.freqCode, d.duration, d.durUnit, d.quantity,
                    d.repeat, d.rxDate, d.endDate, d.lastRefillDate, d.archived,
                    d.longTerm, d.providerNo, d.special, d.scriptNo)
                FROM Drug d
                WHERE d.demographicId = :demoId
                ORDER BY d.rxDate DESC
                """,
                DrugListItemDTO.class);
        query.setParameter("demoId", demographicId);
        return query.getResultList();
    }

}
