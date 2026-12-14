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
// /**
//  * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
//  * This software is published under the GPL GNU General Public License.
//  * This program is free software; you can redistribute it and/or
//  * modify it under the terms of the GNU General Public License
//  * as published by the Free Software Foundation; either version 2
//  * of the License, or (at your option) any later version.
//  *
//  * This program is distributed in the hope that it will be useful,
//  * but WITHOUT ANY WARRANTY; without even the implied warranty of
//  * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
//  * GNU General Public License for more details.
//  *
//  * You should have received a copy of the GNU General Public License
//  * along with this program; if not, write to the Free Software
//  * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
//  *
//  * This software was written for the
//  * Department of Family Medicine
//  * McMaster University
//  * Hamilton
//  * Ontario, Canada
//  */

// import java.util.List;

// import jakarta.persistence.Query;

// import org.springframework.stereotype.Repository;

// @Repository
// public class ServiceRequestTokenDao extends AbstractDaoImpl<ServiceRequestToken>{

// 	public ServiceRequestTokenDao() {
// 		super(ServiceRequestToken.class);
// 	}

// 	@SuppressWarnings("unchecked")
// 	public List<ServiceRequestToken> findAll() {
// 		Query query = createQuery("x", null);
// 		return query.getResultList();
// 	}

// 	public ServiceRequestToken findByTokenId(String token) {
// 		Query query = entityManager.createQuery("SELECT x FROM ServiceRequestToken x WHERE x.tokenId=?");
// 		query.setParameter(1,token);

// 		return this.getSingleResultOrNull(query);
// 	}

// }

package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.ServiceRequestToken;

import java.util.List;

public interface ServiceRequestTokenDao extends AbstractDao<ServiceRequestToken> {
    List<ServiceRequestToken> findAll();

    ServiceRequestToken findByTokenId(String token);

    /**
     * Loads the request token with a row lock ({@code SELECT ... FOR UPDATE}) held until the
     * caller's transaction ends. Must be called inside a transaction, as the first read of the
     * row, by code that then updates or deletes that row: a locking read sees the latest committed
     * state and opens no snapshot, so a concurrent approval, exchange or expiry cleanup makes the
     * caller wait and then observe the outcome instead of failing with MariaDB error 1020.
     *
     * @param token String the request token identifier
     * @return ServiceRequestToken the locked row, or {@code null} if no such token exists
     */
    ServiceRequestToken findByTokenIdForUpdate(String token);

    /**
     * Atomically deletes the request token with the given id and returns the number of rows removed
     * (0 or 1). Used to consume an OAuth 1.0a request token exactly once: the DB row lock serializes
     * concurrent {@code /token} exchanges, so only the caller whose delete removes the row (rowcount
     * 1) may mint an access token — race-free regardless of the caller's transaction commit timing.
     */
    int deleteByTokenId(String token);

    /**
     * Deletes all OAuth request tokens bound to the given provider.
     *
     * @param providerNo String the authorizing provider number
     * @return int number of deleted request token rows
     */
    int deleteByProviderNo(String providerNo);

    /**
     * Deletes all OAuth request tokens belonging to the given registered service client.
     *
     * @param clientId Integer the service client identifier
     * @return int number of deleted request token rows
     */
    int deleteByClientId(Integer clientId);

    /**
     * Atomically sets {@code verifier} (and {@code providerNo} when non-blank) on the pending
     * request token {@code tokenId} only if no verifier has been issued yet. The row's
     * {@code dateCreated} issue time is preserved, so consent never extends the token's expiry.
     *
     * @param tokenId String the request token identifier
     * @param verifier String the newly generated OAuth verifier
     * @param providerNo String optional provider number to bind when non-blank
     * @return int number of rows updated ({@code 1} if finalized, {@code 0} if missing or already finalized)
     */
    int setVerifierIfUnset(String tokenId, String verifier, String providerNo);
}