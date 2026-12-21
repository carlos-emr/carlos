/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import io.github.carlos_emr.carlos.commn.model.ServiceRequestToken;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ServiceRequestTokenDaoImpl#setVerifierIfUnset(String, String, String)}
 * verifying atomic single-use conditional verifier assignment with and without provider binding.
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("dao")
@Tag("security")
@DisplayName("ServiceRequestTokenDaoImpl atomic verifier update")
class ServiceRequestTokenDaoImplUnitTest extends CarlosUnitTestBase {

    @Test
    @DisplayName("should update verifier and providerNo atomically when providerNo is non-blank")
    void shouldUpdateVerifierAndProvider_whenProviderNoProvided() {
        EntityManager em = mock(EntityManager.class);
        Query query = mock(Query.class);
        when(em.createQuery(contains("SET x.verifier = ?1, x.providerNo = ?2, x.dateCreated = x.dateCreated WHERE"))).thenReturn(query);
        when(query.executeUpdate()).thenReturn(1);

        ServiceRequestTokenDaoImpl dao = new ServiceRequestTokenDaoImpl();
        ReflectionTestUtils.setField(dao, "entityManager", em);

        int updated = dao.setVerifierIfUnset("tok-1", "ver-1", "999998");

        assertThat(updated).isEqualTo(1);
        verify(query).setParameter(1, "ver-1");
        verify(query).setParameter(2, "999998");
        verify(query).setParameter(3, "tok-1");
        verify(query).executeUpdate();
    }

    @Test
    @DisplayName("should update only verifier atomically when providerNo is null or blank")
    void shouldUpdateVerifierOnly_whenProviderNoAbsentOrBlank() {
        EntityManager em = mock(EntityManager.class);
        Query query = mock(Query.class);
        when(em.createQuery(contains("SET x.verifier = ?1, x.dateCreated = x.dateCreated WHERE"))).thenReturn(query);
        when(query.executeUpdate()).thenReturn(1).thenReturn(0);

        ServiceRequestTokenDaoImpl dao = new ServiceRequestTokenDaoImpl();
        ReflectionTestUtils.setField(dao, "entityManager", em);

        assertThat(dao.setVerifierIfUnset("tok-2", "ver-2", null)).isEqualTo(1);
        assertThat(dao.setVerifierIfUnset("tok-2", "ver-3", "   ")).isEqualTo(0);
        verify(query).setParameter(1, "ver-2");
        verify(query).setParameter(1, "ver-3");
        verify(query, org.mockito.Mockito.times(2)).setParameter(2, "tok-2");
    }

    @Test
    @DisplayName("should load the token with a pessimistic write lock for the consent and exchange decisions")
    void shouldLockTokenRow_whenLoadingForUpdate() {
        EntityManager em = mock(EntityManager.class);
        @SuppressWarnings("unchecked")
        TypedQuery<ServiceRequestToken> query = mock(TypedQuery.class);
        when(em.createQuery(contains("WHERE x.tokenId = ?1"), org.mockito.ArgumentMatchers.eq(ServiceRequestToken.class)))
                .thenReturn(query);
        ServiceRequestToken row = new ServiceRequestToken();
        when(query.getResultList()).thenReturn(java.util.List.of(row));

        ServiceRequestTokenDaoImpl dao = new ServiceRequestTokenDaoImpl();
        ReflectionTestUtils.setField(dao, "entityManager", em);

        assertThat(dao.findByTokenIdForUpdate("tok-lock")).isSameAs(row);
        verify(query).setParameter(1, "tok-lock");
        verify(query).setLockMode(LockModeType.PESSIMISTIC_WRITE);
    }
}
