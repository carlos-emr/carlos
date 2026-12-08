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
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConsentOverride;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

/**
 * DAO for {@link DhdrConsentOverride} ({@code dhdr_consent_override}).
 *
 * @since 2026-12-08
 */
public interface DhdrConsentOverrideDao extends AbstractDao<DhdrConsentOverride> {

    /**
     * Reads one page of the consent report, newest first.
     *
     * @param from           Instant inclusive lower bound of the decision time, or null
     * @param to             Instant exclusive upper bound of the decision time, or null
     * @param demographicNos Collection&lt;Integer&gt; the patients to include; null applies no
     *                       patient filter, and an empty collection matches nothing
     * @param offset         int rows to skip (negative is treated as 0)
     * @param limit          int page size; a value below 1 returns an empty list
     * @return List&lt;DhdrConsentOverride&gt; ordered by decision time and then identifier, both descending
     */
    List<DhdrConsentOverride> findReport(
            Instant from, Instant to, Collection<Integer> demographicNos, int offset, int limit);

    /**
     * Counts the rows {@link #findReport} would page through for the same filters.
     *
     * @param from           Instant inclusive lower bound of the decision time, or null
     * @param to             Instant exclusive upper bound of the decision time, or null
     * @param demographicNos Collection&lt;Integer&gt; the patients to include; null applies no
     *                       patient filter, and an empty collection matches nothing
     * @return long the number of matching rows
     */
    long countReport(Instant from, Instant to, Collection<Integer> demographicNos);

    /**
     * Finds the decisions recorded against one blocked search, oldest first. Used so that a
     * repeated request does not record the same decision twice.
     *
     * @param searchTransactionId Long the identifier of the blocked search's log row
     * @return List&lt;DhdrConsentOverride&gt; the decisions, empty when there are none
     */
    List<DhdrConsentOverride> findBySearchTransactionId(Long searchTransactionId);
}
