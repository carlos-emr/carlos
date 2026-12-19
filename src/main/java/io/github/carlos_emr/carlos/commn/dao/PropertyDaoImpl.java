/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import io.github.carlos_emr.carlos.commn.model.Property;
import org.springframework.stereotype.Repository;

@Repository
public class PropertyDaoImpl extends AbstractDaoImpl<Property> implements PropertyDao {

    public PropertyDaoImpl() {
        super(Property.class);
    }

    /**
     * Find by name.
     *
     * @param name: property key name
     */
    @Override
    public List<Property> findByName(String name) {
        String sqlCommand = "select x from " + modelClass.getSimpleName() + " x where x.name=?1";
        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, name);
        return query.getResultList();
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public List<Property> findByNameForUpdate(String name) {
        List<Property> rows = entityManager.createQuery(
                        "select p from Property p where p.name=?1", Property.class)
                .setParameter(1, name)
                .setLockMode(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE).getResultList();
        for (Property row : rows) {
            entityManager.refresh(row, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        }
        return rows;
    }

    /**
     * Find a property by name where the providers number is null. This identifies a globally set property that is not tied to a specific providers.
     * This is more of a legacy function, since most new global properties should be added to SystemPreferences instead.
     *
     * @param name property key name
     * @return list of properties found matching criteria
     */
    @Override
    public List<Property> findGlobalByName(String name) {
        String sqlCommand = "select x from " + modelClass.getSimpleName() + " x where x.name=?1 and x.providerNo is null";
        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, name);
        return query.getResultList();
    }

    @Override
	public List<Property> findGlobalByName(Property.PROPERTY_KEY propertyName) {
		return findGlobalByName(propertyName.name());
	}

    public List<Property> findByNameAndProvider(Property.PROPERTY_KEY propertyName, String providerNo) {
        return findByNameAndProvider(propertyName.name(), providerNo);
    }

    /**
     * use method with enum parameter
     */
    @Deprecated
    @Override
    public List<Property> findByNameAndProvider(String propertyName, String providerNo) {
        Query query = createQuery("p", "p.name = ?1 AND p.providerNo = ?2");
        query.setParameter(1, propertyName);
        query.setParameter(2, providerNo);
        return query.getResultList();
    }

    @Override
    public List<Property> findByProvider(String providerNo) {
        Query query = createQuery("p", "p.providerNo = ?1");
        query.setParameter(1, providerNo);
        return query.getResultList();
    }

    @Override
    public Property checkByName(String name) {

        // property.name is not unique (per-provider rows share names), so two overlapping first
        // saves of a clinic setting can leave two rows. Take the oldest: every checkByName read
        // and save then agrees on it, instead of every read failing (#6738).
        String sql = " select x from " + modelClass.getSimpleName() + " x where x.name=?1 order by x.id";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, name);
        query.setMaxResults(1);

        List<?> rows = query.getResultList();
        return rows.isEmpty() ? null : (Property) rows.get(0);
    }

    @Override
    public String getValueByNameAndDefault(String name, String defaultValue) {
        Property result = checkByName(name);
        if (result == null) {
            return defaultValue;
        } else {
            return result.getValue();
        }
    }

    @Override
    public List<Property> findByNameAndValue(String name, String value) {
        String sqlCommand = "select x from Property x where x.name=?1 and x.value=?2";
        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, name);
        query.setParameter(2, value);
        return query.getResultList();
    }

    @Override
    public void removeByName(String name) {
        String sqlCommand = "delete from " + modelClass.getSimpleName() + " where name=?1";
        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, name);
        query.executeUpdate();
    }

    @Override
    public Boolean isActiveBooleanProperty(Property.PROPERTY_KEY name) {
        return isActiveBooleanProperty(name.name());
    }

    @Deprecated
    @Override
    public Boolean isActiveBooleanProperty(String name) {
        List<Property> properties = findByName(name);
        return !properties.isEmpty() && "true".equals(properties.get(0).getValue());
    }

    @Override
    public Boolean isActiveBooleanProperty(Property.PROPERTY_KEY name, String providerNo) {
        return isActiveBooleanProperty(name.name(), providerNo);
    }

    /**
     * use method with the enum parameter
     */
    @Deprecated
    @Override
    public Boolean isActiveBooleanProperty(String name, String providerNo) {
        List<Property> properties = findByNameAndProvider(name, providerNo);
        return !properties.isEmpty() && "true".equals(properties.get(0).getValue());
    }
}
