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

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.persistence.Query;
import jakarta.persistence.LockModeType;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.phone.PhoneFields;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

import io.github.carlos_emr.carlos.commn.model.UserProperty;
import org.springframework.stereotype.Repository;

/**
 * @author rjonasz
 */
@Repository
public class UserPropertyDAOImpl extends AbstractDaoImpl<UserProperty> implements UserPropertyDAO {

    // The preceding two coordination keys belong to provider linking and prevention settings.
    private static final int MCEDT_ACCOUNT_LOCK = ProviderLabRoutingDao.PROVIDER_LINKING_RULES_LOCK + 2;

    @Override
    @Transactional
    public void replaceMcedtPassword(String encrypted) {
        if (encrypted == null || !encrypted.startsWith(UserProperty.MCEDT_PASSWORD_PREFIX + "{ENC}")) {
            throw new IllegalArgumentException("An encrypted MCEDT account value is required");
        }
        // Also serialize the very first insert, before there is a property row to lock.
        entityManager.createNativeQuery("INSERT INTO providerLabRoutingLock (lab_no) VALUES (?1) "
                        + "ON DUPLICATE KEY UPDATE lab_no=VALUES(lab_no)")
                .setParameter(1, MCEDT_ACCOUNT_LOCK).executeUpdate();
        var existing = entityManager.createQuery("select p from UserProperty p where p.name = :name order by p.id",
                        UserProperty.class)
                .setParameter("name", UserProperty.MCEDT_ACCOUNT_PASSWORD)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList();
        if (existing.isEmpty()) {
            var property = new UserProperty();
            property.setName(UserProperty.MCEDT_ACCOUNT_PASSWORD);
            property.setValue(encrypted);
            persist(property);
        } else {
            // Old installations can have more than one row. Never leave an older copy active.
            existing.forEach(property -> property.setValue(encrypted));
        }
    }

    /**
     * Creates a new instance of UserPropertyDAO
     */
    public UserPropertyDAOImpl() {
        super(UserProperty.class);
    }

    @Override
    @Transactional
    public boolean lockProviderPreferences(String providerNo) {
        return providerNo != null
                && entityManager.find(Provider.class, providerNo, LockModeType.PESSIMISTIC_WRITE) != null;
    }

    @Override
    @Transactional(readOnly = true)
    public UserProperty findIncomingDocumentQueue(String providerNo) {
        return entityManager.createQuery("select p from UserProperty p where p.providerNo = :owner "
                        + "and p.name = :name order by p.id", UserProperty.class)
                .setParameter("owner", providerNo)
                .setParameter("name", UserProperty.INCOMING_DOCUMENT_DEFAULT_QUEUE)
                .setMaxResults(1).getResultList().stream().findFirst().orElse(null);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void selectIncomingDocumentQueue(String providerNo, String queue) {
        // A form submission can have an older read view. Start the preference transaction
        // with the owner lock so the next read includes any preceding selection's commit.
        java.util.Objects.requireNonNull(queue, "An explicit queue selection is required");
        if (!lockProviderPreferences(providerNo)) {
            throw new SecurityException("Unknown incoming document queue preference owner");
        }
        UserProperty preference = findIncomingDocumentQueue(providerNo);
        if (preference == null) {
            preference = new UserProperty();
            preference.setName(UserProperty.INCOMING_DOCUMENT_DEFAULT_QUEUE);
            preference.setProviderNo(providerNo);
            preference.setValue(queue);
            entityManager.persist(preference);
        } else if (!queue.equals(preference.getValue())) {
            preference.setValue(queue);
        }
    }


    /**
     * Serializes preference creation against the existing owner row, including when there is
     * no property row to lock yet. Deleting all matching rows also repairs historical duplicates.
     * The owner lock and replacement remain in one transaction, so Default cannot leave a stale copy.
     */
    @Override
    @Transactional
    public void replaceTicklerTaskAssignee(String providerNo, String value) {
        if (providerNo == null || entityManager.find(Provider.class, providerNo, LockModeType.PESSIMISTIC_WRITE) == null) {
            throw new IllegalArgumentException("Unknown tickler preference owner");
        }
        entityManager.createQuery("delete from UserProperty p where p.providerNo = :owner and p.name = :name")
                .setParameter("owner", providerNo)
                .setParameter("name", UserProperty.TICKLER_TASK_ASSIGNEE)
                .executeUpdate();
        if (value != null) {
            UserProperty property = new UserProperty();
            property.setProviderNo(providerNo);
            property.setName(UserProperty.TICKLER_TASK_ASSIGNEE);
            property.setValue(value);
            entityManager.persist(property);
        }
    }

    @Override
    public void delete(UserProperty prop) {
        if (prop != null && prop.getId() != null) {
            remove(prop.getId());
        }
    }
    

    public void saveProp(String provider, String userPropertyName, String value) {
        UserProperty prop = getProp(provider, userPropertyName);
        if (prop == null) {
            prop = new UserProperty();
            prop.setProviderNo(provider);
            prop.setName(userPropertyName);
        }
        prop.setValue(value);
        saveProp(prop);
    }


    public void saveProp(UserProperty prop) {
        if (prop.getId() != null && prop.getId().intValue() > 0) {
            merge(prop);
        } else {
            persist(prop);
        }
    }

    //Should properties be updateable?
    public void saveProp(String name, String val) {
        if (val != null) {
            UserProperty prop = getProp(name);
            if (prop == null) {
                prop = new UserProperty();
                prop.setName(name);
            }
            prop.setValue(val);
            saveProp(prop);
        }
    }

    public String getStringValue(String provider, String propertyName) {
        try {
            return getProp(provider, propertyName).getValue();
        } catch (Exception e) {
            return null;
        }
    }

    public List<UserProperty> getAllProperties(String name, List<String> list) {
        Query query = entityManager.createQuery("select p from UserProperty p where p.name = ?1 and p.providerNo in ?2");
        query.setParameter(1, name);
        query.setParameter(2, list);

        return query.getResultList();
    }

    public List<UserProperty> getPropValues(String name, String value) {
        Query query = entityManager.createQuery("select p from UserProperty p where p.name = ?1 and p.value = ?2");
        query.setParameter(1, name);
        query.setParameter(2, value);

        return query.getResultList();
    }

    public UserProperty getProp(String prov, String name) {
        // Oldest row first: legacy data can hold duplicate (provider, name) rows, and saveProp must
        // update the same row getProviderPropertiesByNames reads.
        Query query = entityManager.createQuery("select p from UserProperty p where p.providerNo = ?1 and p.name = ?2 order by p.id");
        query.setParameter(1, prov);
        query.setParameter(2, name);

        @SuppressWarnings("unchecked")
        List<UserProperty> list = query.getResultList();
        // Database collation can also return non-contact settings such as RXPHONE.
        // Use the same exact key and oldest id as the bulk preferences display.
        if (list == null || list.isEmpty()) return null;
        return PhoneFields.isContactKey("property", name)
                ? list.stream().filter(row -> name.equals(row.getName())).findFirst().orElse(null)
                : list.getFirst();
    }

    public UserProperty getProp(String name) {
        Query query = entityManager.createQuery("select p from UserProperty p where p.name = ?1");
        query.setParameter(1, name);

        @SuppressWarnings("unchecked")
        List<UserProperty> list = query.getResultList();
        if (list != null && list.size() > 0) {
            UserProperty prop = list.get(0);
            return prop;
        } else
            return null;
    }

    public List<UserProperty> getDemographicProperties(String providerNo) {
        Query query = entityManager.createQuery("select p from UserProperty p where p.providerNo = ?1");
        query.setParameter(1, providerNo);

        @SuppressWarnings("unchecked")
        List<UserProperty> list = query.getResultList();

        return list;
    }

    public Map<String, String> getProviderPropertiesAsMap(String providerNo) {
        return UserProperty.displayedValues(getDemographicProperties(providerNo));
    }

    @Override
    public Map<String, String> getProviderPropertiesByNames(String providerNo, Collection<String> names) {
        Map<String, String> map = new HashMap<>();
        if (providerNo == null || names == null || names.isEmpty()) {
            return map;
        }
        Query query = entityManager.createQuery(
                "select p from UserProperty p where p.providerNo = ?1 and p.name in ?2 order by p.id");
        query.setParameter(1, providerNo);
        query.setParameter(2, names);

        @SuppressWarnings("unchecked")
        List<UserProperty> list = query.getResultList();
        for (UserProperty p : list) {
            // Ordered by id: a duplicated name resolves to its oldest row, deterministically, even
            // when that row's value is NULL (putIfAbsent would let a later row replace a null).
            if (!map.containsKey(p.getName())) {
                map.put(p.getName(), p.getValue());
            }
        }
        return map;
    }

    public void saveProperties(String providerNo, Map<String, String> props) {
        for (String key : props.keySet()) {
            String value = props.get(key);
            if (value == null) value = new String();
            UserProperty prop = null;
            if ((prop = this.getProp(providerNo, key)) != null) {
                prop.setValue(value);
            } else {
                prop = new UserProperty();
                prop.setName(key);
                prop.setProviderNo(providerNo);
                prop.setValue(value);
            }
            saveProp(prop);
        }
    }
}
