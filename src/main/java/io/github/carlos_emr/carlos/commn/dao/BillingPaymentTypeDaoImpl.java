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
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class BillingPaymentTypeDaoImpl extends AbstractDaoImpl<BillingPaymentType> implements BillingPaymentTypeDao {

    private static final String ALL_KEY = "all";
    private static final String ID_BY_NAME_PREFIX = "id:";
    private static final String BY_NAME_PREFIX = "name:";

    private CacheManager cacheManager;

    public BillingPaymentTypeDaoImpl() {
        super(BillingPaymentType.class);
    }

    @Autowired(required = false)
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    @SuppressWarnings("unchecked")
    @Transactional(readOnly = true)
    @Override
    public List<BillingPaymentType> findAll() {
        Cache cache = cacheForRead();
        if (cache != null) {
            Cache.ValueWrapper wrapper = cache.get(ALL_KEY);
            if (wrapper != null && wrapper.get() != null) {
                return copyList((List<BillingPaymentType>) wrapper.get());
            }
            long gen = DaoCacheSupport.captureGeneration(cache);
            Query query = entityManager.createQuery("SELECT x FROM " + modelClass.getSimpleName() + " x");
            List<BillingPaymentType> results = query.getResultList();
            List<BillingPaymentType> snapshot = copyList(results);
            DaoCacheSupport.put(cache, ALL_KEY, snapshot, gen);
            return copyList(snapshot);
        }
        Query query = entityManager.createQuery("SELECT x FROM " + modelClass.getSimpleName() + " x");
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    @Transactional(readOnly = true)
    @Override
    public Integer findIdByName(String name) {
        Cache cache = cacheForRead();
        if (cache != null && name != null) {
            String key = ID_BY_NAME_PREFIX + name;
            Cache.ValueWrapper wrapper = cache.get(key);
            if (wrapper != null) {
                return (Integer) wrapper.get();
            }
            long gen = DaoCacheSupport.captureGeneration(cache);
            Query query = entityManager.createQuery("SELECT x.id FROM " + modelClass.getSimpleName() + " x WHERE x.paymentType = ?1");
            query.setParameter(1, name);
            query.setMaxResults(1);
            List<Integer> results = query.getResultList();
            Integer id = results.size() == 1 ? results.get(0) : null;
            if (id != null) {
                DaoCacheSupport.put(cache, key, id, gen);
            }
            return id;
        }
        Query query = entityManager.createQuery("SELECT x.id FROM " + modelClass.getSimpleName() + " x WHERE x.paymentType = ?1");
        query.setParameter(1, name);
        query.setMaxResults(1);

        List<Integer> results = query.getResultList();
        if (results.size() == 1) return (results.get(0));
        else if (results.size() == 0) return (null);

        return null;
    }

    @Transactional(readOnly = true)
    @Override
    public BillingPaymentType getPaymentTypeByName(String typeName) {
        Cache cache = cacheForRead();
        if (cache != null && typeName != null) {
            String key = BY_NAME_PREFIX + typeName;
            Cache.ValueWrapper wrapper = cache.get(key);
            if (wrapper != null && wrapper.get() != null) {
                return BillingPaymentType.copyOf((BillingPaymentType) wrapper.get());
            }
            long gen = DaoCacheSupport.captureGeneration(cache);
            Query query = entityManager.createQuery("from BillingPaymentType bpt where bpt.paymentType = :typeName");
            query.setParameter("typeName", typeName);
            BillingPaymentType result = this.getSingleResultOrNull(query);
            if (result != null) {
                BillingPaymentType snapshot = BillingPaymentType.copyOf(result);
                DaoCacheSupport.put(cache, key, snapshot, gen);
                return BillingPaymentType.copyOf(snapshot);
            }
            return null;
        }
        Query query = entityManager.createQuery("from BillingPaymentType bpt where bpt.paymentType = :typeName");
        query.setParameter("typeName", typeName);
        return this.getSingleResultOrNull(query);
    }

    private Cache cacheForRead() {
        if (!DaoCacheSupport.isCacheableReadContext()) {
            return null;
        }
        return DaoCacheSupport.resolveCache(cacheManager, CacheConfig.BILLING_PAYMENT_TYPES);
    }

    private static List<BillingPaymentType> copyList(List<BillingPaymentType> source) {
        List<BillingPaymentType> copies = new ArrayList<>(source.size());
        for (BillingPaymentType item : source) {
            copies.add(BillingPaymentType.copyOf(item));
        }
        return Collections.unmodifiableList(copies);
    }

    @CacheEvict(value = CacheConfig.BILLING_PAYMENT_TYPES, allEntries = true)
    @Override
    public void persist(AbstractModel<?> o) { super.persist(o); }

    @CacheEvict(value = CacheConfig.BILLING_PAYMENT_TYPES, allEntries = true)
    @Override
    public void merge(AbstractModel<?> o) { super.merge(o); }

    @CacheEvict(value = CacheConfig.BILLING_PAYMENT_TYPES, allEntries = true)
    @Override
    public void remove(AbstractModel<?> o) { super.remove(o); }

    @CacheEvict(value = CacheConfig.BILLING_PAYMENT_TYPES, allEntries = true)
    @Override
    public boolean remove(Object id) { return super.remove(id); }

    @CacheEvict(value = CacheConfig.BILLING_PAYMENT_TYPES, allEntries = true)
    @Override
    public BillingPaymentType saveEntity(BillingPaymentType entity) { return super.saveEntity(entity); }

    @CacheEvict(value = CacheConfig.BILLING_PAYMENT_TYPES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<BillingPaymentType> oList) {
        try {
            super.batchPersist(oList);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.BILLING_PAYMENT_TYPES);
        }
    }

    @CacheEvict(value = CacheConfig.BILLING_PAYMENT_TYPES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<BillingPaymentType> oList, int batchSize) {
        try {
            super.batchPersist(oList, batchSize);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.BILLING_PAYMENT_TYPES);
        }
    }

    @CacheEvict(value = CacheConfig.BILLING_PAYMENT_TYPES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<BillingPaymentType> oList) {
        try {
            super.batchRemove(oList);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.BILLING_PAYMENT_TYPES);
        }
    }

    @CacheEvict(value = CacheConfig.BILLING_PAYMENT_TYPES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<BillingPaymentType> oList, int batchSize) {
        try {
            super.batchRemove(oList, batchSize);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.BILLING_PAYMENT_TYPES);
        }
    }

    @CacheEvict(value = CacheConfig.BILLING_PAYMENT_TYPES, allEntries = true)
    @Override public void batchPersistAtomically(List<BillingPaymentType> list) { super.batchPersistAtomically(list); }
    @CacheEvict(value = CacheConfig.BILLING_PAYMENT_TYPES, allEntries = true)
    @Override public void batchPersistAtomically(List<BillingPaymentType> list, int size) { super.batchPersistAtomically(list, size); }
    @CacheEvict(value = CacheConfig.BILLING_PAYMENT_TYPES, allEntries = true)
    @Override public void batchRemoveAtomically(List<BillingPaymentType> list) { super.batchRemoveAtomically(list); }
    @CacheEvict(value = CacheConfig.BILLING_PAYMENT_TYPES, allEntries = true)
    @Override public void batchRemoveAtomically(List<BillingPaymentType> list, int size) { super.batchRemoveAtomically(list, size); }
    @CacheEvict(value = CacheConfig.BILLING_PAYMENT_TYPES, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<BillingPaymentType> list) {
        try {
            super.batchPersistWithIndependentCommits(list);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.BILLING_PAYMENT_TYPES);
        }
    }
    @CacheEvict(value = CacheConfig.BILLING_PAYMENT_TYPES, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<BillingPaymentType> list, int size) {
        try {
            super.batchPersistWithIndependentCommits(list, size);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.BILLING_PAYMENT_TYPES);
        }
    }
    @CacheEvict(value = CacheConfig.BILLING_PAYMENT_TYPES, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<BillingPaymentType> list) {
        try {
            super.batchRemoveWithIndependentCommits(list);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.BILLING_PAYMENT_TYPES);
        }
    }
    @CacheEvict(value = CacheConfig.BILLING_PAYMENT_TYPES, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<BillingPaymentType> list, int size) {
        try {
            super.batchRemoveWithIndependentCommits(list, size);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.BILLING_PAYMENT_TYPES);
        }
    }

}
