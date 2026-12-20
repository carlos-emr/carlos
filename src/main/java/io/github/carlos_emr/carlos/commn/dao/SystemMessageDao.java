/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * <p>
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.commn.dao;

import java.util.Collection;
import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.commn.model.SystemMessage;

public interface SystemMessageDao extends AbstractDao<SystemMessage> {
    List<SystemMessage> findAll();

    /**
     * Returns active (non-expired) clinic messages visible for the given site IDs.
     * When {@code siteIds} is null or empty, returns only clinic-wide messages ({@code siteId IS NULL}).
     *
     * @param now     Date current timestamp for expiry comparison
     * @param siteIds Collection of site IDs visible to the user, or null/empty for clinic-wide only
     * @return List of active SystemMessage ordered by creationDate descending
     */
    List<SystemMessage> findActiveForSites(Date now, Collection<Integer> siteIds);

    /**
     * Returns all clinic messages scoped to the given site IDs (for site-restricted administration).
     *
     * @param siteIds Collection of allowed site IDs (empty collection returns empty list)
     * @return List of SystemMessage ordered by expiryDate descending
     */
    List<SystemMessage> findBySiteIds(Collection<Integer> siteIds);
}
