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

import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.model.ServiceRequestToken;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class ServiceRequestTokenDaoImpl extends AbstractDaoImpl<ServiceRequestToken> implements ServiceRequestTokenDao {

    public ServiceRequestTokenDaoImpl() {
        super(ServiceRequestToken.class);
    }

    @Override
    public List<ServiceRequestToken> findAll() {
        Query query = this.entityManager.createQuery("SELECT x FROM ServiceRequestToken x", ServiceRequestToken.class);
        return query.getResultList();
    }

    @Override
    public ServiceRequestToken findByTokenId(String token) {
        Query query = this.entityManager.createQuery("SELECT x FROM ServiceRequestToken x WHERE x.tokenId = ?1", ServiceRequestToken.class);
        query.setParameter(1, token);
        return this.getSingleResultOrNull(query);
    }

    @Override
    public ServiceRequestToken findByTokenIdForUpdate(String token) {
        // A locking read (SELECT ... FOR UPDATE) reads the latest committed row and holds its lock
        // until the caller's transaction ends. Used as the FIRST read of a transaction it opens no
        // InnoDB read view, so the caller's later UPDATE/DELETE of that row cannot fail with
        // MariaDB error 1020 ("Record has changed since last read", innodb_snapshot_isolation=ON)
        // when another transaction approved, consumed or expired the token in between.
        Query query = this.entityManager.createQuery("SELECT x FROM ServiceRequestToken x WHERE x.tokenId = ?1", ServiceRequestToken.class);
        query.setParameter(1, token);
        query.setLockMode(LockModeType.PESSIMISTIC_WRITE);
        return this.getSingleResultOrNull(query);
    }

    @Override
    public int deleteByTokenId(String token) {
        // Bulk DELETE (not an entity remove) so it runs immediately as a single SQL statement that
        // takes a row lock and returns the affected-row count — the atomic single-use consume the
        // access-token exchange relies on.
        Query query = this.entityManager.createQuery("DELETE FROM ServiceRequestToken x WHERE x.tokenId = ?1");
        query.setParameter(1, token);
        return query.executeUpdate();
    }

    @Override
    public int deleteByProviderNo(String providerNo) {
        if (providerNo == null || providerNo.isBlank()) {
            return 0;
        }
        Query query = this.entityManager.createQuery("DELETE FROM ServiceRequestToken x WHERE x.providerNo = ?1");
        query.setParameter(1, providerNo);
        return query.executeUpdate();
    }

    @Override
    public int deleteByClientId(Integer clientId) {
        if (clientId == null) {
            return 0;
        }
        Query query = this.entityManager.createQuery("DELETE FROM ServiceRequestToken x WHERE x.clientId = ?1");
        query.setParameter(1, clientId);
        return query.executeUpdate();
    }

    @Override
    public int setVerifierIfUnset(String tokenId, String verifier, String providerNo) {
        // dateCreated is declared "ON UPDATE CURRENT_TIMESTAMP" in the schema, and it is the issue
        // time the one-hour request-token expiry is measured from. Assigning it to itself is an
        // explicit assignment, which suppresses the automatic refresh, so approving consent never
        // extends the token's lifetime. (The former entity merge wrote every column back and had
        // the same effect.)
        if (providerNo != null && !providerNo.isBlank()) {
            Query query = this.entityManager.createQuery(
                    "UPDATE ServiceRequestToken x SET x.verifier = ?1, x.providerNo = ?2, x.dateCreated = x.dateCreated "
                            + "WHERE x.tokenId = ?3 AND (x.verifier IS NULL OR x.verifier = '')");
            query.setParameter(1, verifier);
            query.setParameter(2, providerNo);
            query.setParameter(3, tokenId);
            return query.executeUpdate();
        }
        Query query = this.entityManager.createQuery(
                "UPDATE ServiceRequestToken x SET x.verifier = ?1, x.dateCreated = x.dateCreated "
                        + "WHERE x.tokenId = ?2 AND (x.verifier IS NULL OR x.verifier = '')");
        query.setParameter(1, verifier);
        query.setParameter(2, tokenId);
        return query.executeUpdate();
    }
}