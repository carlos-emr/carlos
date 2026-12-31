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

import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.form.LegacyFormColumns;
import io.github.carlos_emr.carlos.form.LegacyFormColumns.Column;
import io.github.carlos_emr.carlos.util.NativeQueryValues;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import jakarta.persistence.Tuple;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.CacheManager;
import org.springframework.cache.Cache;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class EncounterFormDaoImpl extends AbstractDaoImpl<EncounterForm> implements EncounterFormDao {

    public EncounterFormDaoImpl() {
        super(EncounterForm.class);
    }

    private String requireTable(String table) {
        if (table == null || !table.matches("[a-zA-Z][a-zA-Z0-9_]*")
                || (!Set.of("form", "formGrowth0_36").contains(table) && findByFormTable(table).isEmpty())) {
            throw new UnknownEncounterFormTableException();
        }
        return table;
    }

    @Override
    public List<HistoryRow> findPatientHistory(String table, String demographicNo, boolean grouped) {
        String trusted = requireTable(table);
        boolean xml = "form".equals(trusted);
        String sql;
        if (xml) {
            sql = "SELECT form_no, demographic_no, CAST(form_date AS DATE), CAST(form_date AS DATE) FROM form WHERE demographic_no=?1 ORDER BY form_no DESC";
        } else if (grouped) {
            // Retain the original per-day grouping and independent ID/timestamp maxima.
            sql = "SELECT max(ID), demographic_no, CAST(formCreated AS DATE), max(formEdited) FROM " + trusted
                    + " WHERE demographic_no=?1 GROUP BY date(formEdited)";
        } else {
            sql = "SELECT ID, demographic_no, CAST(formCreated AS DATE), formEdited FROM " + trusted
                    + " WHERE demographic_no=?1 ORDER BY ID DESC";
        }
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery(sql, Object[].class)
                .setParameter(1, demographicNo).getResultList();
        return rows.stream().map(row -> new HistoryRow(((Number) row[0]).intValue(),
                ((Number) row[1]).intValue(), NativeQueryValues.asDate(row[2]), NativeQueryValues.asDate(row[3]))).toList();
    }

    @Override
    // S2077: requireTable admits only registry-approved ASCII identifiers; patient/name are bound.
    @SuppressWarnings("java:S2077")
    public String findLatestPatientFormId(String table, String demographicNo, String legacyFormName, boolean byEdited) {
        String trusted = requireTable(table);
        boolean xml = "form".equals(trusted);
        String sql = "SELECT " + (xml ? "form_no" : "ID") + " FROM " + trusted + " WHERE demographic_no=?1"
                + (xml ? " AND form_name=?2 ORDER BY form_no DESC" : byEdited ? " ORDER BY formEdited DESC, ID DESC" : " ORDER BY ID DESC");
        Query query = entityManager.createNativeQuery(sql).setParameter(1, demographicNo).setMaxResults(1);
        if (xml) query.setParameter(2, legacyFormName);
        List<?> rows = query.getResultList();
        return rows.isEmpty() ? "0" : rows.get(0).toString();
    }

    @Override
    // S2077: requireTable validates the only variable identifier; the patient value is bound.
    @SuppressWarnings("java:S2077")
    public HistoryRow findNewestPatientHistory(String table, String demographicNo) {
        String trusted = requireTable(table);
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery("SELECT ID,demographic_no,CAST(formCreated AS DATE),formEdited FROM "
                + trusted + " WHERE demographic_no=?1 ORDER BY ID DESC", Object[].class)
                .setParameter(1, demographicNo).setMaxResults(1).getResultList();
        if (rows.isEmpty()) return null;
        Object[] row = rows.get(0);
        return new HistoryRow(((Number) row[0]).intValue(), ((Number) row[1]).intValue(),
                NativeQueryValues.asDate(row[2]), NativeQueryValues.asDate(row[3]));
    }

    /** Keep the approved table, its physical columns and the operation's fixed predicate together. */
    private record PatientProjection(String table, List<Column> columns, String statement) { }

    private PatientProjection patientProjection(String table, boolean importing) {
        String trusted = importing ? importTable(table) : requireTable(table);
        var columns = LegacyFormColumns.read(entityManager, trusted);
        String predicate = importing ? "demographic_no=? AND formEdited=? FOR UPDATE" : "ID=? AND demographic_no=?";
        return new PatientProjection(trusted, columns, "SELECT " + LegacyFormColumns.projection(entityManager, columns)
                + " FROM " + trusted + " WHERE " + predicate);
    }

    @Override
    // S2077: requireTable validates the only variable identifier; the patient value is bound.
    @SuppressWarnings("java:S2077")
    public HistoryRow findShortcutLatestPatientHistory(String table, String demographicNo) {
        String trusted = requireTable(table);
        if ("form".equals(trusted)) {
            throw new IllegalArgumentException("Legacy form table does not support formEdited shortcut ordering");
        }
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery(
                "SELECT ID,demographic_no,CAST(formCreated AS DATE),formEdited FROM " + trusted
                        + " WHERE demographic_no=?1"
                        + " ORDER BY CASE WHEN formEdited IS NULL THEN 1 ELSE 0 END, formEdited DESC, ID DESC",
                Object[].class)
                .setParameter(1, demographicNo).setMaxResults(1).getResultList();
        if (rows.isEmpty()) return null;
        Object[] row = rows.get(0);
        return new HistoryRow(((Number) row[0]).intValue(), ((Number) row[1]).intValue(),
                NativeQueryValues.asDate(row[2]), NativeQueryValues.asDate(row[3]));
    }

    @Override
    public Map<String, String> findPatientRecord(String table, int id, int demographicNo) {
        var projection = patientProjection(table, false);
        var row = (Tuple) entityManager.createNativeQuery(projection.statement(), Tuple.class)
                .setParameter(1, id).setParameter(2, demographicNo).getSingleResultOrNull();
        if (row == null) return null;
        Map<String, String> result = new LinkedHashMap<>();
        for (var column : projection.columns()) result.put(column.name(), Objects.toString(row.get(column.name()), null));
        return result;
    }

    private String importTable(String table) {
        return DIRECT_XML_TABLES.contains(java.util.Objects.requireNonNull(table)) ? table : requireTable(table);
    }

    @Override
    public boolean matchesImportedRow(String table, String demographicNo, String edited,
                                      Map<String, String> values, boolean explicitNulls, long expectedEpoch) {
        var projection = patientProjection(table, true);
        var rows = entityManager.createNativeQuery(projection.statement(), Tuple.class)
                .setParameter(1, demographicNo).setParameter(2, edited).getResultList();
        // The locking read pins the physical table while checking its engine and time zone.
        FormImportChecks.requireStorage(entityManager, projection.table(), edited, expectedEpoch);
        return FormImportChecks.matches(rows, projection.columns(), values, explicitNulls);
    }

    @Override
    // S2077: requireTable validates the only variable identifier; patient/timestamp are bound.
    @SuppressWarnings("java:S2077")
    public boolean importedRowExists(String table, String demographicNo, String edited) {
        String trusted = importTable(table);
        return !entityManager.createNativeQuery("SELECT ID FROM " + trusted
                        + " WHERE demographic_no=?1 AND formEdited=?2")
                .setParameter(1, demographicNo).setParameter(2, edited).setMaxResults(1).getResultList().isEmpty();
    }

    @Override
    public long insertImportedRow(String table, String demographicNo, String edited, Map<String, String> values) {
        String trusted = importTable(table);
        // Read the real schema: form tables have different optional columns and defaults.
        // Values stay strings so MariaDB, as with updateString(), owns date/number conversion.
        Map<String, Column> columns = new LinkedHashMap<>();
        for (var column : LegacyFormColumns.read(entityManager, trusted)) columns.put(column.name().toLowerCase(Locale.ROOT), column);
        Map<String, String> supplied = new LinkedHashMap<>();
        for (var entry : values.entrySet()) {
            String key = entry.getKey().toLowerCase(Locale.ROOT);
            if (Set.of("id", "demographic_no", "formedited").contains(key)) continue;
            Column column = columns.get(key);
            if (column == null) throw new IllegalArgumentException("Unknown form import column");
            // Legacy XML writes SQL NULL as an empty element. Preserve NULL for nullable numeric and temporal columns.
            String value = entry.getValue();
            supplied.put(key, column.blankMeansNull() ? StringUtils.defaultIfBlank(value, null) : value);
        }
        supplied.put("demographic_no", demographicNo);
        supplied.put("formedited", edited);
        if (!columns.keySet().containsAll(supplied.keySet())) throw new IllegalArgumentException("Invalid form import schema");
        List<String> keys = new ArrayList<>(supplied.keySet());
        // Every identifier comes from the physical metadata of the allowlisted table.
        String fields = String.join(",", keys.stream().map(key -> columns.get(key).quoted()).toList());
        String binds = String.join(",", java.util.Collections.nCopies(keys.size(), "?"));
        String insert = "INSERT INTO " + trusted + " (" + fields + ") VALUES (" + binds + ")";
        boolean h2 = LegacyFormColumns.isH2(entityManager);
        var query = entityManager.createNativeQuery(h2 ? "SELECT ID FROM FINAL TABLE (" + insert + ")" : insert + " RETURNING ID");
        for (int i = 0; i < keys.size(); i++) query.setParameter(i + 1, supplied.get(keys.get(i)));
        Number id = (Number) query.getSingleResult();
        if (id == null || id.longValue() <= 0) throw new IllegalStateException("Form import returned no generated ID");
        return id.longValue();
    }

    private static final String ALL_KEY = "ef:all";
    private static final String NOT_HIDDEN_KEY = "ef:notHidden";
    private static final String BY_NAME_PREFIX = "ef:name:";
    private static final String BY_TABLE_PREFIX = "ef:table:";

    private CacheManager cacheManager;

    /**
     * Enables caching for encounter form lookups when a cache manager is available.
     *
     * @param cacheManager application cache manager
     */
    @Autowired(required = false)
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    private Cache formCache() {
        return DaoCacheSupport.resolveCache(
                cacheManager, CacheConfig.ENCOUNTER_FORMS);
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<EncounterForm> findAll() {
        Cache cache = formCache();
        if (cache != null) {
            Cache.ValueWrapper wrapper = cache.get(ALL_KEY);
            if (wrapper != null) {
                return copyList((List<EncounterForm>) wrapper.get());
            }
        }
        Query query = entityManager.createQuery("SELECT x FROM " + modelClass.getSimpleName() + " x");
        List<EncounterForm> results = query.getResultList();
        if (cache != null) {
            cache.put(ALL_KEY, java.util.Collections.unmodifiableList(copyList(results)));
            return copyList(results);
        }
        return results;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<EncounterForm> findAllForUpdate() {
        return entityManager.createQuery("SELECT x FROM EncounterForm x ORDER BY x.formValue", EncounterForm.class)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultList();
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<EncounterForm> findAllNotHidden() {
        Cache cache = formCache();
        if (cache != null) {
            Cache.ValueWrapper wrapper = cache.get(NOT_HIDDEN_KEY);
            if (wrapper != null) {
                return copyList((List<EncounterForm>) wrapper.get());
            }
        }
        Query query = entityManager
                .createQuery("SELECT x FROM " + modelClass.getSimpleName() + " x where x.displayOrder!=0");
        List<EncounterForm> results = query.getResultList();
        if (cache != null) {
            cache.put(NOT_HIDDEN_KEY, java.util.Collections.unmodifiableList(copyList(results)));
            return copyList(results);
        }
        return results;
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<EncounterForm> findByFormName(String formName) {
        Cache cache = formCache();
        String cacheKey = null;
        if (cache != null && formName != null) {
            cacheKey = BY_NAME_PREFIX + formName;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return copyList((List<EncounterForm>) wrapper.get());
            }
        }
        Query query = entityManager
                .createQuery("select x from " + modelClass.getSimpleName() + " x where x.formName=?1");
        query.setParameter(1, formName);

        List<EncounterForm> results = query.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, java.util.Collections.unmodifiableList(copyList(results)));
            return copyList(results);
        }
        return results;
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<EncounterForm> findByFormTable(String formTable) {
        Cache cache = formCache();
        String cacheKey = null;
        if (cache != null && formTable != null) {
            cacheKey = BY_TABLE_PREFIX + formTable;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return copyList((List<EncounterForm>) wrapper.get());
            }
        }
        Query query = entityManager
                .createQuery("select x from " + modelClass.getSimpleName() + " x where x.formTable=?1");
        query.setParameter(1, formTable);

        List<EncounterForm> results = query.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, java.util.Collections.unmodifiableList(copyList(results)));
            return copyList(results);
        }
        return results;
    }

    private static List<EncounterForm> copyList(List<EncounterForm> source) {
        if (source == null || source.isEmpty()) {
            return new ArrayList<>(0);
        }
        List<EncounterForm> copies = new ArrayList<>(source.size());
        for (EncounterForm item : source) {
            copies.add(EncounterForm.copyOf(item));
        }
        return copies;
    }

    /** {@inheritDoc} Invalidate encounter form lookups when the transaction commits. */
    @CacheEvict(value = CacheConfig.ENCOUNTER_FORMS, allEntries = true)
    @Override
    public void persist(AbstractModel<?> o) {
        super.persist(o);
    }

    /** {@inheritDoc} Invalidate encounter form lookups when the transaction commits. */
    @CacheEvict(value = CacheConfig.ENCOUNTER_FORMS, allEntries = true)
    @Override
    public void merge(AbstractModel<?> o) {
        super.merge(o);
    }

    /** {@inheritDoc} Invalidate encounter form lookups when the transaction commits. */
    @CacheEvict(value = CacheConfig.ENCOUNTER_FORMS, allEntries = true)
    @Override
    public void remove(AbstractModel<?> o) {
        super.remove(o);
    }

    /** {@inheritDoc} Invalidate encounter form lookups when the transaction commits. */
    @CacheEvict(value = CacheConfig.ENCOUNTER_FORMS, allEntries = true)
    @Override
    public boolean remove(Object id) {
        return super.remove(id);
    }

    /** {@inheritDoc} Invalidate encounter form lookups when the transaction commits. */
    @CacheEvict(value = CacheConfig.ENCOUNTER_FORMS, allEntries = true)
    @Override
    public EncounterForm saveEntity(EncounterForm entity) {
        return super.saveEntity(entity);
    }

    /** {@inheritDoc} Clear encounter form lookups before and after the batch, including partial commits. */
    @CacheEvict(value = CacheConfig.ENCOUNTER_FORMS, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<EncounterForm> oList) {
        try {
            super.batchPersist(oList);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.ENCOUNTER_FORMS);
        }
    }

    /** {@inheritDoc} Clear encounter form lookups before and after the batch, including partial commits. */
    @CacheEvict(value = CacheConfig.ENCOUNTER_FORMS, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<EncounterForm> oList, int batchSize) {
        try {
            super.batchPersist(oList, batchSize);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.ENCOUNTER_FORMS);
        }
    }

    /** {@inheritDoc} Clear encounter form lookups before and after the batch, including partial commits. */
    @CacheEvict(value = CacheConfig.ENCOUNTER_FORMS, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<EncounterForm> oList) {
        try {
            super.batchRemove(oList);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.ENCOUNTER_FORMS);
        }
    }

    /** {@inheritDoc} Clear encounter form lookups before and after the batch, including partial commits. */
    @CacheEvict(value = CacheConfig.ENCOUNTER_FORMS, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<EncounterForm> oList, int batchSize) {
        try {
            super.batchRemove(oList, batchSize);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.ENCOUNTER_FORMS);
        }
    }

    /** {@inheritDoc} Invalidate encounter form lookups when the transaction commits. */
    @CacheEvict(value = CacheConfig.ENCOUNTER_FORMS, allEntries = true)
    @Override
    public void batchPersistAtomically(List<EncounterForm> list) {
        super.batchPersistAtomically(list);
    }
    /** {@inheritDoc} Invalidate encounter form lookups when the transaction commits. */
    @CacheEvict(value = CacheConfig.ENCOUNTER_FORMS, allEntries = true)
    @Override
    public void batchPersistAtomically(List<EncounterForm> list, int size) {
        super.batchPersistAtomically(list, size);
    }
    /** {@inheritDoc} Invalidate encounter form lookups when the transaction commits. */
    @CacheEvict(value = CacheConfig.ENCOUNTER_FORMS, allEntries = true)
    @Override
    public void batchRemoveAtomically(List<EncounterForm> list) {
        super.batchRemoveAtomically(list);
    }
    /** {@inheritDoc} Invalidate encounter form lookups when the transaction commits. */
    @CacheEvict(value = CacheConfig.ENCOUNTER_FORMS, allEntries = true)
    @Override
    public void batchRemoveAtomically(List<EncounterForm> list, int size) {
        super.batchRemoveAtomically(list, size);
    }
    /** {@inheritDoc} Clear encounter form lookups before and after the batch, including partial commits. */
    @CacheEvict(value = CacheConfig.ENCOUNTER_FORMS, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersistWithIndependentCommits(List<EncounterForm> list) {
        try {
            super.batchPersistWithIndependentCommits(list);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.ENCOUNTER_FORMS);
        }
    }
    /** {@inheritDoc} Clear encounter form lookups before and after the batch, including partial commits. */
    @CacheEvict(value = CacheConfig.ENCOUNTER_FORMS, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersistWithIndependentCommits(List<EncounterForm> list, int size) {
        try {
            super.batchPersistWithIndependentCommits(list, size);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.ENCOUNTER_FORMS);
        }
    }
    /** {@inheritDoc} Clear encounter form lookups before and after the batch, including partial commits. */
    @CacheEvict(value = CacheConfig.ENCOUNTER_FORMS, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemoveWithIndependentCommits(List<EncounterForm> list) {
        try {
            super.batchRemoveWithIndependentCommits(list);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.ENCOUNTER_FORMS);
        }
    }
    /** {@inheritDoc} Clear encounter form lookups before and after the batch, including partial commits. */
    @CacheEvict(value = CacheConfig.ENCOUNTER_FORMS, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemoveWithIndependentCommits(List<EncounterForm> list, int size) {
        try {
            super.batchRemoveWithIndependentCommits(list, size);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.ENCOUNTER_FORMS);
        }
    }
}
