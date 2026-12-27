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
import java.util.TreeSet;

import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.CtlBillingServicePremium;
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
public class CtlBillingServicePremiumDaoImpl extends AbstractDaoImpl<CtlBillingServicePremium> implements CtlBillingServicePremiumDao {

    private static final String BY_CODE_PREFIX = "cbsp:code:";
    private static final String BY_STATUS_PREFIX = "cbsp:status:";
    private static final String SEARCH_PREMIUM_PREFIX = "cbsp:search:";
    private static final String BY_CODES_PREFIX = "cbsp:codes:";

    private CacheManager cacheManager;

    public CtlBillingServicePremiumDaoImpl() {
        super(CtlBillingServicePremium.class);
    }

    @Autowired(required = false)
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    private Cache ctlCache() {
        return DaoCacheSupport.resolveCache(cacheManager, CacheConfig.CTL_BILLING_CONFIG);
    }

    public List<CtlBillingServicePremium> findByServiceCode(String serviceCode) {
        Cache cache = ctlCache();
        String cacheKey = null;
        if (cache != null && serviceCode != null) {
            cacheKey = BY_CODE_PREFIX + serviceCode;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return copyList((List<CtlBillingServicePremium>) wrapper.get());
            }
        }
        Query q = entityManager.createQuery("select x from CtlBillingServicePremium x where x.serviceCode=?1");
        q.setParameter(1, serviceCode);

        List<CtlBillingServicePremium> results = q.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, Collections.unmodifiableList(copyList(results)));
            return copyList(results);
        }
        return results;
    }

    public List<CtlBillingServicePremium> findByStatus(String status) {
        Cache cache = ctlCache();
        String cacheKey = null;
        if (cache != null && status != null) {
            cacheKey = BY_STATUS_PREFIX + status;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return copyList((List<CtlBillingServicePremium>) wrapper.get());
            }
        }
        Query q = entityManager.createQuery("select x from CtlBillingServicePremium x where x.status=?1");
        q.setParameter(1, status);

        List<CtlBillingServicePremium> results = q.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, Collections.unmodifiableList(copyList(results)));
            return copyList(results);
        }
        return results;
    }

    public List<io.github.carlos_emr.carlos.billings.ca.on.dto.PremiumRow> search_ctlpremium(String status) {
        Cache cache = ctlCache();
        String cacheKey = null;
        if (cache != null && status != null) {
            cacheKey = SEARCH_PREMIUM_PREFIX + status;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return new ArrayList<>((List<io.github.carlos_emr.carlos.billings.ca.on.dto.PremiumRow>) wrapper.get());
            }
        }
        String jpql = "select new io.github.carlos_emr.carlos.billings.ca.on.dto.PremiumRow(b.serviceCode, c.description) from CtlBillingServicePremium b, BillingService c where b.serviceCode=c.serviceCode and b.status=?1 order by b.serviceCode, c.billingserviceDate desc";
        jakarta.persistence.TypedQuery<io.github.carlos_emr.carlos.billings.ca.on.dto.PremiumRow> q =
                entityManager.createQuery(jpql, io.github.carlos_emr.carlos.billings.ca.on.dto.PremiumRow.class);
        q.setParameter(1, status);
        List<io.github.carlos_emr.carlos.billings.ca.on.dto.PremiumRow> results = q.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, List.copyOf(results));
            return new ArrayList<>(results);
        }
        return results;
    }

    public List<CtlBillingServicePremium> findByServceCodes(List<String> serviceCodes) {
        Cache cache = ctlCache();
        SimpleKey cacheKey = null;
        if (cache != null && serviceCodes != null && !serviceCodes.isEmpty()) {
            TreeSet<String> sorted = new TreeSet<>();
            boolean hasNull = false;
            for (String code : serviceCodes) {
                if (code == null) {
                    hasNull = true;
                } else {
                    sorted.add(code);
                }
            }
            if (!hasNull) {
                cacheKey = new SimpleKey(BY_CODES_PREFIX, List.copyOf(sorted));
                Cache.ValueWrapper wrapper = cache.get(cacheKey);
                if (wrapper != null) {
                    return copyList((List<CtlBillingServicePremium>) wrapper.get());
                }
            }
        }
        Query query = createQuery("p", "p.serviceCode in (?1)");
        query.setParameter(1, serviceCodes);
        List<CtlBillingServicePremium> results = query.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, Collections.unmodifiableList(copyList(results)));
            return copyList(results);
        }
        return results;
    }

    private static List<CtlBillingServicePremium> copyList(List<CtlBillingServicePremium> source) {
        if (source == null || source.isEmpty()) {
            return new ArrayList<>(0);
        }
        List<CtlBillingServicePremium> copies = new ArrayList<>(source.size());
        for (CtlBillingServicePremium item : source) {
            copies.add(CtlBillingServicePremium.copyOf(item));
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
    public CtlBillingServicePremium saveEntity(CtlBillingServicePremium entity) { return super.saveEntity(entity); }

    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<CtlBillingServicePremium> oList) { try { super.batchPersist(oList); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CTL_BILLING_CONFIG); } }

    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<CtlBillingServicePremium> oList, int batchSize) { try { super.batchPersist(oList, batchSize); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CTL_BILLING_CONFIG); } }

    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<CtlBillingServicePremium> oList) { try { super.batchRemove(oList); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CTL_BILLING_CONFIG); } }

    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<CtlBillingServicePremium> oList, int batchSize) { try { super.batchRemove(oList, batchSize); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CTL_BILLING_CONFIG); } }

    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true)
    @Override public void batchPersistAtomically(List<CtlBillingServicePremium> list) { super.batchPersistAtomically(list); }
    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true)
    @Override public void batchPersistAtomically(List<CtlBillingServicePremium> list, int size) { super.batchPersistAtomically(list, size); }
    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true)
    @Override public void batchRemoveAtomically(List<CtlBillingServicePremium> list) { super.batchRemoveAtomically(list); }
    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true)
    @Override public void batchRemoveAtomically(List<CtlBillingServicePremium> list, int size) { super.batchRemoveAtomically(list, size); }
    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<CtlBillingServicePremium> list) { try { super.batchPersistWithIndependentCommits(list); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CTL_BILLING_CONFIG); } }
    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<CtlBillingServicePremium> list, int size) { try { super.batchPersistWithIndependentCommits(list, size); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CTL_BILLING_CONFIG); } }
    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<CtlBillingServicePremium> list) { try { super.batchRemoveWithIndependentCommits(list); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CTL_BILLING_CONFIG); } }
    @CacheEvict(value = CacheConfig.CTL_BILLING_CONFIG, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<CtlBillingServicePremium> list, int size) { try { super.batchRemoveWithIndependentCommits(list, size); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CTL_BILLING_CONFIG); } }
}
