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
 * Modifications by CARLOS Contributors, 2026.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.commn.dao;

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.ConsultationServices;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * @author rjonasz
 */
@Repository
public class ConsultationServiceDaoImpl extends AbstractDaoImpl<ConsultationServices> implements ConsultationServiceDao {
    private static final String ACTIVE_NAMES_KEY = "activeNames";

    private record ServiceNameEntry(Object serviceId, Object serviceDesc) {
    }

    public final String REFERRING_DOCTOR = "Referring Doctor";
    public final String ACTIVE = "1";
    public final String INACTIVE = "02";
    public final boolean ACTIVE_ONLY = true;
    public final boolean WITH_INACTIVE = false;

    private CacheManager cacheManager;

    public ConsultationServiceDaoImpl() {
        super(ConsultationServices.class);
    }

    @Autowired(required = false)
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    public List<ConsultationServices> findAll() {
        String sql = "select x from ConsultationServices x order by x.serviceDesc";
        Query query = entityManager.createQuery(sql);

        @SuppressWarnings("unchecked")
        List<ConsultationServices> results = query.getResultList();
        return results;
    }

    public List<ConsultationServices> findActive() {
        String sql = "select x from ConsultationServices x where x.active=?1 order by x.serviceDesc";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, "1");

        @SuppressWarnings("unchecked")
        List<ConsultationServices> results = query.getResultList();
        return results;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public ConsultationServices findForUpdate(int id) {
        return entityManager.find(ConsultationServices.class, id, LockModeType.PESSIMISTIC_WRITE);
    }

    @Override
    public List<ConsultationServices> findActiveWithSpecialists() {
        return entityManager.createQuery("""
                select s from ConsultationServices s left join fetch s.specialists
                where s.active = :active order by s.serviceDesc
                """, ConsultationServices.class).setParameter("active", ACTIVE).getResultList();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Transactional(readOnly = true)
    @Override
    public List<ConsultationServices> findActiveNames() {
        Cache cache = cacheForRead();
        if (cache != null) {
            Cache.ValueWrapper wrapper = cache.get(ACTIVE_NAMES_KEY);
            if (wrapper != null && wrapper.get() != null) {
                return (List) materializeActiveNameRows((List<ServiceNameEntry>) wrapper.get());
            }
            long gen = DaoCacheSupport.captureGeneration(cache);
            String sql = "select x.serviceId,x.serviceDesc from ConsultationServices x where x.active=?1 order by x.serviceDesc";
            Query query = entityManager.createQuery(sql);
            query.setParameter(1, "1");
            List<Object[]> rows = query.getResultList();
            List<ServiceNameEntry> snapshot = new ArrayList<>(rows.size());
            for (Object[] row : rows) {
                snapshot.add(new ServiceNameEntry(row[0], row[1]));
            }
            List<ServiceNameEntry> immutableSnapshot = List.copyOf(snapshot);
            DaoCacheSupport.put(cache, ACTIVE_NAMES_KEY, immutableSnapshot, gen);
            return (List) materializeActiveNameRows(immutableSnapshot);
        }
        String sql = "select x.serviceId,x.serviceDesc from ConsultationServices x where x.active=?1 order by x.serviceDesc";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, "1");

        return query.getResultList();
    }

    private static List<Object[]> materializeActiveNameRows(List<ServiceNameEntry> entries) {
        List<Object[]> rows = new ArrayList<>(entries.size());
        for (ServiceNameEntry entry : entries) {
            rows.add(new Object[]{entry.serviceId(), entry.serviceDesc()});
        }
        return rows;
    }

    private Cache cacheForRead() {
        if (!DaoCacheSupport.isCacheableReadContext()) {
            return null;
        }
        return DaoCacheSupport.resolveCache(cacheManager, CacheConfig.CONSULTATION_SERVICE_NAMES);
    }

    public ConsultationServices findByDescription(String description) {
        String sql = "select x from ConsultationServices x where x.active=?1 and x.serviceDesc = ?2";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, "1");
        query.setParameter(2, description);

        return this.getSingleResultOrNull(query);
    }

    @Override
    public ConsultationServices findByDescriptionWithSpecialists(String description) {
        // Descriptions need not be unique. Choose one root before fetching its collection.
        return entityManager.createQuery("""
                select s from ConsultationServices s left join fetch s.specialists
                where s.serviceId = (
                    select min(a.serviceId) from ConsultationServices a
                    where a.active = :active and a.serviceDesc = :description
                )
                """, ConsultationServices.class)
                .setParameter("active", ACTIVE).setParameter("description", description)
                .getSingleResultOrNull();
    }

    public ConsultationServices findReferringDoctorService(boolean activeOnly) {
        if (activeOnly) {
            return findByDescriptionWithSpecialists(REFERRING_DOCTOR);
        }
        String sql = "select x from ConsultationServices x where x.serviceDesc=?1";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, REFERRING_DOCTOR);

        @SuppressWarnings("unchecked")
        List<ConsultationServices> results = query.getResultList();

        //filter out the first active one if multiple services are found
        if (results != null && results.size() > 1) {
            for (ConsultationServices cs : results) {
                if (cs.getActive().equals(ACTIVE)) {
                    results = new ArrayList<ConsultationServices>();
                    results.add(cs);
                    break;
                }
            }
        }
        return (results == null || results.isEmpty()) ? null : results.get(0);
    }

    @CacheEvict(value = CacheConfig.CONSULTATION_SERVICE_NAMES, allEntries = true)
    @Override
    public void persist(AbstractModel<?> o) { super.persist(o); }

    @CacheEvict(value = CacheConfig.CONSULTATION_SERVICE_NAMES, allEntries = true)
    @Override
    public void merge(AbstractModel<?> o) { super.merge(o); }

    @CacheEvict(value = CacheConfig.CONSULTATION_SERVICE_NAMES, allEntries = true)
    @Override
    public void remove(AbstractModel<?> o) { super.remove(o); }

    @CacheEvict(value = CacheConfig.CONSULTATION_SERVICE_NAMES, allEntries = true)
    @Override
    public boolean remove(Object id) { return super.remove(id); }

    @CacheEvict(value = CacheConfig.CONSULTATION_SERVICE_NAMES, allEntries = true)
    @Override
    public ConsultationServices saveEntity(ConsultationServices entity) { return super.saveEntity(entity); }

    @CacheEvict(value = CacheConfig.CONSULTATION_SERVICE_NAMES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<ConsultationServices> oList) {
        try {
            super.batchPersist(oList);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.CONSULTATION_SERVICE_NAMES);
        }
    }

    @CacheEvict(value = CacheConfig.CONSULTATION_SERVICE_NAMES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<ConsultationServices> oList, int batchSize) {
        try {
            super.batchPersist(oList, batchSize);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.CONSULTATION_SERVICE_NAMES);
        }
    }

    @CacheEvict(value = CacheConfig.CONSULTATION_SERVICE_NAMES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<ConsultationServices> oList) {
        try {
            super.batchRemove(oList);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.CONSULTATION_SERVICE_NAMES);
        }
    }

    @CacheEvict(value = CacheConfig.CONSULTATION_SERVICE_NAMES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<ConsultationServices> oList, int batchSize) {
        try {
            super.batchRemove(oList, batchSize);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.CONSULTATION_SERVICE_NAMES);
        }
    }

    @CacheEvict(value = CacheConfig.CONSULTATION_SERVICE_NAMES, allEntries = true)
    @Override public void batchPersistAtomically(List<ConsultationServices> list) { super.batchPersistAtomically(list); }
    @CacheEvict(value = CacheConfig.CONSULTATION_SERVICE_NAMES, allEntries = true)
    @Override public void batchPersistAtomically(List<ConsultationServices> list, int size) { super.batchPersistAtomically(list, size); }
    @CacheEvict(value = CacheConfig.CONSULTATION_SERVICE_NAMES, allEntries = true)
    @Override public void batchRemoveAtomically(List<ConsultationServices> list) { super.batchRemoveAtomically(list); }
    @CacheEvict(value = CacheConfig.CONSULTATION_SERVICE_NAMES, allEntries = true)
    @Override public void batchRemoveAtomically(List<ConsultationServices> list, int size) { super.batchRemoveAtomically(list, size); }
    @CacheEvict(value = CacheConfig.CONSULTATION_SERVICE_NAMES, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<ConsultationServices> list) {
        try {
            super.batchPersistWithIndependentCommits(list);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.CONSULTATION_SERVICE_NAMES);
        }
    }
    @CacheEvict(value = CacheConfig.CONSULTATION_SERVICE_NAMES, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<ConsultationServices> list, int size) {
        try {
            super.batchPersistWithIndependentCommits(list, size);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.CONSULTATION_SERVICE_NAMES);
        }
    }
    @CacheEvict(value = CacheConfig.CONSULTATION_SERVICE_NAMES, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<ConsultationServices> list) {
        try {
            super.batchRemoveWithIndependentCommits(list);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.CONSULTATION_SERVICE_NAMES);
        }
    }
    @CacheEvict(value = CacheConfig.CONSULTATION_SERVICE_NAMES, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<ConsultationServices> list, int size) {
        try {
            super.batchRemoveWithIndependentCommits(list, size);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.CONSULTATION_SERVICE_NAMES);
        }
    }
}
