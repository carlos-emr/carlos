/**
 * Copyright (c) 2027 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * Modifications by CARLOS Contributors, 2027: extracted from NoteLockLease.java and NoteLockService.java.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;

/**
 * Transactional wrapper around {@link NoteLockLease} acquisition and renewal operations.
 *
 * <p>Acquisitions take the shared per-patient stripe lock from {@link NoteLockLease#withStripe}
 * <em>outside</em> the {@link TransactionTemplate} boundary so the database transaction commits
 * before another thread contending for the same patient can read the lock table.</p>
 *
 * @since 2027-01-01
 */
@Service
public class NoteLockLeaseService {

    private final CasemgmtNoteLockDao casemgmtNoteLockDao;
    private final TransactionTemplate transactionTemplate;

    /**
     * Creates the note lock lease service.
     *
     * @param casemgmtNoteLockDao CasemgmtNoteLockDao persistence access for note lock rows
     * @param transactionManager PlatformTransactionManager transaction manager used inside stripe locks
     */
    public NoteLockLeaseService(CasemgmtNoteLockDao casemgmtNoteLockDao,
                                PlatformTransactionManager transactionManager) {
        this.casemgmtNoteLockDao = Objects.requireNonNull(casemgmtNoteLockDao, "casemgmtNoteLockDao");
        this.transactionTemplate = new TransactionTemplate(
                Objects.requireNonNull(transactionManager, "transactionManager"));
    }

    /**
     * Acquires or inspects a note lock according to {@link NoteLockLease} rules, committing the
     * database transaction before releasing the per-patient stripe lock.
     *
     * @param noteId Long note ID, or 0 for an unsaved new note
     * @param demographicNo Integer patient demographic ID
     * @param providerNo String authenticated provider number
     * @param ipAddress String client IP address
     * @param sessionId String HTTP session ID
     * @param now long current time in epoch milliseconds
     * @param timeoutMillis long lease length from {@link NoteLockLease#timeoutMillis()}
     * @return CasemgmtNoteLock resulting lock state
     */
    public CasemgmtNoteLock acquire(Long noteId, Integer demographicNo, String providerNo,
                                    String ipAddress, String sessionId, long now, long timeoutMillis) {
        return NoteLockLease.withStripe(demographicNo, () ->
                transactionTemplate.execute(status -> NoteLockLease.acquireWithoutStripe(
                        casemgmtNoteLockDao, noteId, demographicNo, providerNo, ipAddress,
                        sessionId, now, timeoutMillis)));
    }

    /**
     * Renews an owned note lock inside a transaction when a renewal write is due under
     * {@link NoteLockLease#RENEWAL_INTERVAL_MILLIS}.
     *
     * @param lock CasemgmtNoteLock persisted lock row owned by the caller's session
     * @param now long current time in epoch milliseconds
     * @return boolean {@code false} only when the lock row no longer belongs to its provider and session
     */
    public boolean renew(CasemgmtNoteLock lock, long now) {
        if (!NoteLockLease.isRenewalDue(lock, now)) {
            return true;
        }
        return Boolean.TRUE.equals(transactionTemplate.execute(status ->
                NoteLockLease.renew(casemgmtNoteLockDao, lock, now)));
    }
}
