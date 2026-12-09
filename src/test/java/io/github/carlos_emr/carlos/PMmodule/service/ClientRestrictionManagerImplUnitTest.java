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
package io.github.carlos_emr.carlos.PMmodule.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Collection;
import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramClientRestrictionDAO;
import io.github.carlos_emr.carlos.PMmodule.exception.ClientAlreadyRestrictedException;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramClientRestriction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Unit tests for {@link ClientRestrictionManagerImpl}, which had no test of its own (only its DAO did).
 *
 * <p>The DAO is a mock and all data is invented. The five list methods are driven through one table
 * ({@link Listing}) because they share one filter. That filter compares each restriction's end date with
 * <em>itself</em>, so a restriction that has already ended is still listed; the test named for it pins that
 * as it is (a known defect, tracked in #6982). Only {@code checkClientRestriction} compares the end date with the date it is given, and the
 * duplicate check of {@code saveClientRestriction} goes through it.</p>
 */
@DisplayName("ClientRestrictionManagerImpl")
@Tag("unit")
class ClientRestrictionManagerImplUnitTest {

    private static final long AS_OF = 1_000_000L;
    private static final Date AS_OF_DATE = new Date(AS_OF);

    private ProgramClientRestrictionDAO dao;
    private ClientRestrictionManagerImpl manager;

    /** The five list methods, each with the DAO call it should reach. */
    private enum Listing {
        ACTIVE_FOR_PROGRAM {
            void stub(ProgramClientRestrictionDAO dao, Collection<ProgramClientRestriction> rows) {
                when(dao.findForProgram(7)).thenReturn(rows);
            }

            List<ProgramClientRestriction> call(ClientRestrictionManagerImpl manager, Date asOf) {
                return manager.getActiveRestrictionsForProgram(7, asOf);
            }
        },
        DISABLED_FOR_PROGRAM {
            void stub(ProgramClientRestrictionDAO dao, Collection<ProgramClientRestriction> rows) {
                when(dao.findDisabledForProgram(7)).thenReturn(rows);
            }

            List<ProgramClientRestriction> call(ClientRestrictionManagerImpl manager, Date asOf) {
                return manager.getDisabledRestrictionsForProgram(7, asOf);
            }
        },
        ACTIVE_FOR_CLIENT {
            void stub(ProgramClientRestrictionDAO dao, Collection<ProgramClientRestriction> rows) {
                when(dao.findForClient(42)).thenReturn(rows);
            }

            List<ProgramClientRestriction> call(ClientRestrictionManagerImpl manager, Date asOf) {
                return manager.getActiveRestrictionsForClient(42, asOf);
            }
        },
        ACTIVE_FOR_CLIENT_IN_FACILITY {
            void stub(ProgramClientRestrictionDAO dao, Collection<ProgramClientRestriction> rows) {
                when(dao.findForClient(42, 3)).thenReturn(rows);
            }

            List<ProgramClientRestriction> call(ClientRestrictionManagerImpl manager, Date asOf) {
                return manager.getActiveRestrictionsForClient(42, 3, asOf);
            }
        },
        DISABLED_FOR_CLIENT {
            void stub(ProgramClientRestrictionDAO dao, Collection<ProgramClientRestriction> rows) {
                when(dao.findDisabledForClient(42)).thenReturn(rows);
            }

            List<ProgramClientRestriction> call(ClientRestrictionManagerImpl manager, Date asOf) {
                return manager.getDisabledRestrictionsForClient(42, asOf);
            }
        };

        abstract void stub(ProgramClientRestrictionDAO dao, Collection<ProgramClientRestriction> rows);

        abstract List<ProgramClientRestriction> call(ClientRestrictionManagerImpl manager, Date asOf);
    }

    @BeforeEach
    void setUp() {
        dao = mock(ProgramClientRestrictionDAO.class);
        manager = new ClientRestrictionManagerImpl();
        manager.setProgramClientRestrictionDAO(dao);
    }

    private static ProgramClientRestriction restriction(Integer id, long start, long end) {
        ProgramClientRestriction r = new ProgramClientRestriction();
        r.setId(id);
        r.setProgramId(7);
        r.setDemographicNo(42);
        r.setStartDate(new Date(start));
        r.setEndDate(new Date(end));
        r.setEnabled(true);
        return r;
    }

    /** A restriction that is in force right now, for the paths that use the current time. */
    private static ProgramClientRestriction inForceNow(Integer id) {
        long now = System.currentTimeMillis();
        return restriction(id, now - 3_600_000L, now + 3_600_000L);
    }

    // ---- the five list methods ----

    @Test
    @DisplayName("should hand back the dao object through its getter")
    void shouldReturnTheDao_throughTheGetter() {
        assertThat(manager.getProgramClientRestrictionDAO()).isSameAs(dao);
    }

    @ParameterizedTest
    @EnumSource(Listing.class)
    @DisplayName("should list a restriction that started on or before the date, the start included")
    void shouldListARestriction_whenItStartedOnOrBeforeTheDate(Listing listing) {
        ProgramClientRestriction before = restriction(1, AS_OF - 10, AS_OF + 10);
        ProgramClientRestriction onTheDay = restriction(2, AS_OF, AS_OF + 10);
        listing.stub(dao, List.of(before, onTheDay));

        assertThat(listing.call(manager, AS_OF_DATE)).containsExactly(before, onTheDay);
    }

    @ParameterizedTest
    @EnumSource(Listing.class)
    @DisplayName("should leave out a restriction that starts after the date")
    void shouldLeaveOutARestriction_whenItStartsAfterTheDate(Listing listing) {
        ProgramClientRestriction later = restriction(1, AS_OF + 1, AS_OF + 10);
        ProgramClientRestriction started = restriction(2, AS_OF - 1, AS_OF + 10);
        listing.stub(dao, List.of(later, started));

        assertThat(listing.call(manager, AS_OF_DATE)).containsExactly(started);
    }

    // Known defect, tracked in #6982: an ended restriction should not be listed; this test changes with that fix.
    @ParameterizedTest
    @EnumSource(Listing.class)
    @DisplayName("should still list a restriction that ended before the date, because its end date is compared with itself")
    void shouldListAnExpiredRestriction_asActive(Listing listing) {
        ProgramClientRestriction expired = restriction(1, AS_OF - 100, AS_OF - 50);
        listing.stub(dao, List.of(expired));

        assertThat(listing.call(manager, AS_OF_DATE)).containsExactly(expired);
    }

    @ParameterizedTest
    @EnumSource(Listing.class)
    @DisplayName("should return a new list in the dao order")
    void shouldReturnANewList_inTheDaoOrder(Listing listing) {
        ProgramClientRestriction first = restriction(1, AS_OF - 3, AS_OF + 10);
        ProgramClientRestriction second = restriction(2, AS_OF - 2, AS_OF + 10);
        ProgramClientRestriction third = restriction(3, AS_OF - 1, AS_OF + 10);
        List<ProgramClientRestriction> fromDao = List.of(third, first, second);
        listing.stub(dao, fromDao);

        List<ProgramClientRestriction> result = listing.call(manager, AS_OF_DATE);

        assertThat(result).containsExactly(third, first, second);
        assertThat(result).isNotSameAs(fromDao);
    }

    @ParameterizedTest
    @EnumSource(Listing.class)
    @DisplayName("should return an empty list when the dao answers null or nothing")
    void shouldReturnAnEmptyList_whenTheDaoAnswersNullOrNothing(Listing listing) {
        listing.stub(dao, null);
        assertThat(listing.call(manager, AS_OF_DATE)).isEmpty();

        listing.stub(dao, List.of());
        assertThat(listing.call(manager, AS_OF_DATE)).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(Listing.class)
    @DisplayName("should fail with a null pointer when a restriction has no start date or no end date")
    void shouldThrowNullPointer_whenADateIsMissing(Listing listing) {
        ProgramClientRestriction noStart = restriction(1, AS_OF - 1, AS_OF + 1);
        noStart.setStartDate(null);
        listing.stub(dao, List.of(noStart));
        assertThatThrownBy(() -> listing.call(manager, AS_OF_DATE)).isInstanceOf(NullPointerException.class);

        ProgramClientRestriction noEnd = restriction(2, AS_OF - 1, AS_OF + 1);
        noEnd.setEndDate(null);
        listing.stub(dao, List.of(noEnd));
        assertThatThrownBy(() -> listing.call(manager, AS_OF_DATE)).isInstanceOf(NullPointerException.class);
    }

    // ---- checkClientRestriction ----

    @Test
    @DisplayName("should ask the dao for the restrictions of the client in the program")
    void shouldAskTheDao_byProgramAndClient() {
        ProgramClientRestriction inside = restriction(1, AS_OF - 10, AS_OF + 10);
        when(dao.find(7, 42)).thenReturn(List.of(inside));

        assertThat(manager.checkClientRestriction(7, 42, AS_OF_DATE)).isSameAs(inside);
    }

    @Test
    @DisplayName("should treat both the start and the end of a restriction as inside it")
    void shouldTreatBothEndsAsInside_whenChecking() {
        ProgramClientRestriction restriction = restriction(1, AS_OF - 10, AS_OF + 10);
        when(dao.find(7, 42)).thenReturn(List.of(restriction));

        assertThat(manager.checkClientRestriction(7, 42, new Date(AS_OF - 10))).isSameAs(restriction);
        assertThat(manager.checkClientRestriction(7, 42, new Date(AS_OF + 10))).isSameAs(restriction);
    }

    @Test
    @DisplayName("should find nothing before the start or after the end")
    void shouldFindNothing_whenTheDateIsOutsideTheRestriction() {
        ProgramClientRestriction restriction = restriction(1, AS_OF - 10, AS_OF + 10);
        when(dao.find(7, 42)).thenReturn(List.of(restriction));

        assertThat(manager.checkClientRestriction(7, 42, new Date(AS_OF - 11))).isNull();
        assertThat(manager.checkClientRestriction(7, 42, new Date(AS_OF + 11))).isNull();
    }

    @Test
    @DisplayName("should return the first restriction that contains the date")
    void shouldReturnTheFirstMatch_whenSeveralContainTheDate() {
        ProgramClientRestriction expired = restriction(1, AS_OF - 100, AS_OF - 50);
        ProgramClientRestriction first = restriction(2, AS_OF - 10, AS_OF + 10);
        ProgramClientRestriction second = restriction(3, AS_OF - 20, AS_OF + 20);
        when(dao.find(7, 42)).thenReturn(List.of(expired, first, second));

        assertThat(manager.checkClientRestriction(7, 42, AS_OF_DATE)).isSameAs(first);
    }

    @Test
    @DisplayName("should find nothing when the dao answers null or nothing")
    void shouldFindNothing_whenTheDaoAnswersNullOrNothing() {
        when(dao.find(7, 42)).thenReturn(null);
        assertThat(manager.checkClientRestriction(7, 42, AS_OF_DATE)).isNull();

        when(dao.find(7, 42)).thenReturn(List.of());
        assertThat(manager.checkClientRestriction(7, 42, AS_OF_DATE)).isNull();
    }

    // ---- saveClientRestriction ----

    @Test
    @DisplayName("should save a new restriction when the client has none in force in the program")
    void shouldSaveANewRestriction_whenNoneIsInForce() throws Exception {
        ProgramClientRestriction fresh = restriction(null, AS_OF, AS_OF + 10);
        long now = System.currentTimeMillis();
        when(dao.find(7, 42)).thenReturn(List.of(restriction(5, now - 20_000L, now - 10_000L)));

        manager.saveClientRestriction(fresh);

        verify(dao).save(fresh);
    }

    @Test
    @DisplayName("should refuse a new restriction when the client already has one in force, and save nothing")
    void shouldRefuseANewRestriction_whenOneIsInForce() {
        ProgramClientRestriction fresh = restriction(null, AS_OF, AS_OF + 10);
        when(dao.find(7, 42)).thenReturn(List.of(inForceNow(5)));

        assertThatThrownBy(() -> manager.saveClientRestriction(fresh))
                .isInstanceOf(ClientAlreadyRestrictedException.class)
                .hasMessage("the client has already been service restricted in this program");

        verify(dao, never()).save(any());
    }

    @Test
    @DisplayName("should check for a restriction by the program and client of the new one")
    void shouldCheckByTheProgramAndClient_ofTheNewRestriction() throws Exception {
        ProgramClientRestriction fresh = restriction(null, AS_OF, AS_OF + 10);
        fresh.setProgramId(9);
        fresh.setDemographicNo(55);
        when(dao.find(9, 55)).thenReturn(List.of());

        manager.saveClientRestriction(fresh);

        verify(dao).find(9, 55);
        verify(dao).save(fresh);
    }

    @Test
    @DisplayName("should save a restriction that has an id without checking for another one in force")
    void shouldSaveWithoutChecking_whenTheRestrictionHasAnId() throws Exception {
        ProgramClientRestriction existing = restriction(8, AS_OF, AS_OF + 10);
        when(dao.find(7, 42)).thenReturn(List.of(inForceNow(5)));

        manager.saveClientRestriction(existing);

        verify(dao, never()).find(anyInt(), anyInt());
        verify(dao).save(existing);
    }

    // ---- terminateEarly ----

    @Test
    @DisplayName("should end a restriction now, record the provider and save it")
    void shouldEndTheRestrictionNow_whenItIsFound() {
        ProgramClientRestriction found = restriction(8, AS_OF - 10, AS_OF + 1_000_000_000L);
        when(dao.find(8)).thenReturn(found);
        Date before = new Date();

        manager.terminateEarly(8, "999998");

        Date after = new Date();
        assertThat(found.getEarlyTerminationProvider()).isEqualTo("999998");
        assertThat(found.getEndDate()).isBetween(before, after, true, true);
        verify(dao).save(found);
    }

    @Test
    @DisplayName("should do nothing when the restriction to end early is not found")
    void shouldDoNothing_whenTheRestrictionToEndIsNotFound() {
        when(dao.find(8)).thenReturn(null);

        manager.terminateEarly(8, "999998");

        verify(dao).find(8);
        verify(dao, never()).save(any());
    }

    // ---- disable and enable ----

    @Test
    @DisplayName("should disable a restriction and save it without a duplicate check")
    void shouldDisableTheRestriction_whenItIsFound() {
        ProgramClientRestriction found = restriction(8, AS_OF - 10, AS_OF + 10);
        when(dao.find(8)).thenReturn(found);

        manager.disableClientRestriction(8);

        assertThat(found.isEnabled()).isFalse();
        verify(dao).save(found);
        verify(dao, never()).find(anyInt(), anyInt());
    }

    @Test
    @DisplayName("should enable a restriction and save it without a duplicate check")
    void shouldEnableTheRestriction_whenItIsFound() {
        ProgramClientRestriction found = restriction(8, AS_OF - 10, AS_OF + 10);
        found.setEnabled(false);
        when(dao.find(8)).thenReturn(found);

        manager.enableClientRestriction(8);

        assertThat(found.isEnabled()).isTrue();
        verify(dao).save(found);
        verify(dao, never()).find(anyInt(), anyInt());
    }

    @Test
    @DisplayName("should fail with a null pointer and save nothing when the restriction to disable or enable is unknown")
    void shouldThrowNullPointer_whenTheRestrictionIsUnknown() {
        when(dao.find(8)).thenReturn(null);

        assertThatThrownBy(() -> manager.disableClientRestriction(8)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> manager.enableClientRestriction(8)).isInstanceOf(NullPointerException.class);

        verify(dao, never()).save(any());
    }

    @Test
    @DisplayName("should wrap the already-restricted failure in a runtime exception when the restriction has no id")
    void shouldWrapTheFailure_whenTheFoundRestrictionHasNoId() {
        ProgramClientRestriction noId = restriction(null, AS_OF - 10, AS_OF + 10);
        when(dao.find(8)).thenReturn(noId);
        when(dao.find(7, 42)).thenReturn(List.of(inForceNow(5)));

        assertThatThrownBy(() -> manager.disableClientRestriction(8))
                .isInstanceOf(RuntimeException.class)
                .hasCauseInstanceOf(ClientAlreadyRestrictedException.class);
        assertThatThrownBy(() -> manager.enableClientRestriction(8))
                .isInstanceOf(RuntimeException.class)
                .hasCauseInstanceOf(ClientAlreadyRestrictedException.class);

        verify(dao, never()).save(any());
    }
}
