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
import io.github.carlos_emr.carlos.commn.model.CtlBillingType;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Repository;

@Repository
public class CtlBillingTypeDaoImpl extends AbstractDaoImpl<CtlBillingType> implements CtlBillingTypeDao {

    private static final String BY_ID_PREFIX = "cbt:id:";
    private static final String BY_TYPE_PREFIX = "cbt:type:";

    private CacheManager cacheManager;

    public CtlBillingTypeDaoImpl() {
        super(CtlBillingType.class);
    }

    @Autowired(required = false)
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    private Cache ctlCache() {
        return DaoCacheSupport.resolveCache(cacheManager, CacheConfig.CTL_BILLING_CONFIG);
    }

    @Override
    public CtlBillingType find(Object id) {
        if (id == null) {
            return null;
        }
        Cache cache = ctlCache();
        String cacheKey = BY_ID_PREFIX + id;
        if (cache != null) {
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return CtlBillingType.copyOf(DaoCacheSupport.unwrapNullable(wrapper));
            }
        }
        CtlBillingType result = super.find(id);
        if (cache != null) {
            DaoCacheSupport.putNullable(cache, cacheKey, CtlBillingType.copyOf(result));
            return CtlBillingType.copyOf(result);
        }
        return result;
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<CtlBillingType> findByServiceType(String serviceType) {
        Cache cache = ctlCache();
        String cacheKey = null;
        if (cache != null && serviceType != null) {
            cacheKey = BY_TYPE_PREFIX + serviceType;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return copyList((List<CtlBillingType>) wrapper.get());
            }
        }
        Query query = entityManager.createQuery("select b from CtlBillingType b where b.id like ?1");
        query.setParameter(1, serviceType);

        List<CtlBillingType> results = query.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, Collections.unmodifiableList(copyList(results)));
            return copyList(results);
        }
        return results;
    }

    private static List<CtlBillingType> copyList(List<CtlBillingType> source) {
        if (source == null || source.isEmpty()) {
            return new ArrayList<>(0);
        }
        List<CtlBillingType> copies = new ArrayList<>(source.size());
        for (CtlBillingType item : source) {
            copies.add(CtlBillingType.copyOf(item));
        }
        return copies;
    }

    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true)
    @Override
    public void persist(AbstractModel<?> o) { super.persist(o); }

    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true)
    @Override
    public void merge(AbstractModel<?> o) { super.merge(o); }

    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true)
    @Override
    public void remove(AbstractModel<?> o) { super.remove(o); }

    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true)
    @Override
    public boolean remove(Object id) { return super.remove(id); }

    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true)
    @Override
    public CtlBillingType saveEntity(CtlBillingType entity) { return super.saveEntity(entity); }

    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<CtlBillingType> oList) { try { super.batchPersist(oList); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CTL_BILLING_CONFIG); } }

    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<CtlBillingType> oList, int batchSize) { try { super.batchPersist(oList, batchSize); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CTL_BILLING_CONFIG); } }

    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<CtlBillingType> oList) { try { super.batchRemove(oList); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CTL_BILLING_CONFIG); } }

    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<CtlBillingType> oList, int batchSize) { try { super.batchRemove(oList, batchSize); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CTL_BILLING_CONFIG); } }

    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true)
    @Override public void batchPersistAtomically(List<CtlBillingType> list) { super.batchPersistAtomically(list); }
    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true)
    @Override public void batchPersistAtomically(List<CtlBillingType> list, int size) { super.batchPersistAtomically(list, size); }
    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true)
    @Override public void batchRemoveAtomically(List<CtlBillingType> list) { super.batchRemoveAtomically(list); }
    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true)
    @Override public void batchRemoveAtomically(List<CtlBillingType> list, int size) { super.batchRemoveAtomically(list, size); }
    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<CtlBillingType> list) { try { super.batchPersistWithIndependentCommits(list); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CTL_BILLING_CONFIG); } }
    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<CtlBillingType> list, int size) { try { super.batchPersistWithIndependentCommits(list, size); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CTL_BILLING_CONFIG); } }
    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<CtlBillingType> list) { try { super.batchRemoveWithIndependentCommits(list); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CTL_BILLING_CONFIG); } }
    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<CtlBillingType> list, int size) { try { super.batchRemoveWithIndependentCommits(list, size); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CTL_BILLING_CONFIG); } }
}
