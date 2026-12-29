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
import java.util.List;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.dao.AbstractJpaDao;
import io.github.carlos_emr.carlos.utility.JpqlQueryHelper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.transaction.annotation.Transactional;
import io.github.carlos_emr.carlos.model.security.Secrole;

@Transactional
public class SecroleDaoImpl extends AbstractJpaDao implements SecroleDao {

    private static final String ALL_ROLES_KEY = "sec:all";
    private static final String BY_ID_KEY_PREFIX = "sec:id:";
    private static final String BY_NAME_KEY_PREFIX = "sec:name:";

    private Logger logger = MiscUtils.getLogger();

    private CacheManager cacheManager;

    @Autowired(required = false)
    public void setCacheManager(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    private Cache authCache() {
        return DaoCacheSupport.resolveAuthorizationCache(cacheManager, CacheConfig.SEC_ROLES);
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<Secrole> getRoles() {
        Cache cache = authCache();
        if (cache != null) {
            Cache.ValueWrapper wrapper = cache.get(ALL_ROLES_KEY);
            if (wrapper != null) {
                return copyList((List<Secrole>) wrapper.get());
            }
        }

        List<Secrole> results = (List<Secrole>) JpqlQueryHelper.find(entityManager(), "from Secrole r order by roleName");

        logger.debug("getRoles: # of results=" + results.size());

        if (cache != null) {
            cache.put(ALL_ROLES_KEY, Collections.unmodifiableList(copyList(results)));
            return copyList(results);
        }
        return results;
    }

    @Override
    public Secrole getRole(Integer id) {
        if (id == null || id.intValue() <= 0) {
            throw new IllegalArgumentException();
        }

        Cache cache = authCache();
        String cacheKey = BY_ID_KEY_PREFIX + id;
        if (cache != null) {
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return Secrole.copyOf(DaoCacheSupport.unwrapNullable(wrapper));
            }
        }

        Secrole result = entityManager().find(Secrole.class, Long.valueOf(id));

        logger.debug("getRole: id=" + id + ",found=" + (result != null));

        if (cache != null) {
            DaoCacheSupport.putNullable(cache, cacheKey, Secrole.copyOf(result));
            return Secrole.copyOf(result);
        }
        return result;
    }

    @Override
    public Secrole getRoleByName(String roleName) {
        Secrole result = null;
        if (roleName == null || roleName.length() <= 0) {
            throw new IllegalArgumentException();
        }

        Cache cache = authCache();
        String cacheKey = BY_NAME_KEY_PREFIX + roleName;
        if (cache != null) {
            Cache.ValueWrapper wrapper = cache.get(cacheKey);
            if (wrapper != null) {
                return Secrole.copyOf(DaoCacheSupport.unwrapNullable(wrapper));
            }
        }

        List lst = JpqlQueryHelper.find(entityManager(), "from Secrole r where r.roleName = ?1", roleName);
        if (lst != null && lst.size() > 0)
            result = (Secrole) lst.get(0);

        logger.debug("getRoleByName: roleName=" + roleName + ",found=" + (result != null));

        if (cache != null) {
            DaoCacheSupport.putNullable(cache, cacheKey, Secrole.copyOf(result));
            return Secrole.copyOf(result);
        }
        return result;
    }

    @Override
    public List getDefaultRoles() {
        throw new UnsupportedOperationException(
                "schema gap: Secrole.userDefined is not present in the secRole schema or mapping; reconcile schema before reintroducing");
    }

    @CacheEvict(value = {CacheConfig.SEC_ROLES, CacheConfig.SEC_USER_ROLES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true)
    @Override
    public void save(Secrole secrole) {
        if (secrole == null) {
            throw new IllegalArgumentException();
        }

        if (secrole.getId() == null) {
            entityManager().persist(secrole);
        } else {
            entityManager().merge(secrole);
        }

    }

    private static List<Secrole> copyList(List<Secrole> source) {
        if (source == null || source.isEmpty()) {
            return new ArrayList<>(0);
        }
        List<Secrole> copies = new ArrayList<>(source.size());
        for (Secrole item : source) {
            copies.add(Secrole.copyOf(item));
        }
        return copies;
    }

}
