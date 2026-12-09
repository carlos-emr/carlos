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
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrViewletAttempt;

import java.util.List;

/**
 * DAO for {@link DhdrViewletAttempt} ({@code dhdr_viewlet_attempt}).
 *
 * @since 2026-12-08
 */
public interface DhdrViewletAttemptDao extends AbstractDao<DhdrViewletAttempt> {

    /**
     * Reads the attempts made to open the viewlet for one override, in the order they were made.
     *
     * @param overrideId Long the override
     * @return List&lt;DhdrViewletAttempt&gt; ordered by attempt number, empty when there are none
     */
    List<DhdrViewletAttempt> findByOverrideId(Long overrideId);

    /**
     * Reads the attempts for one override, as {@link #findByOverrideId(Long)} does, and locks them
     * until the caller's transaction ends, so that two reports changing the same attempt (a block
     * after the viewlet loaded, and its ending) are written one after the other, never over each other.
     *
     * @param overrideId Long the override
     * @return List&lt;DhdrViewletAttempt&gt; ordered by attempt number, empty when there are none
     * @since 2026-12-08
     */
    List<DhdrViewletAttempt> findByOverrideIdForUpdate(Long overrideId);

    /**
     * Reads the highest attempt number recorded for one override.
     *
     * @param overrideId Long the override
     * @return int the highest attempt number, or 0 when no attempt has been recorded
     */
    int findMaxAttemptNo(Long overrideId);
}
