/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.concurrent.Callable;
import java.util.function.Function;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;

/**
 * Stands in for {@link CaseManagementManager#saveWithOwnedNoteLock} on a mocked manager.
 *
 * <p>The real method checks the lock for update, runs the save and points the lock at the
 * revision the save stored, all in one transaction. Controller tests that mock the manager still
 * need the save to run and still assert whether the lock was advanced, so this answers the way
 * the real method does while the lock is held. Tests of a lock that was lost stub the method to
 * throw instead.</p>
 *
 * @since 2026-12-08
 */
final class OwnedNoteLockSaves {

    private OwnedNoteLockSaves() {
    }

    /**
     * Makes {@code manager} run a fenced save and then advance the lock through {@code locks},
     * so a test can verify {@link CasemgmtNoteLockDao#pointAtRevision} on the mocked DAO.
     *
     * @param manager the mocked manager the controller calls
     * @param locks the mocked lock DAO the test verifies against
     */
    static void runWhileHeld(CaseManagementManager manager, CasemgmtNoteLockDao locks) {
        try {
            when(manager.saveWithOwnedNoteLock(any(), any(), any())).thenAnswer(call -> {
                CasemgmtNoteLock observed = call.getArgument(0);
                Callable<Object> save = call.getArgument(1);
                Function<Object, Long> savedNoteId = call.getArgument(2);
                Object saved = save.call();
                locks.pointAtRevision(observed.getId(), observed.getProviderNo(), observed.getSessionId(),
                        savedNoteId.apply(saved));
                return saved;
            });
        } catch (Exception impossible) {
            // Stubbing a mock runs nothing; the checked exception is only the method's signature.
            throw new IllegalStateException(impossible);
        }
    }
}
