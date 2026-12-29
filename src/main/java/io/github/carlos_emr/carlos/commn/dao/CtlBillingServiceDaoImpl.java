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
import io.github.carlos_emr.carlos.commn.model.CtlBillingService;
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
public class CtlBillingServiceDaoImpl extends AbstractDaoImpl<CtlBillingService> implements CtlBillingServiceDao {

    private static final String ALL_KEY = "cbs:all";
    private static final String UNIQUE_TYPES_PREFIX = "cbs:ut:";
    private static final String BY_TYPE_ID_PREFIX = "cbs:tid:";
    private static final String BY_GROUP_TYPE_ID_PREFIX = "cbs:gtid:";
    private static final String BY_TYPE_PREFIX = "cbs:t:";
    private static final String TYPE_LIST_KEY = "cbs:typeList";
    private static final String BY_GROUP_TYPE_PREFIX = "cbs:gt:";
    private static final String SERVICE_TYPES_KEY = "cbs:st";
    private static final String SERVICE_TYPES_STATUS_PREFIX = "cbs:sts:";
    private static final String CODES_BY_TYPE_PREFIX = "cbs:codes:";

    private CacheManager cacheManager;

    public CtlBillingServiceDaoImpl() {
        super(CtlBillingService.class);
    }

    @Autowired(required = false)
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    private Cache ctlCache() {
        return DaoCacheSupport.resolveCache(cacheManager, CacheConfig.CTL_BILLING_CONFIG);
    }

    public List<CtlBillingService> findAll() {
        Cache cache = ctlCache();
        if (cache != null) {
            Cache.ValueWrapper wrapper = cache.get(ALL_KEY);
            if (wrapper != null) {
                return copyList((List<CtlBillingService>) wrapper.get());
            }
        }
        Query query = entityManager.createQuery("SELECT x FROM " + modelClass.getSimpleName() + " x");
        List<CtlBillingService> results = query.getResultList();
        if (cache != null) {
            cache.put(ALL_KEY, Collections.unmodifiableList(copyList(results)));
            return copyList(results);
        }
        return results;
    }

    /**
     * Gets distinct service type for services with the specific service status
     *
     * @param serviceStatus Status of the service to be retrieved
     * @return Returns list containing arrays of strings, where the first element represents the service type and the second element is the service type name.
     */
    public List<io.github.carlos_emr.carlos.billings.ca.on.dto.UniqueServiceTypeRow> getUniqueServiceTypes(String serviceStatus) {
        Cache cache = ctlCache();
        String cacheKey = null;
        if (cache != null && serviceStatus != null) {
            cacheKey = UNIQUE_TYPES_PREFIX + serviceStatus;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return new ArrayList<>((List<io.github.carlos_emr.carlos.billings.ca.on.dto.UniqueServiceTypeRow>) wrapper.get());
            }
        }
        String jpql = "SELECT DISTINCT new io.github.carlos_emr.carlos.billings.ca.on.dto.UniqueServiceTypeRow(b.serviceType, b.serviceTypeName) FROM CtlBillingService b WHERE b.status = ?1";
        jakarta.persistence.TypedQuery<io.github.carlos_emr.carlos.billings.ca.on.dto.UniqueServiceTypeRow> query =
                entityManager.createQuery(jpql, io.github.carlos_emr.carlos.billings.ca.on.dto.UniqueServiceTypeRow.class);
        query.setParameter(1, serviceStatus);
        List<io.github.carlos_emr.carlos.billings.ca.on.dto.UniqueServiceTypeRow> results = query.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, List.copyOf(results));
            return new ArrayList<>(results);
        }
        return results;
    }

    /**
     * Gets distinct service type for services with {@link #DEFAULT_STATUS}
     *
     * @return List of typed {@code (serviceType, serviceTypeName)} rows.
     */
    public List<io.github.carlos_emr.carlos.billings.ca.on.dto.UniqueServiceTypeRow> getUniqueServiceTypes() {
        return getUniqueServiceTypes(DEFAULT_STATUS);
    }

    public List<CtlBillingService> findByServiceTypeId(String serviceTypeId) {
        Cache cache = ctlCache();
        String cacheKey = null;
        if (cache != null && serviceTypeId != null) {
            cacheKey = BY_TYPE_ID_PREFIX + serviceTypeId;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return copyList((List<CtlBillingService>) wrapper.get());
            }
        }
        Query query = entityManager.createQuery("select b from CtlBillingService b where b.status='A' and b.serviceType like ?1");
        query.setParameter(1, serviceTypeId);

        List<CtlBillingService> results = query.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, Collections.unmodifiableList(copyList(results)));
            return copyList(results);
        }
        return results;
    }

    public List<CtlBillingService> findByServiceGroupAndServiceTypeId(String serviceGroup, String serviceTypeId) {
        Cache cache = ctlCache();
        SimpleKey cacheKey = null;
        if (cache != null && serviceGroup != null && serviceTypeId != null) {
            cacheKey = new SimpleKey(BY_GROUP_TYPE_ID_PREFIX, serviceGroup, serviceTypeId);
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return copyList((List<CtlBillingService>) wrapper.get());
            }
        }
        Query query = entityManager.createQuery("select b from CtlBillingService b where b.status='A' and b.serviceGroup = ?1 and b.serviceType like ?2");
        query.setParameter(1, serviceGroup);
        query.setParameter(2, serviceTypeId);

        List<CtlBillingService> results = query.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, Collections.unmodifiableList(copyList(results)));
            return copyList(results);
        }
        return results;
    }

    public List<CtlBillingService> findByServiceType(String serviceTypeId) {
        Cache cache = ctlCache();
        String cacheKey = null;
        if (cache != null && serviceTypeId != null) {
            cacheKey = BY_TYPE_PREFIX + serviceTypeId;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return copyList((List<CtlBillingService>) wrapper.get());
            }
        }
        Query query = entityManager.createQuery("select b from CtlBillingService b where b.serviceType like ?1");
        query.setParameter(1, serviceTypeId);

        List<CtlBillingService> results = query.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, Collections.unmodifiableList(copyList(results)));
            return copyList(results);
        }
        return results;
    }

    public List<CtlBillingService> getServiceTypeList() {
        Cache cache = ctlCache();
        if (cache != null) {
            Cache.ValueWrapper wrapper = cache.get(TYPE_LIST_KEY);
            if (wrapper != null) {
                return copyList((List<CtlBillingService>) wrapper.get());
            }
        }
        Query query = entityManager.createQuery("SELECT bs FROM " + modelClass.getSimpleName() + " bs WHERE bs.id IN (SELECT MIN(bs2.id) FROM " + modelClass.getSimpleName() + " bs2 GROUP BY bs2.serviceTypeName)");
        List<CtlBillingService> results = query.getResultList();
        if (cache != null) {
            cache.put(TYPE_LIST_KEY, Collections.unmodifiableList(copyList(results)));
            return copyList(results);
        }
        return results;
    }

    /**
     * Gets all service type names and service types from the {@link CtlBillingService} instances.
     */

    public List<Object[]> getAllServiceTypes() {
        Query query = entityManager.createQuery("SELECT bs.serviceTypeName, bs.serviceType FROM " + modelClass.getSimpleName() + " bs GROUP BY bs.serviceType, bs.serviceTypeName");
        return query.getResultList();
    }

    /**
     * Gets all {@link CtlBillingService} instance with the specified service group
     *
     * @param serviceGroup Service group to ge services for
     * @return Returns all persistent services found
     */
    public List<CtlBillingService> findByServiceGroup(String serviceGroup) {
        return findByServiceGroupAndServiceType(serviceGroup, null);
    }

    /**
     * Gets all {@link CtlBillingService} instance with the specified service group
     *
     * @param serviceGroup Service group to ge services for
     * @return Returns all persistent services found
     */

    public List<CtlBillingService> findByServiceGroupAndServiceType(String serviceGroup, String serviceType) {
        Cache cache = ctlCache();
        SimpleKey cacheKey = null;
        if (cache != null && serviceGroup != null) {
            cacheKey = new SimpleKey(BY_GROUP_TYPE_PREFIX, serviceGroup, serviceType);
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return copyList((List<CtlBillingService>) wrapper.get());
            }
        }
        StringBuilder buf = new StringBuilder("FROM " + modelClass.getSimpleName() + " bs WHERE bs.serviceGroup = ?1");
        boolean isServiceTypeSpecified = serviceType != null;
        if (isServiceTypeSpecified)
            buf.append(" AND bs.serviceType = ?2");
        Query query = entityManager.createQuery(buf.toString());
        query.setParameter(1, serviceGroup);
        if (isServiceTypeSpecified)
            query.setParameter(2, serviceType);
        List<CtlBillingService> results = query.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, Collections.unmodifiableList(copyList(results)));
            return copyList(results);
        }
        return results;
    }


    public List<Object[]> findUniqueServiceTypesByCode(String serviceCode) {
        String sql = "SELECT DISTINCT s.serviceTypeName, s.serviceType from CtlBillingService s " +
                "WHERE s.status='A' " +
                "AND s.serviceCode = ?1";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, serviceCode);
        return query.getResultList();
    }

    public List<io.github.carlos_emr.carlos.billings.ca.on.dto.ServiceTypeRow> findServiceTypes() {
        Cache cache = ctlCache();
        if (cache != null) {
            Cache.ValueWrapper wrapper = cache.get(SERVICE_TYPES_KEY);
            if (wrapper != null) {
                return new ArrayList<>((List<io.github.carlos_emr.carlos.billings.ca.on.dto.ServiceTypeRow>) wrapper.get());
            }
        }
        String sql = "SELECT DISTINCT new io.github.carlos_emr.carlos.billings.ca.on.dto.ServiceTypeRow(s.serviceType, s.serviceTypeName) FROM CtlBillingService s WHERE s.status != 'D' AND s.serviceType IS NOT NULL AND LENGTH(TRIM(s.serviceType)) > 0";
        jakarta.persistence.TypedQuery<io.github.carlos_emr.carlos.billings.ca.on.dto.ServiceTypeRow> query =
                entityManager.createQuery(sql, io.github.carlos_emr.carlos.billings.ca.on.dto.ServiceTypeRow.class);
        List<io.github.carlos_emr.carlos.billings.ca.on.dto.ServiceTypeRow> results = query.getResultList();
        if (cache != null) {
            cache.put(SERVICE_TYPES_KEY, List.copyOf(results));
            return new ArrayList<>(results);
        }
        return results;
    }

    public List<io.github.carlos_emr.carlos.billings.ca.on.dto.ServiceTypeRow> findServiceTypesByStatus(String status) {
        Cache cache = ctlCache();
        String cacheKey = null;
        if (cache != null && status != null) {
            cacheKey = SERVICE_TYPES_STATUS_PREFIX + status;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return new ArrayList<>((List<io.github.carlos_emr.carlos.billings.ca.on.dto.ServiceTypeRow>) wrapper.get());
            }
        }
        // Normalized to (serviceType, serviceTypeName) ordering — matches findServiceTypes.
        // Legacy SQL projected (serviceTypeName, serviceType); the BillingOnFormServiceGridComposer
        // consumer was reading that reversed shape and is updated alongside this DAO.
        String sql = "SELECT DISTINCT new io.github.carlos_emr.carlos.billings.ca.on.dto.ServiceTypeRow(s.serviceType, s.serviceTypeName) FROM CtlBillingService s WHERE s.status = ?1";
        jakarta.persistence.TypedQuery<io.github.carlos_emr.carlos.billings.ca.on.dto.ServiceTypeRow> query =
                entityManager.createQuery(sql, io.github.carlos_emr.carlos.billings.ca.on.dto.ServiceTypeRow.class);
        query.setParameter(1, status);
        List<io.github.carlos_emr.carlos.billings.ca.on.dto.ServiceTypeRow> results = query.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, List.copyOf(results));
            return new ArrayList<>(results);
        }
        return results;
    }

    public List<Object> findServiceCodesByType(String serviceType) {
        Cache cache = ctlCache();
        String cacheKey = null;
        if (cache != null && serviceType != null) {
            cacheKey = CODES_BY_TYPE_PREFIX + serviceType;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return new ArrayList<>((List<Object>) wrapper.get());
            }
        }
        String sql = "SELECT DISTINCT bs.serviceCode FROM CtlBillingService bs " +
                "WHERE bs.status <> 'D' " +
                "AND bs.serviceType = ?1";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, serviceType);
        List<Object> results = query.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, Collections.unmodifiableList(new ArrayList<>(results)));
            return new ArrayList<>(results);
        }
        return results;
    }

    @CacheEvict(value = {CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES}, allEntries = true)
    @Override
    public void remove(Integer id) {
        CtlBillingService entity = entityManager.find(CtlBillingService.class, id);
        if (entity != null) {
            entityManager.remove(entity);
        }
    }

    @CacheEvict(value = {CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES}, allEntries = true)
    @Override
    public void persist(CtlBillingService ctlBillingService) {
        if (ctlBillingService.getId() == null) {
            entityManager.persist(ctlBillingService);
        } else {
            entityManager.merge(ctlBillingService);
        }
    }

    private static List<CtlBillingService> copyList(List<CtlBillingService> source) {
        if (source == null || source.isEmpty()) {
            return new ArrayList<>(0);
        }
        List<CtlBillingService> copies = new ArrayList<>(source.size());
        for (CtlBillingService item : source) {
            copies.add(CtlBillingService.copyOf(item));
        }
        return copies;
    }

    @CacheEvict(value = {CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES}, allEntries = true)
    @Override
    public void persist(AbstractModel<?> o) { super.persist(o); }

    @CacheEvict(value = {CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES}, allEntries = true)
    @Override
    public void merge(AbstractModel<?> o) { super.merge(o); }

    @CacheEvict(value = {CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES}, allEntries = true)
    @Override
    public void remove(AbstractModel<?> o) { super.remove(o); }

    @CacheEvict(value = {CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES}, allEntries = true)
    @Override
    public boolean remove(Object id) { return super.remove(id); }

    @CacheEvict(value = {CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES}, allEntries = true)
    @Override
    public CtlBillingService saveEntity(CtlBillingService entity) { return super.saveEntity(entity); }

    @CacheEvict(value = {CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES}, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<CtlBillingService> oList) { try { super.batchPersist(oList); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES); } }

    @CacheEvict(value = {CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES}, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<CtlBillingService> oList, int batchSize) { try { super.batchPersist(oList, batchSize); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES); } }

    @CacheEvict(value = {CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES}, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<CtlBillingService> oList) { try { super.batchRemove(oList); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES); } }

    @CacheEvict(value = {CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES}, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<CtlBillingService> oList, int batchSize) { try { super.batchRemove(oList, batchSize); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES); } }

    @CacheEvict(value = {CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES}, allEntries = true)
    @Override public void batchPersistAtomically(List<CtlBillingService> list) { super.batchPersistAtomically(list); }
    @CacheEvict(value = {CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES}, allEntries = true)
    @Override public void batchPersistAtomically(List<CtlBillingService> list, int size) { super.batchPersistAtomically(list, size); }
    @CacheEvict(value = {CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES}, allEntries = true)
    @Override public void batchRemoveAtomically(List<CtlBillingService> list) { super.batchRemoveAtomically(list); }
    @CacheEvict(value = {CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES}, allEntries = true)
    @Override public void batchRemoveAtomically(List<CtlBillingService> list, int size) { super.batchRemoveAtomically(list, size); }
    @CacheEvict(value = {CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES}, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<CtlBillingService> list) { try { super.batchPersistWithIndependentCommits(list); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES); } }
    @CacheEvict(value = {CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES}, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<CtlBillingService> list, int size) { try { super.batchPersistWithIndependentCommits(list, size); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES); } }
    @CacheEvict(value = {CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES}, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<CtlBillingService> list) { try { super.batchRemoveWithIndependentCommits(list); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES); } }
    @CacheEvict(value = {CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES}, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<CtlBillingService> list, int size) { try { super.batchRemoveWithIndependentCommits(list, size); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.CTL_BILLING_CONFIG, CacheConfig.BILLING_SERVICES); } }
}
