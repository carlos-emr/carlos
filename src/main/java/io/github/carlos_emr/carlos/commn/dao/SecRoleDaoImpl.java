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

import java.util.List;

import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.config.CacheConfig;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional
public class SecRoleDaoImpl extends AbstractDaoImpl<SecRole> implements SecRoleDao {

    public SecRoleDaoImpl() {
        super(SecRole.class);
    }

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
    public List<SecRole> findAll() {
        StringBuilder sb = new StringBuilder();
        sb.append("select x from SecRole x");

        sb.append(" order by x.name");

        Query query = entityManager.createQuery(sb.toString());

        @SuppressWarnings("unchecked")
        List<SecRole> results = query.getResultList();

        return results;
    }

    @Override
    public List<String> findAllNames() {
        StringBuilder sb = new StringBuilder();
        sb.append("select x.name from SecRole x");

        sb.append(" order by x.name");

        Query query = entityManager.createQuery(sb.toString());

        @SuppressWarnings("unchecked")
        List<String> results = query.getResultList();

        return results;
    }

    @Override
    public SecRole findByName(String name) {
        Query q = entityManager.createQuery("select x from SecRole x where x.name=?1");

        q.setParameter(1, name);

        return this.getSingleResultOrNull(q);
    }

    @Override
    public List<SecRole> findAllOrderByRole() {
        Query query = entityManager.createQuery("select x from SecRole x order by x.name");

        @SuppressWarnings("unchecked")
        List<SecRole> results = query.getResultList();

        return results;
    }

    @CacheEvict(value = CacheConfig.PROGRAM_PROVIDERS, allEntries = true)
    @Override public void persist(AbstractModel<?> o) { super.persist(o); }

    @CacheEvict(value = CacheConfig.PROGRAM_PROVIDERS, allEntries = true)
    @Override public void merge(AbstractModel<?> o) { super.merge(o); }

    @CacheEvict(value = CacheConfig.PROGRAM_PROVIDERS, allEntries = true)
    @Override public void remove(AbstractModel<?> o) { super.remove(o); }

    @CacheEvict(value = CacheConfig.PROGRAM_PROVIDERS, allEntries = true)
    @Override public boolean remove(Object id) { return super.remove(id); }

    @CacheEvict(value = CacheConfig.PROGRAM_PROVIDERS, allEntries = true)
    @Override public SecRole saveEntity(SecRole entity) { return super.saveEntity(entity); }

    @CacheEvict(value = CacheConfig.PROGRAM_PROVIDERS, allEntries = true, beforeInvocation = true)
    @Override public void batchPersist(List<SecRole> oList) { super.batchPersist(oList); }

    @CacheEvict(value = CacheConfig.PROGRAM_PROVIDERS, allEntries = true, beforeInvocation = true)
    @Override public void batchPersist(List<SecRole> oList, int batchSize) { super.batchPersist(oList, batchSize); }

    @CacheEvict(value = CacheConfig.PROGRAM_PROVIDERS, allEntries = true, beforeInvocation = true)
    @Override public void batchRemove(List<SecRole> oList) { super.batchRemove(oList); }

    @CacheEvict(value = CacheConfig.PROGRAM_PROVIDERS, allEntries = true, beforeInvocation = true)
    @Override public void batchRemove(List<SecRole> oList, int batchSize) { super.batchRemove(oList, batchSize); }

    @CacheEvict(value = CacheConfig.PROGRAM_PROVIDERS, allEntries = true)
    @Override public void batchPersistAtomically(List<SecRole> list) { super.batchPersistAtomically(list); }

    @CacheEvict(value = CacheConfig.PROGRAM_PROVIDERS, allEntries = true)
    @Override public void batchPersistAtomically(List<SecRole> list, int size) { super.batchPersistAtomically(list, size); }

    @CacheEvict(value = CacheConfig.PROGRAM_PROVIDERS, allEntries = true)
    @Override public void batchRemoveAtomically(List<SecRole> list) { super.batchRemoveAtomically(list); }

    @CacheEvict(value = CacheConfig.PROGRAM_PROVIDERS, allEntries = true)
    @Override public void batchRemoveAtomically(List<SecRole> list, int size) { super.batchRemoveAtomically(list, size); }

    @CacheEvict(value = CacheConfig.PROGRAM_PROVIDERS, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<SecRole> list) { super.batchPersistWithIndependentCommits(list); }

    @CacheEvict(value = CacheConfig.PROGRAM_PROVIDERS, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<SecRole> list, int size) { super.batchPersistWithIndependentCommits(list, size); }

    @CacheEvict(value = CacheConfig.PROGRAM_PROVIDERS, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<SecRole> list) { super.batchRemoveWithIndependentCommits(list); }

    @CacheEvict(value = CacheConfig.PROGRAM_PROVIDERS, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<SecRole> list, int size) { super.batchRemoveWithIndependentCommits(list, size); }
}
