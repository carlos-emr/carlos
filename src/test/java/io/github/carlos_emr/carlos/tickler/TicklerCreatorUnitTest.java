/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 */
package io.github.carlos_emr.carlos.tickler;

import io.github.carlos_emr.carlos.commn.dao.TicklerDao;
import io.github.carlos_emr.carlos.commn.model.CustomFilter;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.TicklerUpdate;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for null-safe completion date resolution in {@link TicklerCreator}.
 *
 * @since 2026-12-26
 */
@Tag("unit")
@Tag("tickler")
@DisplayName("TicklerCreator unit tests")
class TicklerCreatorUnitTest extends CarlosUnitTestBase {

    private TicklerManager ticklerManager;
    private LoggedInInfo loggedInInfo;
    private TicklerCreator creator;

    @BeforeEach
    void setUp() {
        ticklerManager = createAndRegisterMock(TicklerManager.class);
        loggedInInfo = mock(LoggedInInfo.class);
        creator = new TicklerCreator();
    }

    @Test
    @DisplayName("should ignore updates with null updateDate and still match valid completed updates")
    void shouldIgnoreNullUpdateDates_whenEvaluatingCompletedSince() {
        Date since = new Date(1_700_000_000_000L);
        TicklerUpdate nullDateUpdate = new TicklerUpdate();
        nullDateUpdate.setStatus(Tickler.STATUS.C);
        nullDateUpdate.setUpdateDate(null);

        TicklerUpdate validUpdate = new TicklerUpdate();
        validUpdate.setStatus(Tickler.STATUS.C);
        validUpdate.setUpdateDate(new Date(1_700_000_050_000L));

        Tickler tickler = new Tickler();
        tickler.setUpdateDate(new Date(1_600_000_000_000L));
        Set<TicklerUpdate> updates = new HashSet<>();
        updates.add(nullDateUpdate);
        updates.add(validUpdate);
        tickler.setUpdates(updates);

        when(ticklerManager.getTicklers(eq(loggedInInfo), any(CustomFilter.class), eq(0),
                eq(TicklerDao.MAX_LIST_RETURN_SIZE), eq(false), eq(true), eq(false), eq(false)))
                .thenReturn(List.of(tickler));

        assertThat(creator.completedSince(loggedInInfo, "101", "FAKE tickler", since)).isTrue();
    }

    @Test
    @DisplayName("should return false without throwing NPE when completedOn resolves to null")
    void shouldReturnFalseWithoutNpe_whenAllCompletionDatesAreNull() {
        Date since = new Date(1_700_000_000_000L);
        TicklerUpdate nullDateUpdate = new TicklerUpdate();
        nullDateUpdate.setStatus(Tickler.STATUS.C);
        nullDateUpdate.setUpdateDate(null);

        Tickler tickler = new Tickler();
        tickler.setUpdateDate(null);
        Set<TicklerUpdate> updates = new HashSet<>();
        updates.add(nullDateUpdate);
        tickler.setUpdates(updates);

        when(ticklerManager.getTicklers(eq(loggedInInfo), any(CustomFilter.class), eq(0),
                eq(TicklerDao.MAX_LIST_RETURN_SIZE), eq(false), eq(true), eq(false), eq(false)))
                .thenReturn(List.of(tickler));

        assertThat(creator.completedSince(loggedInInfo, "101", "FAKE tickler", since)).isFalse();
    }
}
