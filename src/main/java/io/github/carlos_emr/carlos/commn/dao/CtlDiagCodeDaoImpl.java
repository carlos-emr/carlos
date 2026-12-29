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

import java.util.List;
import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.NativeSql;
import io.github.carlos_emr.carlos.commn.model.CtlDiagCode;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Repository;

@Repository
public class CtlDiagCodeDaoImpl extends AbstractDaoImpl<CtlDiagCode> implements CtlDiagCodeDao {

    private CacheManager cacheManager;

    @Autowired(required = false)
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    public CtlDiagCodeDaoImpl() {
        super(CtlDiagCode.class);
    }

    @SuppressWarnings("unchecked")
    @NativeSql({"ctl_diagcode", "diagnosticcode"})
    public List<Object[]> getDiagnostics(String billRegion, String serviceType) {
        Query query = entityManager.createNativeQuery("SELECT d.diagnostic_code, d.description FROM diagnosticcode d, "
                + "ctl_diagcode c WHERE d.diagnostic_code=c.diagnostic_code and d.region = ?1 and c.servicetype = ?2");
        query.setParameter(1, billRegion);
        query.setParameter(2, serviceType);
        return query.getResultList();
    }

    public List<CtlDiagCode> findByServiceType(String serviceType) {
        Query q = entityManager.createQuery("select x from CtlDiagCode x where x.serviceType = ?1");
        q.setParameter(1, serviceType);

        @SuppressWarnings("unchecked")
        List<CtlDiagCode> results = q.getResultList();

        return results;
    }

    @org.springframework.cache.annotation.CacheEvict(value = io.github.carlos_emr.carlos.config.CacheConfig.DIAGNOSTIC_CODES, allEntries = true)
    @Override
    public void persist(io.github.carlos_emr.carlos.commn.model.AbstractModel<?> o) { super.persist(o); }

    @org.springframework.cache.annotation.CacheEvict(value = io.github.carlos_emr.carlos.config.CacheConfig.DIAGNOSTIC_CODES, allEntries = true)
    @Override
    public void merge(io.github.carlos_emr.carlos.commn.model.AbstractModel<?> o) { super.merge(o); }

    @org.springframework.cache.annotation.CacheEvict(value = io.github.carlos_emr.carlos.config.CacheConfig.DIAGNOSTIC_CODES, allEntries = true)
    @Override
    public void remove(io.github.carlos_emr.carlos.commn.model.AbstractModel<?> o) { super.remove(o); }

    @org.springframework.cache.annotation.CacheEvict(value = io.github.carlos_emr.carlos.config.CacheConfig.DIAGNOSTIC_CODES, allEntries = true)
    @Override
    public boolean remove(Object id) { return super.remove(id); }

    @org.springframework.cache.annotation.CacheEvict(value = io.github.carlos_emr.carlos.config.CacheConfig.DIAGNOSTIC_CODES, allEntries = true)
    @Override
    public CtlDiagCode saveEntity(CtlDiagCode entity) { return super.saveEntity(entity); }

    @org.springframework.cache.annotation.CacheEvict(value = io.github.carlos_emr.carlos.config.CacheConfig.DIAGNOSTIC_CODES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<CtlDiagCode> oList) { try { super.batchPersist(oList); } finally { DaoCacheSupport.evictAll(cacheManager, io.github.carlos_emr.carlos.config.CacheConfig.DIAGNOSTIC_CODES); } }

    @org.springframework.cache.annotation.CacheEvict(value = io.github.carlos_emr.carlos.config.CacheConfig.DIAGNOSTIC_CODES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<CtlDiagCode> oList, int batchSize) { try { super.batchPersist(oList, batchSize); } finally { DaoCacheSupport.evictAll(cacheManager, io.github.carlos_emr.carlos.config.CacheConfig.DIAGNOSTIC_CODES); } }

    @org.springframework.cache.annotation.CacheEvict(value = io.github.carlos_emr.carlos.config.CacheConfig.DIAGNOSTIC_CODES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<CtlDiagCode> oList) { try { super.batchRemove(oList); } finally { DaoCacheSupport.evictAll(cacheManager, io.github.carlos_emr.carlos.config.CacheConfig.DIAGNOSTIC_CODES); } }

    @org.springframework.cache.annotation.CacheEvict(value = io.github.carlos_emr.carlos.config.CacheConfig.DIAGNOSTIC_CODES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<CtlDiagCode> oList, int batchSize) { try { super.batchRemove(oList, batchSize); } finally { DaoCacheSupport.evictAll(cacheManager, io.github.carlos_emr.carlos.config.CacheConfig.DIAGNOSTIC_CODES); } }

    @org.springframework.cache.annotation.CacheEvict(value = io.github.carlos_emr.carlos.config.CacheConfig.DIAGNOSTIC_CODES, allEntries = true)
    @Override public void batchPersistAtomically(List<CtlDiagCode> list) { super.batchPersistAtomically(list); }
    @org.springframework.cache.annotation.CacheEvict(value = io.github.carlos_emr.carlos.config.CacheConfig.DIAGNOSTIC_CODES, allEntries = true)
    @Override public void batchPersistAtomically(List<CtlDiagCode> list, int size) { super.batchPersistAtomically(list, size); }
    @org.springframework.cache.annotation.CacheEvict(value = io.github.carlos_emr.carlos.config.CacheConfig.DIAGNOSTIC_CODES, allEntries = true)
    @Override public void batchRemoveAtomically(List<CtlDiagCode> list) { super.batchRemoveAtomically(list); }
    @org.springframework.cache.annotation.CacheEvict(value = io.github.carlos_emr.carlos.config.CacheConfig.DIAGNOSTIC_CODES, allEntries = true)
    @Override public void batchRemoveAtomically(List<CtlDiagCode> list, int size) { super.batchRemoveAtomically(list, size); }
    @org.springframework.cache.annotation.CacheEvict(value = io.github.carlos_emr.carlos.config.CacheConfig.DIAGNOSTIC_CODES, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<CtlDiagCode> list) { try { super.batchPersistWithIndependentCommits(list); } finally { DaoCacheSupport.evictAll(cacheManager, io.github.carlos_emr.carlos.config.CacheConfig.DIAGNOSTIC_CODES); } }
    @org.springframework.cache.annotation.CacheEvict(value = io.github.carlos_emr.carlos.config.CacheConfig.DIAGNOSTIC_CODES, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<CtlDiagCode> list, int size) { try { super.batchPersistWithIndependentCommits(list, size); } finally { DaoCacheSupport.evictAll(cacheManager, io.github.carlos_emr.carlos.config.CacheConfig.DIAGNOSTIC_CODES); } }
    @org.springframework.cache.annotation.CacheEvict(value = io.github.carlos_emr.carlos.config.CacheConfig.DIAGNOSTIC_CODES, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<CtlDiagCode> list) { try { super.batchRemoveWithIndependentCommits(list); } finally { DaoCacheSupport.evictAll(cacheManager, io.github.carlos_emr.carlos.config.CacheConfig.DIAGNOSTIC_CODES); } }
    @org.springframework.cache.annotation.CacheEvict(value = io.github.carlos_emr.carlos.config.CacheConfig.DIAGNOSTIC_CODES, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<CtlDiagCode> list, int size) { try { super.batchRemoveWithIndependentCommits(list, size); } finally { DaoCacheSupport.evictAll(cacheManager, io.github.carlos_emr.carlos.config.CacheConfig.DIAGNOSTIC_CODES); } }
}
