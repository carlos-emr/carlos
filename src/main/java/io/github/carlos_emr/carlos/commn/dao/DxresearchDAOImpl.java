/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

/*
 * To change this template, choose Tools | Templates
 * and open the template in the editor.
 */

package io.github.carlos_emr.carlos.commn.dao;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.text.SimpleDateFormat;
import java.util.Map;

import jakarta.persistence.Query;
import jakarta.persistence.LockModeType;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.NativeSql;
import io.github.carlos_emr.carlos.commn.model.AbstractCodeSystemModel;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DxRegistedPTInfo;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import io.github.carlos_emr.carlos.dxresearch.bean.dxCodeSearchBean;
import io.github.carlos_emr.carlos.dxresearch.bean.dxQuickListItemsHandler;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * @author toby
 */
@Repository
@SuppressWarnings("unchecked")
public class DxresearchDAOImpl extends AbstractDaoImpl<Dxresearch> implements DxresearchDAO {

    /** Ids per DELETE in {@link #removeAllAssociationEntries()}, well within any statement parameter limit. */
    private static final int ASSOCIATION_DELETE_CHUNK = 1000;

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column> readCdsExportReceiptColumns() {
        return CdsExportNativeMetadataReadSupport.read(entityManager, CdsExportNativeMetadataReadSupport.Table.DISEASE_REGISTRY);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportSourceSchema() {
        return CdsExportPatientTableReadSupport.schema(entityManager, CdsExportPatientTableReadSupport.Plan.DISEASE_REGISTRY);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long countCdsExportRows(int patient) {
        return CdsExportPatientTableReadSupport.count(entityManager, CdsExportPatientTableReadSupport.Plan.DISEASE_REGISTRY, patient);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto> findCdsExportRowsAfter(int patient, Long afterId, int limit) {
        return CdsExportPatientTableReadSupport.page(entityManager, CdsExportPatientTableReadSupport.Plan.DISEASE_REGISTRY, patient, afterId, limit);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public byte[] readCdsExportValueChunk(int patient, long rowId, String column, long offset, int length) {
        return CdsExportPatientTableReadSupport.chunk(entityManager, CdsExportPatientTableReadSupport.Plan.DISEASE_REGISTRY, patient, rowId, column, offset, length);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public List<io.github.carlos_emr.carlos.commn.dto.CdsExportDiagnosisCodeReferenceDto> readCdsExportDiagnosisCodeReferences(int patient) {
        return CdsExportDiagnosisCodeReadSupport.read(entityManager, patient);
    }

    @Override
    public List<CdmPatientRow> findActiveCdmPatients(List<String> codes) {
        if (codes.isEmpty()) throw new IllegalArgumentException("At least one diagnosis code is required");
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery("SELECT de.demographic_no,de.provider_no,d.dxresearch_code"
                        + " FROM dxresearch d,demographic de WHERE de.demographic_no=d.demographic_no"
                        + " AND d.dxresearch_code IN (:codes) AND d.status='A' AND de.patient_status='AC' ORDER BY de.demographic_no", Object[].class)
                .setParameter("codes", codes).getResultList();
        return rows.stream().map(row -> new CdmPatientRow(String.valueOf(row[0]),
                org.apache.commons.lang3.StringUtils.trimToEmpty((String) row[1]),
                org.apache.commons.lang3.StringUtils.trimToEmpty((String) row[2]))).toList();
    }
    private static final Logger logger = MiscUtils.getLogger();

    private DemographicDao demographicDao;
    private QuickListDao quickListDao;
    private CodeSystemDaoResolver codeSystemDaoResolver;

    public DxresearchDAOImpl() {
        super(Dxresearch.class);
    }

    @Autowired(required = false)
    public void setDemographicDao(DemographicDao demographicDao) {
        this.demographicDao = demographicDao;
    }

    @Autowired(required = false)
    public void setQuickListDao(QuickListDao quickListDao) {
        this.quickListDao = quickListDao;
    }

    @Autowired(required = false)
    public void setCodeSystemDaos(Icd9Dao icd9Dao, Icd10Dao icd10Dao, IchppccodeDao ichppccodeDao,
                                  DiagnosticCodeDao diagnosticCodeDao, SnomedCoreDao snomedCoreDao) {
        this.codeSystemDaoResolver = new CodeSystemDaoResolver(
                icd9Dao, icd10Dao, ichppccodeDao, diagnosticCodeDao, snomedCoreDao);
    }

    void setCodeSystemDaoResolver(CodeSystemDaoResolver codeSystemDaoResolver) {
        this.codeSystemDaoResolver = codeSystemDaoResolver;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public List<DxRegistedPTInfo> getPatientRegisted(List<Dxresearch> dList, List<String> doctorList) {
        if (demographicDao == null) {
            throw new IllegalStateException("DemographicDao is required for getPatientRegisted");
        }

        List<DxRegistedPTInfo> rList = new ArrayList<DxRegistedPTInfo>();
        SimpleDateFormat startDateFormat = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        SimpleDateFormat updateDateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT);


        Iterator<Dxresearch> i = dList.listIterator();
        while (i.hasNext()) {

            Dxresearch dxres = i.next();
            Integer demographicNo = dxres.getDemographicNo();

            Demographic demo = demographicDao.getClientByDemographicNo(demographicNo);

            if (demo != null) {
                String demoprovider = demo.getProviderNo();
                boolean isDoctorPatient = false;
                // if patient's doctor is not in the doctor's list then skip, "*" means all doctor
                Iterator<String> j = doctorList.listIterator();
                while (j.hasNext()) {
                    String providerNo = j.next();
                    if (providerNo.equalsIgnoreCase("*") || providerNo.equalsIgnoreCase(demoprovider)) {
                        isDoctorPatient = true;
                        break;
                    }
                }


                if (isDoctorPatient && demo.getPatientStatus().equalsIgnoreCase("AC"))
                    rList.add(new DxRegistedPTInfo(demo.getFirstName(), demo.getLastName(), demo.getSex(),
                            demo.getYearOfBirth() + "-" + demo.getMonthOfBirth() + "-" + demo.getDateOfBirth(),
                            demo.getPhone(), demo.getHin(), dxres.getCodingSystem(), dxres.getDxresearchCode(),
                            startDateFormat.format(dxres.getStartDate()),
                            updateDateFormat.format(dxres.getUpdateDate()),
                            dxres.getStatus().toString()));
            }
        }

        if (rList != null && rList.size() > 0) {
            return rList;
        } else {
            return null;
        }
    }


    public List<DxRegistedPTInfo> patientRegistedDistincted(List<dxCodeSearchBean> searchItems, List<String> doctorList) {
        List<Dxresearch> dList = null;
        List<dxCodeSearchBean> listItems = searchItems;
        String HQL = "";

        Query query = null;
        if (listItems != null && listItems.size() > 0) {
            Map<String, Object> params = new HashMap<>();
            HQL = "SELECT dxres FROM Dxresearch dxres WHERE ";
            int idx = 0;
            Iterator<dxCodeSearchBean> ite = listItems.listIterator();
            while (ite.hasNext()) {
                dxCodeSearchBean bean = ite.next();
                String codeSysParam = "codeSys" + idx;
                String codeParam = "code" + idx;
                HQL += "dxres.codingSystem = :" + codeSysParam + " AND dxres.dxresearchCode = :" + codeParam;
                params.put(codeSysParam, bean.getType());
                params.put(codeParam, bean.getDxSearchCode());
                if (ite.hasNext()) {
                    HQL += " OR ";
                }
                idx++;
            }
            HQL += " GROUP BY dxres.demographicNo ORDER BY dxres.updateDate asc";
            query = entityManager.createQuery(HQL);
            params.forEach(query::setParameter);
        } else {
            HQL = "SELECT dxres FROM Dxresearch dxres GROUP BY dxres.demographicNo ORDER BY dxres.updateDate asc";
            query = entityManager.createQuery(HQL);
        }

        dList = query.getResultList();

        if (dList != null && dList.size() > 0) {
            return getPatientRegisted(dList, doctorList);
        } else {
            return null;
        }
    }


    public List<DxRegistedPTInfo> patientRegistedAll(List<dxCodeSearchBean> searchItems, List<String> doctorList) {
        List<Dxresearch> dList = null;
        List<dxCodeSearchBean> listItems = searchItems;
        String HQL = "";
        Query query = null;
        if (listItems != null && listItems.size() > 0) {
            Map<String, Object> params = new HashMap<>();
            HQL = "SELECT dxres FROM Dxresearch dxres WHERE ";
            int idx = 0;
            Iterator<dxCodeSearchBean> ite = listItems.listIterator();
            while (ite.hasNext()) {
                dxCodeSearchBean bean = ite.next();
                String codeSysParam = "codeSys" + idx;
                String codeParam = "code" + idx;
                HQL += "dxres.codingSystem = :" + codeSysParam + " AND dxres.dxresearchCode = :" + codeParam;
                params.put(codeSysParam, bean.getType());
                params.put(codeParam, bean.getDxSearchCode().trim());
                if (ite.hasNext()) {
                    HQL += " OR ";
                }
                idx++;
            }
            HQL += " ORDER BY dxres.demographicNo asc, dxres.updateDate asc";
            query = entityManager.createQuery(HQL);
            params.forEach(query::setParameter);
        } else {
            HQL = "SELECT dxres FROM Dxresearch dxres ORDER BY dxres.demographicNo asc, dxres.updateDate asc";
            query = entityManager.createQuery(HQL);
        }

        dList = query.getResultList();

        if (dList != null && dList.size() > 0) {
            //Iterator i = dList.listIterator();
            //while (i.hasNext())

            return getPatientRegisted(dList, doctorList);
        } else {
            return null;
        }
    }

    /**
     * Returns registry records whose status is active ({@code 'A'}).
     *
     * @param searchItems optional diagnosis-code filters
     * @param doctorList provider numbers used to limit patients; {@code "*"} includes all providers
     * @return matching registry patient information, or {@code null} when no records match
     */
    public List<DxRegistedPTInfo> patientRegistedActive(List<dxCodeSearchBean> searchItems, List<String> doctorList) {
        return patientRegistedStatus('A', searchItems, doctorList);
    }

    /**
     * Returns registry records whose status is resolved ({@code 'C'}).
     *
     * @param searchItems optional diagnosis-code filters
     * @param doctorList provider numbers used to limit patients; {@code "*"} includes all providers
     * @return matching registry patient information, or {@code null} when no records match
     */
    public List<DxRegistedPTInfo> patientRegistedResolve(List<dxCodeSearchBean> searchItems, List<String> doctorList) {
        return patientRegistedStatus('C', searchItems, doctorList);
    }

    /**
     * Returns registry records whose status is deleted ({@code 'D'}).
     *
     * @param searchItems optional diagnosis-code filters
     * @param doctorList provider numbers used to limit patients; {@code "*"} includes all providers
     * @return matching registry patient information, or {@code null} when no records match
     */
    public List<DxRegistedPTInfo> patientRegistedDeleted(List<dxCodeSearchBean> searchItems, List<String> doctorList) {
        return patientRegistedStatus('D', searchItems, doctorList);
    }

    /**
     * Returns registry records matching one entity-level status code.
     *
     * @param status registry status stored by {@link Dxresearch}, normally {@code 'A'}, {@code 'C'}, or {@code 'D'}
     * @param searchItems optional diagnosis-code filters
     * @param doctorList provider numbers used to limit patients; {@code "*"} includes all providers
     * @return matching registry patient information, or {@code null} when no records match
     */
    private List<DxRegistedPTInfo> patientRegistedStatus(Character status, List<dxCodeSearchBean> searchItems, List<String> doctorList) {
        List<Dxresearch> dList = null;

        List<dxCodeSearchBean> listItems = searchItems;
        String HQL = "";

        Query query = null;
        if (listItems != null && listItems.size() > 0) {
            Map<String, Object> params = new HashMap<>();
            HQL = "SELECT dxres FROM Dxresearch dxres WHERE (";
            int idx = 0;
            Iterator<dxCodeSearchBean> ite = listItems.listIterator();
            while (ite.hasNext()) {
                dxCodeSearchBean bean = ite.next();
                String codeSysParam = "codeSys" + idx;
                String codeParam = "code" + idx;
                HQL += "dxres.codingSystem = :" + codeSysParam + " AND dxres.dxresearchCode = :" + codeParam;
                params.put(codeSysParam, bean.getType());
                params.put(codeParam, bean.getDxSearchCode());
                if (ite.hasNext()) {
                    HQL += " OR ";
                }
                idx++;
            }
            if (listItems.size() > 0)
                HQL += ") AND ";

            HQL += "dxres.status = :status ORDER BY dxres.demographicNo asc, dxres.updateDate asc";
            params.put("status", status);
            query = entityManager.createQuery(HQL);
            params.forEach(query::setParameter);
        } else {
            HQL = "SELECT dxres FROM Dxresearch dxres WHERE dxres.status = :status ORDER BY dxres.demographicNo asc, dxres.updateDate asc";
            query = entityManager.createQuery(HQL);
            query.setParameter("status", status);
        }
        dList = query.getResultList();


        if (dList != null && dList.size() > 0) {
            //Iterator i = dList.listIterator();
            //while (i.hasNext())

            return getPatientRegisted(dList, doctorList);
        } else {
            return null;
        }
    }

    public List<dxCodeSearchBean> getQuickListItems(String quickListName) {
        if (quickListDao == null) {
            throw new IllegalStateException("QuickListDao is required");
        }

        List<dxCodeSearchBean> listItems = new ArrayList<dxCodeSearchBean>();
        listItems.addAll(new dxQuickListItemsHandler(quickListDao, quickListName).getDxQuickListItemsVector());
        return listItems;
    }

    public List<Dxresearch> getDxResearchItemsByPatient(Integer demographicNo) {
        String hql = "select d from Dxresearch d where d.demographicNo=?1";
        Query query = entityManager.createQuery(hql);
        query.setParameter(1, demographicNo);


        List<Dxresearch> items = query.getResultList();

        return items;
    }

    public void save(Dxresearch d) {
        if (d.getId() != null && d.getId().intValue() > 0) {
            merge(d);
        } else {
            persist(d);
        }

    }

    public List<Dxresearch> getByDemographicNo(int demographicNo) {
        String hql = "select d from Dxresearch d where d.demographicNo=?1 and d.status='A'";
        Query query = entityManager.createQuery(hql);
        query.setParameter(1, demographicNo);


        List<Dxresearch> items = query.getResultList();

        return items;
    }

    public List<Dxresearch> find(int demographicNo, String codeType, String code) {
        String hql = "select d from Dxresearch d where d.demographicNo=?1 and d.codingSystem=?2 and d.dxresearchCode=?3 order by d.updateDate desc";
        Query query = entityManager.createQuery(hql);
        query.setParameter(1, demographicNo);
        query.setParameter(2, codeType);
        query.setParameter(3, code);

        @SuppressWarnings("unchecked")
        List<Dxresearch> items = query.getResultList();

        return items;
    }

    public List<Dxresearch> findActive(String codeType, String code) {
        String hql = "select d from Dxresearch d where d.status='A' and d.codingSystem=?1 and d.dxresearchCode=?2 order by d.updateDate desc";
        Query query = entityManager.createQuery(hql);
        query.setParameter(1, codeType);
        query.setParameter(2, code);

        @SuppressWarnings("unchecked")
        List<Dxresearch> items = query.getResultList();

        return items;
    }


    public boolean entryExists(int demographicNo, String codeType, String code) {
        String hql = "select d from Dxresearch d where d.demographicNo=?1 and d.codingSystem=?2 and d.dxresearchCode=?3";
        Query query = entityManager.createQuery(hql);
        query.setParameter(1, demographicNo);
        query.setParameter(2, codeType);
        query.setParameter(3, code);

        @SuppressWarnings("unchecked")
        List<Dxresearch> items = query.getResultList();

        return !items.isEmpty();
    }

    /**
     * A manual entry survives a rebuild. For a generated entry, lock just its primary key through
     * chart commit so the rebuild must see the certain issue on its closing read. If deletion is
     * already in progress, never wait with the note lock held: insert under a fresh id instead.
     * READ_COMMITTED at the outer save avoids stale snapshot conflicts on MariaDB 11.8.
     */
    @Override
    @NativeSql("dxresearch")
    public boolean reuseEntry(Dxresearch requested) {
        List<Object[]> candidates = entityManager.createQuery(
                "select d.dxresearchNo, d.association from Dxresearch d where d.demographicNo = :patient"
                        + " and d.codingSystem = :system and d.dxresearchCode = :code order by d.association, d.dxresearchNo",
                Object[].class)
                .setParameter("patient", requested.getDemographicNo())
                .setParameter("system", requested.getCodingSystem())
                .setParameter("code", requested.getDxresearchCode())
                .getResultList();
        for (Object[] row : candidates) {
            if ((Byte) row[1] == 0) {
                return true;
            }
            List<Dxresearch> locked = entityManager.createNativeQuery(
                    "select * from dxresearch where dxresearch_no = ?1 and demographic_no = ?2"
                            + " and coding_system = ?3 and dxresearch_code = ?4 for update skip locked", Dxresearch.class)
                    .setParameter(1, row[0])
                    .setParameter(2, requested.getDemographicNo())
                    .setParameter(3, requested.getCodingSystem())
                    .setParameter(4, requested.getDxresearchCode())
                    .getResultList();
            if (!locked.isEmpty()) {
                if (requested.getAssociation() == 0) {
                    locked.getFirst().setAssociation((byte) 0);
                }
                return true;
            }
        }
        return false;
    }

    public boolean activeEntryExists(int demographicNo, String codeType, String code) {
        String hql = "select d from Dxresearch d where d.status='A' and d.demographicNo=?1 and d.codingSystem=?2 and d.dxresearchCode=?3";
        Query query = entityManager.createQuery(hql);
        query.setParameter(1, demographicNo);
        query.setParameter(2, codeType);
        query.setParameter(3, code);


        List<Dxresearch> items = query.getResultList();

        return !items.isEmpty();
    }

    @Override
    public Integer persistActiveIfAbsent(Dxresearch diagnosis) {
        // A patient row exists even when no matching diagnosis does. Lock it through
        // the inherited DAO transaction so concurrent dashboard additions serialize.
        if (entityManager.find(Demographic.class, diagnosis.getDemographicNo(), LockModeType.PESSIMISTIC_WRITE) == null) {
            return null;
        }
        Query query = entityManager.createQuery("select d from Dxresearch d where d.status='A'"
                + " and d.demographicNo=?1 and d.codingSystem=?2 and d.dxresearchCode=?3");
        query.setParameter(1, diagnosis.getDemographicNo());
        query.setParameter(2, diagnosis.getCodingSystem());
        query.setParameter(3, diagnosis.getDxresearchCode());
        // A locking read also observes committed additions under REPEATABLE READ.
        query.setLockMode(LockModeType.PESSIMISTIC_WRITE);
        if (!query.getResultList().isEmpty()) return null;
        diagnosis.setStatus('A');
        entityManager.persist(diagnosis);
        entityManager.flush();
        return diagnosis.getId();
    }

    /**
     * Deletes the registry entries an issue association added ({@code association = 1}).
     *
     * <p>The rows are found by a plain read and deleted by primary key, in chunks. {@code association} has no index,
     * so a DELETE that filters on it scans the table and, on MariaDB's default REPEATABLE READ, locks every row of
     * {@code dxresearch} until the caller's transaction ends: while the association rebuild ran, every diagnosis
     * saved from a chart waited on it. Deleting by key locks only the rows deleted. The {@code association}
     * condition is kept on the delete, so a row changed since the read is left alone.</p>
     *
     * <p>The association rebuild reads the ids with its matches instead ({@link #findAssociationEntryIds()}) and
     * deletes those ({@link #removeAssociationEntries}), so an entry a chart adds after it read them is kept.</p>
     */
    public void removeAllAssociationEntries() {
        removeAssociationEntries(findAssociationEntryIds());
    }

    @Override
    public List<Integer> findAssociationEntryIds() {
        // association is a numeric flag: Hibernate 6+ refuses to compare it with the text '1'.
        return entityManager.createQuery(
                "select dx.dxresearchNo from Dxresearch dx where dx.association = 1", Integer.class).getResultList();
    }

    @Override
    public List<AssociationEntry> findAssociationEntries() {
        List<Object[]> rows = entityManager.createQuery(
                "select dx.dxresearchNo, dx.demographicNo, dx.dxresearchCode, dx.codingSystem from Dxresearch dx"
                        + " where dx.association = 1 order by dx.dxresearchNo", Object[].class).getResultList();
        List<AssociationEntry> entries = new ArrayList<>(rows.size());
        for (Object[] row : rows) {
            entries.add(new AssociationEntry((Integer) row[0], (Integer) row[1], (String) row[2], (String) row[3]));
        }
        return entries;
    }

    @Override
    public void removeAssociationEntries(Collection<Integer> entryIds) {
        List<Integer> ids = new ArrayList<>(entryIds);
        for (int from = 0; from < ids.size(); from += ASSOCIATION_DELETE_CHUNK) {
            List<Integer> chunk = ids.subList(from, Math.min(ids.size(), from + ASSOCIATION_DELETE_CHUNK));
            entityManager.createQuery("delete from Dxresearch dx where dx.dxresearchNo in (:ids) and dx.association = 1")
                    .setParameter("ids", chunk)
                    .executeUpdate();
        }
    }

    @SuppressWarnings("unchecked")
    public List<Dxresearch> findByDemographicNoResearchCodeAndCodingSystem(Integer demographicNo, String dxresearchCode, String codingSystem) {
        Query query = entityManager.createQuery("FROM Dxresearch d WHERE d.demographicNo = ?1 AND d.dxresearchCode = ?2 and (d.status = 'A' or d.status = 'C') and d.codingSystem = ?3");
        query.setParameter(1, demographicNo);
        query.setParameter(2, dxresearchCode);
        query.setParameter(3, codingSystem);
        return query.getResultList();
    }

    @Override
    public Dxresearch findForUpdate(Integer id) {
        Dxresearch entry = entityManager.find(Dxresearch.class, id);
        if (entry != null) {
            // Under REPEATABLE READ a plain read answers from the first read of the transaction. This one does not.
            entityManager.refresh(entry, LockModeType.PESSIMISTIC_WRITE);
        }
        return entry;
    }

    public List<Object[]> getDataForInrReport(Date fromDate, Date toDate) {
        String sql = "SELECT d, m, dx FROM Demographic d, Measurement m, Dxresearch dx WHERE m.demographicId = dx.demographicNo AND dx.status != 'D' AND dx.codingSystem = 'icd9' AND (dx.dxresearchCode = '42731' OR dx.dxresearchCode = 'V5861' OR dx.dxresearchCode = 'V1251') AND m.demographicId = d.demographicNo AND m.type = 'INR' AND m.dateObserved >= ?1 AND m.dateObserved <= ?2 ORDER BY d.lastName, d.firstName, m.dateObserved";
        Query q = entityManager.createQuery(sql);
        q.setParameter(1, fromDate);
        q.setParameter(2, toDate);
        return q.getResultList();
    }

    public Integer countResearches(String researchCode, Date sdate, Date edate) {
        String sql = "SELECT DISTINCT x.demographicNo FROM Dxresearch x, Demographic d " +
                "WHERE x.dxresearchCode = ?1" +
                "AND x.demographicNo = d.id " +
                "AND x.updateDate >= ?2" +
                "AND x.updateDate <= ?3" +
                "AND x.status <> 'D'";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, researchCode);
        query.setParameter(2, sdate);
        query.setParameter(3, edate);

        List<Integer> ids = query.getResultList();
        return ids.size();
    }

    public Integer countBillingResearches(String researchCode, String diagCode, String creator, Date sdate, Date edate) {
        String sql = "SELECT DISTINCT x.demographicNo FROM Dxresearch x, Billing b, BillingDetail bd " +
                "WHERE x.status <> 'D' " +
                "AND x.dxresearchCode= ?1" +
                "AND x.demographicNo = b.demographicNo " +
                "AND b.id = bd.billingNo " +
                "AND bd.diagnosticCode = ?2" +
                "AND b.creator = ?3" +
                "AND b.billingDate >= ?4" +
                "AND b.billingDate <= ?5" +
                "AND b.status != 'D' " +
                "AND bd.status != 'D'";

        Query query = entityManager.createQuery(sql);
        query.setParameter(1, researchCode);
        query.setParameter(2, diagCode);
        query.setParameter(3, creator);
        query.setParameter(4, sdate);
        query.setParameter(5, edate);

        List<Integer> ids = query.getResultList();
        return ids.size();
    }

    @NativeSql
    public List<Object[]> findResearchAndCodingSystemByDemographicAndCondingSystem(String codingSystem, String demographicNo) {
        // Validate codingSystem against allowed values to prevent SQL injection
        // Using the same enum validation as in getDescription() method
        try {
            // This will throw IllegalArgumentException if codingSystem is not valid
            AbstractCodeSystemDaoImpl.codingSystem.valueOf(codingSystem);
        } catch (IllegalArgumentException e) {
            logger.error("Invalid coding system provided: " + codingSystem);
            return new ArrayList<>();
        }
        
        // Now that codingSystem is validated, we can safely use it for table/column names
        // Use parameterized query for demographicNo to prevent SQL injection
        String sql = "select d.start_date, d.update_date, c.description, c." + codingSystem + ", d.dxresearch_no, d.status,d.providerNo from dxresearch d, " + codingSystem + " c " +
                "where d.dxresearch_code=c." + codingSystem + " and d.status<>'D' and d.demographic_no = ?1 and d.coding_system = ?2"
                + " order by d.start_date desc, d.update_date desc";
        Query query = entityManager.createNativeQuery(sql);
        query.setParameter(1, demographicNo);
        query.setParameter(2, codingSystem);
        return query.getResultList();
    }


    public List<Dxresearch> getByDemographicNoSince(int demographicNo, Date lastUpdateDate) {
        String hql = "select d from Dxresearch d where d.demographicNo=?1 and d.updateDate > ?2";
        Query query = entityManager.createQuery(hql);
        query.setParameter(1, demographicNo);
        query.setParameter(2, lastUpdateDate);

        @SuppressWarnings("unchecked")
        List<Dxresearch> items = query.getResultList();

        return items;
    }

    //for integrator
    public List<Integer> getByDemographicNoSince(Date lastUpdateDate) {
        String hql = "select d.demographicNo from Dxresearch d where d.updateDate > ?1";
        Query query = entityManager.createQuery(hql);
        query.setParameter(1, lastUpdateDate);

        @SuppressWarnings("unchecked")
        List<Integer> items = query.getResultList();

        return items;
    }

    @SuppressWarnings("unchecked")
    public List<Dxresearch> findNonDeletedByDemographicNo(Integer demographicNo) {
        Query query = entityManager.createQuery("FROM Dxresearch d WHERE d.demographicNo = ?1 and (d.status = 'A' or d.status = 'C')");
        query.setParameter(1, demographicNo);

        return query.getResultList();
    }

    public String getDescription(String codingSystem, String code) {
        if (codeSystemDaoResolver == null) {
            return null;
        }
        String description = null;
        try {
            Class<?> daoClass = AbstractCodeSystemDao.getDaoName(AbstractCodeSystemDaoImpl.codingSystem.valueOf(codingSystem));
            AbstractCodeSystemDao<AbstractCodeSystemModel<?>> csDao = codeSystemDaoResolver.resolve(daoClass);

            if (code != null && !code.isEmpty()) {
                AbstractCodeSystemModel<?> codingSystemEntity = csDao.findByCode(code);
                description = codingSystemEntity.getDescription();
            }
        } catch (Exception e) {
            logger.error("error getting description", e);
        }
        return description;
    }
}
