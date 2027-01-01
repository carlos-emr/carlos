/**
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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.persistence.Query;
import jakarta.persistence.LockModeType;
import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import io.github.carlos_emr.carlos.phone.PhoneFields;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.interceptor.SimpleKey;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import io.github.carlos_emr.carlos.commn.model.UserProperty;
import org.springframework.stereotype.Repository;

/**
 * @author rjonasz
 */
@Repository
public class UserPropertyDAOImpl extends AbstractDaoImpl<UserProperty> implements UserPropertyDAO {

    private static final String INCOMING_DOC_Q_PREFIX = "up:inDocQ:";
    private static final String PROV_NAME_PREFIX = "up:pn:";
    private static final String NAME_PREFIX = "up:n:";
    private static final String ALL_BY_PROV_PREFIX = "up:allP:";
    private static final String MAP_BY_NAMES_PREFIX = "up:pNames:";

    // The preceding two coordination keys belong to provider linking and prevention settings.
    private static final int MCEDT_ACCOUNT_LOCK = ProviderLabRoutingDao.PROVIDER_LINKING_RULES_LOCK + 2;

    private CacheManager cacheManager;

    @Autowired(required = false)
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    private Cache propCache() {
        return DaoCacheSupport.resolveCache(cacheManager, CacheConfig.PROPERTIES);
    }

    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true)
    @Override
    @Transactional
    public void replaceMcedtPassword(String encrypted) {
        if (encrypted == null || !encrypted.startsWith(UserProperty.MCEDT_PASSWORD_PREFIX + "{ENC}")) {
            throw new IllegalArgumentException("An encrypted MCEDT account value is required");
        }
        // Also serialize the very first insert, before there is a property row to lock.
        entityManager.createNativeQuery("INSERT INTO providerLabRoutingLock (lab_no) VALUES (?1) "
                        + "ON DUPLICATE KEY UPDATE lab_no=VALUES(lab_no)")
                .setParameter(1, MCEDT_ACCOUNT_LOCK).executeUpdate();
        var existing = entityManager.createQuery("select p from UserProperty p where p.name = :name order by p.id",
                        UserProperty.class)
                .setParameter("name", UserProperty.MCEDT_ACCOUNT_PASSWORD)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList();
        if (existing.isEmpty()) {
            var property = new UserProperty();
            property.setName(UserProperty.MCEDT_ACCOUNT_PASSWORD);
            property.setValue(encrypted);
            persist(property);
        } else {
            // Old installations can have more than one row. Never leave an older copy active.
            existing.forEach(property -> property.setValue(encrypted));
        }
    }

    /**
     * Creates a new instance of UserPropertyDAO
     */
    public UserPropertyDAOImpl() {
        super(UserProperty.class);
    }

    @Override
    @Transactional
    public boolean lockProviderPreferences(String providerNo) {
        return providerNo != null
                && entityManager.find(Provider.class, providerNo, LockModeType.PESSIMISTIC_WRITE) != null;
    }

    private UserProperty findManagedIncomingDocumentQueue(String providerNo) {
        return entityManager.createQuery("select p from UserProperty p where p.providerNo = :owner "
                        + "and p.name = :name order by p.id", UserProperty.class)
                .setParameter("owner", providerNo)
                .setParameter("name", UserProperty.INCOMING_DOCUMENT_DEFAULT_QUEUE)
                .setMaxResults(1).getResultList().stream().findFirst().orElse(null);
    }

    @Override
    @Transactional(readOnly = true)
    public UserProperty findIncomingDocumentQueue(String providerNo) {
        Cache cache = propCache();
        String cacheKey = null;
        if (cache != null && providerNo != null) {
            cacheKey = INCOMING_DOC_Q_PREFIX + providerNo;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return UserProperty.copyOf(DaoCacheSupport.unwrapNullable(wrapper));
            }
        }
        UserProperty result = findManagedIncomingDocumentQueue(providerNo);
        if (cache != null && cacheKey != null) {
            DaoCacheSupport.putNullable(cache, cacheKey, UserProperty.copyOf(result));
            return UserProperty.copyOf(result);
        }
        return result;
    }

    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true)
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void selectIncomingDocumentQueue(String providerNo, String queue) {
        // A form submission can have an older read view. Start the preference transaction
        // with the owner lock so the next read includes any preceding selection's commit.
        java.util.Objects.requireNonNull(queue, "An explicit queue selection is required");
        if (!lockProviderPreferences(providerNo)) {
            throw new SecurityException("Unknown incoming document queue preference owner");
        }
        UserProperty preference = findManagedIncomingDocumentQueue(providerNo);
        if (preference == null) {
            preference = new UserProperty();
            preference.setName(UserProperty.INCOMING_DOCUMENT_DEFAULT_QUEUE);
            preference.setProviderNo(providerNo);
            preference.setValue(queue);
            entityManager.persist(preference);
        } else if (!queue.equals(preference.getValue())) {
            preference.setValue(queue);
        }
    }


    /**
     * Serializes preference creation against the existing owner row, including when there is
     * no property row to lock yet. Deleting all matching rows also repairs historical duplicates.
     * The owner lock and replacement remain in one transaction, so Default cannot leave a stale copy.
     */
    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true)
    @Override
    @Transactional
    public void replaceTicklerTaskAssignee(String providerNo, String value) {
        if (providerNo == null || entityManager.find(Provider.class, providerNo, LockModeType.PESSIMISTIC_WRITE) == null) {
            throw new IllegalArgumentException("Unknown tickler preference owner");
        }
        entityManager.createQuery("delete from UserProperty p where p.providerNo = :owner and p.name = :name")
                .setParameter("owner", providerNo)
                .setParameter("name", UserProperty.TICKLER_TASK_ASSIGNEE)
                .executeUpdate();
        if (value != null) {
            UserProperty property = new UserProperty();
            property.setProviderNo(providerNo);
            property.setName(UserProperty.TICKLER_TASK_ASSIGNEE);
            property.setValue(value);
            entityManager.persist(property);
        }
    }

    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true)
    @Override
    public void delete(UserProperty prop) {
        if (prop != null && prop.getId() != null) {
            remove(prop.getId());
        }
    }

    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true)
    public void saveProp(String provider, String userPropertyName, String value) {
        UserProperty prop = queryProp(provider, userPropertyName, false);
        if (prop == null) {
            prop = new UserProperty();
            prop.setProviderNo(provider);
            prop.setName(userPropertyName);
        }
        prop.setValue(value);
        saveProp(prop);
    }

    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true)
    public void saveProp(UserProperty prop) {
        if (prop.getId() != null && prop.getId().intValue() > 0) {
            merge(prop);
        } else {
            persist(prop);
        }
    }

    //Should properties be updateable?
    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true)
    public void saveProp(String name, String val) {
        if (val != null) {
            UserProperty prop = getProp(name);
            if (prop == null) {
                prop = new UserProperty();
                prop.setName(name);
            }
            prop.setValue(val);
            saveProp(prop);
        }
    }

    public String getStringValue(String provider, String propertyName) {
        try {
            UserProperty prop = getProp(provider, propertyName);
            return prop == null ? null : prop.getValue();
        } catch (Exception e) {
            return null;
        }
    }

    public List<UserProperty> getAllProperties(String name, List<String> list) {
        Query query = entityManager.createQuery("select p from UserProperty p where p.name = ?1 and p.providerNo in ?2");
        query.setParameter(1, name);
        query.setParameter(2, list);

        return query.getResultList();
    }

    public List<UserProperty> getPropValues(String name, String value) {
        Query query = entityManager.createQuery("select p from UserProperty p where p.name = ?1 and p.value = ?2");
        query.setParameter(1, name);
        query.setParameter(2, value);

        return query.getResultList();
    }

    @Override
    public UserProperty getPropUncached(String prov, String name) {
        boolean forUpdate = TransactionSynchronizationManager.isActualTransactionActive()
                && !TransactionSynchronizationManager.isCurrentTransactionReadOnly();
        return queryProp(prov, name, forUpdate);
    }

    private UserProperty queryProp(String prov, String name, boolean forUpdate) {
        // Oldest row first: legacy data can hold duplicate (provider, name) rows, and saveProp must
        // update the same row getProviderPropertiesByNames reads.
        Query query = entityManager.createQuery("select p from UserProperty p where p.providerNo = ?1 and p.name = ?2 order by p.id");
        query.setParameter(1, prov);
        query.setParameter(2, name);
        if (forUpdate) {
            query.setLockMode(LockModeType.PESSIMISTIC_WRITE);
        }

        @SuppressWarnings("unchecked")
        List<UserProperty> list = query.getResultList();
        // Database collation can also return non-contact settings such as RXPHONE.
        // Use the same exact key and oldest id as the bulk preferences display.
        if (list == null || list.isEmpty()) {
            return null;
        }
        return PhoneFields.isContactKey("property", name)
                ? list.stream().filter(row -> name.equals(row.getName())).findFirst().orElse(null)
                : list.getFirst();
    }

    public UserProperty getProp(String prov, String name) {
        Cache cache = DaoCacheSupport.isCacheableReadContext() ? propCache() : null;
        SimpleKey cacheKey = null;
        if (cache != null && prov != null && name != null) {
            cacheKey = new SimpleKey(PROV_NAME_PREFIX, prov, name);
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return UserProperty.copyOf(DaoCacheSupport.unwrapNullable(wrapper));
            }
        }
        long generation = DaoCacheSupport.captureGeneration(cache);
        UserProperty result = queryProp(prov, name, false);
        if (cache != null && cacheKey != null) {
            DaoCacheSupport.putNullable(cache, cacheKey, UserProperty.copyOf(result), generation);
            return UserProperty.copyOf(result);
        }
        return result;
    }

    public UserProperty getProp(String name) {
        Cache cache = propCache();
        String cacheKey = null;
        if (cache != null && name != null) {
            cacheKey = NAME_PREFIX + name;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return UserProperty.copyOf(DaoCacheSupport.unwrapNullable(wrapper));
            }
        }

        Query query = entityManager.createQuery("select p from UserProperty p where p.name = ?1");
        query.setParameter(1, name);

        @SuppressWarnings("unchecked")
        List<UserProperty> list = query.getResultList();
        UserProperty result = (list != null && !list.isEmpty()) ? list.get(0) : null;
        if (cache != null && cacheKey != null) {
            DaoCacheSupport.putNullable(cache, cacheKey, UserProperty.copyOf(result));
            return UserProperty.copyOf(result);
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    public List<UserProperty> getDemographicProperties(String providerNo) {
        Cache cache = propCache();
        String cacheKey = null;
        if (cache != null && providerNo != null) {
            cacheKey = ALL_BY_PROV_PREFIX + providerNo;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return copyList((List<UserProperty>) wrapper.get());
            }
        }

        Query query = entityManager.createQuery("select p from UserProperty p where p.providerNo = ?1");
        query.setParameter(1, providerNo);

        List<UserProperty> list = query.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, Collections.unmodifiableList(copyList(list)));
            return copyList(list);
        }
        return list;
    }

    public Map<String, String> getProviderPropertiesAsMap(String providerNo) {
        return UserProperty.displayedValues(getDemographicProperties(providerNo));
    }

    @Override
    @SuppressWarnings("unchecked")
    public Map<String, String> getProviderPropertiesByNames(String providerNo, Collection<String> names) {
        Map<String, String> map = new HashMap<>();
        if (providerNo == null || names == null || names.isEmpty()) {
            return map;
        }
        Cache cache = propCache();
        SimpleKey cacheKey = cache == null ? null
                : DaoCacheSupport.sortedNamesKey(new SimpleKey(MAP_BY_NAMES_PREFIX, providerNo), names);
        if (cacheKey != null) {
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return new HashMap<>((Map<String, String>) wrapper.get());
            }
        }

        Query query = entityManager.createQuery(
                "select p from UserProperty p where p.providerNo = ?1 and p.name in ?2 order by p.id");
        query.setParameter(1, providerNo);
        query.setParameter(2, names);

        List<UserProperty> list = query.getResultList();
        for (UserProperty p : list) {
            // Ordered by id: a duplicated name resolves to its oldest row, deterministically, even
            // when that row's value is NULL (putIfAbsent would let a later row replace a null).
            if (!map.containsKey(p.getName())) {
                map.put(p.getName(), p.getValue());
            }
        }
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, Collections.unmodifiableMap(new HashMap<>(map)));
        }
        return map;
    }

    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true)
    public void saveProperties(String providerNo, Map<String, String> props) {
        for (String key : props.keySet()) {
            String value = props.get(key);
            if (value == null) value = new String();
            UserProperty prop = null;
            if ((prop = this.getProp(providerNo, key)) != null) {
                prop.setValue(value);
            } else {
                prop = new UserProperty();
                prop.setName(key);
                prop.setProviderNo(providerNo);
                prop.setValue(value);
            }
            saveProp(prop);
        }
    }

    private static List<UserProperty> copyList(List<UserProperty> source) {
        if (source == null || source.isEmpty()) {
            return new ArrayList<>(0);
        }
        List<UserProperty> copies = new ArrayList<>(source.size());
        for (UserProperty item : source) {
            copies.add(UserProperty.copyOf(item));
        }
        return copies;
    }

    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true)
    @Override
    public void persist(AbstractModel<?> o) { super.persist(o); }

    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true)
    @Override
    public void merge(AbstractModel<?> o) { super.merge(o); }

    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true)
    @Override
    public void remove(AbstractModel<?> o) { super.remove(o); }

    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true)
    @Override
    public boolean remove(Object id) { return super.remove(id); }

    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true)
    @Override
    public UserProperty saveEntity(UserProperty entity) { return super.saveEntity(entity); }

    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<UserProperty> oList) { try { super.batchPersist(oList); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROPERTIES); } }

    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<UserProperty> oList, int batchSize) { try { super.batchPersist(oList, batchSize); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROPERTIES); } }

    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<UserProperty> oList) { try { super.batchRemove(oList); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROPERTIES); } }

    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<UserProperty> oList, int batchSize) { try { super.batchRemove(oList, batchSize); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROPERTIES); } }

    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true)
    @Override public void batchPersistAtomically(List<UserProperty> list) { super.batchPersistAtomically(list); }
    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true)
    @Override public void batchPersistAtomically(List<UserProperty> list, int size) { super.batchPersistAtomically(list, size); }
    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true)
    @Override public void batchRemoveAtomically(List<UserProperty> list) { super.batchRemoveAtomically(list); }
    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true)
    @Override public void batchRemoveAtomically(List<UserProperty> list, int size) { super.batchRemoveAtomically(list, size); }
    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<UserProperty> list) { try { super.batchPersistWithIndependentCommits(list); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROPERTIES); } }
    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<UserProperty> list, int size) { try { super.batchPersistWithIndependentCommits(list, size); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROPERTIES); } }
    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<UserProperty> list) { try { super.batchRemoveWithIndependentCommits(list); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROPERTIES); } }
    @CacheEvict(value = CacheConfig.PROPERTIES, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<UserProperty> list, int size) { try { super.batchRemoveWithIndependentCommits(list, size); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.PROPERTIES); } }
}
