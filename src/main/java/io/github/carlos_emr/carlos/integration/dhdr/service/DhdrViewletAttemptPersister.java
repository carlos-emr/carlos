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

import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrViewletAttemptCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dao.DhdrViewletAttemptDao;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes;
import io.github.carlos_emr.carlos.integration.dhdr.dto.PcoiViewletMessage;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrViewletAttempt;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;

/**
 * Records each attempt to load the PCOI viewlet, and the codes it returned (plan section 6.4,
 * VF05.01).
 *
 * <p>An attempt row holds the address the frame loaded (origin and path, never the launch query),
 * the user, the status and, for a load the page's own frame policy blocked, the blocked origin.
 * The table admits one row per attempt number of a decision, so a page that reports one attempt
 * twice is answered as if once.</p>
 *
 * @since 2026-12-08
 */
@Service
@Lazy
public class DhdrViewletAttemptPersister {

    /** The most characters of return codes kept: the length of the column. */
    static final int MAX_RETURN_CODES = 1024;

    private final DhdrViewletAttemptDao attemptDao;

    /**
     * @param attemptDao DhdrViewletAttemptDao the attempts
     */
    public DhdrViewletAttemptPersister(DhdrViewletAttemptDao attemptDao) {
        this.attemptDao = Objects.requireNonNull(attemptDao, "attemptDao");
    }

    /**
     * @param command    DhdrViewletAttemptCommand the attempt, already checked
     * @param providerNo String the signed-in user
     * @param now        Instant the current time
     * @throws RuntimeException the database's own exception when this attempt number is already recorded
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(DhdrViewletAttemptCommand command, String providerNo, Instant now) {
        Objects.requireNonNull(command, "command");
        Objects.requireNonNull(providerNo, "providerNo");
        Objects.requireNonNull(now, "now");
        DhdrViewletAttempt row = new DhdrViewletAttempt();
        row.setOverrideId(command.overrideId());
        row.setAttemptNo(command.attemptNo());
        row.setStartedAt(now);
        row.setViewletEndpoint(command.endpoint());
        row.setProviderNo(providerNo);
        row.setStatus(command.status().name());
        row.setBlockedOrigin(command.blockedOrigin());
        if (command.status() != DhdrConsentCodes.AttemptStatus.LOADED) {
            // A load that failed or was blocked is over as soon as it is reported.
            row.setCompletedAt(now);
        }
        row.setLastUpdateUser(providerNo);
        row.setLastUpdateDate(now);
        attemptDao.persist(row);
        attemptDao.flush();
    }

    /**
     * Records that a viewlet which had loaded then went to an origin the page's frame policy does
     * not allow. The page reports this with the number of the attempt that loaded, which is
     * already recorded, so the block is written on that attempt with the origin; an attempt that
     * did not load keeps what it recorded. The ending of the same viewlet can reach CARLOS first,
     * so an attempt already {@code COMPLETED} is marked too: the block is kept, with any codes the
     * ending recorded, whichever report was written first. The attempts are locked while this is
     * written, as they are by {@link #complete}.
     *
     * @param command    DhdrViewletAttemptCommand the block, already checked
     * @param providerNo String the signed-in user
     * @param now        Instant the current time
     * @return boolean whether a loaded attempt was found and marked
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean blockAfterLoad(DhdrViewletAttemptCommand command, String providerNo, Instant now) {
        Objects.requireNonNull(command, "command");
        Optional<DhdrViewletAttempt> loaded = attemptDao.findByOverrideIdForUpdate(command.overrideId()).stream()
                .filter(row -> row.getAttemptNo() == command.attemptNo())
                .filter(row -> DhdrConsentCodes.AttemptStatus.LOADED.name().equals(row.getStatus())
                        || DhdrConsentCodes.AttemptStatus.COMPLETED.name().equals(row.getStatus()))
                .findFirst();
        if (loaded.isEmpty()) {
            return false;
        }
        DhdrViewletAttempt row = loaded.get();
        row.setStatus(DhdrConsentCodes.AttemptStatus.BLOCKED.name());
        row.setBlockedOrigin(command.blockedOrigin());
        row.setCompletedAt(now);
        row.setLastUpdateUser(providerNo);
        row.setLastUpdateDate(now);
        attemptDao.flush();
        return true;
    }

    /**
     * Records on the decision's latest attempt how the viewlet ended and the codes it returned. A
     * loaded attempt becomes {@code COMPLETED}; a failed or blocked one keeps its status.
     *
     * @param overrideId long the decision
     * @param message    PcoiViewletMessage the codes the viewlet returned
     * @param providerNo String the signed-in user
     * @param now        Instant the current time
     * @return boolean whether an attempt was found
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean complete(long overrideId, PcoiViewletMessage message, String providerNo, Instant now) {
        Objects.requireNonNull(message, "message");
        Optional<DhdrViewletAttempt> latest = attemptDao.findByOverrideIdForUpdate(overrideId).stream()
                .max(Comparator.comparingInt(DhdrViewletAttempt::getAttemptNo));
        if (latest.isEmpty()) {
            return false;
        }
        DhdrViewletAttempt row = latest.get();
        if (DhdrConsentCodes.AttemptStatus.LOADED.name().equals(row.getStatus())) {
            row.setStatus(DhdrConsentCodes.AttemptStatus.COMPLETED.name());
            row.setCompletedAt(now);
        }
        String codes = message.recorded();
        if (!codes.isEmpty()) {
            row.setReturnCodes(codes.length() > MAX_RETURN_CODES ? codes.substring(0, MAX_RETURN_CODES) : codes);
        }
        row.setLastUpdateUser(providerNo);
        row.setLastUpdateDate(now);
        attemptDao.flush();
        return true;
    }
}
