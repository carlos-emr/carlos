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
import java.util.Collections;
import java.util.List;
import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.model.AbstractCodeSystemModel;
import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.DiagnosticCode;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.interceptor.SimpleKey;
import org.springframework.stereotype.Repository;

@Repository
@SuppressWarnings("unchecked")
public class DiagnosticCodeDaoImpl extends AbstractDaoImpl<DiagnosticCode> implements DiagnosticCodeDao {

    private static final String BY_CODE_PREFIX = "dx:c:";
    private static final String BY_CODE_REGION_PREFIX = "dx:cr:";
    private static final String BY_SERVICE_TYPE_PREFIX = "dx:st:";

    private CacheManager cacheManager;

    public DiagnosticCodeDaoImpl() {
        super(DiagnosticCode.class);
    }

    @Autowired(required = false)
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    private Cache dxCache() {
        return DaoCacheSupport.resolveCache(cacheManager, CacheConfig.DIAGNOSTIC_CODES);
    }

    public List<DiagnosticCode> findByDiagnosticCode(String diagnosticCode) {
        Cache cache = dxCache();
        String cacheKey = null;
        if (cache != null && diagnosticCode != null) {
            cacheKey = BY_CODE_PREFIX + diagnosticCode;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return copyList((List<DiagnosticCode>) wrapper.get());
            }
        }
        String sql = "select x from DiagnosticCode x where x.diagnosticCode=?1";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, diagnosticCode);

        List<DiagnosticCode> results = query.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, Collections.unmodifiableList(copyList(results)));
            return copyList(results);
        }
        return results;
    }

    public List<DiagnosticCode> findByDiagnosticCodeAndRegion(String diagnosticCode, String region) {
        Cache cache = dxCache();
        SimpleKey cacheKey = null;
        if (cache != null && diagnosticCode != null && region != null) {
            cacheKey = new SimpleKey(BY_CODE_REGION_PREFIX, diagnosticCode, region);
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return copyList((List<DiagnosticCode>) wrapper.get());
            }
        }
        String sql = "select x from DiagnosticCode x where x.diagnosticCode=?1 and x.region=?2";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, diagnosticCode);
        query.setParameter(2, region);

        List<DiagnosticCode> results = query.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, Collections.unmodifiableList(copyList(results)));
            return copyList(results);
        }
        return results;
    }

    public List<DiagnosticCode> search(String searchString) {
        String sql = "select x from DiagnosticCode x where x.status = 'A' and (x.diagnosticCode like ?1 or x.description like ?2) order by x.diagnosticCode";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, "%" + searchString + "%");
        query.setParameter(2, "%" + searchString + "%");

        List<DiagnosticCode> results = query.getResultList();
        if (results == null) {
            results = Collections.emptyList();
        }

        return results;
    }

    public List<DiagnosticCode> newSearch(String a, String b, String c, String d, String e, String f) {
        String sql = "select x from DiagnosticCode x where x.diagnosticCode like ?1 or x.diagnosticCode like ?2 or x.diagnosticCode like ?3 or x.description like ?4 or x.description like ?5 or x.description like ?6";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, a);
        query.setParameter(2, b);
        query.setParameter(3, c);
        query.setParameter(4, d);
        query.setParameter(5, e);
        query.setParameter(6, f);


        List<DiagnosticCode> results = query.getResultList();
        return results;
    }

    public List<DiagnosticCode> searchCode(String code) {
        String sql = "select x from DiagnosticCode x where x.diagnosticCode like ?1";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, code);


        List<DiagnosticCode> results = query.getResultList();
        return results;
    }

    public List<DiagnosticCode> searchText(String description) {
        String sql = "select x from DiagnosticCode x where x.description like ?1";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, "%" + description + "%");

        List<DiagnosticCode> results = query.getResultList();
        return results;
    }

    public List<DiagnosticCode> getByDxCode(String dxCode) {
        return findByDiagnosticCode(dxCode);
    }


    /**
     * Retrieves a list of DiagnosticCode based on the specified bill region and service type.
     */
    public List<DiagnosticCode> findByRegionAndType(String billRegion, String serviceType) {
        Query query = entityManager.createQuery("SELECT d, c FROM DiagnosticCode d, CtlDiagCode c " +
                "WHERE d.diagnosticCode = c.diagnosticCode " +
                "AND d.region = ?1" +
                "AND c.serviceType = ?2");
        query.setParameter(1, billRegion);
        query.setParameter(2, serviceType);
        return query.getResultList();
    }

    public List<io.github.carlos_emr.carlos.commn.dao.projection.DiagnosticCodeRow> findDiagnosictsAndCtlDiagCodesByServiceType(String serviceType) {
        Cache cache = dxCache();
        String cacheKey = null;
        if (cache != null && serviceType != null) {
            cacheKey = BY_SERVICE_TYPE_PREFIX + serviceType;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return new ArrayList<>((List<io.github.carlos_emr.carlos.commn.dao.projection.DiagnosticCodeRow>) wrapper.get());
            }
        }
        String sql = "SELECT new io.github.carlos_emr.carlos.commn.dao.projection.DiagnosticCodeRow(d.diagnosticCode, d.description) FROM DiagnosticCode d, CtlDiagCode c WHERE c.diagnosticCode = d.diagnosticCode AND c.serviceType = ?1 ORDER BY d.description";
        jakarta.persistence.TypedQuery<io.github.carlos_emr.carlos.commn.dao.projection.DiagnosticCodeRow> query =
                entityManager.createQuery(sql, io.github.carlos_emr.carlos.commn.dao.projection.DiagnosticCodeRow.class);
        query.setParameter(1, serviceType);
        List<io.github.carlos_emr.carlos.commn.dao.projection.DiagnosticCodeRow> results = query.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, List.copyOf(results));
            return new ArrayList<>(results);
        }
        return results;
    }

    @Override
    public DiagnosticCode findByCode(String code) {
        List<DiagnosticCode> diagnosticCodeList = getByDxCode(code);
        if (diagnosticCodeList != null && diagnosticCodeList.size() > 0) {
            return diagnosticCodeList.get(0);
        }
        return null;
    }

    @Override
    public AbstractCodeSystemModel<?> findByCodingSystem(String codingSystem) {
        Query query = entityManager.createQuery("FROM DiagnosticCode d WHERE d.diagnosticCode like ?1");

        query.setParameter(1, codingSystem);
        query.setMaxResults(1);

        return getSingleResultOrNull(query);
    }

    private static List<DiagnosticCode> copyList(List<DiagnosticCode> source) {
        if (source == null || source.isEmpty()) {
            return new ArrayList<>(0);
        }
        List<DiagnosticCode> copies = new ArrayList<>(source.size());
        for (DiagnosticCode item : source) {
            copies.add(DiagnosticCode.copyOf(item));
        }
        return copies;
    }

    @CacheEvict(value = CacheConfig.DIAGNOSTIC_CODES, allEntries = true)
    @Override
    public void persist(AbstractModel<?> o) { super.persist(o); }

    @CacheEvict(value = CacheConfig.DIAGNOSTIC_CODES, allEntries = true)
    @Override
    public void merge(AbstractModel<?> o) { super.merge(o); }

    @CacheEvict(value = CacheConfig.DIAGNOSTIC_CODES, allEntries = true)
    @Override
    public void remove(AbstractModel<?> o) { super.remove(o); }

    @CacheEvict(value = CacheConfig.DIAGNOSTIC_CODES, allEntries = true)
    @Override
    public boolean remove(Object id) { return super.remove(id); }

    @CacheEvict(value = CacheConfig.DIAGNOSTIC_CODES, allEntries = true)
    @Override
    public DiagnosticCode saveEntity(DiagnosticCode entity) { return super.saveEntity(entity); }

    @CacheEvict(value = CacheConfig.DIAGNOSTIC_CODES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<DiagnosticCode> oList) { try { super.batchPersist(oList); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.DIAGNOSTIC_CODES); } }

    @CacheEvict(value = CacheConfig.DIAGNOSTIC_CODES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<DiagnosticCode> oList, int batchSize) { try { super.batchPersist(oList, batchSize); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.DIAGNOSTIC_CODES); } }

    @CacheEvict(value = CacheConfig.DIAGNOSTIC_CODES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<DiagnosticCode> oList) { try { super.batchRemove(oList); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.DIAGNOSTIC_CODES); } }

    @CacheEvict(value = CacheConfig.DIAGNOSTIC_CODES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<DiagnosticCode> oList, int batchSize) { try { super.batchRemove(oList, batchSize); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.DIAGNOSTIC_CODES); } }

    @CacheEvict(value = CacheConfig.DIAGNOSTIC_CODES, allEntries = true)
    @Override public void batchPersistAtomically(List<DiagnosticCode> list) { super.batchPersistAtomically(list); }
    @CacheEvict(value = CacheConfig.DIAGNOSTIC_CODES, allEntries = true)
    @Override public void batchPersistAtomically(List<DiagnosticCode> list, int size) { super.batchPersistAtomically(list, size); }
    @CacheEvict(value = CacheConfig.DIAGNOSTIC_CODES, allEntries = true)
    @Override public void batchRemoveAtomically(List<DiagnosticCode> list) { super.batchRemoveAtomically(list); }
    @CacheEvict(value = CacheConfig.DIAGNOSTIC_CODES, allEntries = true)
    @Override public void batchRemoveAtomically(List<DiagnosticCode> list, int size) { super.batchRemoveAtomically(list, size); }
    @CacheEvict(value = CacheConfig.DIAGNOSTIC_CODES, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<DiagnosticCode> list) { try { super.batchPersistWithIndependentCommits(list); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.DIAGNOSTIC_CODES); } }
    @CacheEvict(value = CacheConfig.DIAGNOSTIC_CODES, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<DiagnosticCode> list, int size) { try { super.batchPersistWithIndependentCommits(list, size); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.DIAGNOSTIC_CODES); } }
    @CacheEvict(value = CacheConfig.DIAGNOSTIC_CODES, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<DiagnosticCode> list) { try { super.batchRemoveWithIndependentCommits(list); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.DIAGNOSTIC_CODES); } }
    @CacheEvict(value = CacheConfig.DIAGNOSTIC_CODES, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<DiagnosticCode> list, int size) { try { super.batchRemoveWithIndependentCommits(list, size); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.DIAGNOSTIC_CODES); } }
}
