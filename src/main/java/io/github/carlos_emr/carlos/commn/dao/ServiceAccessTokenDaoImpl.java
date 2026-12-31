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

import java.util.List;

import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;

import io.github.carlos_emr.carlos.commn.model.ServiceAccessToken;
import org.springframework.stereotype.Repository;

@Repository
public class ServiceAccessTokenDaoImpl extends AbstractDaoImpl<ServiceAccessToken> implements ServiceAccessTokenDao {


    public ServiceAccessTokenDaoImpl() {
        super(ServiceAccessToken.class);
    }

    @Override
    public void persist(ServiceAccessToken token) {
        this.entityManager.persist(token);
    }

    @Override
    public void remove(ServiceAccessToken token) {
        // Delegate so a token loaded in an earlier transaction (detached) is still removed; see
        // AbstractDaoImpl#remove(AbstractModel) and issue #4129.
        super.remove(token);
    }

    // @Override
// public ServiceRequestToken merge(ServiceAccessTokenDao token) {
//     return this.entityManager.merge(token);
// }
    @Override
    public List<ServiceAccessToken> findAll() {
        TypedQuery<ServiceAccessToken> query = createQuery("x", null);
        return query.getResultList();
    }

    @Override
    public ServiceAccessToken findByTokenId(String token) {
        Query query = entityManager.createQuery("SELECT x FROM ServiceAccessToken x WHERE x.tokenId=?1");
        query.setParameter(1, token);

        return this.getSingleResultOrNull(query);
    }

    @Override
    public int deleteByProviderNo(String providerNo) {
        if (providerNo == null || providerNo.isBlank()) {
            return 0;
        }
        Query query = entityManager.createQuery("DELETE FROM ServiceAccessToken x WHERE x.providerNo = ?1");
        query.setParameter(1, providerNo);
        return query.executeUpdate();
    }

    @Override
    public int deleteByClientId(Integer clientId) {
        if (clientId == null) {
            return 0;
        }
        Query query = entityManager.createQuery("DELETE FROM ServiceAccessToken x WHERE x.clientId = ?1");
        query.setParameter(1, clientId);
        return query.executeUpdate();
    }

}
