/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.commn.dao;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderSite;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.interceptor.SimpleKey;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * @author Victor Weng
 */
@Repository
public class SiteDaoImpl extends AbstractDaoImpl<Site> implements SiteDao {

    private static final String ALL_KEY = "all";
    private static final String ALL_ACTIVE_KEY = "allActive";
    private static final String GROUPS_ALL_SITES_KEY = "groupsAllSites";
    private static final String ACTIVE_BY_PROVIDER_PREFIX = "activeByProvider:";
    private static final String BY_ID_PREFIX = "byId:";
    private static final String BY_LOCATION_PREFIX = "byLoc:";
    private static final String BY_NAME_PREFIX = "byName:";
    private static final String GROUP_BY_LOC_PREFIX = "groupByLoc:";
    private static final String PROV_BY_LOC_PREFIX = "provByLoc:";
    private static final String PROV_BY_MGR_PREFIX = "provByMgr:";
    private static final String GROUP_BY_MGR_PREFIX = "groupByMgr:";
    private static final String GROUP_COUNT_PREFIX = "groupCount:";
    private static final String GROUPS_BY_PROV_PREFIX = "groupsByProv:";

    private CacheManager cacheManager;
    private ProviderSiteDao providerSiteDao;
    private ProviderDao providerDao;

    /**
     * Creates a new instance of SiteDaoImpl
     */
    public SiteDaoImpl() {
        super(Site.class);
    }

    @Autowired(required = false)
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    @Autowired
    public void setProviderSiteDao(ProviderSiteDao providerSiteDao) {
        this.providerSiteDao = providerSiteDao;
    }

    @Autowired
    public void setProviderDao(ProviderDao providerDao) {
        this.providerDao = providerDao;
    }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.SITES, allEntries = true),
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true)
    })
    @Override
    public void save(Site s) {
        boolean isUpdate = s.getSiteId() != null && s.getSiteId() > 0;
        if (isUpdate) {
            // Read directly from EntityManager (never cached) so cascade-rename detection always sees stored name.
            Site old = entityManager.find(Site.class, s.getSiteId());
            if (!old.getName().equals(s.getName())) {
                // site name changed, need to update all references as it serves as PK
                // so we need to update the tables that references to the site

                Query query = entityManager.createNativeQuery("update rschedule set avail_hour = replace(avail_hour, ?1, ?2) ");
                query.setParameter(1, ">" + old.getName() + "<");
                query.setParameter(2, ">" + s.getName() + "<");
                query.executeUpdate();

                query = entityManager.createNativeQuery("update scheduledate set reason = ?1 where reason = ?2");
                query.setParameter(1, s.getName());
                query.setParameter(2, old.getName());
                query.executeUpdate();

                query = entityManager.createNativeQuery("update appointment set location = ?1, updatedatetime = greatest(?3, coalesce(timestampadd(second, 1, updatedatetime), ?3)) where location = ?2");
                query.setParameter(1, s.getName());
                query.setParameter(2, old.getName());
                // Use the same clinic/JVM clock as Appointment's entity lifecycle. A database
                // session in another zone must not push sync cursors hours into the future.
                query.setParameter(3, new java.sql.Timestamp(System.currentTimeMillis() / 1000 * 1000));
                query.executeUpdate();

                // billing_on_cheader1 is an Ontario billing table: a BC install's schema has no such table, and
                // updating it there failed the whole rename.
                if (CarlosProperties.getInstance().isOntarioBillingRegion()) {
                    query = entityManager.createNativeQuery("update billing_on_cheader1 set clinic = ?1 where clinic = ?2");
                    query.setParameter(1, s.getName());
                    query.setParameter(2, old.getName());
                    query.executeUpdate();
                }


            }
        }

        Set<Provider> providers = new HashSet<Provider>();
        List<ProviderSite> psList = providerSiteDao.findBySiteId(s.getSiteId());
        for (ProviderSite ps : psList) {
            Provider p = providerDao.getProvider(ps.getId().getProviderNo());
            providers.add(p);
        }
        s.setProviders(providers);

        if (s.getSiteLogoId() != null && s.getSiteLogoId().intValue() == 0)
            s.setSiteLogoId(null);
        Site saved = entityManager.merge(s);
        if (!isUpdate) {
            // merge assigns the new identity to its managed copy.
            s.setSiteId(saved.getSiteId());
        }
        DaoCacheSupport.clearCaches(cacheManager, CacheConfig.SITES, CacheConfig.PROVIDER_SITES);
    }

    @SuppressWarnings("unchecked")
    @Transactional(readOnly = true)
    @Override
    public List<Site> getAllSites() {
        Cache cache = cacheForRead();
        if (cache != null) {
            Cache.ValueWrapper wrapper = cache.get(ALL_KEY);
            if (wrapper != null && wrapper.get() != null) {
                return copySiteList((List<Site>) wrapper.get());
            }
            long gen = DaoCacheSupport.captureGeneration(cache);
            Query query = this.entityManager.createQuery("select s from Site s order by s.name");
            List<Site> rs = query.getResultList();
            List<Site> snapshot = copySiteList(rs);
            DaoCacheSupport.put(cache, ALL_KEY, Collections.unmodifiableList(snapshot), gen);
            return copySiteList(snapshot);
        }
        Query query = this.entityManager.createQuery("select s from Site s order by s.name");
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    @Transactional(readOnly = true)
    @Override
    public List<Site> getAllActiveSites() {
        Cache cache = cacheForRead();
        if (cache != null) {
            Cache.ValueWrapper wrapper = cache.get(ALL_ACTIVE_KEY);
            if (wrapper != null && wrapper.get() != null) {
                return copySiteList((List<Site>) wrapper.get());
            }
            long gen = DaoCacheSupport.captureGeneration(cache);
            Query query = this.entityManager.createQuery("select s from Site s where s.status=1 order by s.name");
            List<Site> rs = query.getResultList();
            List<Site> snapshot = copySiteList(rs);
            DaoCacheSupport.put(cache, ALL_ACTIVE_KEY, Collections.unmodifiableList(snapshot), gen);
            return copySiteList(snapshot);
        }
        Query query = this.entityManager.createQuery("select s from Site s where s.status=1 order by s.name");
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    @Transactional(readOnly = true)
    @Override
    public List<Site> getActiveSitesByProviderNo(String providerNo) {
        Cache cache = cacheForRead();
        if (cache == null || providerNo == null) {
            return queryActiveSitesByProviderNo(providerNo);
        }
        // A site-wide billing scan looks up every provider. Keep just one copy
        // of each eager roster, with ordered site IDs for each provider.
        String key = ACTIVE_BY_PROVIDER_PREFIX + providerNo;
        long snapshotGeneration = DaoCacheSupport.snapshotGeneration(cache);
        List<Integer> ids = cache.get(key, List.class);
        if (ids != null) {
            List<Site> snapshots = new ArrayList<>(ids.size());
            for (Integer id : ids) {
                Site site = cache.get(BY_ID_PREFIX + id, Site.class);
                if (site == null) {
                    break; // Reload all memberships in one query if any snapshot expired.
                }
                snapshots.add(site);
            }
            if (snapshots.size() == ids.size() && snapshotGeneration == DaoCacheSupport.snapshotGeneration(cache)) {
                return copySiteList(snapshots);
            }
        }
        long generation = DaoCacheSupport.captureGeneration(cache);
        List<Site> sites = queryActiveSitesByProviderNo(providerNo);
        for (Site site : sites) {
            String siteKey = BY_ID_PREFIX + site.getSiteId();
            if (cache.get(siteKey) == null) {
                DaoCacheSupport.put(cache, siteKey, Site.copyOf(site), generation);
            }
        }
        DaoCacheSupport.put(cache, key, sites.stream().map(Site::getSiteId).toList(), generation);
        return copySiteList(sites);
    }

    @Transactional(readOnly = true)
    @Override
    public Set<Integer> findActiveSiteIdsByProviderNo(String providerNo) {
        if (providerNo == null || providerNo.isBlank()) {
            return Set.of();
        }
        return Set.copyOf(entityManager.createQuery("""
                select link.id.siteId from ProviderSite link, Site s
                where link.id.providerNo = :providerNo
                and link.id.siteId = s.siteId and s.status <> 0
                """, Integer.class).setParameter("providerNo", providerNo).getResultList());
    }

    @Transactional(readOnly = true)
    @Override
    public Set<String> findProviderNosSharingActiveSite(String providerNo) {
        if (providerNo == null || providerNo.isBlank()) {
            return Set.of();
        }
        // Project only the identifiers. Fetching each candidate's Site would load
        // the same eager provider roster once per member of a large site.
        // Match links under the database collation, but return the canonical provider
        // numbers used by the billing list. Leading spaces distinguish different
        // providers, whereas the shipped collation ignores trailing padding.
        return Set.copyOf(entityManager.createQuery("""
                select distinct trim(trailing from p.providerNo) from Provider p, ProviderSite memberLink
                where memberLink.id.providerNo = p.providerNo and memberLink.id.siteId in (
                    select ownLink.id.siteId from ProviderSite ownLink, Site s
                    where ownLink.id.providerNo = :providerNo
                    and ownLink.id.siteId = s.siteId and s.status <> 0
                )
                """, String.class).setParameter("providerNo", providerNo).getResultList());
    }

    private List<Site> queryActiveSitesByProviderNo(String providerNo) {
        jakarta.persistence.TypedQuery<Site> query = this.entityManager.createQuery(
                "select s from Site s left join fetch s.providers where s.status <> 0 "
                        + "and exists (select 1 from ProviderSite ps where ps.id.siteId = s.siteId and ps.id.providerNo = ?1)",
                Site.class);
        query.setParameter(1, providerNo);

        List<Site> rs = new ArrayList<Site>(query.getResultList());
        Collections.sort(rs, new Comparator<Site>() {
            public int compare(Site o1, Site o2) {
                return o1.getName().compareTo(o2.getName());
            }
        });

        return rs;
    }

    @Transactional(readOnly = true)
    @Override
    public Site getById(Integer id) {
        Cache cache = cacheForRead();
        if (cache != null && id != null) {
            String key = BY_ID_PREFIX + id;
            Cache.ValueWrapper wrapper = cache.get(key);
            if (wrapper != null && wrapper.get() != null) {
                return Site.copyOf((Site) wrapper.get());
            }
            long gen = DaoCacheSupport.captureGeneration(cache);
            Site found = find(id);
            if (found != null) {
                Site snapshot = Site.copyOf(found);
                DaoCacheSupport.put(cache, key, snapshot, gen);
                return Site.copyOf(snapshot);
            }
            return null;
        }
        return find(id);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    @Override
    public Site findForUpdate(int siteId) {
        // A query, because find would join the providers of the site and lock their rows as well.
        return entityManager.createQuery("select s from Site s where s.siteId = ?1", Site.class)
                .setParameter(1, siteId).setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList().stream().findFirst().orElse(null);
    }

    @SuppressWarnings("unchecked")
    @Transactional(readOnly = true)
    @Override
    public Site getByLocation(String location) {
        Cache cache = cacheForRead();
        if (cache != null && location != null) {
            String key = BY_LOCATION_PREFIX + location;
            Cache.ValueWrapper wrapper = cache.get(key);
            if (wrapper != null && wrapper.get() != null) {
                return Site.copyOf((Site) wrapper.get());
            }
            long gen = DaoCacheSupport.captureGeneration(cache);
            Query query = this.entityManager.createQuery("select s from Site s where s.name=?1");
            query.setParameter(1, location);
            List<Site> rs = query.getResultList();
            if (!rs.isEmpty()) {
                Site snapshot = Site.copyOf(rs.get(0));
                DaoCacheSupport.put(cache, key, snapshot, gen);
                return Site.copyOf(snapshot);
            }
            return null;
        }
        Query query = this.entityManager.createQuery("select s from Site s where s.name=?1");
        query.setParameter(1, location);

        List<Site> rs = query.getResultList();

        if (rs.size() > 0)
            return rs.get(0);
        else
            return null;
    }

    @SuppressWarnings("unchecked")
    @Transactional(readOnly = true)
    @Override
    public List<String> getGroupBySiteLocation(String location) {
        Cache cache = cacheForRead();
        if (cache != null && location != null) {
            String key = GROUP_BY_LOC_PREFIX + location;
            Cache.ValueWrapper wrapper = cache.get(key);
            if (wrapper != null && wrapper.get() != null) {
                return new ArrayList<>((List<String>) wrapper.get());
            }
            long gen = DaoCacheSupport.captureGeneration(cache);
            List<String> groupList = queryGroupBySiteLocation(location);
            DaoCacheSupport.put(cache, key, List.copyOf(groupList), gen);
            return new ArrayList<>(groupList);
        }
        return queryGroupBySiteLocation(location);
    }

    @SuppressWarnings("unchecked")
    private List<String> queryGroupBySiteLocation(String location) {
        Query query = entityManager.createNativeQuery(
                "select distinct g.mygroup_no from mygroup g	" +
                        " inner join provider p on p.provider_no = g.provider_no and p.status = '1' " +
                        " inner join providersite ps on ps.provider_no = g.provider_no " +
                        " inner join site s on s.site_id = ps.site_id " +
                        " where  s.name = ?1 ");
        query.setParameter(1, location);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    @Transactional(readOnly = true)
    @Override
    public List<String> getProviderNoBySiteLocation(String location) {
        Cache cache = cacheForRead();
        if (cache != null && location != null) {
            String key = PROV_BY_LOC_PREFIX + location;
            Cache.ValueWrapper wrapper = cache.get(key);
            if (wrapper != null && wrapper.get() != null) {
                return new ArrayList<>((List<String>) wrapper.get());
            }
            long gen = DaoCacheSupport.captureGeneration(cache);
            List<String> pList = queryProviderNoBySiteLocation(location);
            DaoCacheSupport.put(cache, key, List.copyOf(pList), gen);
            return new ArrayList<>(pList);
        }
        return queryProviderNoBySiteLocation(location);
    }

    @SuppressWarnings("unchecked")
    private List<String> queryProviderNoBySiteLocation(String location) {
        Query query = entityManager.createNativeQuery(
                "select distinct p.provider_no	" +
                        " from provider p " +
                        " inner join providersite ps on ps.provider_no = p.provider_no " +
                        " inner join site s on s.site_id = ps.site_id " +
                        " where  s.name = ?1 ");
        query.setParameter(1, location);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    @Transactional(readOnly = true)
    @Override
    public List<String> getProviderNoBySiteManagerProviderNo(String providerNo) {
        Cache cache = cacheForRead();
        if (cache != null && providerNo != null) {
            String key = PROV_BY_MGR_PREFIX + providerNo;
            Cache.ValueWrapper wrapper = cache.get(key);
            if (wrapper != null && wrapper.get() != null) {
                return new ArrayList<>((List<String>) wrapper.get());
            }
            long gen = DaoCacheSupport.captureGeneration(cache);
            List<String> pList = queryProviderNoBySiteManagerProviderNo(providerNo);
            DaoCacheSupport.put(cache, key, List.copyOf(pList), gen);
            return new ArrayList<>(pList);
        }
        return queryProviderNoBySiteManagerProviderNo(providerNo);
    }

    @SuppressWarnings("unchecked")
    private List<String> queryProviderNoBySiteManagerProviderNo(String providerNo) {
        Query query = entityManager.createNativeQuery(
                "select distinct p.provider_no	" +
                        " from provider p " +
                        " inner join providersite ps on ps.provider_no = p.provider_no and p.status = '1'" +
                        " where ps.site_id in (select site_id from providersite where provider_no = ?1)");
        query.setParameter(1, providerNo);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    @Transactional(readOnly = true)
    @Override
    public List<String> getGroupBySiteManagerProviderNo(String providerNo) {
        Cache cache = cacheForRead();
        if (cache != null && providerNo != null) {
            String key = GROUP_BY_MGR_PREFIX + providerNo;
            Cache.ValueWrapper wrapper = cache.get(key);
            if (wrapper != null && wrapper.get() != null) {
                return new ArrayList<>((List<String>) wrapper.get());
            }
            long gen = DaoCacheSupport.captureGeneration(cache);
            List<String> groupList = queryGroupBySiteManagerProviderNo(providerNo);
            DaoCacheSupport.put(cache, key, List.copyOf(groupList), gen);
            return new ArrayList<>(groupList);
        }
        return queryGroupBySiteManagerProviderNo(providerNo);
    }

    @SuppressWarnings("unchecked")
    private List<String> queryGroupBySiteManagerProviderNo(String providerNo) {
        Query query = entityManager.createNativeQuery(
                "select distinct g.mygroup_no from mygroup g	" +
                        " inner join provider p on p.provider_no = g.provider_no and p.status = '1' " +
                        " inner join providersite ps on ps.provider_no = g.provider_no " +
                        " where ps.site_id in (select site_id from providersite where provider_no = ?1)");
        query.setParameter(1, providerNo);
        return query.getResultList();
    }

    @Transactional(readOnly = true)
    @Override
    public Long site_searchmygroupcount(String myGroupNo, String siteName) {
        Cache cache = cacheForRead();
        if (cache != null && myGroupNo != null && siteName != null) {
            var key = new SimpleKey(GROUP_COUNT_PREFIX, myGroupNo, siteName);
            Cache.ValueWrapper wrapper = cache.get(key);
            if (wrapper != null && wrapper.get() != null) {
                return (Long) wrapper.get();
            }
            long gen = DaoCacheSupport.captureGeneration(cache);
            Query query = entityManager.createNativeQuery("select count(provider_no) from mygroup where mygroup_no=:groupno  and provider_no in (select ps.provider_no from providersite ps inner join site s on ps.site_id = s.site_id where s.name = :sitename)");
            query.setParameter("groupno", myGroupNo);
            query.setParameter("sitename", siteName);
            Long result = ((Number) query.getSingleResult()).longValue();
            DaoCacheSupport.put(cache, key, result, gen);
            return result;
        }
        Query query = entityManager.createNativeQuery("select count(provider_no) from mygroup where mygroup_no=:groupno  and provider_no in (select ps.provider_no from providersite ps inner join site s on ps.site_id = s.site_id where s.name = :sitename)");
        query.setParameter("groupno", myGroupNo);
        query.setParameter("sitename", siteName);

        Long result = ((Number) query.getSingleResult()).longValue();
        return result;
    }

    // Deliberately uncached: queries volatile appointment.location rows.
    @Override
    public String getSiteNameByAppointmentNo(String appointmentNo) {

        Query query = entityManager.createNativeQuery("select location from appointment where appointment_no = ?1");
        query.setParameter(1, appointmentNo);

        @SuppressWarnings("unchecked")
        List<String> list = query.getResultList();
        if (list.size() > 0) {
            return list.get(0);
        }

        return "";
    }

    @SuppressWarnings("unchecked")
    @Transactional(readOnly = true)
    @Override
    public List<String> getGroupsBySiteProviderNo(String groupNo) {
        Cache cache = cacheForRead();
        if (cache != null && groupNo != null) {
            String key = GROUPS_BY_PROV_PREFIX + groupNo;
            Cache.ValueWrapper wrapper = cache.get(key);
            if (wrapper != null && wrapper.get() != null) {
                return new ArrayList<>((List<String>) wrapper.get());
            }
            long gen = DaoCacheSupport.captureGeneration(cache);
            List<String> groupList = queryGroupsBySiteProviderNo(groupNo);
            DaoCacheSupport.put(cache, key, List.copyOf(groupList), gen);
            return new ArrayList<>(groupList);
        }
        return queryGroupsBySiteProviderNo(groupNo);
    }

    @SuppressWarnings("unchecked")
    private List<String> queryGroupsBySiteProviderNo(String groupNo) {
        Query query = entityManager.createNativeQuery(
                "select distinct g.mygroup_no from mygroup g	" +
                        " inner join provider p on p.provider_no = g.provider_no and p.status = '1' " +
                        " inner join providersite ps on ps.provider_no = g.provider_no " +
                        " where ps.site_id in (select site_id from providersite where provider_no = ?1)");
        query.setParameter(1, groupNo);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    @Transactional(readOnly = true)
    @Override
    public List<String> getGroupsForAllSites() {
        Cache cache = cacheForRead();
        if (cache != null) {
            Cache.ValueWrapper wrapper = cache.get(GROUPS_ALL_SITES_KEY);
            if (wrapper != null && wrapper.get() != null) {
                return new ArrayList<>((List<String>) wrapper.get());
            }
            long gen = DaoCacheSupport.captureGeneration(cache);
            List<String> groupList = queryGroupsForAllSites();
            DaoCacheSupport.put(cache, GROUPS_ALL_SITES_KEY, List.copyOf(groupList), gen);
            return new ArrayList<>(groupList);
        }
        return queryGroupsForAllSites();
    }

    @SuppressWarnings("unchecked")
    private List<String> queryGroupsForAllSites() {
        Query query = entityManager.createNativeQuery(
                "select distinct g.mygroup_no from mygroup g	" +
                        " inner join provider p on p.provider_no = g.provider_no and p.status = '1' " +
                        " inner join providersite ps on ps.provider_no = g.provider_no");
        return query.getResultList();
    }

    @Transactional(readOnly = true)
    @Override
    public Site findByName(String name) {
        Cache cache = name == null ? null : cacheForRead();
        String key = BY_NAME_PREFIX + name;
        if (cache != null) {
            Cache.ValueWrapper wrapper = cache.get(key);
            if (wrapper != null && wrapper.get() != null) {
                return Site.copyOf((Site) wrapper.get());
            }
        }

        // site.name is unique. Only an absent row should trigger callers' clinic fallback.
        long generation = DaoCacheSupport.captureGeneration(cache);
        Site found = entityManager.createQuery("select site from Site site where site.name = ?1", Site.class)
                .setParameter(1, name)
                .getSingleResultOrNull();
        if (cache == null || found == null) {
            return found;
        }
        Site snapshot = Site.copyOf(found);
        DaoCacheSupport.put(cache, key, snapshot, generation);
        return Site.copyOf(snapshot);
    }

    private Cache cacheForRead() {
        if (!DaoCacheSupport.isCacheableReadContext()) {
            return null;
        }
        return DaoCacheSupport.resolveAuthorizationCache(cacheManager, CacheConfig.SITES);
    }

    private static List<Site> copySiteList(List<Site> source) {
        List<Site> copies = new ArrayList<>(source.size());
        for (Site item : source) {
            copies.add(Site.copyOf(item));
        }
        return copies;
    }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.SITES, allEntries = true),
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true)
    })
    @Override public void persist(AbstractModel<?> o) { super.persist(o); }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.SITES, allEntries = true),
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true)
    })
    @Override public void merge(AbstractModel<?> o) { super.merge(o); }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.SITES, allEntries = true),
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true)
    })
    @Override public void remove(AbstractModel<?> o) { super.remove(o); }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.SITES, allEntries = true),
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true)
    })
    @Override public boolean remove(Object id) { return super.remove(id); }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.SITES, allEntries = true),
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true)
    })
    @Override public Site saveEntity(Site entity) { return super.saveEntity(entity); }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.SITES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true, beforeInvocation = true)
    })
    @Override public void batchPersist(List<Site> oList) {
        try {
            super.batchPersist(oList);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.SITES, CacheConfig.PROVIDER_SITES);
        }
    }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.SITES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true, beforeInvocation = true)
    })
    @Override public void batchPersist(List<Site> oList, int batchSize) {
        try {
            super.batchPersist(oList, batchSize);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.SITES, CacheConfig.PROVIDER_SITES);
        }
    }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.SITES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true, beforeInvocation = true)
    })
    @Override public void batchRemove(List<Site> oList) {
        try {
            super.batchRemove(oList);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.SITES, CacheConfig.PROVIDER_SITES);
        }
    }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.SITES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true, beforeInvocation = true)
    })
    @Override public void batchRemove(List<Site> oList, int batchSize) {
        try {
            super.batchRemove(oList, batchSize);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.SITES, CacheConfig.PROVIDER_SITES);
        }
    }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.SITES, allEntries = true),
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true)
    })
    @Override public void batchPersistAtomically(List<Site> list) { super.batchPersistAtomically(list); }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.SITES, allEntries = true),
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true)
    })
    @Override public void batchPersistAtomically(List<Site> list, int size) { super.batchPersistAtomically(list, size); }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.SITES, allEntries = true),
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true)
    })
    @Override public void batchRemoveAtomically(List<Site> list) { super.batchRemoveAtomically(list); }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.SITES, allEntries = true),
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true)
    })
    @Override public void batchRemoveAtomically(List<Site> list, int size) { super.batchRemoveAtomically(list, size); }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.SITES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true, beforeInvocation = true)
    })
    @Override public void batchPersistWithIndependentCommits(List<Site> list) {
        try {
            super.batchPersistWithIndependentCommits(list);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.SITES, CacheConfig.PROVIDER_SITES);
        }
    }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.SITES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true, beforeInvocation = true)
    })
    @Override public void batchPersistWithIndependentCommits(List<Site> list, int size) {
        try {
            super.batchPersistWithIndependentCommits(list, size);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.SITES, CacheConfig.PROVIDER_SITES);
        }
    }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.SITES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true, beforeInvocation = true)
    })
    @Override public void batchRemoveWithIndependentCommits(List<Site> list) {
        try {
            super.batchRemoveWithIndependentCommits(list);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.SITES, CacheConfig.PROVIDER_SITES);
        }
    }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.SITES, allEntries = true, beforeInvocation = true),
        @CacheEvict(value = CacheConfig.PROVIDER_SITES, allEntries = true, beforeInvocation = true)
    })
    @Override public void batchRemoveWithIndependentCommits(List<Site> list, int size) {
        try {
            super.batchRemoveWithIndependentCommits(list, size);
        } finally {
            DaoCacheSupport.evictAll(cacheManager, CacheConfig.SITES, CacheConfig.PROVIDER_SITES);
        }
    }
}
