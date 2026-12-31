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
import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.CssStyle;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Repository;

@Repository
public class CSSStylesDaoImpl extends AbstractDaoImpl<CssStyle> implements CSSStylesDAO {

    private static final String ALL_KEY = "css:all";
    private static final String BY_ID_PREFIX = "css:id:";

    private CacheManager cacheManager;

    public CSSStylesDaoImpl() {
        super(CssStyle.class);
    }

    @Autowired(required = false)
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    private Cache cssCache() {
        return DaoCacheSupport.resolveCache(cacheManager, CacheConfig.BILLING_CSS_STYLES);
    }

    @Override
    public CssStyle find(Object id) {
        if (id == null) {
            return null;
        }
        Cache cache = cssCache();
        String cacheKey = BY_ID_PREFIX + id;
        if (cache != null) {
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return CssStyle.copyOf(DaoCacheSupport.unwrapNullable(wrapper));
            }
        }
        CssStyle result = super.find(id);
        if (cache != null) {
            DaoCacheSupport.putNullable(cache, cacheKey, CssStyle.copyOf(result));
            return CssStyle.copyOf(result);
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    public List<CssStyle> findAll() {
        Cache cache = cssCache();
        if (cache != null) {
            Cache.ValueWrapper wrapper = cache.get(ALL_KEY);
            if (wrapper != null) {
                return copyList((List<CssStyle>) wrapper.get());
            }
        }
        String sql = "select css from CssStyle css where css.status = ?1 order by css.name";
        Query q = entityManager.createQuery(sql);
        q.setParameter(1, CssStyle.ACTIVE);

        List<CssStyle> results = q.getResultList();
        if (cache != null) {
            cache.put(ALL_KEY, Collections.unmodifiableList(copyList(results)));
            return copyList(results);
        }
        return results;
    }

    @Override
    public CssStyle findActiveForUpdate(Integer id) {
        if (id == null) {
            return null;
        }
        // Reads the table and not the cache: the caller writes the whole row back.
        List<CssStyle> found = entityManager
                .createQuery("select css from CssStyle css where css.id = ?1 and css.status = ?2", CssStyle.class)
                .setParameter(1, id).setParameter(2, CssStyle.ACTIVE)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultList();
        return found.isEmpty() ? null : found.get(0);
    }

    private static List<CssStyle> copyList(List<CssStyle> source) {
        if (source == null || source.isEmpty()) {
            return new ArrayList<>(0);
        }
        List<CssStyle> copies = new ArrayList<>(source.size());
        for (CssStyle item : source) {
            copies.add(CssStyle.copyOf(item));
        }
        return copies;
    }

    @CacheEvict(value = CacheConfig.BILLING_CSS_STYLES, allEntries = true)
    @Override
    public void persist(AbstractModel<?> o) { super.persist(o); }

    @CacheEvict(value = CacheConfig.BILLING_CSS_STYLES, allEntries = true)
    @Override
    public void merge(AbstractModel<?> o) { super.merge(o); }

    @CacheEvict(value = CacheConfig.BILLING_CSS_STYLES, allEntries = true)
    @Override
    public void remove(AbstractModel<?> o) { super.remove(o); }

    @CacheEvict(value = CacheConfig.BILLING_CSS_STYLES, allEntries = true)
    @Override
    public boolean remove(Object id) { return super.remove(id); }

    @CacheEvict(value = CacheConfig.BILLING_CSS_STYLES, allEntries = true)
    @Override
    public CssStyle saveEntity(CssStyle entity) { return super.saveEntity(entity); }

    @CacheEvict(value = CacheConfig.BILLING_CSS_STYLES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<CssStyle> oList) { try { super.batchPersist(oList); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.BILLING_CSS_STYLES); } }

    @CacheEvict(value = CacheConfig.BILLING_CSS_STYLES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<CssStyle> oList, int batchSize) { try { super.batchPersist(oList, batchSize); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.BILLING_CSS_STYLES); } }

    @CacheEvict(value = CacheConfig.BILLING_CSS_STYLES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<CssStyle> oList) { try { super.batchRemove(oList); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.BILLING_CSS_STYLES); } }

    @CacheEvict(value = CacheConfig.BILLING_CSS_STYLES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<CssStyle> oList, int batchSize) { try { super.batchRemove(oList, batchSize); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.BILLING_CSS_STYLES); } }

    @CacheEvict(value = CacheConfig.BILLING_CSS_STYLES, allEntries = true)
    @Override public void batchPersistAtomically(List<CssStyle> list) { super.batchPersistAtomically(list); }
    @CacheEvict(value = CacheConfig.BILLING_CSS_STYLES, allEntries = true)
    @Override public void batchPersistAtomically(List<CssStyle> list, int size) { super.batchPersistAtomically(list, size); }
    @CacheEvict(value = CacheConfig.BILLING_CSS_STYLES, allEntries = true)
    @Override public void batchRemoveAtomically(List<CssStyle> list) { super.batchRemoveAtomically(list); }
    @CacheEvict(value = CacheConfig.BILLING_CSS_STYLES, allEntries = true)
    @Override public void batchRemoveAtomically(List<CssStyle> list, int size) { super.batchRemoveAtomically(list, size); }
    @CacheEvict(value = CacheConfig.BILLING_CSS_STYLES, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<CssStyle> list) { try { super.batchPersistWithIndependentCommits(list); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.BILLING_CSS_STYLES); } }
    @CacheEvict(value = CacheConfig.BILLING_CSS_STYLES, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<CssStyle> list, int size) { try { super.batchPersistWithIndependentCommits(list, size); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.BILLING_CSS_STYLES); } }
    @CacheEvict(value = CacheConfig.BILLING_CSS_STYLES, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<CssStyle> list) { try { super.batchRemoveWithIndependentCommits(list); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.BILLING_CSS_STYLES); } }
    @CacheEvict(value = CacheConfig.BILLING_CSS_STYLES, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<CssStyle> list, int size) { try { super.batchRemoveWithIndependentCommits(list, size); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.BILLING_CSS_STYLES); } }
}
