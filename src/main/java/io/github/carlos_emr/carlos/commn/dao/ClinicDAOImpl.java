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

import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.Clinic;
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
 * @author Jason Gallagher
 */
@Repository
public class ClinicDAOImpl extends AbstractDaoImpl<Clinic> implements ClinicDAO {

    private static final String ALL_KEY = "clinic:all";
    private static final String PRIMARY_KEY = "clinic:primary";

    private CacheManager cacheManager;

    public ClinicDAOImpl() {
        super(Clinic.class);
    }

    @Autowired(required = false)
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    private Cache clinicCache() {
        return DaoCacheSupport.resolveCache(cacheManager, CacheConfig.CLINIC);
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Clinic> findAll() {
        Cache cache = clinicCache();
        if (cache != null) {
            Cache.ValueWrapper wrapper = cache.get(ALL_KEY);
            if (wrapper != null) {
                return copyList((List<Clinic>) wrapper.get());
            }
        }
        Query query = entityManager.createQuery("SELECT x FROM " + modelClass.getSimpleName() + " x");
        List<Clinic> results = query.getResultList();
        if (cache != null) {
            cache.put(ALL_KEY, Collections.unmodifiableList(copyList(results)));
            return copyList(results);
        }
        return results;
    }

    @Override
    public Clinic getClinic() {
        Cache cache = clinicCache();
        if (cache != null) {
            Cache.ValueWrapper wrapper = cache.get(PRIMARY_KEY);
            if (wrapper != null) {
                return Clinic.copyOf(DaoCacheSupport.unwrapNullable(wrapper));
            }
        }
        Query query = entityManager.createQuery("select c from Clinic c");
        @SuppressWarnings("unchecked")
        List<Clinic> codeList = query.getResultList();
        Clinic result = codeList.isEmpty() ? null : codeList.get(0);
        if (cache != null) {
            DaoCacheSupport.putNullable(cache, PRIMARY_KEY, Clinic.copyOf(result));
            return Clinic.copyOf(result);
        }
        return result;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    @Override
    public Clinic getClinicForUpdate() {
        return entityManager.createQuery("select c from Clinic c", Clinic.class)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultList().stream().findFirst().orElse(null);
    }

    @CacheEvict(value = CacheConfig.CLINIC, allEntries = true)
    @Override
    public void save(Clinic clinic) {
        if (clinic.getId() != null && clinic.getId().intValue() > 0) {
            merge(clinic);
        } else {
            persist(clinic);
        }
    }

    private static List<Clinic> copyList(List<Clinic> source) {
        if (source == null || source.isEmpty()) {
            return new ArrayList<>(0);
        }
        List<Clinic> copies = new ArrayList<>(source.size());
        for (Clinic item : source) {
            copies.add(Clinic.copyOf(item));
        }
        return copies;
    }

    @CacheEvict(value = CacheConfig.CLINIC, allEntries = true)
    @Override
    public void persist(AbstractModel<?> o) { super.persist(o); }

    @CacheEvict(value = CacheConfig.CLINIC, allEntries = true)
    @Override
    public void merge(AbstractModel<?> o) { super.merge(o); }

    @CacheEvict(value = CacheConfig.CLINIC, allEntries = true)
    @Override
    public void remove(AbstractModel<?> o) { super.remove(o); }

    @CacheEvict(value = CacheConfig.CLINIC, allEntries = true)
    @Override
    public boolean remove(Object id) { return super.remove(id); }

    @CacheEvict(value = CacheConfig.CLINIC, allEntries = true)
    @Override
    public Clinic saveEntity(Clinic entity) { return super.saveEntity(entity); }

    @CacheEvict(value = CacheConfig.CLINIC, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<Clinic> oList) { try { super.batchPersist(oList); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CLINIC); } }

    @CacheEvict(value = CacheConfig.CLINIC, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<Clinic> oList, int batchSize) { try { super.batchPersist(oList, batchSize); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CLINIC); } }

    @CacheEvict(value = CacheConfig.CLINIC, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<Clinic> oList) { try { super.batchRemove(oList); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CLINIC); } }

    @CacheEvict(value = CacheConfig.CLINIC, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<Clinic> oList, int batchSize) { try { super.batchRemove(oList, batchSize); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CLINIC); } }

    @CacheEvict(value = CacheConfig.CLINIC, allEntries = true)
    @Override public void batchPersistAtomically(List<Clinic> list) { super.batchPersistAtomically(list); }
    @CacheEvict(value = CacheConfig.CLINIC, allEntries = true)
    @Override public void batchPersistAtomically(List<Clinic> list, int size) { super.batchPersistAtomically(list, size); }
    @CacheEvict(value = CacheConfig.CLINIC, allEntries = true)
    @Override public void batchRemoveAtomically(List<Clinic> list) { super.batchRemoveAtomically(list); }
    @CacheEvict(value = CacheConfig.CLINIC, allEntries = true)
    @Override public void batchRemoveAtomically(List<Clinic> list, int size) { super.batchRemoveAtomically(list, size); }
    @CacheEvict(value = CacheConfig.CLINIC, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<Clinic> list) { try { super.batchPersistWithIndependentCommits(list); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CLINIC); } }
    @CacheEvict(value = CacheConfig.CLINIC, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<Clinic> list, int size) { try { super.batchPersistWithIndependentCommits(list, size); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CLINIC); } }
    @CacheEvict(value = CacheConfig.CLINIC, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<Clinic> list) { try { super.batchRemoveWithIndependentCommits(list); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CLINIC); } }
    @CacheEvict(value = CacheConfig.CLINIC, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<Clinic> list, int size) { try { super.batchRemoveWithIndependentCommits(list, size); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CLINIC); } }

}
