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

import java.util.List;

import io.github.carlos_emr.carlos.commn.model.ProviderData;

public interface ProviderDataDao extends AbstractDao<ProviderData> {
    enum ReportScope { ALL, SITE, TEAM }

    record ReportChoice(String providerNo, String lastName, String firstName) { }

    List<ReportChoice> findReportChoices(String providerNo, ReportScope scope);
    ProviderData findByOhipNumber(String ohipNumber);

    ProviderData findByProviderNo(String providerNo);

    List<ProviderData> findByProviderNo(String providerNo, String status, int limit, int offset);

    /**
     * Finds providers matching a provider-number prefix with deterministic SQL ordering before pagination.
     *
     * @param providerNo String provider-number prefix
     * @param status String provider status filter ({@code "1"} or {@code "0"}), or {@code null} for all statuses
     * @param limit int maximum rows to return
     * @param offset int zero-based row offset
     * @param orderBy String sort key: {@code "last_name"}, {@code "first_name"}, or {@code "provider_no"};
     *        {@code null} or unsupported values default to {@code provider_no} order
     * @return List&lt;ProviderData&gt; matching providers ordered in SQL prior to pagination
     */
    List<ProviderData> findByProviderNo(String providerNo, String status, int limit, int offset, String orderBy);

    List<ProviderData> findByProviderName(String searchStr, String status, int limit, int offset);

    /**
     * Finds providers matching a name search string with deterministic SQL ordering before pagination.
     *
     * @param searchStr String comma-delimited {@code lastName, firstName} or last-name prefix
     * @param status String provider status filter ({@code "1"} or {@code "0"}), or {@code null} for all statuses
     * @param limit int maximum rows to return
     * @param offset int zero-based row offset
     * @param orderBy String sort key: {@code "last_name"}, {@code "first_name"}, or {@code "provider_no"};
     *        {@code null} or unsupported values default to {@code last_name, first_name, provider_no} order
     * @return List&lt;ProviderData&gt; matching providers ordered in SQL prior to pagination
     */
    List<ProviderData> findByProviderName(String searchStr, String status, int limit, int offset, String orderBy);

    List<ProviderData> findAllOrderByLastName();

    List<ProviderData> findByProviderSite(String providerNo);

    List<Object[]> findProviderSecUserRoles(String lastName, String firstName);

    List<ProviderData> findByProviderTeam(String providerNo);

    List<ProviderData> findAllBilling(String active);

    List<ProviderData> findByTypeAndOhip(String providerType, String insuranceNo);

    List<ProviderData> findByType(String providerType);

    List<ProviderData> findByName(String firstName, String lastName, boolean onlyActive);

    List<ProviderData> findAll();

    List<ProviderData> findAll(boolean inactive);

    Integer getLastId();
}
