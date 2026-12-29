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

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.ClinicLocation;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class ClinicLocationDaoImpl extends AbstractDaoImpl<ClinicLocation> implements ClinicLocationDao {

    private static final String BY_LOCATION_NUMBER = "select c from ClinicLocation c where c.clinicLocationNo=?1";
    private static final String ALL_KEY = "all";
    private static final String BY_CLINIC_NO_PREFIX = "clinicNo:";
    private static final String VISIT_LOC_PREFIX = "visitLoc:";
    private static final String BILL_LOC_PREFIX = "billLoc:";

    private CacheManager cacheManager;

    public ClinicLocationDaoImpl() {
        super(ClinicLocation.class);
    }

    @Autowired(required = false)
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    @SuppressWarnings("unchecked")
    @Transactional(readOnly = true)
    @Override
    public List<ClinicLocation> findAll() {
        Cache cache = cacheForRead();
        if (cache != null) {
            Cache.ValueWrapper wrapper = cache.get(ALL_KEY);
            if (wrapper != null && wrapper.get() != null) {
                return copyList((List<ClinicLocation>) wrapper.get());
            }
            long gen = DaoCacheSupport.captureGeneration(cache);
            Query query = entityManager.createQuery("SELECT x FROM " + modelClass.getSimpleName() + " x");
            List<ClinicLocation> results = query.getResultList();
            List<ClinicLocation> snapshot = copyList(results);
            DaoCacheSupport.put(cache, ALL_KEY, Collections.unmodifiableList(snapshot), gen);
            return copyList(snapshot);
        }
        Query query = entityManager.createQuery("SELECT x FROM " + modelClass.getSimpleName() + " x");
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    @Transactional(readOnly = true)
    @Override
    public List<ClinicLocation> findByClinicNo(Integer clinicNo) {
        Cache cache = cacheForRead();
        if (cache != null && clinicNo != null) {
            String key = BY_CLINIC_NO_PREFIX + clinicNo;
            Cache.ValueWrapper wrapper = cache.get(key);
            if (wrapper != null && wrapper.get() != null) {
                return copyList((List<ClinicLocation>) wrapper.get());
            }
            long gen = DaoCacheSupport.captureGeneration(cache);
            String sql = "select c from ClinicLocation c where c.clinicNo=?1 order by c.clinicLocationNo";
            Query query = entityManager.createQuery(sql);
            query.setParameter(1, clinicNo);
            List<ClinicLocation> results = query.getResultList();
            List<ClinicLocation> snapshot = copyList(results);
            DaoCacheSupport.put(cache, key, Collections.unmodifiableList(snapshot), gen);
            return copyList(snapshot);
        }
        String sql = "select c from ClinicLocation c where c.clinicNo=?1 order by c.clinicLocationNo";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, clinicNo);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    @Transactional(readOnly = true)
    @Override
    public String searchVisitLocation(String clinicLocationNo) {
        Cache cache = cacheForRead();
        if (cache != null && clinicLocationNo != null) {
            String key = VISIT_LOC_PREFIX + clinicLocationNo;
            Cache.ValueWrapper wrapper = cache.get(key);
            if (wrapper != null) {
                return (String) wrapper.get();
            }
            long gen = DaoCacheSupport.captureGeneration(cache);
            String sql = BY_LOCATION_NUMBER;
            Query query = entityManager.createQuery(sql);
            query.setParameter(1, clinicLocationNo);
            List<ClinicLocation> results = query.getResultList();
            String locationName = results.isEmpty() ? null : results.get(0).getClinicLocationName();
            if (locationName != null) {
                DaoCacheSupport.put(cache, key, locationName, gen);
            }
            return locationName;
        }
        String sql = BY_LOCATION_NUMBER;
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, clinicLocationNo);

        List<ClinicLocation> results = query.getResultList();
        if (!results.isEmpty()) {
            return results.get(0).getClinicLocationName();
        }
        return null;
    }

    @Transactional(readOnly = true)
    @Override
    public ClinicLocation searchBillLocation(Integer clinicNo, String clinicLocationNo) {
        Cache cache = cacheForRead();
        if (cache != null && clinicNo != null && clinicLocationNo != null) {
            String key = BILL_LOC_PREFIX + clinicNo + ":" + clinicLocationNo;
            Cache.ValueWrapper wrapper = cache.get(key);
            if (wrapper != null && wrapper.get() != null) {
                return ClinicLocation.copyOf((ClinicLocation) wrapper.get());
            }
            long gen = DaoCacheSupport.captureGeneration(cache);
            String sql = "select c from ClinicLocation c where c.clinicNo=?1 and c.clinicLocationNo=?2";
            Query query = entityManager.createQuery(sql);
            query.setParameter(1, clinicNo);
            query.setParameter(2, clinicLocationNo);
            ClinicLocation result = this.getSingleResultOrNull(query);
            if (result != null) {
                ClinicLocation snapshot = ClinicLocation.copyOf(result);
                DaoCacheSupport.put(cache, key, snapshot, gen);
                return ClinicLocation.copyOf(snapshot);
            }
            return null;
        }
        String sql = "select c from ClinicLocation c where c.clinicNo=?1 and c.clinicLocationNo=?2";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, clinicNo);
        query.setParameter(2, clinicLocationNo);

        return this.getSingleResultOrNull(query);
    }

    @CacheEvict(value = CacheConfig.CLINIC_LOCATIONS, allEntries = true)
    @Override
    public void removeByClinicLocationNo(String clinicLocationNo) {
        String sql = BY_LOCATION_NUMBER;
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, clinicLocationNo);

        @SuppressWarnings("unchecked")
        List<ClinicLocation> results = query.getResultList();
        for (ClinicLocation clinicLocation : results) {
            super.remove(clinicLocation);
        }
        // Programmatic clear ensures eviction even when invoked via self-call bypassing Spring AOP.
        DaoCacheSupport.clearCaches(cacheManager, CacheConfig.CLINIC_LOCATIONS);
    }

    private Cache cacheForRead() {
        if (!DaoCacheSupport.isCacheableReadContext()) {
            return null;
        }
        return DaoCacheSupport.resolveCache(cacheManager, CacheConfig.CLINIC_LOCATIONS);
    }

    private static List<ClinicLocation> copyList(List<ClinicLocation> source) {
        List<ClinicLocation> copies = new ArrayList<>(source.size());
        for (ClinicLocation item : source) {
            copies.add(ClinicLocation.copyOf(item));
        }
        return copies;
    }

    @CacheEvict(value = CacheConfig.CLINIC_LOCATIONS, allEntries = true)
    @Override
    public void persist(AbstractModel<?> o) { super.persist(o); }

    @CacheEvict(value = CacheConfig.CLINIC_LOCATIONS, allEntries = true)
    @Override
    public void merge(AbstractModel<?> o) { super.merge(o); }

    @CacheEvict(value = CacheConfig.CLINIC_LOCATIONS, allEntries = true)
    @Override
    public void remove(AbstractModel<?> o) { super.remove(o); }

    @CacheEvict(value = CacheConfig.CLINIC_LOCATIONS, allEntries = true)
    @Override
    public boolean remove(Object id) { return super.remove(id); }

    @CacheEvict(value = CacheConfig.CLINIC_LOCATIONS, allEntries = true)
    @Override
    public ClinicLocation saveEntity(ClinicLocation entity) { return super.saveEntity(entity); }

    @CacheEvict(value = CacheConfig.CLINIC_LOCATIONS, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<ClinicLocation> oList) {
        try {
            super.batchPersist(oList);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.CLINIC_LOCATIONS);
        }
    }

    @CacheEvict(value = CacheConfig.CLINIC_LOCATIONS, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<ClinicLocation> oList, int batchSize) {
        try {
            super.batchPersist(oList, batchSize);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.CLINIC_LOCATIONS);
        }
    }

    @CacheEvict(value = CacheConfig.CLINIC_LOCATIONS, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<ClinicLocation> oList) {
        try {
            super.batchRemove(oList);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.CLINIC_LOCATIONS);
        }
    }

    @CacheEvict(value = CacheConfig.CLINIC_LOCATIONS, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<ClinicLocation> oList, int batchSize) {
        try {
            super.batchRemove(oList, batchSize);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.CLINIC_LOCATIONS);
        }
    }

    @CacheEvict(value = CacheConfig.CLINIC_LOCATIONS, allEntries = true)
    @Override public void batchPersistAtomically(List<ClinicLocation> list) { super.batchPersistAtomically(list); }
    @CacheEvict(value = CacheConfig.CLINIC_LOCATIONS, allEntries = true)
    @Override public void batchPersistAtomically(List<ClinicLocation> list, int size) { super.batchPersistAtomically(list, size); }
    @CacheEvict(value = CacheConfig.CLINIC_LOCATIONS, allEntries = true)
    @Override public void batchRemoveAtomically(List<ClinicLocation> list) { super.batchRemoveAtomically(list); }
    @CacheEvict(value = CacheConfig.CLINIC_LOCATIONS, allEntries = true)
    @Override public void batchRemoveAtomically(List<ClinicLocation> list, int size) { super.batchRemoveAtomically(list, size); }
    @CacheEvict(value = CacheConfig.CLINIC_LOCATIONS, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<ClinicLocation> list) {
        try {
            super.batchPersistWithIndependentCommits(list);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.CLINIC_LOCATIONS);
        }
    }
    @CacheEvict(value = CacheConfig.CLINIC_LOCATIONS, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<ClinicLocation> list, int size) {
        try {
            super.batchPersistWithIndependentCommits(list, size);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.CLINIC_LOCATIONS);
        }
    }
    @CacheEvict(value = CacheConfig.CLINIC_LOCATIONS, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<ClinicLocation> list) {
        try {
            super.batchRemoveWithIndependentCommits(list);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.CLINIC_LOCATIONS);
        }
    }
    @CacheEvict(value = CacheConfig.CLINIC_LOCATIONS, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<ClinicLocation> list, int size) {
        try {
            super.batchRemoveWithIndependentCommits(list, size);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.CLINIC_LOCATIONS);
        }
    }
}
