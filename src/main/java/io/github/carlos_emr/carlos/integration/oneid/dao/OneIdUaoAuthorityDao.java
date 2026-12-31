/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdUaoAuthority;

import java.util.List;
import java.util.Optional;

/**
 * Single-entity DAO for {@link OneIdUaoAuthority} ({@code oneid_uao_authority}).
 *
 * @since 2026-12-05
 */
public interface OneIdUaoAuthorityDao extends AbstractDao<OneIdUaoAuthority> {

    /**
     * Returns all active local UAO authority assignments for {@code providerNo}, default first.
     *
     * @param providerNo String CARLOS {@code provider_no}
     * @return List&lt;OneIdUaoAuthority&gt; active authority rows
     */
    List<OneIdUaoAuthority> findActiveByProviderNo(String providerNo);

    /**
     * Looks up a specific provider's UAO assignment using byte-exact {@code uao_upi_exact}.
     *
     * @param providerNo  String CARLOS {@code provider_no}
     * @param uaoUpiExact byte[] byte-exact UTF-8 UAO UPI
     * @return Optional&lt;OneIdUaoAuthority&gt; matching row if present
     */
    Optional<OneIdUaoAuthority> findByProviderNoAndUaoUpi(String providerNo, byte[] uaoUpiExact);

    /** Like {@link #findByProviderNoAndUaoUpi}, and nobody else can change the row until the transaction ends. */
    Optional<OneIdUaoAuthority> findForUpdate(String providerNo, byte[] uaoUpiExact);

    /**
     * Lists all local UAO authority records ordered by provider and friendly name.
     *
     * @return List&lt;OneIdUaoAuthority&gt; all authority rows
     */
    List<OneIdUaoAuthority> findAllOrdered();
}
