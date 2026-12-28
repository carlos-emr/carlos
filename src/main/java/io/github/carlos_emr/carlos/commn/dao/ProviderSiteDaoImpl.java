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
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderSite;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@SuppressWarnings("unchecked")
public class ProviderSiteDaoImpl extends AbstractDaoImpl<ProviderSite> implements ProviderSiteDao {

    private static final String BY_PROVIDER_PREFIX = "byProvider:";
    private static final String ACTIVE_WITH_SITES_PREFIX = "activeWithSites:";
    private static final String ACTIVE_SHARED_SITES_PREFIX = "activeSharedSites:";
    private static final String PROVIDERS_BY_SITE_NAME_PREFIX = "providersBySiteName:";
    private static final String BY_SITE_ID_PREFIX = "bySiteId:";

    private CacheManager cacheManager;

    public ProviderSiteDaoImpl() {
        super(ProviderSite.class);
    }

    @Autowired(required = false)
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    @Transactional(readOnly = true)
    @Override
    public List<ProviderSite> findByProviderNo(String providerNo) {
        Cache cache = cacheForRead();
        if (cache != null && providerNo != null) {
            String key = BY_PROVIDER_PREFIX + providerNo;
            Cache.ValueWrapper wrapper = cache.get(key);
            if (wrapper != null && wrapper.get() != null) {
                return copyProviderSiteList((List<ProviderSite>) wrapper.get());
            }
            long gen = DaoCacheSupport.captureGeneration(cache);
            String sql = "select x from ProviderSite x where x.id.providerNo=?1";
            Query query = entityManager.createQuery(sql);
            query.setParameter(1, providerNo);
            List<ProviderSite> results = query.getResultList();
            List<ProviderSite> snapshot = copyProviderSiteList(results);
            DaoCacheSupport.put(cache, key, Collections.unmodifiableList(snapshot), gen);
            return copyProviderSiteList(snapshot);
        }
        String sql = "select x from ProviderSite x where x.id.providerNo=?1";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, providerNo);

        return query.getResultList();
    }

    @Transactional(readOnly = true)
    @Override
    public List<Provider> findActiveProvidersWithSites(String providerNo) {
        Cache cache = cacheForRead();
        if (cache != null && providerNo != null) {
            String key = ACTIVE_WITH_SITES_PREFIX + providerNo;
            Cache.ValueWrapper wrapper = cache.get(key);
            if (wrapper != null && wrapper.get() != null) {
                return copyProviderList((List<Provider>) wrapper.get());
            }
            long gen = DaoCacheSupport.captureGeneration(cache);
            List<Provider> results = queryActiveProvidersWithSites(providerNo);
            List<Provider> snapshot = copyProviderList(results);
            DaoCacheSupport.put(cache, key, Collections.unmodifiableList(snapshot), gen);
            return copyProviderList(snapshot);
        }
        return queryActiveProvidersWithSites(providerNo);
    }

    private List<Provider> queryActiveProvidersWithSites(String providerNo) {
        String sql = "FROM Provider p where p.status = '1' AND p.ohipNo != '' " +
                "AND EXISTS( " +
                "   FROM ProviderSite s WHERE p.providerNo = s.id.providerNo " +
                "   AND s.id.siteId IN ( " +
                "       SELECT ss.id.siteId FROM ProviderSite ss WHERE ss.id.providerNo = ?1 " +
                "   )" +
                ")" +
                "ORDER BY p.lastName, p.firstName";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, providerNo);
        return query.getResultList();
    }

    @Transactional(readOnly = true)
    @Override
    public List<ProviderSite> findLinksAtSharedActiveSites(String providerNo) {
        if (providerNo == null || providerNo.isBlank()) {
            return List.of();
        }
        return entityManager.createQuery("""
                select memberLink from ProviderSite memberLink
                where memberLink.id.siteId in (
                    select ownLink.id.siteId from ProviderSite ownLink, Site s
                    where ownLink.id.providerNo = :providerNo
                    and ownLink.id.siteId = s.siteId and s.status <> 0
                )
                """, ProviderSite.class).setParameter("providerNo", providerNo).getResultList();
    }

    @Transactional(readOnly = true)
    @Override
    public List<Provider> findActiveProvidersBySharedSites(String providerNo) {
        Cache cache = cacheForRead();
        if (cache != null && providerNo != null) {
            String key = ACTIVE_SHARED_SITES_PREFIX + providerNo;
            Cache.ValueWrapper wrapper = cache.get(key);
            if (wrapper != null && wrapper.get() != null) {
                return copyProviderList((List<Provider>) wrapper.get());
            }
            long gen = DaoCacheSupport.captureGeneration(cache);
            List<Provider> results = queryActiveProvidersBySharedSites(providerNo);
            List<Provider> snapshot = copyProviderList(results);
            DaoCacheSupport.put(cache, key, Collections.unmodifiableList(snapshot), gen);
            return copyProviderList(snapshot);
        }
        return queryActiveProvidersBySharedSites(providerNo);
    }

    private List<Provider> queryActiveProvidersBySharedSites(String providerNo) {
        String sql = "FROM Provider p where p.status = '1' " +
                "AND p.providerNo NOT LIKE '-%' " +
                "AND EXISTS( " +
                "   FROM ProviderSite s, Site st WHERE p.providerNo = s.id.providerNo " +
                "   AND st.siteId = s.id.siteId AND st.status = 1 " +
                "   AND s.id.siteId IN ( " +
                "       SELECT ss.id.siteId FROM ProviderSite ss WHERE ss.id.providerNo = ?1 " +
                "   )" +
                ")" +
                "ORDER BY p.lastName, p.firstName";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, providerNo);
        return query.getResultList();
    }

    @Transactional(readOnly = true)
    @Override
    public List<String> findByProviderNoBySiteName(String siteName) {
        Cache cache = cacheForRead();
        if (cache != null && siteName != null) {
            String key = PROVIDERS_BY_SITE_NAME_PREFIX + siteName;
            Cache.ValueWrapper wrapper = cache.get(key);
            if (wrapper != null && wrapper.get() != null) {
                return new ArrayList<>((List<String>) wrapper.get());
            }
            long gen = DaoCacheSupport.captureGeneration(cache);
            String sql = "select x.id.providerNo from ProviderSite x, Site s where x.id.siteId=s.siteId and s.name=?1";
            Query query = entityManager.createQuery(sql);
            query.setParameter(1, siteName);
            List<String> results = query.getResultList();
            DaoCacheSupport.put(cache, key, List.copyOf(results), gen);
            return new ArrayList<>(results);
        }
        String sql = "select x.id.providerNo from ProviderSite x, Site s where x.id.siteId=s.siteId and s.name=?1";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, siteName);

        return query.getResultList();
    }

    @Transactional(readOnly = true)
    @Override
    public List<ProviderSite> findBySiteId(Integer siteId) {
        Cache cache = cacheForRead();
        if (cache != null && siteId != null) {
            String key = BY_SITE_ID_PREFIX + siteId;
            Cache.ValueWrapper wrapper = cache.get(key);
            if (wrapper != null && wrapper.get() != null) {
                return copyProviderSiteList((List<ProviderSite>) wrapper.get());
            }
            long gen = DaoCacheSupport.captureGeneration(cache);
            String sql = "select x from ProviderSite x where x.id.siteId=?1";
            Query query = entityManager.createQuery(sql);
            query.setParameter(1, siteId);
            List<ProviderSite> results = query.getResultList();
            List<ProviderSite> snapshot = copyProviderSiteList(results);
            DaoCacheSupport.put(cache, key, Collections.unmodifiableList(snapshot), gen);
            return copyProviderSiteList(snapshot);
        }
        String sql = "select x from ProviderSite x where x.id.siteId=?1";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, siteId);

        return query.getResultList();
    }

    private Cache cacheForRead() {
        if (!DaoCacheSupport.isCacheableReadContext()) {
            return null;
        }
        return DaoCacheSupport.resolveAuthorizationCache(cacheManager, CacheConfig.PROVIDER_SITES);
    }

    private static List<ProviderSite> copyProviderSiteList(List<ProviderSite> source) {
        List<ProviderSite> copies = new ArrayList<>(source.size());
        for (ProviderSite item : source) {
            copies.add(ProviderSite.copyOf(item));
        }
        return copies;
    }

    private static List<Provider> copyProviderList(List<Provider> source) {
        List<Provider> copies = new ArrayList<>(source.size());
        for (Provider item : source) {
            copies.add(Provider.copyOf(item));
        }
        return copies;
    }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true),
        @CacheEvict(value = CacheConfig.SITES, allEntries = true)
    })
    @Override public void persist(AbstractModel<?> o) { super.persist(o); }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true),
        @CacheEvict(value = CacheConfig.SITES, allEntries = true)
    })
    @Override public void merge(AbstractModel<?> o) { super.merge(o); }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true),
        @CacheEvict(value = CacheConfig.SITES, allEntries = true)
    })
    @Override public void remove(AbstractModel<?> o) { super.remove(o); }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true),
        @CacheEvict(value = CacheConfig.SITES, allEntries = true)
    })
    @Override public boolean remove(Object id) { return super.remove(id); }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true),
        @CacheEvict(value = CacheConfig.SITES, allEntries = true)
    })
    @Override public ProviderSite saveEntity(ProviderSite entity) { return super.saveEntity(entity); }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.SITES, allEntries = true, beforeInvocation = true)
    })
    @Override public void batchPersist(List<ProviderSite> oList) {
        try {
            super.batchPersist(oList);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROVIDER_SITES, CacheConfig.SITES);
        }
    }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.SITES, allEntries = true, beforeInvocation = true)
    })
    @Override public void batchPersist(List<ProviderSite> oList, int batchSize) {
        try {
            super.batchPersist(oList, batchSize);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROVIDER_SITES, CacheConfig.SITES);
        }
    }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.SITES, allEntries = true, beforeInvocation = true)
    })
    @Override public void batchRemove(List<ProviderSite> oList) {
        try {
            super.batchRemove(oList);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROVIDER_SITES, CacheConfig.SITES);
        }
    }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.SITES, allEntries = true, beforeInvocation = true)
    })
    @Override public void batchRemove(List<ProviderSite> oList, int batchSize) {
        try {
            super.batchRemove(oList, batchSize);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROVIDER_SITES, CacheConfig.SITES);
        }
    }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true),
        @CacheEvict(value = CacheConfig.SITES, allEntries = true)
    })
    @Override public void batchPersistAtomically(List<ProviderSite> list) { super.batchPersistAtomically(list); }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true),
        @CacheEvict(value = CacheConfig.SITES, allEntries = true)
    })
    @Override public void batchPersistAtomically(List<ProviderSite> list, int size) { super.batchPersistAtomically(list, size); }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true),
        @CacheEvict(value = CacheConfig.SITES, allEntries = true)
    })
    @Override public void batchRemoveAtomically(List<ProviderSite> list) { super.batchRemoveAtomically(list); }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true),
        @CacheEvict(value = CacheConfig.SITES, allEntries = true)
    })
    @Override public void batchRemoveAtomically(List<ProviderSite> list, int size) { super.batchRemoveAtomically(list, size); }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.SITES, allEntries = true, beforeInvocation = true)
    })
    @Override public void batchPersistWithIndependentCommits(List<ProviderSite> list) {
        try {
            super.batchPersistWithIndependentCommits(list);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROVIDER_SITES, CacheConfig.SITES);
        }
    }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.SITES, allEntries = true, beforeInvocation = true)
    })
    @Override public void batchPersistWithIndependentCommits(List<ProviderSite> list, int size) {
        try {
            super.batchPersistWithIndependentCommits(list, size);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROVIDER_SITES, CacheConfig.SITES);
        }
    }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.SITES, allEntries = true, beforeInvocation = true)
    })
    @Override public void batchRemoveWithIndependentCommits(List<ProviderSite> list) {
        try {
            super.batchRemoveWithIndependentCommits(list);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROVIDER_SITES, CacheConfig.SITES);
        }
    }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.SITES, allEntries = true, beforeInvocation = true)
    })
    @Override public void batchRemoveWithIndependentCommits(List<ProviderSite> list, int size) {
        try {
            super.batchRemoveWithIndependentCommits(list, size);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROVIDER_SITES, CacheConfig.SITES);
        }
    }
}
