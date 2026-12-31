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
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Repository;
import io.github.carlos_emr.carlos.commn.model.MyGroupPrimaryKey;

import jakarta.persistence.Query;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Repository
public class MyGroupDaoImpl extends AbstractDaoImpl<MyGroup> implements MyGroupDao {

    private static final String ALL_KEY = "mg:all";
    private static final String GROUPS_KEY = "mg:groups";
    private static final String GROUP_NO_LIST_KEY = "mg:groupNoList";
    private static final String GROUP_DOCS_PREFIX = "mg:docs:";
    private static final String GROUP_BY_NO_PREFIX = "mg:byNo:";
    private static final String PROV_GROUPS_PREFIX = "mg:prov:";
    private static final String DEF_BILL_FORM_PREFIX = "mg:billForm:";

    private CacheManager cacheManager;

    @Autowired(required = false)
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    private Cache groupCache() {
        return DaoCacheSupport.resolveCache(cacheManager, CacheConfig.MY_GROUPS);
    }

    @Override
    // S2077: the optional site predicate is a fixed literal; the provider identifier is bound.
    @SuppressWarnings("java:S2077")
    public List<String> findReportGroups(String providerNo, boolean bySite) {
        String restriction = bySite ? " WHERE EXISTS (SELECT 1 FROM providersite ps WHERE ps.provider_no=g.provider_no"
                + " AND site_id IN (SELECT site_id FROM providersite WHERE provider_no=:provider))" : "";
        Query query = entityManager.createNativeQuery("SELECT DISTINCT mygroup_no FROM mygroup g" + restriction
                + " ORDER BY mygroup_no", String.class);
        if (bySite) query.setParameter("provider", providerNo);
        @SuppressWarnings("unchecked")
        List<String> rows = query.getResultList();
        return rows;
    }

    public MyGroupDaoImpl() {
        super(MyGroup.class);
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<MyGroup> findAll() {
        Cache cache = groupCache();
        if (cache != null) {
            Cache.ValueWrapper wrapper = cache.get(ALL_KEY);
            if (wrapper != null) {
                return copyList((List<MyGroup>) wrapper.get());
            }
        }
        Query query = createQuery("x", null);
        List<MyGroup> results = query.getResultList();
        if (cache != null) {
            cache.put(ALL_KEY, Collections.unmodifiableList(copyList(results)));
            return copyList(results);
        }
        return results;
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<String> getGroupDoctors(String groupNo) {
        Cache cache = groupCache();
        String cacheKey = null;
        if (cache != null && groupNo != null) {
            cacheKey = GROUP_DOCS_PREFIX + groupNo;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                List<String> cached = DaoCacheSupport.unwrapNullable(wrapper);
                return cached == null ? null : new ArrayList<>(cached);
            }
        }

        Query query = entityManager.createQuery("SELECT g.id.providerNo FROM MyGroup g WHERE g.id.myGroupNo=?1");
        query.setParameter(1, groupNo);

        List<String> dList = query.getResultList();
        List<String> result = (dList != null && !dList.isEmpty()) ? dList : null;
        if (cache != null && cacheKey != null) {
            DaoCacheSupport.putNullable(cache, cacheKey, result == null ? null : List.copyOf(result));
            return result == null ? null : new ArrayList<>(result);
        }
        return result;
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<String> getGroups() {
        Cache cache = groupCache();
        if (cache != null) {
            Cache.ValueWrapper wrapper = cache.get(GROUPS_KEY);
            if (wrapper != null) {
                return new ArrayList<>((List<String>) wrapper.get());
            }
        }
        Query query = entityManager.createQuery("SELECT distinct g.id.myGroupNo FROM MyGroup g");
        List<String> dList = query.getResultList();
        if (cache != null) {
            cache.put(GROUPS_KEY, List.copyOf(dList));
            return new ArrayList<>(dList);
        }
        return dList;
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<MyGroup> getGroupByGroupNo(String groupNo) {
        Cache cache = groupCache();
        String cacheKey = null;
        if (cache != null && groupNo != null) {
            cacheKey = GROUP_BY_NO_PREFIX + groupNo;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return copyList((List<MyGroup>) wrapper.get());
            }
        }
        Query query = entityManager.createQuery("SELECT g FROM MyGroup g where g.id.myGroupNo = ?1");
        query.setParameter(1, groupNo);

        List<MyGroup> dList = query.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, Collections.unmodifiableList(copyList(dList)));
            return copyList(dList);
        }
        return dList;
    }

    @CacheEvict(value = {CacheConfig.MY_GROUPS, CacheConfig.SITES}, allEntries = true)
    @Override
    public void deleteGroupMember(String myGroupNo, String providerNo) {
        MyGroupPrimaryKey key = new MyGroupPrimaryKey();
        key.setMyGroupNo(myGroupNo);
        key.setProviderNo(providerNo);
        remove(key);
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<MyGroup> getProviderGroups(String providerNo) {
        Cache cache = groupCache();
        String cacheKey = null;
        if (cache != null && providerNo != null) {
            cacheKey = PROV_GROUPS_PREFIX + providerNo;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return copyList((List<MyGroup>) wrapper.get());
            }
        }
        Query query = entityManager.createQuery("SELECT g FROM MyGroup g WHERE g.id.providerNo = ?1");
        query.setParameter(1, providerNo);

        List<MyGroup> dList = query.getResultList();
        if (cache != null && cacheKey != null) {
            cache.put(cacheKey, Collections.unmodifiableList(copyList(dList)));
            return copyList(dList);
        }
        return dList;
    }

    @Override
    @SuppressWarnings("unchecked")
    public String getDefaultBillingForm(String myGroupNo) {
        Cache cache = groupCache();
        String cacheKey = null;
        if (cache != null && myGroupNo != null) {
            cacheKey = DEF_BILL_FORM_PREFIX + myGroupNo;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return DaoCacheSupport.unwrapNullable(wrapper);
            }
        }
        Query query = entityManager.createQuery("SELECT distinct g.defaultBillingForm FROM MyGroup g WHERE g.id.myGroupNo = ?1");
        query.setParameter(1, myGroupNo);

        List<String> dList = query.getResultList();

        if (dList.size() > 1)
            MiscUtils.getLogger().warn("More than one Default biling form for this group. Should only be one");
        String billingForm = "";
        if (dList != null && !dList.isEmpty())
            billingForm = dList.get(0);
        if (cache != null && cacheKey != null) {
            DaoCacheSupport.putNullable(cache, cacheKey, billingForm);
        }
        return billingForm;
    }

    @CacheEvict(value = {CacheConfig.MY_GROUPS, CacheConfig.SITES}, allEntries = true)
    @Override
    public void setDefaultBillingForm(String groupNo, String billingForm) {
        entityManager.createQuery("UPDATE MyGroup g SET g.defaultBillingForm = :form WHERE g.id.myGroupNo = :group")
                .setParameter("form", billingForm).setParameter("group", groupNo).executeUpdate();
    }

    @CacheEvict(value = {CacheConfig.MY_GROUPS, CacheConfig.SITES}, allEntries = true)
    @Override
    public void clearDefaultBillingForm(String groupNo, String billingForm) {
        entityManager.createQuery("UPDATE MyGroup g SET g.defaultBillingForm = NULL"
                        + " WHERE g.id.myGroupNo = :group AND g.defaultBillingForm = :form")
                .setParameter("form", billingForm).setParameter("group", groupNo).executeUpdate();
    }

    @Override
    public List<Provider> search_groupprovider(String groupNo) {

        Query query = entityManager.createQuery("SELECT p  FROM MyGroup g, Provider p WHERE g.id.myGroupNo=?1 and p.providerNo = g.id.providerNo order by p.lastName");
        query.setParameter(1, groupNo);

        @SuppressWarnings("unchecked")
        List<Provider> dList = query.getResultList();

        return dList;
    }

    @Override
    public List<MyGroup> search_mygroup(String groupNo) {
        Query query = entityManager.createQuery("SELECT g FROM MyGroup g WHERE g.id.myGroupNo like ?1 group by g.id.myGroupNo order by g.id.myGroupNo");
        query.setParameter(1, groupNo);

        @SuppressWarnings("unchecked")
        List<MyGroup> dList = query.getResultList();

        return dList;
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<MyGroup> searchmygroupno() {
        Cache cache = groupCache();
        if (cache != null) {
            Cache.ValueWrapper wrapper = cache.get(GROUP_NO_LIST_KEY);
            if (wrapper != null) {
                return copyList((List<MyGroup>) wrapper.get());
            }
        }
        Query query = entityManager.createQuery("SELECT g FROM MyGroup g group by g.id.myGroupNo order by g.id.myGroupNo");
        List<MyGroup> dList = query.getResultList();
        if (cache != null) {
            cache.put(GROUP_NO_LIST_KEY, Collections.unmodifiableList(copyList(dList)));
            return copyList(dList);
        }
        return dList;
    }

    @Override
    public List<MyGroup> search_providersgroup(String lastName, String firstName) {
        Query query = entityManager.createQuery("SELECT g FROM MyGroup g where g.lastName like ?1 and g.firstName like ?2 order by g.lastName, g.firstName, g.id.myGroupNo");
        query.setParameter(1, lastName);
        query.setParameter(2, firstName);

        @SuppressWarnings("unchecked")
        List<MyGroup> dList = query.getResultList();

        return dList;
    }

    private static List<MyGroup> copyList(List<MyGroup> source) {
        if (source == null || source.isEmpty()) {
            return new ArrayList<>(0);
        }
        List<MyGroup> copies = new ArrayList<>(source.size());
        for (MyGroup item : source) {
            copies.add(MyGroup.copyOf(item));
        }
        return copies;
    }

    @CacheEvict(value = {CacheConfig.MY_GROUPS, CacheConfig.SITES}, allEntries = true)
    @Override
    public void persist(AbstractModel<?> o) { super.persist(o); }

    @CacheEvict(value = {CacheConfig.MY_GROUPS, CacheConfig.SITES}, allEntries = true)
    @Override
    public void merge(AbstractModel<?> o) { super.merge(o); }

    @CacheEvict(value = {CacheConfig.MY_GROUPS, CacheConfig.SITES}, allEntries = true)
    @Override
    public void remove(AbstractModel<?> o) { super.remove(o); }

    @CacheEvict(value = {CacheConfig.MY_GROUPS, CacheConfig.SITES}, allEntries = true)
    @Override
    public boolean remove(Object id) { return super.remove(id); }

    @CacheEvict(value = {CacheConfig.MY_GROUPS, CacheConfig.SITES}, allEntries = true)
    @Override
    public MyGroup saveEntity(MyGroup entity) { return super.saveEntity(entity); }

    @CacheEvict(value = {CacheConfig.MY_GROUPS, CacheConfig.SITES}, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<MyGroup> oList) { try { super.batchPersist(oList); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.MY_GROUPS, CacheConfig.SITES); } }

    @CacheEvict(value = {CacheConfig.MY_GROUPS, CacheConfig.SITES}, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<MyGroup> oList, int batchSize) { try { super.batchPersist(oList, batchSize); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.MY_GROUPS, CacheConfig.SITES); } }

    @CacheEvict(value = {CacheConfig.MY_GROUPS, CacheConfig.SITES}, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<MyGroup> oList) { try { super.batchRemove(oList); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.MY_GROUPS, CacheConfig.SITES); } }

    @CacheEvict(value = {CacheConfig.MY_GROUPS, CacheConfig.SITES}, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<MyGroup> oList, int batchSize) { try { super.batchRemove(oList, batchSize); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.MY_GROUPS, CacheConfig.SITES); } }

    @CacheEvict(value = {CacheConfig.MY_GROUPS, CacheConfig.SITES}, allEntries = true)
    @Override public void batchPersistAtomically(List<MyGroup> list) { super.batchPersistAtomically(list); }
    @CacheEvict(value = {CacheConfig.MY_GROUPS, CacheConfig.SITES}, allEntries = true)
    @Override public void batchPersistAtomically(List<MyGroup> list, int size) { super.batchPersistAtomically(list, size); }
    @CacheEvict(value = {CacheConfig.MY_GROUPS, CacheConfig.SITES}, allEntries = true)
    @Override public void batchRemoveAtomically(List<MyGroup> list) { super.batchRemoveAtomically(list); }
    @CacheEvict(value = {CacheConfig.MY_GROUPS, CacheConfig.SITES}, allEntries = true)
    @Override public void batchRemoveAtomically(List<MyGroup> list, int size) { super.batchRemoveAtomically(list, size); }
    @CacheEvict(value = {CacheConfig.MY_GROUPS, CacheConfig.SITES}, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<MyGroup> list) { try { super.batchPersistWithIndependentCommits(list); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.MY_GROUPS, CacheConfig.SITES); } }
    @CacheEvict(value = {CacheConfig.MY_GROUPS, CacheConfig.SITES}, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<MyGroup> list, int size) { try { super.batchPersistWithIndependentCommits(list, size); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.MY_GROUPS, CacheConfig.SITES); } }
    @CacheEvict(value = {CacheConfig.MY_GROUPS, CacheConfig.SITES}, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<MyGroup> list) { try { super.batchRemoveWithIndependentCommits(list); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.MY_GROUPS, CacheConfig.SITES); } }
    @CacheEvict(value = {CacheConfig.MY_GROUPS, CacheConfig.SITES}, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<MyGroup> list, int size) { try { super.batchRemoveWithIndependentCommits(list, size); } finally { io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(cacheManager, CacheConfig.MY_GROUPS, CacheConfig.SITES); } }

}
