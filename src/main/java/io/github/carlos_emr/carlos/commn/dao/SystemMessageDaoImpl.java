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
import java.util.Collections;
import java.util.Date;
import java.util.List;
import jakarta.persistence.TypedQuery;

import io.github.carlos_emr.carlos.commn.model.SystemMessage;
import org.springframework.stereotype.Repository;

@Repository("systemMessageDao")
public class SystemMessageDaoImpl extends AbstractDaoImpl<SystemMessage> implements SystemMessageDao {

    public SystemMessageDaoImpl() {
        super(SystemMessage.class);
    }

    @Override
    public List<SystemMessage> findAll() {
        TypedQuery<SystemMessage> query = entityManager.createQuery(
                "SELECT x FROM SystemMessage x ORDER BY x.expiryDate DESC, x.id DESC", SystemMessage.class);
        return query.getResultList();
    }

    @Override
    public List<SystemMessage> findActiveForSites(Date now, Collection<Integer> siteIds) {
        Date cutoff = now != null ? now : new Date();
        if (siteIds == null || siteIds.isEmpty()) {
            TypedQuery<SystemMessage> query = entityManager.createQuery(
                    "SELECT x FROM SystemMessage x WHERE x.expiryDate > :now AND x.siteId IS NULL ORDER BY x.creationDate DESC, x.id DESC",
                    SystemMessage.class);
            query.setParameter("now", cutoff);
            return query.getResultList();
        }
        TypedQuery<SystemMessage> query = entityManager.createQuery(
                "SELECT x FROM SystemMessage x WHERE x.expiryDate > :now AND (x.siteId IS NULL OR x.siteId IN :siteIds) ORDER BY x.creationDate DESC, x.id DESC",
                SystemMessage.class);
        query.setParameter("now", cutoff);
        query.setParameter("siteIds", siteIds);
        return query.getResultList();
    }

    @Override
    public List<SystemMessage> findBySiteIds(Collection<Integer> siteIds) {
        if (siteIds == null || siteIds.isEmpty()) {
            return Collections.emptyList();
        }
        TypedQuery<SystemMessage> query = entityManager.createQuery(
                "SELECT x FROM SystemMessage x WHERE x.siteId IN :siteIds ORDER BY x.expiryDate DESC, x.id DESC",
                SystemMessage.class);
        query.setParameter("siteIds", siteIds);
        return query.getResultList();
    }
}
