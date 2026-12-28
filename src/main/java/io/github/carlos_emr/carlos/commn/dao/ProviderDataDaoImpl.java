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
import java.util.List;

import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Repository;

import io.github.carlos_emr.carlos.util.ConversionUtils;

@Repository
public class ProviderDataDaoImpl extends AbstractDaoImpl<ProviderData> implements ProviderDataDao {

    private CacheManager cacheManager;

    @Autowired(required = false)
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    @Override
    // S2077: the enum selects fixed predicate fragments; the provider identifier is bound.
    @SuppressWarnings("java:S2077")
    public List<ReportChoice> findReportChoices(String providerNo, ReportScope scope) {
        String restriction = switch (scope) {
            case ALL -> " AND provider_type='doctor'";
            case SITE -> " AND EXISTS (SELECT 1 FROM providersite s WHERE s.provider_no=p.provider_no"
                    + " AND s.site_id IN (SELECT site_id FROM providersite WHERE provider_no=:provider))";
            case TEAM -> " AND team IN (SELECT team FROM provider WHERE provider_no=:provider)"
                    + " AND (NOT(team IS NULL OR team='') OR provider_no=:provider)";
        };
        Query query = entityManager.createNativeQuery("SELECT provider_no,last_name,first_name FROM provider p"
                + " WHERE status='1'" + restriction + " ORDER BY last_name", Object[].class);
        if (scope != ReportScope.ALL) query.setParameter("provider", providerNo);
        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();
        return rows.stream().map(row -> new ReportChoice((String) row[0], (String) row[1], (String) row[2])).toList();
    }

    private static final String ACTIVE_WHERE_CLAUSE = " p.status = '1'";

    public ProviderDataDaoImpl() {
        super(ProviderData.class);
    }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_NAMES, allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDERS, allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDER_SUMMARIES, allEntries = true),
        @CacheEvict(value = CacheConfig.PROVIDERS, allEntries = true),
        @CacheEvict(value = {CacheConfig.SEC_USER_ROLES, CacheConfig.SITES,
                CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true)
    })
    @Override
    public void persist(AbstractModel<?> o) { super.persist(o); }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_NAMES, allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDERS, allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDER_SUMMARIES, allEntries = true),
        @CacheEvict(value = CacheConfig.PROVIDERS, allEntries = true),
        @CacheEvict(value = {CacheConfig.SEC_USER_ROLES, CacheConfig.SITES,
                CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true)
    })
    @Override
    public void merge(AbstractModel<?> o) { super.merge(o); }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_NAMES, allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDERS, allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDER_SUMMARIES, allEntries = true),
        @CacheEvict(value = CacheConfig.PROVIDERS, allEntries = true),
        @CacheEvict(value = {CacheConfig.SEC_USER_ROLES, CacheConfig.SITES,
                CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true)
    })
    @Override
    public void remove(AbstractModel<?> o) { super.remove(o); }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_NAMES, allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDERS, allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDER_SUMMARIES, allEntries = true),
        @CacheEvict(value = CacheConfig.PROVIDERS, allEntries = true),
        @CacheEvict(value = {CacheConfig.SEC_USER_ROLES, CacheConfig.SITES,
                CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true)
    })
    @Override
    public boolean remove(Object id) { return super.remove(id); }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_NAMES, allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDERS, allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDER_SUMMARIES, allEntries = true),
        @CacheEvict(value = CacheConfig.PROVIDERS, allEntries = true),
        @CacheEvict(value = {CacheConfig.SEC_USER_ROLES, CacheConfig.SITES,
                CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true)
    })
    @Override
    public ProviderData saveEntity(ProviderData entity) { return super.saveEntity(entity); }

    // batch* methods use a separate EntityManager and invoke persist/remove on it directly,
    // bypassing the Spring proxy — so @CacheEvict on persist/remove never fires through this
    // path. Override both overloads to restore eviction at the proxied boundary.
    //
    // beforeInvocation = true: AbstractDaoImpl.batchPersist commits sub-batches inside its
    // loop, so a later sub-batch failure leaves earlier sub-batches persisted to the DB.
    // Default beforeInvocation = false would skip eviction on exception, pinning stale
    // entries in the cache until TTL.
    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_NAMES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDERS, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDER_SUMMARIES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.PROVIDERS, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = {CacheConfig.SEC_USER_ROLES, CacheConfig.SITES,
                CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true, beforeInvocation = true)
    })
    @Override
    public void batchPersist(List<ProviderData> oList) { try { super.batchPersist(oList); } finally { evictProviderCaches(); } }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_NAMES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDERS, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDER_SUMMARIES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.PROVIDERS, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = {CacheConfig.SEC_USER_ROLES, CacheConfig.SITES,
                CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true, beforeInvocation = true)
    })
    @Override
    public void batchPersist(List<ProviderData> oList, int batchSize) { try { super.batchPersist(oList, batchSize); } finally { evictProviderCaches(); } }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_NAMES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDERS, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDER_SUMMARIES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.PROVIDERS, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = {CacheConfig.SEC_USER_ROLES, CacheConfig.SITES,
                CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true, beforeInvocation = true)
    })
    @Override
    public void batchRemove(List<ProviderData> oList) { try { super.batchRemove(oList); } finally { evictProviderCaches(); } }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_NAMES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDERS, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDER_SUMMARIES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.PROVIDERS, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = {CacheConfig.SEC_USER_ROLES, CacheConfig.SITES,
                CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true, beforeInvocation = true)
    })
    @Override
    public void batchRemove(List<ProviderData> oList, int batchSize) { try { super.batchRemove(oList, batchSize); } finally { evictProviderCaches(); } }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_NAMES, allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDERS, allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDER_SUMMARIES, allEntries = true),
        @CacheEvict(value = CacheConfig.PROVIDERS, allEntries = true),
        @CacheEvict(value = {CacheConfig.SEC_USER_ROLES, CacheConfig.SITES,
                CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true)})
    @Override public void batchPersistAtomically(List<ProviderData> list) { super.batchPersistAtomically(list); }
    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_NAMES, allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDERS, allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDER_SUMMARIES, allEntries = true),
        @CacheEvict(value = CacheConfig.PROVIDERS, allEntries = true),
        @CacheEvict(value = {CacheConfig.SEC_USER_ROLES, CacheConfig.SITES,
                CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true)})
    @Override public void batchPersistAtomically(List<ProviderData> list, int size) { super.batchPersistAtomically(list, size); }
    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_NAMES, allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDERS, allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDER_SUMMARIES, allEntries = true),
        @CacheEvict(value = CacheConfig.PROVIDERS, allEntries = true),
        @CacheEvict(value = {CacheConfig.SEC_USER_ROLES, CacheConfig.SITES,
                CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true)})
    @Override public void batchRemoveAtomically(List<ProviderData> list) { super.batchRemoveAtomically(list); }
    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_NAMES, allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDERS, allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDER_SUMMARIES, allEntries = true),
        @CacheEvict(value = CacheConfig.PROVIDERS, allEntries = true),
        @CacheEvict(value = {CacheConfig.SEC_USER_ROLES, CacheConfig.SITES,
                CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true)})
    @Override public void batchRemoveAtomically(List<ProviderData> list, int size) { super.batchRemoveAtomically(list, size); }
    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_NAMES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDERS, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDER_SUMMARIES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.PROVIDERS, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = {CacheConfig.SEC_USER_ROLES, CacheConfig.SITES,
                CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true, beforeInvocation = true)})
    @Override public void batchPersistWithIndependentCommits(List<ProviderData> list) { try { super.batchPersistWithIndependentCommits(list); } finally { evictProviderCaches(); } }
    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_NAMES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDERS, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDER_SUMMARIES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.PROVIDERS, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = {CacheConfig.SEC_USER_ROLES, CacheConfig.SITES,
                CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true, beforeInvocation = true)})
    @Override public void batchPersistWithIndependentCommits(List<ProviderData> list, int size) { try { super.batchPersistWithIndependentCommits(list, size); } finally { evictProviderCaches(); } }
    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_NAMES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDERS, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDER_SUMMARIES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.PROVIDERS, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = {CacheConfig.SEC_USER_ROLES, CacheConfig.SITES,
                CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true, beforeInvocation = true)})
    @Override public void batchRemoveWithIndependentCommits(List<ProviderData> list) { try { super.batchRemoveWithIndependentCommits(list); } finally { evictProviderCaches(); } }
    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_NAMES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDERS, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDER_SUMMARIES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.PROVIDERS, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = {CacheConfig.SEC_USER_ROLES, CacheConfig.SITES,
                CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true, beforeInvocation = true)})
    @Override public void batchRemoveWithIndependentCommits(List<ProviderData> list, int size) { try { super.batchRemoveWithIndependentCommits(list, size); } finally { evictProviderCaches(); } }

    private void evictProviderCaches() {
        DaoCacheSupport.evictAll(cacheManager,
                CacheConfig.PROVIDER_NAMES,
                CacheConfig.ACTIVE_PROVIDERS,
                CacheConfig.ACTIVE_PROVIDER_SUMMARIES,
                CacheConfig.PROVIDERS,
                CacheConfig.SEC_USER_ROLES, CacheConfig.SITES, CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS);
    }

    @SuppressWarnings("unchecked")
    @Override
    public ProviderData findByOhipNumber(String ohipNumber) {
        Query query;
        List<ProviderData> results;
        String sqlCommand = "SELECT x FROM ProviderData x WHERE x.ohipNo=?1";

        query = this.entityManager.createQuery(sqlCommand);
        query.setParameter(1, ohipNumber);

        results = query.getResultList();
        if (results.size() > 0) {
            return results.get(0);
        }
        // If we get here, there were no results
        return null;
    }

    @Override
    public ProviderData findByProviderNo(String providerNo) {

        String sqlCommand = "select x from ProviderData x where x.id=?1";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, providerNo);

        @SuppressWarnings("unchecked")
        List<ProviderData> results = query.getResultList();

        if (results.size() > 0) return results.get(0);
        return null;
    }

    @Override
    public List<ProviderData> findByProviderNo(String providerNo, String status, int limit, int offset) {
        return findByProviderNo(providerNo, status, limit, offset, "provider_no");
    }

    @Override
    public List<ProviderData> findByProviderNo(String providerNo, String status, int limit, int offset, String orderBy) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<ProviderData> cq = cb.createQuery(ProviderData.class);
        Root<ProviderData> provider = cq.from(ProviderData.class);

        List<Predicate> predicates = new ArrayList<>();
        predicates.add(cb.like(provider.get("id"), providerNo + "%"));
        if (status != null) {
            predicates.add(cb.equal(provider.get("status"), status));
        }

        cq.where(predicates.toArray(new Predicate[0]));
        cq.orderBy(resolveProviderOrders(cb, provider, orderBy, true));

        TypedQuery<ProviderData> query = entityManager.createQuery(cq);
        query.setFirstResult(offset);
        query.setMaxResults(limit);
        return query.getResultList();
    }

    @Override
    public List<ProviderData> findByProviderName(String searchStr, String status, int limit, int offset) {
        return findByProviderName(searchStr, status, limit, offset, "last_name");
    }

    @Override
    public List<ProviderData> findByProviderName(String searchStr, String status, int limit, int offset, String orderBy) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<ProviderData> cq = cb.createQuery(ProviderData.class);
        Root<ProviderData> provider = cq.from(ProviderData.class);

        String[] name = searchStr.split(",", 2);
        List<Predicate> predicates = new ArrayList<>();
        predicates.add(cb.like(provider.get("lastName"), name[0].trim() + "%"));
        if (name.length == 2 && !name[1].trim().isEmpty()) {
            predicates.add(cb.like(provider.get("firstName"), name[1].trim() + "%"));
        }
        if (status != null) {
            predicates.add(cb.equal(provider.get("status"), status));
        }

        cq.where(predicates.toArray(new Predicate[0]));
        cq.orderBy(resolveProviderOrders(cb, provider, orderBy, false));

        TypedQuery<ProviderData> query = entityManager.createQuery(cq);
        query.setFirstResult(offset);
        query.setMaxResults(limit);
        return query.getResultList();
    }

    private static List<Order> resolveProviderOrders(
            CriteriaBuilder cb, Root<ProviderData> provider, String orderBy, boolean defaultById) {
        if ("last_name".equals(orderBy)) {
            return List.of(cb.asc(provider.get("lastName")), cb.asc(provider.get("firstName")), cb.asc(provider.get("id")));
        }
        if ("first_name".equals(orderBy)) {
            return List.of(cb.asc(provider.get("firstName")), cb.asc(provider.get("lastName")), cb.asc(provider.get("id")));
        }
        if ("provider_no".equals(orderBy) || defaultById) {
            return List.of(cb.asc(provider.get("id")));
        }
        return List.of(cb.asc(provider.get("lastName")), cb.asc(provider.get("firstName")), cb.asc(provider.get("id")));
    }

    @Override
    public List<ProviderData> findAllOrderByLastName() {

        String sqlCommand = "select x from ProviderData x order by x.lastName";

        Query query = entityManager.createQuery(sqlCommand);

        @SuppressWarnings("unchecked")
        List<ProviderData> results = query.getResultList();

        return results;
    }

    @Override
    public List<ProviderData> findByProviderSite(String providerNo) {

        String queryStr = "select distinct p.* from provider p "
                + " where exists (select 1 from providersite s "
                + " join providersite current_provider_site on current_provider_site.site_id = s.site_id "
                + " where s.provider_no = p.provider_no and current_provider_site.provider_no = ?1)";


        Query query = entityManager.createNativeQuery(queryStr, modelClass);
        query.setParameter(1, providerNo);

        @SuppressWarnings("unchecked")
        List<ProviderData> proList = query.getResultList();

        return proList;
    }

    @Override
    public List<Object[]> findProviderSecUserRoles(String lastName, String firstName) {

        String queryStr = "select u.id, u.role_name, p.provider_no, p.first_name, p.last_name from provider p LEFT JOIN secUserRole u ON  p.provider_no=u.provider_no "
                + " where p.last_name like ?1 and p.first_name like ?2 and p.status='1' order by p.first_name, p.last_name, u.role_name";

        Query query = entityManager.createNativeQuery(queryStr);
        query.setParameter(1, lastName);
        query.setParameter(2, firstName);

        @SuppressWarnings("unchecked")
        List<Object[]> proList = query.getResultList();

        return proList;
    }

    @Override
    public List<ProviderData> findByProviderTeam(String providerNo) {

        String queryStr = "select * from provider p  " +
                "where team in (select team from provider where team is not null and team <> '' and provider_no=?1)";

        Query query = entityManager.createNativeQuery(queryStr, modelClass);
        query.setParameter(1, providerNo);

        @SuppressWarnings("unchecked")
        List<ProviderData> proList = query.getResultList();

        return proList;
    }

    @Override
    public List<ProviderData> findAllBilling(String active) {
        Query query = createQuery("p", "p.ohipNo is not null and p.ohipNo != '' and p.status = ?1 order by p.lastName");
        query.setParameter(1, active);
        return query.getResultList();
    }


    /**
     * Finds all providers for the specified type and insurance no, ordered by last name.
     *
     * @param providerType Provider type (doctor, nurse, etc.)
     * @param insuranceNo  Provider's insurance number
     * @return Returns all matching providers
     */
    @SuppressWarnings("unchecked")
    @Override
    public List<ProviderData> findByTypeAndOhip(String providerType, String insuranceNo) {
        Query query = createQuery("p", "p.providerType = ?1 and p.ohipNo like ?2 order by p.lastName");
        query.setParameter(1, providerType);
        query.setParameter(2, insuranceNo);
        return query.getResultList();
    }

    /**
     * Finds all providers with the specified providers type
     *
     * @param providerType Provider type to be found
     * @return Returns all the active matching providers.
     */
    @SuppressWarnings("unchecked")
    @Override
    public List<ProviderData> findByType(String providerType) {
        Query query = createQuery("p", "p.providerType = ?1 and p.status = '1' order by p.lastName, p.firstName");
        query.setParameter(1, providerType);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<ProviderData> findByName(String firstName, String lastName, boolean onlyActive) {
        StringBuilder buf = createQueryString("p", "");
        boolean isAppended = false;
        List<Object> params = new ArrayList<>();
        int paramIndex = 1;
        if (firstName != null && !firstName.trim().equals("")) {
            buf.append("WHERE p.firstName like ?" + paramIndex++);
            params.add(firstName + "%");
            isAppended = true;
        }

        if (lastName != null && !lastName.trim().equals("")) {
            if (isAppended) {
                buf.append(" AND");
            } else {
                buf.append(" WHERE ");
            }
            buf.append(" p.lastName like ?" + paramIndex++);
            params.add(lastName + "%");
            isAppended = true;
        }

        if (onlyActive) {
            if (isAppended) {
                buf.append(" AND");
            } else {
                buf.append(" WHERE ");
            }
            buf.append(ACTIVE_WHERE_CLAUSE);
        }

        buf.append(" ORDER BY p.lastName, p.firstName");

        Query query = entityManager.createQuery(buf.toString());
        for (int i = 0; i < params.size(); i++) {
            query.setParameter(i + 1, params.get(i));
        }

        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<ProviderData> findAll() {
        Query query = entityManager.createQuery("FROM " + modelClass.getName());
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<ProviderData> findAll(boolean inactive) {
        if (inactive) return findAll();
        Query query = createQuery("p", ACTIVE_WHERE_CLAUSE);
        return query.getResultList();
    }

    @Override
    public Integer getLastId() {
        Query query = entityManager.createQuery("SELECT p.id FROM ProviderData p ORDER BY CAST(p.id AS integer) ASC");
        query.setMaxResults(1);
        String result = (String) query.getSingleResult();
        if (result == null)
            return 0;
        return ConversionUtils.fromIntString(result);
    }
}
