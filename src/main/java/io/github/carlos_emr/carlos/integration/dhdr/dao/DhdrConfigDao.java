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
package io.github.carlos_emr.carlos.integration.dhdr.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDao;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConfig;

import java.util.Optional;

/**
 * DAO for the single {@link DhdrConfig} row ({@code dhdr_config}).
 *
 * @since 2026-12-08
 */
public interface DhdrConfigDao extends AbstractDao<DhdrConfig> {

    /**
     * Reads the one settings row.
     *
     * @return Optional&lt;DhdrConfig&gt; the row, or empty when the migration has not seeded it
     */
    Optional<DhdrConfig> findSingleton();
}
