/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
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
 * Magenta Health
 * Toronto, Ontario, Canada
 */
package io.github.carlos_emr.carlos.PMmodule.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;

/**
 * Service layer for managing program provider associations in the OpenO EMR Program Management module.
 *
 * <p>This service provides transactional business logic for program provider operations, acting as an
 * intermediary between the web layer and the data access layer. Program providers represent healthcare
 * providers who are associated with specific programs within the healthcare facility, enabling program-based
 * access control and workflow management.</p>
 *
 * <p>The service ensures proper transaction management for program provider operations and delegates
 * data access to the {@link ProgramProviderDAO}.</p>
 *
 * @see ProgramProviderDAO
 * @see io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider
 * @since 2026-01-24
 */
@Service
public class ProgramProviderService {
    @Autowired
    private ProgramProviderDAO programProviderDao;

    /**
     * Deletes a program provider association by its unique identifier.
     *
     * <p>This method removes a provider's association with a specific program. The operation is
     * executed within a write transaction to ensure data consistency. This is typically used when
     * a healthcare provider is being removed from a program or when cleaning up program assignments.</p>
     *
     * @param id Long the unique identifier of the program provider association to delete
     * @throws org.springframework.dao.DataAccessException if the database operation fails
     */
    @Transactional(readOnly = false)
    public void deleteProgramProvider(Long id) {
        programProviderDao.deleteProgramProvider(id);
    }
}
