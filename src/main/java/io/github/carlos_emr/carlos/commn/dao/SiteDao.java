/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.List;
import java.util.Set;

import io.github.carlos_emr.carlos.commn.model.Site;

public interface SiteDao extends AbstractDao<Site> {
    void save(Site s);

    List<Site> getAllSites();

    List<Site> getAllActiveSites();

    List<Site> getActiveSitesByProviderNo(String provider_no);

    /** Active site IDs for scope checks that do not need the full provider rosters. */
    Set<Integer> findActiveSiteIdsByProviderNo(String providerNo);

    /**
     * Provider numbers sharing any nonzero-status site with this provider, including
     * the provider itself. No provider status or role filter is applied.
     */
    Set<String> findProviderNosSharingActiveSite(String providerNo);

    Site getById(Integer id);

    /**
     * The site as it is stored now, locked until the caller's transaction ends.
     *
     * @return {@code null} if there is no such site
     */
    Site findForUpdate(int siteId);

    Site getByLocation(String location);

    List<String> getGroupBySiteLocation(String location);

    List<String> getProviderNoBySiteLocation(String location);

    List<String> getProviderNoBySiteManagerProviderNo(String providerNo);

    List<String> getGroupBySiteManagerProviderNo(String providerNo);

    Long site_searchmygroupcount(String myGroupNo, String siteName);

    String getSiteNameByAppointmentNo(String appointmentNo);

    List<String> getGroupsBySiteProviderNo(String groupNo);

    List<String> getGroupsForAllSites();

    Site findByName(String name);
}
