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

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdSecurityEpoch;
import jakarta.persistence.LockModeType;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * JPA implementation of {@link OneIdSecurityEpochDao}.
 *
 * @since 2026-12-05
 */
@Repository
@Lazy
public class OneIdSecurityEpochDaoImpl extends AbstractDaoImpl<OneIdSecurityEpoch>
        implements OneIdSecurityEpochDao {

    public OneIdSecurityEpochDaoImpl() {
        super(OneIdSecurityEpoch.class);
    }

    @Override
    public Optional<OneIdSecurityEpoch> findBySecurityNo(Integer securityNo) {
        if (securityNo == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(entityManager.find(OneIdSecurityEpoch.class, securityNo));
    }

    @Override
    public Optional<OneIdSecurityEpoch> findBySecurityNoForUpdate(Integer securityNo) {
        if (securityNo == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(
                entityManager.find(OneIdSecurityEpoch.class, securityNo, LockModeType.PESSIMISTIC_WRITE));
    }
}
