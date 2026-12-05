/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdSecurityEpoch;

import java.util.Optional;

/**
 * Single-entity DAO for {@link OneIdSecurityEpoch} ({@code oneid_security_epoch}).
 *
 * @since 2026-12-05
 */
public interface OneIdSecurityEpochDao extends AbstractDao<OneIdSecurityEpoch> {

    /**
     * Looks up the epoch row for {@code securityNo}.
     *
     * @param securityNo Integer CARLOS {@code security.security_no}
     * @return Optional&lt;OneIdSecurityEpoch&gt; matching row if present
     */
    Optional<OneIdSecurityEpoch> findBySecurityNo(Integer securityNo);

    /**
     * Locks and returns the epoch row for {@code securityNo} using pessimistic write lock.
     *
     * @param securityNo Integer CARLOS {@code security.security_no}
     * @return Optional&lt;OneIdSecurityEpoch&gt; locked row if present
     */
    Optional<OneIdSecurityEpoch> findBySecurityNoForUpdate(Integer securityNo);
}
