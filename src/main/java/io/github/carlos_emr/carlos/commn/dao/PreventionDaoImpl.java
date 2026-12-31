/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * <p>
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.common.collect.Lists;

import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import org.hibernate.Hibernate;

import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.prevention.dto.PreventionListItemDTO;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException;

public class PreventionDaoImpl extends AbstractDaoImpl<Prevention> implements PreventionDao {

    private enum DateScope { TYPE, PATIENT }
    private static final String UNCERTAIN_DATE_CONDITION = """
            AND EXISTS (SELECT provenance.id FROM PreventionExt provenance
                        WHERE provenance.preventionId = p.id AND provenance.keyval = 'cdsDatePrecision')
            AND (p.preventionDate IS NULL OR EXISTS (
                SELECT pd.id FROM PartialDate pd
                WHERE pd.tableName = 4 AND pd.fieldName = 7 AND pd.tableId = p.id
                AND pd.id = (SELECT MAX(latest.id) FROM PartialDate latest
                             WHERE latest.tableName = 4 AND latest.fieldName = 7 AND latest.tableId = p.id)
                AND pd.format IS NOT NULL AND TRIM(pd.format) <> ''))
            """;

    public PreventionDaoImpl() {
        super(Prevention.class);
    }

    @Override
    public Prevention findWithExtensions(Integer id) {
        return entityManager.createQuery("""
                select p from Prevention p left join fetch p.preventionExts where p.id = :id
                """, Prevention.class).setParameter("id", id).getSingleResultOrNull();
    }

    @Override
    public List<Prevention> findByDemographicId(Integer demographicId) {
        return entityManager.createQuery("""
                select p from Prevention p left join fetch p.preventionExts
                where p.demographicId = :patient order by p.id
                """, Prevention.class).setParameter("patient", demographicId).getResultList();
    }

    // The native latest-per-type query and limited sync pages must select the roots first.
    // @BatchSize loads their metadata without altering root order or paginating a collection join.
    private static List<Prevention> initializeExtensions(List<Prevention> rows) {
        for (Prevention row : rows) {
            Hibernate.initialize(row.getPreventionExts());
        }
        return rows;
    }

    /**
     * @return results ordered by lastUpdateDate
     */
    @Override
    public List<Prevention> findByUpdateDateAndId(Date after, int afterId, int limit) {
        var query = entityManager.createQuery("""
                select x from Prevention x
                where x.lastUpdateDate > :after
                  or (x.lastUpdateDate = :after and x.id > :afterId)
                order by x.lastUpdateDate, x.id
                """, Prevention.class);
        query.setParameter("after", after);
        query.setParameter("afterId", afterId);
        setLimit(query, limit);
        return initializeExtensions(query.getResultList());
    }

    @Override
    public List<Prevention> findByUpdateDate(Date updatedAfterThisDateExclusive, int itemsToReturn) {
        String sqlCommand = "select x from " + modelClass.getSimpleName() + " x where x.lastUpdateDate>?1 order by x.lastUpdateDate";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, updatedAfterThisDateExclusive);
        setLimit(query, itemsToReturn);

        @SuppressWarnings("unchecked")
        List<Prevention> results = query.getResultList();
        return initializeExtensions(results);
    }

    @Override
    public List<Prevention> findByDemographicIdAfterDatetime(Integer demographicId, Date dateTime) {
        return entityManager.createQuery("""
                select p from Prevention p left join fetch p.preventionExts
                where p.demographicId = :patient and p.lastUpdateDate >= :after and p.deleted = '0'
                order by p.id
                """, Prevention.class).setParameter("patient", demographicId)
                .setParameter("after", dateTime).getResultList();
    }

    @Override
    public List<Prevention> findByDemographicIdAfterDatetimeExclusive(Integer demographicId, Date dateTime) {
        return entityManager.createQuery("""
                select p from Prevention p left join fetch p.preventionExts
                where p.demographicId = :patient and p.lastUpdateDate > :after and p.deleted = '0'
                order by p.id
                """, Prevention.class).setParameter("patient", demographicId)
                .setParameter("after", dateTime).getResultList();
    }

    @Override
    public List<Prevention> findByProviderDemographicLastUpdateDate(String providerNo, Integer demographicId, Date updatedAfterThisDateExclusive, int itemsToReturn) {
        String sqlCommand = "select x from " + modelClass.getSimpleName() + " x where x.demographicId=?1 and x.providerNo=?2 and x.lastUpdateDate>?3 order by x.lastUpdateDate";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);
        query.setParameter(2, providerNo);
        query.setParameter(3, updatedAfterThisDateExclusive);
        setLimit(query, itemsToReturn);

        @SuppressWarnings("unchecked")
        List<Prevention> results = query.getResultList();
        return initializeExtensions(results);
    }

    @Override
    public List<Integer> findNonDeletedIdsByDemographic(Integer demographicId) {
        String sqlCommand = "select x.id from " + modelClass.getSimpleName() + " x where demographicId=?1 and deleted='0'";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);

        @SuppressWarnings("unchecked")
        List<Integer> results = query.getResultList();

        return (results);
    }

    @Override
    public List<Prevention> findNotDeletedByDemographicId(Integer demographicId) {
        // The extension join changes the plan the single-table query used, which returned rows in
        // demographic-index (id) order; callers such as the BC health passport forms number their
        // date slots in list order, so that order is now stated rather than left to the plan.
        String sqlCommand = "select x from " + modelClass.getSimpleName() + " x left join fetch x.preventionExts where x.demographicId=?1 and x.deleted=?2 order by x.id";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);
        query.setParameter(2, '0');

        @SuppressWarnings("unchecked")
        List<Prevention> results = query.getResultList();

        return (results);
    }

    @Override
    public List<Prevention> findByTypeAndDate(String preventionType, Date startDate, Date endDate) {
        // This legacy query cannot account for unknown membership in a date interval.
        // Check the full type scope before filtering; otherwise undated records disappear.
        requireExactDates(DateScope.TYPE, preventionType);
        String sqlCommand = "select x from " + modelClass.getSimpleName() + " x left join fetch x.preventionExts where x.preventionType=?1 and x.preventionDate>=?2 and x.preventionDate<=?3 and x.deleted='0' and x.refused='0' order by x.preventionDate, x.id";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, preventionType);
        query.setParameter(2, startDate);
        query.setParameter(3, endDate);

        @SuppressWarnings("unchecked")
        List<Prevention> results = query.getResultList();

        return (results);
    }

    @Override
    /**
     * Retrieves a list of Prevention entities by prevention type and demographic number.
     */
    public List<Prevention> findByTypeAndDemoNo(String preventionType, Integer demoNo) {
        String sqlCommand = "select x from " + modelClass.getSimpleName() + " x left join fetch x.preventionExts where x.preventionType=?1 and x.demographicId=?2 and x.deleted='0' order by x.preventionDate asc, x.id";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, preventionType);
        query.setParameter(2, demoNo);

        @SuppressWarnings("unchecked")
        List<Prevention> results = query.getResultList();
        return (results);
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Prevention> findActiveByDemoId(Integer demoId) {
        Query query = entityManager.createQuery("select p from Prevention p left join fetch p.preventionExts "
                + "where p.demographicId = ?1 and p.deleted <> '1' order by p.preventionType, p.preventionDate, p.id");
        query.setParameter(1, demoId);
        return query.getResultList();
    }

    protected static final int HISTORY_BATCH_SIZE = 500;

    /** Each chart contributes to its own history. The merged DAO also includes linked charts. */
    protected Map<Integer, Set<Integer>> historyOwners(List<Integer> heads) {
        Map<Integer, Set<Integer>> owners = new LinkedHashMap<>();
        for (Integer head : heads) owners.put(head, new HashSet<>(Set.of(head)));
        return owners;
    }

    @Override
    public Map<Integer, List<Prevention>> findActiveByDemoIds(List<Integer> demoIds) {
        Map<Integer, List<Prevention>> histories = new LinkedHashMap<>();
        for (Integer id : demoIds) histories.put(id, new ArrayList<>());
        var owners = historyOwners(demoIds);
        // Merges may expand a small schedule past the normal query size. Fetch each
        // chart only once, including its import provenance, then sort in PreventionData.
        for (var charts : Lists.partition(List.copyOf(owners.keySet()), HISTORY_BATCH_SIZE)) {
            var rows = entityManager.createQuery("""
                    select p from Prevention p left join fetch p.preventionExts
                    where p.demographicId in :charts and p.deleted <> '1'
                    """, Prevention.class).setParameter("charts", charts).getResultList();
            for (Prevention row : rows) {
                for (Integer owner : owners.get(row.getDemographicId())) histories.get(owner).add(row);
            }
        }
        return histories;
    }

    @Override
    public List<Prevention> findUniqueByDemographicId(Integer demographicId) {
        // Selecting one row by storage anchors would invent a latest event when intervals overlap.
        requireExactDates(DateScope.PATIENT, demographicId);
        Query query = entityManager.createNativeQuery("SELECT p1.* FROM preventions p1 left join preventions as p2 on p1.prevention_type = p2.prevention_type and p1.demographic_no = p2.demographic_no and p2.deleted='0' and (p1.prevention_date < p2.prevention_date OR (p1.prevention_date = p2.prevention_date and p1.id < p2.id)) where p1.demographic_no = ?1 AND p1.deleted='0' AND p2.id is null ORDER BY p1.prevention_date DESC", Prevention.class);
        query.setParameter(1, demographicId);

        @SuppressWarnings("unchecked")
        List<Prevention> results = query.getResultList();
        return initializeExtensions(results);
    }

    private void requireExactDates(DateScope scope, Object value) {
        if (hasUncertainDates(scope, value)) throw new PreventionDatePrecisionException();
    }

    @Override
    public boolean hasUncertainPreventionDates(Integer demographicId) {
        return demographicId != null && hasUncertainDates(DateScope.PATIENT, demographicId);
    }

    private boolean hasUncertainDates(DateScope scope, Object value) {
        Query uncertain = switch (scope) {
            case TYPE -> entityManager.createQuery("SELECT p.id FROM Prevention p "
                    + "WHERE p.preventionType = ?1 AND p.deleted = '0' AND p.refused = '0' " + UNCERTAIN_DATE_CONDITION);
            case PATIENT -> entityManager.createQuery("SELECT p.id FROM Prevention p "
                    + "WHERE p.demographicId = ?1 AND p.deleted = '0' " + UNCERTAIN_DATE_CONDITION);
        };
        uncertain.setParameter(1, value);
        uncertain.setMaxResults(1);
        return !uncertain.getResultList().isEmpty();
    }

    /**
     * Returns lightweight prevention/immunization list DTOs for a demographic, ordered by
     * prevention date descending. Omits the {@code PreventionExt} collection.
     *
     * @param demographicId Integer the patient demographic identifier
     * @return List&lt;PreventionListItemDTO&gt; ordered by preventionDate descending; empty if none found
     * @since 2026-04-11
     */
    @Override
    public List<PreventionListItemDTO> findPreventionDTOsByDemographicId(Integer demographicId) {
        Query query = entityManager.createQuery("""
                SELECT NEW io.github.carlos_emr.carlos.prevention.dto.PreventionListItemDTO(
                    p.id, p.demographicId, p.preventionType, p.preventionDate,
                    p.creationDate, p.providerNo, p.creatorProviderNo,
                    p.deleted, p.refused, p.never,
                    p.nextDate, p.lastUpdateDate,
                    (SELECT pd.format FROM PartialDate pd
                     WHERE pd.tableName = 4 AND pd.fieldName = 7 AND pd.tableId = p.id
                     AND pd.id = (SELECT MAX(latest.id) FROM PartialDate latest
                                  WHERE latest.tableName = 4 AND latest.fieldName = 7
                                  AND latest.tableId = p.id)),
                    EXISTS (SELECT provenance.id FROM PreventionExt provenance
                            WHERE provenance.preventionId = p.id AND provenance.keyval = 'cdsDatePrecision'))
                FROM Prevention p
                WHERE p.demographicId = :demoId
                ORDER BY p.preventionDate DESC
                """);
        query.setParameter("demoId", demographicId);
        return query.getResultList();
    }


    /** Bounded metadata-only projection. Program scope is checked before loading a prevention type. */
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column> readCdsExportReceiptColumns() {
        return CdsExportNativeMetadataReadSupport.read(entityManager, CdsExportNativeMetadataReadSupport.Table.PREVENTIONS);
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportSourceSchema() {
        return CdsExportPatientTableReadSupport.schema(entityManager, CdsExportPatientTableReadSupport.Plan.PREVENTION_SCOPE);
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long countCdsExportRows(int patient) {
        return CdsExportPatientTableReadSupport.count(entityManager, CdsExportPatientTableReadSupport.Plan.PREVENTION_SCOPE, patient);
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto> findCdsExportRowsAfter(int patient, Long afterId, int limit) {
        return CdsExportPatientTableReadSupport.page(entityManager, CdsExportPatientTableReadSupport.Plan.PREVENTION_SCOPE, patient, afterId, limit);
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public byte[] readCdsExportValueChunk(int patient, long rowId, String column, long offset, int length) {
        return CdsExportPatientTableReadSupport.chunk(entityManager, CdsExportPatientTableReadSupport.Plan.PREVENTION_SCOPE, patient, rowId, column, offset, length);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.SortedMap<Integer, Integer> readCdsExportProgramRestrictions(int patient) {
        return CdsExportPatientTableReadSupport.preventionProgramRestrictions(entityManager, patient);
    }
    // Program-restricted rows are not refused here: every CDS export reader of these rows reads
    // the restrictions first in their own transaction, authorizes each program live, and proves
    // the same restrictions inside the source snapshot before it reads a row
    // (CdsExportPreventionAccessService.Scope).

    /** Explicit patient-owned immunization selection; no unselected prevention payload is read. */
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly=true, propagation=org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long countCdsExportPreventionRows(int patient, java.util.Set<Integer> selected){return CdsExportPatientTableReadSupport.preventionCount(entityManager, CdsExportPatientTableReadSupport.Plan.PREVENTIONS_FULL, patient, selected); }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly=true, propagation=org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto> findCdsExportPreventionRowsAfter(int patient, java.util.Set<Integer> selected, Long after, int limit){return CdsExportPatientTableReadSupport.preventionPage(entityManager, CdsExportPatientTableReadSupport.Plan.PREVENTIONS_FULL, patient, selected, after, limit); }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly=true, propagation=org.springframework.transaction.annotation.Propagation.MANDATORY)
    public byte[] readCdsExportPreventionChunk(int patient, java.util.Set<Integer> selected, long row, String column, long offset, int length){return CdsExportPatientTableReadSupport.preventionChunk(entityManager, CdsExportPatientTableReadSupport.Plan.PREVENTIONS_FULL, patient, selected, row, column, offset, length); }

    @Override
    public Prevention findForUpdate(Integer id) {
        // What this transaction has changed itself would be lost by the refresh.
        entityManager.flush();
        Prevention prevention = entityManager.find(Prevention.class, id, LockModeType.PESSIMISTIC_WRITE);
        // An object that this transaction read before keeps its old values when it is only locked.
        if (prevention != null) {
            entityManager.refresh(prevention, LockModeType.PESSIMISTIC_WRITE);
        }
        return prevention;
    }
}
