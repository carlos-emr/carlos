/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2005, 2009 IBM Corporation and others.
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
 * Contributors:
 * <Quatro Group Software Systems inc.>  <OSCAR Team>
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.daos.security;

import java.util.List;
import java.util.Set;

import org.apache.logging.log4j.Logger;
import jakarta.persistence.TypedQuery;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.dao.AbstractJpaDao;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.model.security.SecProvider;
import io.github.carlos_emr.carlos.utility.JpqlQueryHelper;

@Transactional
public class SecProviderDaoImpl extends AbstractJpaDao implements SecProviderDao {
    private static final Logger logger = MiscUtils.getLogger();

    private static final Set<String> ALLOWED_PROPERTIES = Set.of(
            LAST_NAME, FIRST_NAME, PROVIDER_TYPE, SPECIALTY, TEAM, SEX,
            ADDRESS, PHONE, WORK_PHONE, OHIP_NO, RMA_NO, BILLING_NO,
            HSO_NO, STATUS, COMMENTS, PROVIDER_ACTIVITY);

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_NAMES,             allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDERS,           allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDER_SUMMARIES,  allEntries = true),
        @CacheEvict(value = CacheConfig.PROVIDERS,                  allEntries = true),
        @CacheEvict(value = {CacheConfig.SEC_USER_ROLES, CacheConfig.SITES,
                CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true)
    })
    @Override
    public void save(SecProvider transientInstance) {
        logger.debug("saving Provider instance");
        try {
            entityManager().persist(transientInstance);
            logger.debug("save successful");
        } catch (RuntimeException re) {
            logger.error("save failed", re);
            throw re;
        }
    }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_NAMES,             allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDERS,           allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDER_SUMMARIES,  allEntries = true),
        @CacheEvict(value = CacheConfig.PROVIDERS,                  allEntries = true),
        @CacheEvict(value = {CacheConfig.SEC_USER_ROLES, CacheConfig.SITES,
                CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true)
    })
    @Override
    public void saveOrUpdate(SecProvider transientInstance) {
        logger.debug("saving Provider instance");
        try {
            if (transientInstance.getProviderNo() == null) {
                entityManager().persist(transientInstance);
            } else {
                entityManager().merge(transientInstance);
            }
            logger.debug("save successful");
        } catch (RuntimeException re) {
            logger.error("save failed", re);
            throw re;
        }
    }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_NAMES,             allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDERS,           allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDER_SUMMARIES,  allEntries = true),
        @CacheEvict(value = CacheConfig.PROVIDERS,                  allEntries = true),
        @CacheEvict(value = {CacheConfig.SEC_USER_ROLES, CacheConfig.SITES,
                CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true)
    })
    @Override
    public void delete(SecProvider persistentInstance) {
        logger.debug("deleting Provider instance");
        try {
            // Pre-migration Hibernate Session.delete() accepted detached entities.
            // JPA EntityManager.remove() requires a managed instance, so reattach via
            // merge() first when the caller passes a detached entity.
            SecProvider managed = entityManager().contains(persistentInstance)
                    ? persistentInstance
                    : entityManager().merge(persistentInstance);
            entityManager().remove(managed);
            logger.debug("delete successful");
        } catch (RuntimeException re) {
            logger.error("delete failed", re);
            throw re;
        }
    }

    @Override
    public SecProvider findById(java.lang.String id) {
        logger.debug("getting Provider instance with id: " + id);
        try {
            SecProvider instance = entityManager().find(SecProvider.class, id);
            return instance;
        } catch (RuntimeException re) {
            logger.error("get failed", re);
            throw re;
        }
    }

    @Override
    public SecProvider findById(java.lang.String id, String status) {
        logger.debug("getting Provider instance with id: " + id);
        try {
            String sql = "from SecProvider where id=?1 and status=?2";
            List lst = JpqlQueryHelper.find(entityManager(), sql, id, status);
            if (lst.size() == 0)
                return null;
            else
                return (SecProvider) lst.get(0);

        } catch (RuntimeException re) {
            logger.error("get failed", re);
            throw re;
        }
    }

    @Override
    public List findByExample(SecProvider instance) {
        logger.debug("finding Provider instance by example (delegates to findAll)");
        // Example-based querying is not implemented; delegate to findAll().
        return findAll();
    }

    @Override
    /**
     * Finds Provider instances by a specified property and value.
     */
    public List findByProperty(String propertyName, Object value) {
        logger.debug("finding Provider instance with property: {}", propertyName);
        try {
            if (!ALLOWED_PROPERTIES.contains(propertyName)) {
                throw new IllegalArgumentException("Invalid property name: " + propertyName);
            }
            if (PHONE.equals(propertyName) || WORK_PHONE.equals(propertyName)) {
                var term = io.github.carlos_emr.carlos.phone.PhoneNumberParser.searchTerm((String) value);
                if (term.digits().isEmpty()) return List.of();
                boolean home = PHONE.equals(propertyName);
                String query = home
                        ? "from SecProvider p where cast(function('regexp_replace', p.phone, '[^0-9]', '') as String) like :digits"
                        : "from SecProvider p where cast(function('regexp_replace', p.workPhone, '[^0-9]', '') as String) like :digits";
                return entityManager().createQuery(query, SecProvider.class)
                        .setParameter("digits", "%" + term.digits() + "%").getResultList().stream()
                        .filter(p -> term.matches((home ? p.phoneAsNumber()
                                : p.workPhoneAsNumber()).stored(), () -> "")).toList();
            }
            return JpqlQueryHelper.find(entityManager(),
                    "FROM SecProvider WHERE " + propertyName + " = ?1", value);
        } catch (RuntimeException re) {
            logger.error("find by property name failed", re);
            throw re;
        }
    }

    @Override
    public List findByLastName(Object lastName) {
        return findByProperty(LAST_NAME, lastName);
    }

    @Override
    public List findByFirstName(Object firstName) {
        return findByProperty(FIRST_NAME, firstName);
    }

    @Override
    public List findByProviderType(Object providerType) {
        return findByProperty(PROVIDER_TYPE, providerType);
    }

    @Override
    public List findBySpecialty(Object specialty) {
        return findByProperty(SPECIALTY, specialty);
    }

    @Override
    public List findByTeam(Object team) {
        return findByProperty(TEAM, team);
    }

    @Override
    public List findBySex(Object sex) {
        return findByProperty(SEX, sex);
    }

    @Override
    public List findByAddress(Object address) {
        return findByProperty(ADDRESS, address);
    }

    @Override
    public List findByPhone(Object phone) {
        return findByProperty(PHONE, phone);
    }

    @Override
    public List findByWorkPhone(Object workPhone) {
        return findByProperty(WORK_PHONE, workPhone);
    }

    @Override
    public List findByOhipNo(Object ohipNo) {
        return findByProperty(OHIP_NO, ohipNo);
    }

    @Override
    public List findByRmaNo(Object rmaNo) {
        return findByProperty(RMA_NO, rmaNo);
    }

    @Override
    public List findByBillingNo(Object billingNo) {
        return findByProperty(BILLING_NO, billingNo);
    }

    @Override
    public List findByHsoNo(Object hsoNo) {
        return findByProperty(HSO_NO, hsoNo);
    }

    @Override
    public List findByStatus(Object status) {
        return findByProperty(STATUS, status);
    }

    @Override
    public List findByComments(Object comments) {
        return findByProperty(COMMENTS, comments);
    }

    @Override
    public List findByProviderActivity(Object providerActivity) {
        return findByProperty(PROVIDER_ACTIVITY, providerActivity);
    }

    @Override
    /**
     * Retrieves all Provider instances from the database.
     */
    public List findAll() {
        logger.debug("finding all Provider instances");
        try {
            TypedQuery<SecProvider> queryObject = entityManager().createQuery("from SecProvider", SecProvider.class);
            return queryObject.getResultList();
        } catch (RuntimeException re) {
            logger.error("find all failed", re);
            throw re;
        }
    }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_NAMES,             allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDERS,           allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDER_SUMMARIES,  allEntries = true),
        @CacheEvict(value = CacheConfig.PROVIDERS,                  allEntries = true),
        @CacheEvict(value = {CacheConfig.SEC_USER_ROLES, CacheConfig.SITES,
                CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true)
    })
    @Override
    public SecProvider merge(SecProvider detachedInstance) {
        logger.debug("merging Provider instance");
        try {
            SecProvider result = entityManager().merge(detachedInstance);
            logger.debug("merge successful");
            return result;
        } catch (RuntimeException re) {
            logger.error("merge failed", re);
            throw re;
        }
    }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_NAMES,             allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDERS,           allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDER_SUMMARIES,  allEntries = true),
        @CacheEvict(value = CacheConfig.PROVIDERS,                  allEntries = true),
        @CacheEvict(value = {CacheConfig.SEC_USER_ROLES, CacheConfig.SITES,
                CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true)
    })
    @Override
    public void attachDirty(SecProvider instance) {
        logger.debug("attaching dirty Provider instance");
        try {
            entityManager().merge(instance);
            logger.debug("attach successful");
        } catch (RuntimeException re) {
            logger.error("attach failed", re);
            throw re;
        }
    }

    @Caching(evict = {
        @CacheEvict(value = CacheConfig.PROVIDER_NAMES,             allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDERS,           allEntries = true),
        @CacheEvict(value = CacheConfig.ACTIVE_PROVIDER_SUMMARIES,  allEntries = true),
        @CacheEvict(value = CacheConfig.PROVIDERS,                  allEntries = true),
        @CacheEvict(value = {CacheConfig.SEC_USER_ROLES, CacheConfig.SITES,
                CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS}, allEntries = true)
    })
    @Override
    public void attachClean(SecProvider instance) {
        logger.debug("attaching clean Provider instance");
        try {
            // JPA has no direct equivalent of Hibernate Session.lock(entity, LockMode.NONE) for reattach.
            // If the entity is already managed, there is nothing to do. If it is detached, merge() is
            // the only JPA-standard reattach path — unlike lock(NONE), merge may trigger UPDATE on flush
            // if the detached state differs from the database row. This method therefore evicts the
            // provider caches alongside the other mutating methods, and callers relying on the old
            // "clean" (no-UPDATE) semantics must ensure the instance is not dirty before calling.
            if (!entityManager().contains(instance)) {
                entityManager().merge(instance);
            }
            logger.debug("attach successful");
        } catch (RuntimeException re) {
            logger.error("attach failed", re);
            throw re;
        }
    }
}
