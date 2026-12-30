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
import java.util.Collections;
import java.util.List;

import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional
public class SecRoleDaoImpl extends AbstractDaoImpl<SecRole> implements SecRoleDao {

    private static final String ALL_KEY = "commn:all";
    private static final String ALL_NAMES_KEY = "commn:allNames";
    private static final String BY_NAME_KEY_PREFIX = "commn:name:";

    private CacheManager cacheManager;

    public SecRoleDaoImpl() {
        super(SecRole.class);
    }

    @Autowired(required = false)
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    private Cache authCache() {
        return DaoCacheSupport.resolveAuthorizationCache(cacheManager, CacheConfig.SEC_ROLES);
    }

    // A staff precheck can precede a concurrent change. Re-read both the target's
    // assignments and the actor's privileges after acquiring the administration lock.
    @CacheEvict(value = {CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES, CacheConfig.PROGRAM_PROVIDERS, CacheConfig.SEC_OBJ_PRIVILEGES},
            allEntries = true)
    @Override
    public void lockRoleAdministration() {
        // Every installation with assignable roles has a first role. Role edits are infrequent.
        // A database lock also orders changes made by different application instances.
        if (entityManager.createQuery("select r from SecRole r order by r.id", SecRole.class)
                .setMaxResults(1).setLockMode(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
                .getResultList().isEmpty()) {
            throw new IllegalStateException("No clinic roles are configured.");
        }
    }

    @Override
    public boolean isRoleNameInUse(String name) {
        // Include inactive assignments and orphaned grants. Use equality, since "_" in
        // a role name must never act as a LIKE wildcard.
        return !entityManager.createQuery(
                "select 1 from ProviderData p where lower(trim(p.id)) = lower(:name)", Integer.class)
                .setParameter("name", name).setMaxResults(1).getResultList().isEmpty()
                || !entityManager.createQuery(
                "select 1 from Secuserrole r where lower(trim(r.roleName)) = lower(:name)", Integer.class)
                .setParameter("name", name).setMaxResults(1).getResultList().isEmpty()
                || !entityManager.createQuery(
                "select 1 from SecObjPrivilege p where lower(trim(p.id.roleUserGroup)) = lower(:name)", Integer.class)
                .setParameter("name", name).setMaxResults(1).getResultList().isEmpty();
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<SecRole> findAll() {
        Cache cache = authCache();
        if (cache != null) {
            Cache.ValueWrapper wrapper = cache.get(ALL_KEY);
            if (wrapper != null) {
                return copyList((List<SecRole>) wrapper.get());
            }
        }

        Query query = entityManager.createQuery("select x from SecRole x order by x.name");
        List<SecRole> results = query.getResultList();
        if (cache != null) {
            cache.put(ALL_KEY, Collections.unmodifiableList(copyList(results)));
            return copyList(results);
        }
        return results;
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<String> findAllNames() {
        Cache cache = authCache();
        if (cache != null) {
            Cache.ValueWrapper wrapper = cache.get(ALL_NAMES_KEY);
            if (wrapper != null) {
                return new ArrayList<>((List<String>) wrapper.get());
            }
        }

        Query query = entityManager.createQuery("select x.name from SecRole x order by x.name");
        List<String> results = query.getResultList();
        if (cache != null) {
            cache.put(ALL_NAMES_KEY, List.copyOf(results));
            return new ArrayList<>(results);
        }
        return results;
    }

    @Override
    public SecRole findByName(String name) {
        Cache cache = authCache();
        String cacheKey = null;
        if (cache != null && name != null) {
            cacheKey = BY_NAME_KEY_PREFIX + name;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return SecRole.copyOf(DaoCacheSupport.unwrapNullable(wrapper));
            }
        }

        Query q = entityManager.createQuery("select x from SecRole x where x.name=?1");
        q.setParameter(1, name);
        SecRole result = this.getSingleResultOrNull(q);
        if (cache != null && cacheKey != null) {
            DaoCacheSupport.putNullable(cache, cacheKey, SecRole.copyOf(result));
            return SecRole.copyOf(result);
        }
        return result;
    }

    @Override
    public List<SecRole> findAllOrderByRole() {
        return findAll();
    }

    private static List<SecRole> copyList(List<SecRole> source) {
        if (source == null || source.isEmpty()) {
            return new ArrayList<>(0);
        }
        List<SecRole> copies = new ArrayList<>(source.size());
        for (SecRole role : source) {
            copies.add(SecRole.copyOf(role));
        }
        return copies;
    }

    @CacheEvict(value = {CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true)
    @Override
    public void persist(AbstractModel<?> o) { super.persist(o); }

    @CacheEvict(value = {CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true)
    @Override
    public void merge(AbstractModel<?> o) { super.merge(o); }

    @CacheEvict(value = {CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true)
    @Override
    public void remove(AbstractModel<?> o) { super.remove(o); }

    @CacheEvict(value = {CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true)
    @Override
    public boolean remove(Object id) { return super.remove(id); }

    @CacheEvict(value = {CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true)
    @Override
    public SecRole saveEntity(SecRole entity) { return super.saveEntity(entity); }

    @CacheEvict(value = {CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<SecRole> oList) { try { super.batchPersist(oList); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES, CacheConfig.PROGRAM_PROVIDERS); } }

    @CacheEvict(value = {CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<SecRole> oList, int batchSize) { try { super.batchPersist(oList, batchSize); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES, CacheConfig.PROGRAM_PROVIDERS); } }

    @CacheEvict(value = {CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<SecRole> oList) { try { super.batchRemove(oList); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES, CacheConfig.PROGRAM_PROVIDERS); } }

    @CacheEvict(value = {CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<SecRole> oList, int batchSize) { try { super.batchRemove(oList, batchSize); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES, CacheConfig.PROGRAM_PROVIDERS); } }

    @CacheEvict(value = {CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true)
    @Override public void batchPersistAtomically(List<SecRole> list) { super.batchPersistAtomically(list); }
    @CacheEvict(value = {CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true)
    @Override public void batchPersistAtomically(List<SecRole> list, int size) { super.batchPersistAtomically(list, size); }
    @CacheEvict(value = {CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true)
    @Override public void batchRemoveAtomically(List<SecRole> list) { super.batchRemoveAtomically(list); }
    @CacheEvict(value = {CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true)
    @Override public void batchRemoveAtomically(List<SecRole> list, int size) { super.batchRemoveAtomically(list, size); }
    @CacheEvict(value = {CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<SecRole> list) { try { super.batchPersistWithIndependentCommits(list); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES, CacheConfig.PROGRAM_PROVIDERS); } }
    @CacheEvict(value = {CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<SecRole> list, int size) { try { super.batchPersistWithIndependentCommits(list, size); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES, CacheConfig.PROGRAM_PROVIDERS); } }
    @CacheEvict(value = {CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<SecRole> list) { try { super.batchRemoveWithIndependentCommits(list); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES, CacheConfig.PROGRAM_PROVIDERS); } }
    @CacheEvict(value = {CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<SecRole> list, int size) { try { super.batchRemoveWithIndependentCommits(list, size); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES, CacheConfig.PROGRAM_PROVIDERS); } }
}
