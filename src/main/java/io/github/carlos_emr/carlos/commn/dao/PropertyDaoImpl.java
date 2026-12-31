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
import jakarta.persistence.TypedQuery;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.interceptor.SimpleKey;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class PropertyDaoImpl extends AbstractDaoImpl<Property> implements PropertyDao {

    private static final String BY_NAME_PREFIX = "prop:n:";
    private static final String GLOBAL_BY_NAME_PREFIX = "prop:gn:";
    private static final String BY_NAME_PROV_PREFIX = "prop:np:";
    private static final String BY_PROV_PREFIX = "prop:p:";
    private static final String CHECK_BY_NAME_PREFIX = "prop:check:";

    private CacheManager cacheManager;

    public PropertyDaoImpl() {
        super(Property.class);
    }

    /**
     * Enables caching for property lookups when a cache manager is available.
     *
     * @param cacheManager application cache manager
     */
    @Autowired(required = false)
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    private Cache propCache() {
        return DaoCacheSupport.resolveCache(cacheManager, CacheConfig.PROPERTIES);
    }

    /**
     * Find by name.
     *
     * @param name: property key name
     */
    @Override
    @SuppressWarnings("unchecked")
    public List<Property> findByName(String name) {
        Cache cache = propCache();
        String cacheKey = null;
        if (cache != null && name != null) {
            cacheKey = BY_NAME_PREFIX + name;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return copyList((List<Property>) wrapper.get());
            }
        }
        String sqlCommand = "select x from " + modelClass.getSimpleName() + " x where x.name=?1";
        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, name);
        List<Property> results = query.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, Collections.unmodifiableList(copyList(results)));
            return copyList(results);
        }
        return results;
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public List<Property> findByNameForUpdate(String name) {
        // Locking alone does not change the property. Writers call merge, persist or
        // removeByName, which invalidate both property DAOs on commit.
        List<Property> rows = entityManager.createQuery(
                        "select p from Property p where p.name=?1", Property.class)
                .setParameter(1, name)
                .setLockMode(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE).getResultList();
        for (Property row : rows) {
            entityManager.refresh(row, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        }
        return rows;
    }

    /**
     * Find a property by name where the providers number is null. This identifies a globally set property that is not tied to a specific providers.
     * This is more of a legacy function, since most new global properties should be added to SystemPreferences instead.
     *
     * @param name property key name
     * @return list of properties found matching criteria
     */
    @Override
    @SuppressWarnings("unchecked")
    public List<Property> findGlobalByName(String name) {
        Cache cache = propCache();
        String cacheKey = null;
        if (cache != null && name != null) {
            cacheKey = GLOBAL_BY_NAME_PREFIX + name;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return copyList((List<Property>) wrapper.get());
            }
        }
        String sqlCommand = "select x from " + modelClass.getSimpleName() + " x where x.name=?1 and x.providerNo is null";
        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, name);
        List<Property> results = query.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, Collections.unmodifiableList(copyList(results)));
            return copyList(results);
        }
        return results;
    }

    @Override
    public List<Property> findGlobalByName(Property.PROPERTY_KEY propertyName) {
        return findGlobalByName(propertyName.name());
    }

    public List<Property> findByNameAndProvider(Property.PROPERTY_KEY propertyName, String providerNo) {
        return findByNameAndProvider(propertyName.name(), providerNo);
    }

    /**
     * use method with enum parameter
     */
    @Deprecated
    @Override
    @SuppressWarnings("unchecked")
    public List<Property> findByNameAndProvider(String propertyName, String providerNo) {
        Cache cache = propCache();
        SimpleKey cacheKey = null;
        if (cache != null && propertyName != null && providerNo != null) {
            cacheKey = new SimpleKey(BY_NAME_PROV_PREFIX, propertyName, providerNo);
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return copyList((List<Property>) wrapper.get());
            }
        }
        TypedQuery<Property> query = createQuery("p", "p.name = ?1 AND p.providerNo = ?2");
        query.setParameter(1, propertyName);
        query.setParameter(2, providerNo);
        List<Property> results = query.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, Collections.unmodifiableList(copyList(results)));
            return copyList(results);
        }
        return results;
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<Property> findByProvider(String providerNo) {
        Cache cache = propCache();
        String cacheKey = null;
        if (cache != null && providerNo != null) {
            cacheKey = BY_PROV_PREFIX + providerNo;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return copyList((List<Property>) wrapper.get());
            }
        }
        TypedQuery<Property> query = createQuery("p", "p.providerNo = ?1");
        query.setParameter(1, providerNo);
        List<Property> results = query.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, Collections.unmodifiableList(copyList(results)));
            return copyList(results);
        }
        return results;
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS)
    public Property checkByName(String name) {
        Cache cache = propCache();
        String cacheKey = null;
        if (cache != null && name != null) {
            cacheKey = CHECK_BY_NAME_PREFIX + name;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return Property.copyOf(DaoCacheSupport.unwrapNullable(wrapper));
            }
        }

        // property.name is not unique (per-provider rows share names), so two overlapping first
        // saves of a clinic setting can leave two rows. Take the oldest: every checkByName read
        // and save then agrees on it, instead of every read failing (#6738).
        String sql = " select x from " + modelClass.getSimpleName() + " x where x.name=?1 order by x.id";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, name);
        query.setMaxResults(1);

        List<?> rows = query.getResultList();
        Property result = rows.isEmpty() ? null : (Property) rows.get(0);
        if (cache != null && cacheKey != null) {
            DaoCacheSupport.putNullable(cache, cacheKey, Property.copyOf(result));
            return Property.copyOf(result);
        }
        return result;
    }

    @Override
    public String getValueByNameAndDefault(String name, String defaultValue) {
        Property result = checkByName(name);
        if (result == null) {
            return defaultValue;
        } else {
            return result.getValue();
        }
    }

    @Override
    public List<Property> findByNameAndValue(String name, String value) {
        String sqlCommand = "select x from Property x where x.name=?1 and x.value=?2";
        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, name);
        query.setParameter(2, value);
        return query.getResultList();
    }

    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true)
    @Override
    public void removeByName(String name) {
        String sqlCommand = "delete from " + modelClass.getSimpleName() + " where name=?1";
        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, name);
        query.executeUpdate();
    }

    @Override
    public Boolean isActiveBooleanProperty(Property.PROPERTY_KEY name) {
        return isActiveBooleanProperty(name.name());
    }

    @Deprecated
    @Override
    public Boolean isActiveBooleanProperty(String name) {
        List<Property> properties = findByName(name);
        return !properties.isEmpty() && "true".equals(properties.get(0).getValue());
    }

    @Override
    public Boolean isActiveBooleanProperty(Property.PROPERTY_KEY name, String providerNo) {
        return isActiveBooleanProperty(name.name(), providerNo);
    }

    /**
     * use method with the enum parameter
     */
    @Deprecated
    @Override
    public Boolean isActiveBooleanProperty(String name, String providerNo) {
        List<Property> properties = findByNameAndProvider(name, providerNo);
        return !properties.isEmpty() && "true".equals(properties.get(0).getValue());
    }

    private static List<Property> copyList(List<Property> source) {
        if (source == null || source.isEmpty()) {
            return new ArrayList<>(0);
        }
        List<Property> copies = new ArrayList<>(source.size());
        for (Property item : source) {
            copies.add(Property.copyOf(item));
        }
        return copies;
    }

    /** {@inheritDoc} Invalidate property lookups when the transaction commits. */
    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true)
    @Override
    public void persist(AbstractModel<?> o) {
        super.persist(o);
    }

    /** {@inheritDoc} Invalidate property lookups when the transaction commits. */
    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true)
    @Override
    public void merge(AbstractModel<?> o) {
        super.merge(o);
    }

    /** {@inheritDoc} Invalidate property lookups when the transaction commits. */
    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true)
    @Override
    public void remove(AbstractModel<?> o) {
        super.remove(o);
    }

    /** {@inheritDoc} Invalidate property lookups when the transaction commits. */
    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true)
    @Override
    public boolean remove(Object id) {
        return super.remove(id);
    }

    /** {@inheritDoc} Invalidate property lookups when the transaction commits. */
    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true)
    @Override
    public Property saveEntity(Property entity) {
        return super.saveEntity(entity);
    }

    /** {@inheritDoc} Clear property lookups before and after the batch, including partial commits. */
    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<Property> oList) {
        try {
            super.batchPersist(oList);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROPERTIES);
        }
    }

    /** {@inheritDoc} Clear property lookups before and after the batch, including partial commits. */
    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<Property> oList, int batchSize) {
        try {
            super.batchPersist(oList, batchSize);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROPERTIES);
        }
    }

    /** {@inheritDoc} Clear property lookups before and after the batch, including partial commits. */
    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<Property> oList) {
        try {
            super.batchRemove(oList);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROPERTIES);
        }
    }

    /** {@inheritDoc} Clear property lookups before and after the batch, including partial commits. */
    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<Property> oList, int batchSize) {
        try {
            super.batchRemove(oList, batchSize);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROPERTIES);
        }
    }

    /** {@inheritDoc} Invalidate property lookups when the transaction commits. */
    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true)
    @Override
    public void batchPersistAtomically(List<Property> list) {
        super.batchPersistAtomically(list);
    }
    /** {@inheritDoc} Invalidate property lookups when the transaction commits. */
    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true)
    @Override
    public void batchPersistAtomically(List<Property> list, int size) {
        super.batchPersistAtomically(list, size);
    }
    /** {@inheritDoc} Invalidate property lookups when the transaction commits. */
    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true)
    @Override
    public void batchRemoveAtomically(List<Property> list) {
        super.batchRemoveAtomically(list);
    }
    /** {@inheritDoc} Invalidate property lookups when the transaction commits. */
    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true)
    @Override
    public void batchRemoveAtomically(List<Property> list, int size) {
        super.batchRemoveAtomically(list, size);
    }
    /** {@inheritDoc} Clear property lookups before and after the batch, including partial commits. */
    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersistWithIndependentCommits(List<Property> list) {
        try {
            super.batchPersistWithIndependentCommits(list);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROPERTIES);
        }
    }
    /** {@inheritDoc} Clear property lookups before and after the batch, including partial commits. */
    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersistWithIndependentCommits(List<Property> list, int size) {
        try {
            super.batchPersistWithIndependentCommits(list, size);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROPERTIES);
        }
    }
    /** {@inheritDoc} Clear property lookups before and after the batch, including partial commits. */
    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemoveWithIndependentCommits(List<Property> list) {
        try {
            super.batchRemoveWithIndependentCommits(list);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROPERTIES);
        }
    }
    /** {@inheritDoc} Clear property lookups before and after the batch, including partial commits. */
    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemoveWithIndependentCommits(List<Property> list, int size) {
        try {
            super.batchRemoveWithIndependentCommits(list, size);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROPERTIES);
        }
    }
}
