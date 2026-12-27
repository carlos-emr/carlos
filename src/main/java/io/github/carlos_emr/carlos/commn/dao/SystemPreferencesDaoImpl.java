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

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.interceptor.SimpleKey;
import org.springframework.stereotype.Repository;

import jakarta.persistence.Query;
import java.util.*;

@Repository
@SuppressWarnings("unchecked")
public class SystemPreferencesDaoImpl extends AbstractDaoImpl<SystemPreferences> implements SystemPreferencesDao {

    private static final String BY_NAME_PREFIX = "sp:n:";
    private static final String BY_NAMES_PREFIX = "sp:ns:";

    private CacheManager cacheManager;

    public SystemPreferencesDaoImpl() {
        super(SystemPreferences.class);
    }

    @Autowired(required = false)
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    private Cache prefCache() {
        return DaoCacheSupport.resolveCache(cacheManager, CacheConfig.SYSTEM_PREFERENCES);
    }

    @Override
    public <T extends Enum<T>> SystemPreferences findPreferenceByName(Enum<T> name) {
        return findPreferenceByName(name.name());
    }

    @CacheEvict(value = CacheConfig.SYSTEM_PREFERENCES, allEntries = true)
    @Override
    public <T extends Enum<T>> void upsertPreference(Enum<T> name, String value) {
        Date now = new Date();
        int updated = entityManager.createQuery(
                        "UPDATE SystemPreferences sp SET sp.value = ?1, sp.updateDate = ?2 WHERE sp.name = ?3")
                .setParameter(1, value)
                .setParameter(2, now)
                .setParameter(3, name.name())
                .executeUpdate();
        if (updated == 0) {
            // Some JDBC configurations report changed rather than matched rows, so an identical
            // re-save can report 0; count explicitly before inserting (same as OceanSettingDaoImpl).
            Long rows = entityManager.createQuery(
                            "SELECT COUNT(sp) FROM SystemPreferences sp WHERE sp.name = ?1", Long.class)
                    .setParameter(1, name.name())
                    .getSingleResult();
            if (rows == 0L) {
                persist(new SystemPreferences(name.name(), value));
            }
        }
    }

    @CacheEvict(value = CacheConfig.SYSTEM_PREFERENCES, allEntries = true)
    @Override
    public <T extends Enum<T>> void upsertPreferences(Map<T, String> values) {
        // Joins the DAO's class-level transaction, so the whole group commits or rolls back together.
        for (Map.Entry<T, String> entry : values.entrySet()) {
            upsertPreference(entry.getKey(), entry.getValue());
        }
    }

    /**
     * DEPRECATED: use enumerator
     */
    private SystemPreferences findPreferenceByName(String name) {
        Cache cache = prefCache();
        String cacheKey = null;
        if (cache != null && name != null) {
            cacheKey = BY_NAME_PREFIX + name;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return SystemPreferences.copyOf(DaoCacheSupport.unwrapNullable(wrapper));
            }
        }

        Query query = entityManager.createQuery(
                "FROM SystemPreferences sp WHERE sp.name = ?1 ORDER BY sp.updateDate DESC, sp.id DESC");
        query.setParameter(1, name);

        List<SystemPreferences> results = query.getResultList();
        SystemPreferences result = results.isEmpty() ? null : results.get(0);
        if (cache != null && cacheKey != null) {
            DaoCacheSupport.putNullable(cache, cacheKey, SystemPreferences.copyOf(result));
            return SystemPreferences.copyOf(result);
        }
        return result;
    }

    private List<SystemPreferences> findPreferencesByNames(List<String> names) {
        if (names == null || names.isEmpty()) {
            return new ArrayList<>(0);
        }
        Cache cache = prefCache();
        SimpleKey cacheKey = null;
        if (cache != null) {
            TreeSet<String> sorted = new TreeSet<>();
            boolean hasNull = false;
            for (String n : names) {
                if (n == null) {
                    hasNull = true;
                } else {
                    sorted.add(n);
                }
            }
            if (!hasNull) {
                cacheKey = new SimpleKey(BY_NAMES_PREFIX, List.copyOf(sorted));
                Cache.ValueWrapper wrapper = cache.get(cacheKey);
                if (wrapper != null) {
                    return copyList((List<SystemPreferences>) wrapper.get());
                }
            }
        }

        Query query = entityManager.createQuery("FROM SystemPreferences sp WHERE sp.name IN (?1)");
        query.setParameter(1, names);

        List<SystemPreferences> results = query.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, Collections.unmodifiableList(copyList(results)));
            return copyList(results);
        }
        return results;
    }

    @Override
    public <E extends Enum<E>> List<SystemPreferences> findPreferencesByNames(Class<E> clazz) {
        List<String> parameters = new ArrayList<>();
        for (Enum<E> enumValue : EnumSet.allOf(clazz)) {
            parameters.add(enumValue.name());
        }

        return findPreferencesByNames(parameters);
    }

    @Override
    public <E extends Enum<E>> Map<String, Boolean> findByKeysAsMap(Class<E> clazz) {
        List<String> keyList = new ArrayList<>();
        for (Enum<E> enumValue : EnumSet.allOf(clazz)) {
            keyList.add(enumValue.name());
        }
        return findByKeysAsMap(keyList);
    }

    /**
     * Gets a map of system preference values
     *
     * @param keys List of preference keys to search for in the database
     * @return Map of preference keys with their associated boolean value
     */
    private Map<String, Boolean> findByKeysAsMap(List<String> keys) {
        List<SystemPreferences> preferences = findPreferencesByNames(keys);
        Map<String, Boolean> preferenceMap = new HashMap<String, Boolean>();

        for (SystemPreferences preference : preferences) {
            preferenceMap.put(preference.getName(), preference.getValueAsBoolean());
        }

        return preferenceMap;
    }

    @Override
    public <T extends Enum<T>> boolean isReadBooleanPreference(Enum<T> name) {
        return isReadBooleanPreference(name.name());
    }

    private boolean isReadBooleanPreference(String name) {
        SystemPreferences preference = findPreferenceByName(name);
        return (preference != null && Boolean.parseBoolean(preference.getValue()));
    }

    @Override
    public <T extends Enum<T>> int getReadIntPreference(Enum<T> name, int defaultValue, int min, int max) {
        if (name == null) {
            return defaultValue;
        }
        SystemPreferences preference = findPreferenceByName(name.name());
        if (preference == null || preference.getValue() == null || preference.getValue().trim().isEmpty()) {
            return defaultValue;
        }
        try {
            int parsed = Integer.parseInt(preference.getValue().trim());
            if (parsed < min || parsed > max) {
                return defaultValue;
            }
            return parsed;
        } catch (NumberFormatException _) {
            return defaultValue;
        }
    }

    @Override
    public <T extends Enum<T>> boolean isPreferenceValueEquals(Enum<T> preferenceName, String trueValueStr) {
        return isPreferenceValueEquals(preferenceName.name(), trueValueStr);
    }

    private boolean isPreferenceValueEquals(String preferenceName, String trueValueStr) {
        SystemPreferences preference = findPreferenceByName(preferenceName);
        return (preference != null && trueValueStr.equals(preference.getValue()));
    }

    private static List<SystemPreferences> copyList(List<SystemPreferences> source) {
        if (source == null || source.isEmpty()) {
            return new ArrayList<>(0);
        }
        List<SystemPreferences> copies = new ArrayList<>(source.size());
        for (SystemPreferences item : source) {
            copies.add(SystemPreferences.copyOf(item));
        }
        return copies;
    }

    @CacheEvict(value = CacheConfig.SYSTEM_PREFERENCES, allEntries = true)
    @Override
    public void persist(AbstractModel<?> o) { super.persist(o); }

    @CacheEvict(value = CacheConfig.SYSTEM_PREFERENCES, allEntries = true)
    @Override
    public void merge(AbstractModel<?> o) { super.merge(o); }

    @CacheEvict(value = CacheConfig.SYSTEM_PREFERENCES, allEntries = true)
    @Override
    public void remove(AbstractModel<?> o) { super.remove(o); }

    @CacheEvict(value = CacheConfig.SYSTEM_PREFERENCES, allEntries = true)
    @Override
    public boolean remove(Object id) { return super.remove(id); }

    @CacheEvict(value = CacheConfig.SYSTEM_PREFERENCES, allEntries = true)
    @Override
    public SystemPreferences saveEntity(SystemPreferences entity) { return super.saveEntity(entity); }

    @CacheEvict(value = CacheConfig.SYSTEM_PREFERENCES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<SystemPreferences> oList) { try { super.batchPersist(oList); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.SYSTEM_PREFERENCES); } }

    @CacheEvict(value = CacheConfig.SYSTEM_PREFERENCES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<SystemPreferences> oList, int batchSize) { try { super.batchPersist(oList, batchSize); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.SYSTEM_PREFERENCES); } }

    @CacheEvict(value = CacheConfig.SYSTEM_PREFERENCES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<SystemPreferences> oList) { try { super.batchRemove(oList); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.SYSTEM_PREFERENCES); } }

    @CacheEvict(value = CacheConfig.SYSTEM_PREFERENCES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<SystemPreferences> oList, int batchSize) { try { super.batchRemove(oList, batchSize); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.SYSTEM_PREFERENCES); } }

    @CacheEvict(value = CacheConfig.SYSTEM_PREFERENCES, allEntries = true)
    @Override public void batchPersistAtomically(List<SystemPreferences> list) { super.batchPersistAtomically(list); }
    @CacheEvict(value = CacheConfig.SYSTEM_PREFERENCES, allEntries = true)
    @Override public void batchPersistAtomically(List<SystemPreferences> list, int size) { super.batchPersistAtomically(list, size); }
    @CacheEvict(value = CacheConfig.SYSTEM_PREFERENCES, allEntries = true)
    @Override public void batchRemoveAtomically(List<SystemPreferences> list) { super.batchRemoveAtomically(list); }
    @CacheEvict(value = CacheConfig.SYSTEM_PREFERENCES, allEntries = true)
    @Override public void batchRemoveAtomically(List<SystemPreferences> list, int size) { super.batchRemoveAtomically(list, size); }
    @CacheEvict(value = CacheConfig.SYSTEM_PREFERENCES, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<SystemPreferences> list) { try { super.batchPersistWithIndependentCommits(list); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.SYSTEM_PREFERENCES); } }
    @CacheEvict(value = CacheConfig.SYSTEM_PREFERENCES, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<SystemPreferences> list, int size) { try { super.batchPersistWithIndependentCommits(list, size); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.SYSTEM_PREFERENCES); } }
    @CacheEvict(value = CacheConfig.SYSTEM_PREFERENCES, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<SystemPreferences> list) { try { super.batchRemoveWithIndependentCommits(list); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.SYSTEM_PREFERENCES); } }
    @CacheEvict(value = CacheConfig.SYSTEM_PREFERENCES, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<SystemPreferences> list, int size) { try { super.batchRemoveWithIndependentCommits(list, size); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.SYSTEM_PREFERENCES); } }
}
