/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.interceptor.SimpleKey;
import org.springframework.stereotype.Repository;

@Repository
@SuppressWarnings("unchecked")
public class SecObjPrivilegeDaoImpl extends AbstractDaoImpl<SecObjPrivilege> implements SecObjPrivilegeDao {

    private static final String PATIENT_DIRECTIVES_KEY = "commn:patientDirectives";
    private static final String OBJECT_KEY_PREFIX = "commn:obj:";
    private static final String ROLE_OBJ_KEY_PREFIX = "commn:roleObj:";

    private static final Comparator<SecObjPrivilege> OBJECT_NAMES_ORDER =
            Comparator.comparingInt(SecObjPrivilege::getPriority).reversed()
                    .thenComparing(s -> s.getId() != null ? s.getId().getObjectName() : null,
                            Comparator.nullsLast(String::compareTo))
                    .thenComparing(s -> s.getId() != null ? s.getId().getRoleUserGroup() : null,
                            Comparator.nullsLast(String::compareTo));

    private CacheManager cacheManager;

    public SecObjPrivilegeDaoImpl() {
        super(SecObjPrivilege.class);
    }

    @Autowired(required = false)
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    private Cache authCache() {
        return DaoCacheSupport.resolveAuthorizationCache(cacheManager, CacheConfig.SEC_OBJ_PRIVILEGES);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportMergePrivilegeSchema() {
        return CdsExportPatientTableReadSupport.mergePrivilegeSchema(entityManager);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public List<io.github.carlos_emr.carlos.commn.dto.CdsExportMergePrivilegeRowDto> findCdsExportMergePrivileges(int patient) {
        if (patient < 1) throw new IllegalArgumentException("CDS_EXPORT_MERGE_QUERY_INVALID");
        // The row is found by the same comparison CARLOS uses (the columns' collation); its
        // stored bytes are read as they are, so no driver substitution can change a value.
        @SuppressWarnings("unchecked")
        List<Object[]> rows = CdsExportPatientTableReadSupport.query(entityManager,
                        "select CAST(p.`roleUserGroup` AS BINARY), CAST(p.`objectName` AS BINARY),"
                                + " CAST(p.`privilege` AS BINARY), CAST(p.`priority` AS BINARY),"
                                + " CAST(p.`provider_no` AS BINARY) from `secObjPrivilege` p"
                                + " where p.`roleUserGroup`=:role and p.`objectName`=:object")
                .setParameter("role", io.github.carlos_emr.carlos.demographic.cds.contract.CdsMergedChartContract.PRIVILEGE_ROLE)
                .setParameter("object", io.github.carlos_emr.carlos.demographic.cds.contract.CdsMergedChartContract.PRIVILEGE_OBJECT_PREFIX + patient)
                .getResultList();
        var result = new java.util.ArrayList<io.github.carlos_emr.carlos.commn.dto.CdsExportMergePrivilegeRowDto>(rows.size());
        for (Object[] row : rows) {
            if (row == null || row.length != 5) throw new IllegalStateException("CDS_EXPORT_NATIVE_SCALAR_INVALID");
            result.add(new io.github.carlos_emr.carlos.commn.dto.CdsExportMergePrivilegeRowDto(
                    text(row[0]), text(row[1]), text(row[2]), text(row[3]), text(row[4])));
        }
        return result;
    }

    /** Strict UTF-8 text of a stored value read as bytes; SQL NULL stays null. */
    private static String text(Object value) {
        if (value == null) return null;
        if (!(value instanceof byte[] bytes)) throw new IllegalStateException("CDS_EXPORT_NATIVE_SCALAR_INVALID");
        try {
            return java.nio.charset.StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                    .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                    .decode(java.nio.ByteBuffer.wrap(bytes)).toString();
        } catch (java.nio.charset.CharacterCodingException malformed) {
            throw new IllegalStateException("CDS_EXPORT_NATIVE_SCALAR_INVALID");
        }
    }

    @CacheEvict(value = CacheConfig.SEC_OBJ_PRIVILEGES, allEntries = true)
    @Override
    @org.springframework.transaction.annotation.Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public SecObjPrivilege findForUpdate(io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey id) {
        // Authorization may have cached the rule before a concurrent administrator edit.
        // Discard that copy so the locking read uses the current values or sees a deletion.
        SecObjPrivilege rule = entityManager.find(SecObjPrivilege.class, id);
        if (rule != null) entityManager.detach(rule);
        return entityManager.find(SecObjPrivilege.class, id, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
    }

    @Override
    public List<SecObjPrivilege> findByRoleUserGroupAndObjectName(String roleUserGroup, String objectName) {
        Cache cache = authCache();
        SimpleKey cacheKey = null;
        long generation = 0L;
        if (cache != null && roleUserGroup != null && objectName != null) {
            generation = DaoCacheSupport.captureGeneration(cache);
            cacheKey = new SimpleKey(ROLE_OBJ_KEY_PREFIX, roleUserGroup, objectName);
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return copyList((List<SecObjPrivilege>) wrapper.get());
            }
        }

        String sql = "select s FROM SecObjPrivilege s WHERE s.id.roleUserGroup = ?1 AND  s.id.objectName = ?2";

        Query query = entityManager.createQuery(sql);
        query.setParameter(1, roleUserGroup);
        query.setParameter(2, objectName);

        List<SecObjPrivilege> result = query.getResultList();
        if (cache != null && cacheKey != null) {
            DaoCacheSupport.put(cache, cacheKey, Collections.unmodifiableList(copyList(result)), generation);
            return copyList(result);
        }
        return result;
    }

    @Override
    public List<SecObjPrivilege> findByObjectNames(Collection<String> objectNames) {
        if (objectNames == null || objectNames.isEmpty()) {
            return Collections.emptyList();
        }
        Cache cache = authCache();
        if (cache == null) {
            return queryByObjectNames(objectNames);
        }

        long generation = DaoCacheSupport.captureGeneration(cache);
        Set<String> uniqueRequested = new LinkedHashSet<>(objectNames);
        List<SecObjPrivilege> combined = new ArrayList<>();
        Set<io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey> seenIds = new HashSet<>();
        List<String> missed = collectCachedOrMissed(cache, uniqueRequested, combined, seenIds, generation);

        if (!missed.isEmpty()) {
            fetchAndCacheMissed(cache, missed, combined, seenIds, generation);
        }

        if (uniqueRequested.size() > 1 && combined.size() > 1) {
            combined.sort(OBJECT_NAMES_ORDER);
        }
        return combined;
    }

    private List<String> collectCachedOrMissed(
            Cache cache,
            Set<String> uniqueRequested,
            List<SecObjPrivilege> combined,
            Set<io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey> seenIds,
            long generation) {
        Set<String> patientDirectives = null;
        List<String> missed = new ArrayList<>();
        for (String objectName : uniqueRequested) {
            if (objectName == null) {
                continue;
            }
            // A request-local key cannot pollute the shared cache. Query only the
            // requested directives instead of scanning all patient names per request.
            if (objectName.indexOf('$') >= 0 && !DaoCacheSupport.isRequestScopeActive()) {
                if (patientDirectives == null) {
                    patientDirectives = loadPatientDirectiveObjectNames(cache, generation);
                }
                if (!patientDirectives.contains(normalizeObjectKey(objectName))) {
                    continue;
                }
            }
            Cache.ValueWrapper wrapper = cache.get(OBJECT_KEY_PREFIX + objectName);
            if (wrapper != null) {
                appendUniqueCopies((List<SecObjPrivilege>) wrapper.get(), combined, seenIds);
            } else {
                missed.add(objectName);
            }
        }
        return missed;
    }

    private void fetchAndCacheMissed(
            Cache cache,
            List<String> missed,
            List<SecObjPrivilege> combined,
            Set<io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey> seenIds,
            long generation) {
        List<SecObjPrivilege> fetched = queryByObjectNames(missed);
        appendUniqueCopies(fetched, combined, seenIds);
        if (missed.size() == 1) {
            DaoCacheSupport.put(
                    cache,
                    OBJECT_KEY_PREFIX + missed.get(0),
                    Collections.unmodifiableList(copyList(fetched)),
                    generation);
            return;
        }
        Map<String, List<SecObjPrivilege>> byNormalized = new HashMap<>();
        for (SecObjPrivilege row : fetched) {
            String rowObj = row.getId() != null ? row.getId().getObjectName() : null;
            if (rowObj != null) {
                byNormalized.computeIfAbsent(normalizeObjectKey(rowObj), k -> new ArrayList<>()).add(row);
            }
        }
        Map<String, Integer> normalizedRequestCount = new HashMap<>();
        for (String req : missed) {
            normalizedRequestCount.merge(normalizeObjectKey(req), 1, Integer::sum);
        }
        for (String req : missed) {
            String norm = normalizeObjectKey(req);
            // Skip caching ambiguous mixed-case siblings requested together in one batch so
            // case-insensitive databases never cache an empty list for a sibling casing.
            if (normalizedRequestCount.getOrDefault(norm, 0) == 1) {
                List<SecObjPrivilege> rowsForReq = byNormalized.getOrDefault(norm, Collections.emptyList());
                DaoCacheSupport.put(
                        cache,
                        OBJECT_KEY_PREFIX + req,
                        Collections.unmodifiableList(copyList(rowsForReq)),
                        generation);
            }
        }
    }

    private static void appendUniqueCopies(
            List<SecObjPrivilege> rows,
            List<SecObjPrivilege> target,
            Set<io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey> seenIds) {
        for (SecObjPrivilege row : rows) {
            io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey id = row.getId();
            if (id == null || seenIds.add(id)) {
                target.add(SecObjPrivilege.copyOf(row));
            }
        }
    }

    private List<SecObjPrivilege> queryByObjectNames(Collection<String> objectNames) {
        String sql = "select s FROM SecObjPrivilege s WHERE s.id.objectName IN (?1) "
                + "order by s.priority desc, s.id.objectName asc, s.id.roleUserGroup asc";

        Query query = entityManager.createQuery(sql);
        query.setParameter(1, objectNames);
        return query.getResultList();
    }

    private Set<String> loadPatientDirectiveObjectNames(Cache cache, long generation) {
        Cache.ValueWrapper wrapper = cache.get(PATIENT_DIRECTIVES_KEY);
        if (wrapper != null) {
            return (Set<String>) wrapper.get();
        }
        Query query = entityManager.createQuery(
                "select distinct s.id.objectName FROM SecObjPrivilege s WHERE s.id.objectName LIKE '%$%'");
        List<String> rows = query.getResultList();
        Set<String> normalized = new HashSet<>(rows.size() * 2);
        for (String name : rows) {
            if (name != null) {
                normalized.add(normalizeObjectKey(name));
            }
        }
        Set<String> immutable = Collections.unmodifiableSet(normalized);
        DaoCacheSupport.put(cache, PATIENT_DIRECTIVES_KEY, immutable, generation);
        return immutable;
    }

    private static String normalizeObjectKey(String objectName) {
        return OscarRoleObjectPrivilege.asciiLowerCase(objectName.stripTrailing());
    }

    private static List<SecObjPrivilege> copyList(List<SecObjPrivilege> source) {
        if (source == null || source.isEmpty()) {
            return new ArrayList<>(0);
        }
        List<SecObjPrivilege> copies = new ArrayList<>(source.size());
        for (SecObjPrivilege item : source) {
            copies.add(SecObjPrivilege.copyOf(item));
        }
        return copies;
    }

    @Override
    public List<SecObjPrivilege> findByRoleUserGroup(String roleUserGroup) {
        String sql = "select s FROM SecObjPrivilege s WHERE s.id.roleUserGroup like ?1 order by s.id.roleUserGroup, s.id.objectName";

        Query query = entityManager.createQuery(sql);
        query.setParameter(1, roleUserGroup);

        List<SecObjPrivilege> result = query.getResultList();

        return result;
    }

    @Override
    public List<SecObjPrivilege> findByObjectName(String objectName) {
        String sql = "select s FROM SecObjPrivilege s WHERE s.id.objectName like ?1 order by s.id.objectName, s.id.roleUserGroup";

        Query query = entityManager.createQuery(sql);
        query.setParameter(1, objectName);

        List<SecObjPrivilege> result = query.getResultList();

        return result;
    }

    @Override
    public List<Object[]> findByFormNamePrivilegeAndProviderNo(String formName, String privilege, String providerNo) {
        String sql = "SELECT p, r FROM SecObjPrivilege p, Secuserrole r "
                + "WHERE p.id.roleUserGroup = r.roleName "
                + "AND p.id.objectName = ?1 "
                + "AND p.privilege = ?2 "
                + "AND r.providerNo = ?3 "
                + "AND r.activeyn = 1";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, formName);
        query.setParameter(2, privilege);
        query.setParameter(3, providerNo);
        return query.getResultList();
    }

    @CacheEvict(value = CacheConfig.SEC_OBJ_PRIVILEGES, allEntries = true)
    @Override
    public void persist(AbstractModel<?> o) { super.persist(o); }

    @CacheEvict(value = CacheConfig.SEC_OBJ_PRIVILEGES, allEntries = true)
    @Override
    public void merge(AbstractModel<?> o) { super.merge(o); }

    @CacheEvict(value = CacheConfig.SEC_OBJ_PRIVILEGES, allEntries = true)
    @Override
    public void remove(AbstractModel<?> o) { super.remove(o); }

    @CacheEvict(value = CacheConfig.SEC_OBJ_PRIVILEGES, allEntries = true)
    @Override
    public boolean remove(Object id) { return super.remove(id); }

    @CacheEvict(value = CacheConfig.SEC_OBJ_PRIVILEGES, allEntries = true)
    @Override
    public SecObjPrivilege saveEntity(SecObjPrivilege entity) { return super.saveEntity(entity); }

    @CacheEvict(value = CacheConfig.SEC_OBJ_PRIVILEGES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<SecObjPrivilege> oList) { try { super.batchPersist(oList); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.SEC_OBJ_PRIVILEGES); } }

    @CacheEvict(value = CacheConfig.SEC_OBJ_PRIVILEGES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<SecObjPrivilege> oList, int batchSize) { try { super.batchPersist(oList, batchSize); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.SEC_OBJ_PRIVILEGES); } }

    @CacheEvict(value = CacheConfig.SEC_OBJ_PRIVILEGES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<SecObjPrivilege> oList) { try { super.batchRemove(oList); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.SEC_OBJ_PRIVILEGES); } }

    @CacheEvict(value = CacheConfig.SEC_OBJ_PRIVILEGES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<SecObjPrivilege> oList, int batchSize) { try { super.batchRemove(oList, batchSize); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.SEC_OBJ_PRIVILEGES); } }

    @CacheEvict(value = CacheConfig.SEC_OBJ_PRIVILEGES, allEntries = true)
    @Override public void batchPersistAtomically(List<SecObjPrivilege> list) { super.batchPersistAtomically(list); }
    @CacheEvict(value = CacheConfig.SEC_OBJ_PRIVILEGES, allEntries = true)
    @Override public void batchPersistAtomically(List<SecObjPrivilege> list, int size) { super.batchPersistAtomically(list, size); }
    @CacheEvict(value = CacheConfig.SEC_OBJ_PRIVILEGES, allEntries = true)
    @Override public void batchRemoveAtomically(List<SecObjPrivilege> list) { super.batchRemoveAtomically(list); }
    @CacheEvict(value = CacheConfig.SEC_OBJ_PRIVILEGES, allEntries = true)
    @Override public void batchRemoveAtomically(List<SecObjPrivilege> list, int size) { super.batchRemoveAtomically(list, size); }
    @CacheEvict(value = CacheConfig.SEC_OBJ_PRIVILEGES, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<SecObjPrivilege> list) { try { super.batchPersistWithIndependentCommits(list); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.SEC_OBJ_PRIVILEGES); } }
    @CacheEvict(value = CacheConfig.SEC_OBJ_PRIVILEGES, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<SecObjPrivilege> list, int size) { try { super.batchPersistWithIndependentCommits(list, size); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.SEC_OBJ_PRIVILEGES); } }
    @CacheEvict(value = CacheConfig.SEC_OBJ_PRIVILEGES, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<SecObjPrivilege> list) { try { super.batchRemoveWithIndependentCommits(list); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.SEC_OBJ_PRIVILEGES); } }
    @CacheEvict(value = CacheConfig.SEC_OBJ_PRIVILEGES, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<SecObjPrivilege> list, int size) { try { super.batchRemoveWithIndependentCommits(list, size); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.SEC_OBJ_PRIVILEGES); } }
}
