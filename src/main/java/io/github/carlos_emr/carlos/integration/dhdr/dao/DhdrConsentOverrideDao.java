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
package io.github.carlos_emr.carlos.integration.dhdr.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDao;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConsentOverride;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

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
     * Finds the decision recorded against one blocked search. A blocked search has at most one,
     * which a unique key enforces, so a repeated request finds the first decision instead of
     * recording a second.
     *
     * @param searchTransactionId Long the identifier of the blocked search's log row
     * @return Optional&lt;DhdrConsentOverride&gt; the decision, or empty when there is none
     */
    Optional<DhdrConsentOverride> findBySearchTransactionId(Long searchTransactionId);

    /**
     * Finds the consent session a user has open, whatever ONE ID grant it ran under. A user has
     * at most one, which a unique key enforces. A reconnect creates a new grant, so the open
     * session cannot be found from the grant in use.
     *
     * @param providerNo String the user
     * @return Optional&lt;DhdrConsentOverride&gt; the decision whose session is open, or empty
     */
    Optional<DhdrConsentOverride> findOpenByProviderNo(String providerNo);

    /**
     * Finds the user's most recently opened consent session that ran under one ONE ID grant,
     * leaving one decision out. Used when a patient context is refused on a topic that may still
     * hold an earlier patient: the earlier session on the same grant is the one whose close may
     * be outstanding. Sessions that never sent a patient context are not returned.
     *
     * <p>The user is part of the look-up although a grant belongs to one user. The decision row
     * outlives its grant and holds the grant's number without a foreign key, so the number alone
     * would name another user's session if a grant number were ever issued twice, and the close
     * would then be built from that session's patient.</p>
     *
     * @param grantId    Long the ONE ID grant
     * @param providerNo String the signed-in user
     * @param excludedId Long the decision to leave out (the one being opened), or null
     * @return Optional&lt;DhdrConsentOverride&gt; the latest such session, open or closed, or empty
     */
    Optional<DhdrConsentOverride> findLatestOpenedByGrantAndProvider(Long grantId, String providerNo, Long excludedId);
}
