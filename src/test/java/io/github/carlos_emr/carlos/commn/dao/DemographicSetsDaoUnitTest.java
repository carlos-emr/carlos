/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;


import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;


import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;

/** Report adapter and fallback contracts, independent of the database provider. */
@Tag("unit")
class DemographicSetsDaoUnitTest {
    @Test
    void legacyDaoWithoutPagingFailsExplicitlyInsteadOfReturningAnIncompleteSet() {
        var dao = mock(DemographicSetsDao.class, CALLS_REAL_METHODS);
        assertThatThrownBy(() -> dao.findBySetNamePage("FollowUp", 1, 10))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
