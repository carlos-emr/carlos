/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;

import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * An implementation of {@link TicklerDao} that takes no row locks must say so: a caller that believed
 * it held one could overwrite another user's edit.
 *
 * @since 2026-12-23
 */
@Tag("unit")
@Tag("dao")
@Tag("tickler")
@DisplayName("TicklerDao without row locks")
class TicklerDaoLockDefaultsUnitTest extends CarlosUnitTestBase {

    private final TicklerDao withoutLocks = mock(TicklerDao.class, CALLS_REAL_METHODS);

    @Test
    @DisplayName("refuses to lock a patient's ticklers")
    void shouldRefusePatientLock_whenNotImplemented() {
        assertThatThrownBy(() -> withoutLocks.lockPatientForUpdate(1))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("refuses to read a tickler for update")
    void shouldRefuseFindForUpdate_whenNotImplemented() {
        assertThatThrownBy(() -> withoutLocks.findForUpdate(1)).isInstanceOf(UnsupportedOperationException.class);
    }
}
