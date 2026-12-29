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
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrSearchDefaultCommand;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

/**
 * Saves a user's own default DHDR search period, replacing any earlier one. Only the user's own
 * preference changes; the clinic's default is an administrator setting.
 *
 * @since 2026-12-08
 */
@Service
@Lazy
public class DhdrSearchDefaultPersister {

    private final UserPropertyDAO userPropertyDao;

    /**
     * @param userPropertyDao UserPropertyDAO writes the user's preference
     */
    public DhdrSearchDefaultPersister(UserPropertyDAO userPropertyDao) {
        this.userPropertyDao = Objects.requireNonNull(userPropertyDao, "userPropertyDao");
    }

    /**
     * @param command DhdrSearchDefaultCommand the user and the period
     */
    @Transactional
    public void save(DhdrSearchDefaultCommand command) {
        Objects.requireNonNull(command, "command");
        userPropertyDao.saveProp(command.providerNo(), DhdrSearchDefaultResolver.PROPERTY_NAME,
                command.value().storedValue());
    }
}
