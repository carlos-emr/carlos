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

import io.github.carlos_emr.carlos.integration.dhdr.dao.DhdrConsentOverrideDao;
import io.github.carlos_emr.carlos.integration.dhdr.dao.DhdrTransactionLogDao;
import io.github.carlos_emr.carlos.integration.dhdr.dao.DhdrViewletAttemptDao;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchOutcome;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConsentOverride;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrTransactionLog;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.Optional;

/**
 * Reads consent decisions and the blocked searches they answer (plan section 6.2).
 *
 * <p>Every read that names a decision by its number also names the signed-in user and the patient
 * the request was authorised for, and answers empty for a decision that belongs to anyone or
 * anything else, so the numbers, which are sequential, reveal nothing. The rows returned are
 * detached copies: a change is written by {@link DhdrConsentOverridePersister}, which reads the
 * row again and checks its version.</p>
 *
 * @since 2026-12-08
 */
@Service
@Lazy
public class DhdrConsentOverrideLoader {

    private final DhdrConsentOverrideDao overrideDao;
    private final DhdrTransactionLogDao transactionLogDao;
    private final DhdrViewletAttemptDao attemptDao;

    /**
     * @param overrideDao       DhdrConsentOverrideDao the decisions
     * @param transactionLogDao DhdrTransactionLogDao the searches
     * @param attemptDao        DhdrViewletAttemptDao the viewlet attempts
     */
    public DhdrConsentOverrideLoader(DhdrConsentOverrideDao overrideDao, DhdrTransactionLogDao transactionLogDao,
            DhdrViewletAttemptDao attemptDao) {
        this.overrideDao = Objects.requireNonNull(overrideDao, "overrideDao");
        this.transactionLogDao = Objects.requireNonNull(transactionLogDao, "transactionLogDao");
        this.attemptDao = Objects.requireNonNull(attemptDao, "attemptDao");
    }

    /**
     * @param overrideId    long the decision's number
     * @param providerNo    String the signed-in user
     * @param demographicNo int the patient the request was authorised for
     * @return Optional&lt;DhdrConsentOverride&gt; the decision, only when it is this user's and this patient's
     */
    @Transactional(readOnly = true)
    public Optional<DhdrConsentOverride> findOwned(long overrideId, String providerNo, int demographicNo) {
        if (overrideId <= 0 || providerNo == null) {
            return Optional.empty();
        }
        DhdrConsentOverride row = overrideDao.find(overrideId);
        if (row == null || !providerNo.equals(row.getProviderNo())
                || row.getDemographicNo() == null || row.getDemographicNo() != demographicNo) {
            return Optional.empty();
        }
        return Optional.of(row);
    }

    /**
     * One of the user's decisions, whatever patient it is for: the user's other consent session,
     * which may be for another patient, read again after a change to it.
     *
     * @param overrideId long the decision's number
     * @param providerNo String the signed-in user
     * @return Optional&lt;DhdrConsentOverride&gt; the decision, only when it is this user's
     */
    @Transactional(readOnly = true)
    public Optional<DhdrConsentOverride> findUsers(long overrideId, String providerNo) {
        if (overrideId <= 0 || providerNo == null) {
            return Optional.empty();
        }
        DhdrConsentOverride row = overrideDao.find(overrideId);
        return row != null && providerNo.equals(row.getProviderNo()) ? Optional.of(row) : Optional.empty();
    }

    /**
     * The search a decision may answer: a search by this user, for this patient, that recorded a
     * consent block.
     *
     * @param searchTransactionId long the search's log row
     * @param providerNo          String the signed-in user
     * @param demographicNo       int the patient the request was authorised for
     * @return Optional&lt;DhdrTransactionLog&gt; the search, or empty when it is not such a search
     */
    @Transactional(readOnly = true)
    public Optional<DhdrTransactionLog> findBlockedSearch(long searchTransactionId, String providerNo,
            int demographicNo) {
        if (searchTransactionId <= 0 || providerNo == null) {
            return Optional.empty();
        }
        DhdrTransactionLog row = transactionLogDao.find(searchTransactionId);
        if (row == null || !providerNo.equals(row.getProviderNo())
                || row.getDemographicNo() == null || row.getDemographicNo() != demographicNo
                || !DhdrSearchOutcome.CONSENT_BLOCKED.name().equals(row.getOutcome())
                || row.getSearchMode() == null) {
            return Optional.empty();
        }
        return Optional.of(row);
    }

    /**
     * @param searchTransactionId long the blocked search
     * @return Optional&lt;DhdrConsentOverride&gt; the decision already recorded for it
     */
    @Transactional(readOnly = true)
    public Optional<DhdrConsentOverride> findBySearch(long searchTransactionId) {
        return overrideDao.findBySearchTransactionId(searchTransactionId);
    }

    /**
     * @param providerNo String the signed-in user
     * @return Optional&lt;DhdrConsentOverride&gt; the user's open consent session, whatever grant it ran under
     */
    @Transactional(readOnly = true)
    public Optional<DhdrConsentOverride> findOpen(String providerNo) {
        return overrideDao.findOpenByProviderNo(providerNo);
    }

    /**
     * @param grantId    long the ONE ID grant
     * @param providerNo String the signed-in user
     * @param excludedId Long a decision to leave out, or {@code null} to consider every one
     * @return Optional&lt;DhdrConsentOverride&gt; the user's latest session whose patient was opened under the grant
     */
    @Transactional(readOnly = true)
    public Optional<DhdrConsentOverride> findLatestOpenedUnder(long grantId, String providerNo, Long excludedId) {
        return overrideDao.findLatestOpenedByGrantAndProvider(grantId, providerNo, excludedId);
    }

    /**
     * @param overrideId long the decision
     * @param attemptNo  int the attempt number
     * @return boolean whether that attempt is already recorded
     */
    @Transactional(readOnly = true)
    public boolean attemptRecorded(long overrideId, int attemptNo) {
        return attemptDao.findByOverrideId(overrideId).stream().anyMatch(row -> row.getAttemptNo() == attemptNo);
    }
}
