/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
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

import java.util.List;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import jakarta.persistence.LockModeType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Repository;

@Repository
public class ProviderPreferenceDaoImpl extends AbstractDaoImpl<ProviderPreference> implements ProviderPreferenceDao {

    private static final String BY_ID_PREFIX = "pref:id:";

    private CacheManager cacheManager;

    public ProviderPreferenceDaoImpl() {
        super(ProviderPreference.class);
    }

    @Override
    public ProviderPreference findForUpdate(String providerNo) {
        ProviderPreference preference = entityManager.find(ProviderPreference.class, providerNo, LockModeType.PESSIMISTIC_WRITE);
        if (preference != null) {
            // A row this transaction has read before is still the copy from then: the lock alone does not read it again.
            entityManager.refresh(preference, LockModeType.PESSIMISTIC_WRITE);
        }
        return preference;
    }

    @Autowired(required = false)
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    private Cache prefCache() {
        return DaoCacheSupport.resolveCache(cacheManager, CacheConfig.PROVIDER_PREFERENCES);
    }

    @Override
    public ProviderPreference find(Object id) {
        if (id == null) {
            return null;
        }
        Cache cache = prefCache();
        String cacheKey = BY_ID_PREFIX + id;
        if (cache != null) {
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return ProviderPreference.copyOf(DaoCacheSupport.unwrapNullable(wrapper));
            }
        }
        ProviderPreference result = super.find(id);
        if (cache != null) {
            DaoCacheSupport.putNullable(cache, cacheKey, ProviderPreference.copyOf(result));
            return ProviderPreference.copyOf(result);
        }
        return result;
    }

    @CacheEvict(value = CacheConfig.PROVIDER_PREFERENCES, allEntries = true)
    @Override
    public void persist(AbstractModel<?> o) { super.persist(o); }

    @CacheEvict(value = CacheConfig.PROVIDER_PREFERENCES, allEntries = true)
    @Override
    public void merge(AbstractModel<?> o) { super.merge(o); }

    @CacheEvict(value = CacheConfig.PROVIDER_PREFERENCES, allEntries = true)
    @Override
    public void remove(AbstractModel<?> o) { super.remove(o); }

    @CacheEvict(value = CacheConfig.PROVIDER_PREFERENCES, allEntries = true)
    @Override
    public boolean remove(Object id) { return super.remove(id); }

    @CacheEvict(value = CacheConfig.PROVIDER_PREFERENCES, allEntries = true)
    @Override
    public ProviderPreference saveEntity(ProviderPreference entity) { return super.saveEntity(entity); }

    @CacheEvict(value = CacheConfig.PROVIDER_PREFERENCES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<ProviderPreference> oList) { try { super.batchPersist(oList); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROVIDER_PREFERENCES); } }

    @CacheEvict(value = CacheConfig.PROVIDER_PREFERENCES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<ProviderPreference> oList, int batchSize) { try { super.batchPersist(oList, batchSize); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROVIDER_PREFERENCES); } }

    @CacheEvict(value = CacheConfig.PROVIDER_PREFERENCES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<ProviderPreference> oList) { try { super.batchRemove(oList); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROVIDER_PREFERENCES); } }

    @CacheEvict(value = CacheConfig.PROVIDER_PREFERENCES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<ProviderPreference> oList, int batchSize) { try { super.batchRemove(oList, batchSize); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROVIDER_PREFERENCES); } }

    @CacheEvict(value = CacheConfig.PROVIDER_PREFERENCES, allEntries = true)
    @Override public void batchPersistAtomically(List<ProviderPreference> list) { super.batchPersistAtomically(list); }
    @CacheEvict(value = CacheConfig.PROVIDER_PREFERENCES, allEntries = true)
    @Override public void batchPersistAtomically(List<ProviderPreference> list, int size) { super.batchPersistAtomically(list, size); }
    @CacheEvict(value = CacheConfig.PROVIDER_PREFERENCES, allEntries = true)
    @Override public void batchRemoveAtomically(List<ProviderPreference> list) { super.batchRemoveAtomically(list); }
    @CacheEvict(value = CacheConfig.PROVIDER_PREFERENCES, allEntries = true)
    @Override public void batchRemoveAtomically(List<ProviderPreference> list, int size) { super.batchRemoveAtomically(list, size); }
    @CacheEvict(value = CacheConfig.PROVIDER_PREFERENCES, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<ProviderPreference> list) { try { super.batchPersistWithIndependentCommits(list); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROVIDER_PREFERENCES); } }
    @CacheEvict(value = CacheConfig.PROVIDER_PREFERENCES, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<ProviderPreference> list, int size) { try { super.batchPersistWithIndependentCommits(list, size); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROVIDER_PREFERENCES); } }
    @CacheEvict(value = CacheConfig.PROVIDER_PREFERENCES, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<ProviderPreference> list) { try { super.batchRemoveWithIndependentCommits(list); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROVIDER_PREFERENCES); } }
    @CacheEvict(value = CacheConfig.PROVIDER_PREFERENCES, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<ProviderPreference> list, int size) { try { super.batchRemoveWithIndependentCommits(list, size); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROVIDER_PREFERENCES); } }
}
