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

package io.github.carlos_emr.carlos.daos.security;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.dao.AbstractJpaDao;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.interceptor.SimpleKey;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.model.security.Secobjprivilege;
import io.github.carlos_emr.carlos.utility.JpqlQueryHelper;

@Transactional
public class SecobjprivilegeDaoImpl extends AbstractJpaDao implements SecobjprivilegeDao {

    private static final String BY_ROLES_KEY_PREFIX = "sec:byRoles:";
    private static final String BY_OBJ_KEY_PREFIX = "sec:byObj:";

    private Logger logger = MiscUtils.getLogger();

    private static final Set<String> ALLOWED_PROPERTIES = Set.of(
            "roleusergroup", "objectname_code", "privilege_code", "priority", "providerNo");

    private CacheManager cacheManager;

    @Autowired(required = false)
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    private Cache authCache() {
        return DaoCacheSupport.resolveAuthorizationCache(cacheManager, CacheConfig.SEC_OBJ_PRIVILEGES);
    }

    @CacheEvict(value = CacheConfig.SEC_OBJ_PRIVILEGES, allEntries = true)
    @Override
    public int deleteByRoleName(String roleName) {
        logger.debug("deleting Secobjprivilege by roleName");
        try {

            return JpqlQueryHelper.bulkUpdate(entityManager(), "delete Secobjprivilege as model where model.roleusergroup =?1",
                    roleName);

        } catch (RuntimeException re) {
            logger.error("delete failed", re);
            throw re;
        }
    }

    @Override
    public String getFunctionDesc(String function_code) {
        try {
            String queryString = "select description from Secobjectname obj where obj.objectname=?1";

            List lst = JpqlQueryHelper.find(entityManager(), queryString, function_code);
            if (lst.size() > 0 && lst.get(0) != null)
                return lst.get(0).toString();
            else
                return "";
        } catch (RuntimeException re) {
            logger.error("find by property name failed", re);
            throw re;
        }
    }

    @Override
    public String getAccessDesc(String accessType_code) {
        try {
            String queryString = "select description from Secprivilege obj where obj.privilege=?1";

            List lst = JpqlQueryHelper.find(entityManager(), queryString, accessType_code);
            if (lst.size() > 0 && lst.get(0) != null)
                return lst.get(0).toString();
            else
                return "";
        } catch (RuntimeException re) {
            logger.error("find by property name failed", re);
            throw re;
        }
    }

    @Override
    public List getFunctions(String roleName) {
        if (roleName == null) {
            throw new IllegalArgumentException();
        }

        List result = findByProperty("roleusergroup", roleName);
        if (logger.isDebugEnabled()) {
            logger.debug("SecobjprivilegeDao : getFunctions: ");
        }
        return result;
    }

    @Override
    public List findByProperty(String propertyName, Object value) {
        logger.debug("finding Secobjprivilege instance with property: " + propertyName
                + ", value: " + value);
        try {
            if (!ALLOWED_PROPERTIES.contains(propertyName)) {
                throw new IllegalArgumentException("Invalid property name: " + propertyName);
            }
            String queryString = "from Secobjprivilege as model where model."
                    + propertyName + "= ?1 order by objectname_code";
            return JpqlQueryHelper.find(entityManager(), queryString, value);
        } catch (RuntimeException re) {
            logger.error("find by property name failed", re);
            throw re;
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<Secobjprivilege> getByObjectNameAndRoles(String o, List<String> roles) {
        Cache cache = authCache();
        List<Secobjprivilege> lst;
        if (cache != null && o != null) {
            String cacheKey = BY_OBJ_KEY_PREFIX + o;
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                lst = (List<Secobjprivilege>) wrapper.get();
            } else {
                String queryString = "from Secobjprivilege obj where obj.objectname_code = ?1";
                List<Secobjprivilege> fetched = (List<Secobjprivilege>) JpqlQueryHelper.find(entityManager(), queryString, o);
                lst = Collections.unmodifiableList(copyList(fetched));
                cache.put(cacheKey, lst);
            }
        } else {
            String queryString = "from Secobjprivilege obj where obj.objectname_code = ?1";
            lst = (List<Secobjprivilege>) JpqlQueryHelper.find(entityManager(), queryString, o);
        }

        List<Secobjprivilege> results = new ArrayList<>();
        for (Secobjprivilege p : lst) {
            if (roles.contains(p.getRoleusergroup())) {
                results.add(cache != null ? Secobjprivilege.copyOf(p) : p);
            }
        }
        return results;
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<Secobjprivilege> getByRoles(List<String> roles) {
        if (roles == null || roles.isEmpty()) return Collections.emptyList();
        Cache cache = authCache();
        SimpleKey cacheKey = cache != null ? buildRolesCacheKey(roles) : null;
        long generation = 0L;
        if (cacheKey != null) {
            generation = DaoCacheSupport.captureGeneration(cache);
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return copyList((List<Secobjprivilege>) wrapper.get());
            }
        }
        String hql = "from Secobjprivilege obj where obj.roleusergroup IN (:roles)";
        Map<String, Object> params = new HashMap<>();
        params.put("roles", roles);
        List<Secobjprivilege> fetched = (List<Secobjprivilege>) JpqlQueryHelper.find(entityManager(), hql, params);
        if (cacheKey != null) {
            DaoCacheSupport.put(cache, cacheKey, Collections.unmodifiableList(copyList(fetched)), generation);
            return copyList(fetched);
        }
        return fetched;
    }

    private static SimpleKey buildRolesCacheKey(List<String> roles) {
        TreeSet<String> sorted = new TreeSet<>();
        for (String role : roles) {
            if (role == null) {
                return null;
            }
            sorted.add(role);
        }
        return new SimpleKey(BY_ROLES_KEY_PREFIX, List.copyOf(sorted));
    }

    private static List<Secobjprivilege> copyList(List<Secobjprivilege> source) {
        if (source == null || source.isEmpty()) {
            return new ArrayList<>(0);
        }
        List<Secobjprivilege> copies = new ArrayList<>(source.size());
        for (Secobjprivilege item : source) {
            copies.add(Secobjprivilege.copyOf(item));
        }
        return copies;
    }
}
