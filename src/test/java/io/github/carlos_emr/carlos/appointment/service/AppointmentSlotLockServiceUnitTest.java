/*
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 *
 * Cases come from PageMonitoring2ActionUnitTest.java.
 */
package io.github.carlos_emr.carlos.appointment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import io.github.carlos_emr.carlos.appointment.service.AppointmentSlotLockService.Viewer;
import io.github.carlos_emr.carlos.commn.dao.PageMonitorDao;
import io.github.carlos_emr.carlos.commn.model.PageMonitor;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Two users with the same time slot open in Add Appointment.
 *
 * @since 2026-12-29
 */
@DisplayName("Lock of a time slot in Add Appointment")
@Tag("unit")
@Tag("appointment")
class AppointmentSlotLockServiceUnitTest {

    private static final String SLOT = "999998|2026-10-19|10:00|10:15";

    /** The rows of PageMonitor. */
    private final List<PageMonitor> rows = new CopyOnWriteArrayList<>();
    private final PageMonitorDao monitors = mock(PageMonitorDao.class);
    private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
    private final TransactionStatus transactionStatus = mock(TransactionStatus.class);
    private final AppointmentSlotLockService locks = new AppointmentSlotLockService(monitors, transactionManager);
    private final LoggedInInfo booker = user("Booker");
    private final LoggedInInfo other = user("Other");

    @BeforeEach
    void setUp() {
        when(transactionManager.getTransaction(any())).thenReturn(transactionStatus);
        when(monitors.findByPageName("addappointment")).thenAnswer(call -> List.copyOf(rows));
        when(monitors.saveEntity(any())).thenAnswer(call -> {
            PageMonitor row = call.getArgument(0);
            if (!rows.contains(row)) {
                rows.add(row);
            }
            return row;
        });
    }

    @Test
    @DisplayName("should lock a slot for the first who opens it, and keep it locked as long as the page calls")
    void shouldLockSlot_forFirstWhoOpensIt() {
        assertThat(locks.refresh(booker, SLOT, 60)).isEmpty();
        assertThat(locks.refresh(booker, SLOT, 60)).containsExactly(new Viewer(true, true, "Booker, FAKE"));
        assertThat(rows).singleElement().satisfies(row -> assertThat(row.getTimeout()).isEqualTo(60));
    }

    @ParameterizedTest
    @ValueSource(strings = {SLOT, "999998|2026-10-19|10:10|10:30", "999998|2026-10-19|09:00|12:00"})
    @DisplayName("should show the second who has it, and lock nothing")
    void shouldShowHolder_whenSlotsOverlap(String slot) {
        locks.refresh(other, SLOT, 60);

        assertThat(locks.refresh(booker, slot, 60)).containsExactly(new Viewer(true, false, "Other, FAKE"));
        assertThat(rows).extracting(PageMonitor::isLocked).containsExactly(true, false);
    }

    @ParameterizedTest
    @ValueSource(strings = {"999998|2026-10-19|10:15|10:30", "999998|2026-10-20|10:00|10:15", "999997|2026-10-19|10:00|10:15"})
    @DisplayName("should lock a slot beside it, on another day or of another provider")
    void shouldLockSlot_whenNoneOverlaps(String slot) {
        locks.refresh(other, SLOT, 60);

        assertThat(locks.refresh(booker, slot, 60)).isEmpty();
        assertThat(rows).extracting(PageMonitor::isLocked).containsExactly(true, true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"999998|2026-10-19||", "999998||10:00|10:15", "999998|2026-10-19|soon|10:15"})
    @DisplayName("should show nobody and note nothing while the date or the time is missing")
    void shouldNoteNothing_whenSlotCannotBeRead(String slot) {
        locks.refresh(other, SLOT, 60);

        assertThat(locks.refresh(booker, slot, 60)).isEmpty();
        assertThat(rows).hasSize(1);
    }

    @Test
    @DisplayName("should lock the slot for one of two who open it at the same moment")
    void shouldLockSlotForOne_whenTwoOpenItTogether() throws Exception {
        CountDownLatch firstReads = new CountDownLatch(1);
        CountDownLatch goOn = new CountDownLatch(1);
        when(monitors.findByPageName("addappointment")).thenAnswer(call -> {
            List<PageMonitor> read = List.copyOf(rows);
            firstReads.countDown();
            assertThat(goOn.await(5, TimeUnit.SECONDS)).isTrue();
            return read;
        });

        try (var executor = Executors.newFixedThreadPool(2)) {
            Future<?> first = executor.submit(() -> locks.refresh(booker, SLOT, 60));
            assertThat(firstReads.await(5, TimeUnit.SECONDS)).isTrue();
            Future<?> second = executor.submit(() -> locks.refresh(other, SLOT, 60));
            try {
                second.get(300, TimeUnit.MILLISECONDS);
            } catch (TimeoutException waiting) {
                // The second waits until the first has written.
            }
            goOn.countDown();
            first.get(5, TimeUnit.SECONDS);
            second.get(5, TimeUnit.SECONDS);
        }

        assertThat(rows).hasSize(2).filteredOn(PageMonitor::isLocked).hasSize(1);
    }

    @Test
    @DisplayName("should close the other slots of the user, and free the slot when the page closes")
    void shouldForgetSlots_thatUserHasLeft() {
        locks.refresh(booker, SLOT, 60);
        verify(monitors).removePageNameKeepPageIdForProvider("addappointment", SLOT, "Booker");
        verify(monitors, never()).cancelPageIdForProvider(any(), any(), any());

        locks.release(booker, SLOT);
        verify(monitors).cancelPageIdForProvider("addappointment", SLOT, "Booker");
    }

    @Test
    @DisplayName("should commit each refresh inside the monitor lock before the next caller reads")
    void shouldCommitRefresh_beforeNextCallerReads() {
        locks.refresh(booker, SLOT, 60);
        locks.refresh(other, SLOT, 60);

        var order = inOrder(monitors, transactionManager);
        order.verify(transactionManager).getTransaction(any());
        order.verify(monitors).saveEntity(any());
        order.verify(transactionManager).commit(transactionStatus);
        order.verify(transactionManager).getTransaction(any());
        order.verify(monitors).findByPageName("addappointment");
        order.verify(transactionManager).commit(transactionStatus);
    }

    @Test
    @DisplayName("should roll back the refresh transaction when saving the lock fails")
    void shouldRollbackRefresh_whenSaveFails() {
        org.mockito.Mockito.doThrow(new IllegalStateException("FAKE failure")).when(monitors).saveEntity(any());

        assertThatThrownBy(() -> locks.refresh(booker, SLOT, 60))
                .isInstanceOf(IllegalStateException.class);

        verify(transactionManager).rollback(transactionStatus);
        verify(transactionManager, never()).commit(any());
    }

    private static LoggedInInfo user(String name) {
        Provider provider = new Provider();
        provider.setProviderNo(name);
        provider.setLastName(name);
        provider.setFirstName("FAKE");
        LoggedInInfo user = new LoggedInInfo();
        user.setLoggedInProvider(provider);
        user.setSession(new MockHttpSession());
        return user;
    }
}
