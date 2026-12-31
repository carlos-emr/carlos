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
package io.github.carlos_emr.carlos.login;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Calendar;
import java.util.GregorianCalendar;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression coverage for the failed-login lockout counter.
 *
 * <p>These tests pin brute-force protection behaviour, so they assert the exact number of
 * failures a username or IP gets before {@code status} flips to blocked (0).
 */
@Tag("unit")
@Tag("login")
@Tag("security")
@DisplayName("LoginInfoBean")
class LoginInfoBeanUnitTest {

    private static final int MAX_FAILED_TIMES = 3;
    private static final int MAX_DURATION_MINUTES = 10;

    private static final int STATUS_NORMAL = 1;
    private static final int STATUS_BLOCKED = 0;

    private static GregorianCalendar at(int minutesFromWindowStart) {
        GregorianCalendar time = new GregorianCalendar(2026, Calendar.MAY, 31, 9, 0, 0);
        time.add(Calendar.MINUTE, minutesFromWindowStart);
        return time;
    }

    /** A bean in the state {@code LoginCheckLogin} leaves after a first failed attempt. */
    private static LoginInfoBean afterFirstFailure() {
        return new LoginInfoBean(at(0), MAX_FAILED_TIMES, MAX_DURATION_MINUTES);
    }

    @Nested
    @DisplayName("initialLoginInfoBean")
    class InitialLoginInfoBean {

        @Test
        @DisplayName("should reset start time, attempt count, and lockout status when initialized")
        void shouldResetStartTimeAndAttemptCountAndStatus_whenInitialized() {
            LoginInfoBean bean = new LoginInfoBean();
            GregorianCalendar startTime = at(0);

            bean.setTimes(4);
            bean.setStatus(STATUS_BLOCKED);

            bean.initialLoginInfoBean(startTime);

            assertThat(bean.getStarttime()).isEqualTo(startTime);
            assertThat(bean.getTimes()).isZero();
            assertThat(bean.getStatus()).isEqualTo(STATUS_NORMAL);
        }
    }

    @Nested
    @DisplayName("updateLoginInfoBean")
    class UpdateLoginInfoBean {

        @Test
        @DisplayName("should block after the configured number of failures within one window")
        void shouldBlock_whenMaxFailedTimesReachedWithinWindow() {
            LoginInfoBean bean = afterFirstFailure();

            bean.updateLoginInfoBean(at(1), 1);
            assertThat(bean.getStatus()).isEqualTo(STATUS_NORMAL);

            bean.updateLoginInfoBean(at(2), 1);

            assertThat(bean.getTimes()).isEqualTo(MAX_FAILED_TIMES);
            assertThat(bean.getStatus()).isEqualTo(STATUS_BLOCKED);
        }

        @Test
        @DisplayName("should count the timeout-triggering failure as the first attempt of the new window")
        void shouldCountTriggeringFailure_whenWindowExpired() {
            LoginInfoBean bean = afterFirstFailure();
            GregorianCalendar afterExpiry = at(MAX_DURATION_MINUTES + 1);

            bean.updateLoginInfoBean(afterExpiry, 1);

            assertThat(bean.getStarttime()).isEqualTo(afterExpiry);
            assertThat(bean.getTimes()).isOne();
            assertThat(bean.getStatus()).isEqualTo(STATUS_NORMAL);
        }

        @Test
        @DisplayName("should still block after the configured number of failures in a window that replaced an expired one")
        void shouldBlock_whenMaxFailedTimesReachedInReplacementWindow() {
            LoginInfoBean bean = afterFirstFailure();

            // Expires the first window; this failure opens the replacement window.
            bean.updateLoginInfoBean(at(MAX_DURATION_MINUTES + 1), 1);
            bean.updateLoginInfoBean(at(MAX_DURATION_MINUTES + 2), 1);
            assertThat(bean.getStatus()).isEqualTo(STATUS_NORMAL);

            bean.updateLoginInfoBean(at(MAX_DURATION_MINUTES + 3), 1);

            assertThat(bean.getTimes()).isEqualTo(MAX_FAILED_TIMES);
            assertThat(bean.getStatus()).isEqualTo(STATUS_BLOCKED);
        }

        @Test
        @DisplayName("should release an existing lockout when the window has expired")
        void shouldReleaseLockout_whenWindowExpired() {
            LoginInfoBean bean = afterFirstFailure();
            bean.updateLoginInfoBean(at(1), 1);
            bean.updateLoginInfoBean(at(2), 1);
            assertThat(bean.getStatus()).isEqualTo(STATUS_BLOCKED);

            bean.updateLoginInfoBean(at(MAX_DURATION_MINUTES + 3), 1);

            assertThat(bean.getTimes()).isOne();
            assertThat(bean.getStatus()).isEqualTo(STATUS_NORMAL);
        }

        @Test
        @DisplayName("should block immediately after first failure when login_max_failed_times is 1")
        void shouldBlockImmediately_whenMaxFailedTimesIsOne() {
            LoginInfoBean bean = new LoginInfoBean(at(0), 1, MAX_DURATION_MINUTES);

            assertThat(bean.getTimes()).isOne();
            assertThat(bean.getStatus()).isEqualTo(STATUS_BLOCKED);
            assertThat(bean.isBlocked()).isTrue();

            // After window expires, the first failure in the replacement window must also block immediately.
            bean.updateLoginInfoBean(at(MAX_DURATION_MINUTES + 1), 1);
            assertThat(bean.getTimes()).isOne();
            assertThat(bean.getStatus()).isEqualTo(STATUS_BLOCKED);
        }

        @Test
        @DisplayName("should enforce pending attempt budget and transition cleanly on commit or release")
        void shouldEnforcePendingBudget_whenReservingAndSettlingAttempts() {
            LoginInfoBean bean = LoginInfoBean.forPendingReservation(at(0), 2, MAX_DURATION_MINUTES);
            assertThat(bean.getTimes()).isZero();
            assertThat(bean.getPending()).isOne();
            assertThat(bean.isBlocked()).isFalse();

            // Second reservation fills budget (0 + 2 > maxtimes=1) so a third is rejected.
            assertThat(bean.tryReservePending(at(0), 2, MAX_DURATION_MINUTES)).isTrue();
            assertThat(bean.isBlocked()).isTrue();
            assertThat(bean.tryReservePending(at(0), 2, MAX_DURATION_MINUTES)).isFalse();

            // Releasing one slot frees capacity; committing one records a failure without blocking yet.
            bean.releasePending();
            assertThat(bean.isBlocked()).isFalse();
            bean.commitPendingFailure(at(1));
            assertThat(bean.getTimes()).isOne();
            assertThat(bean.getPending()).isZero();
            assertThat(bean.getStatus()).isEqualTo(STATUS_NORMAL);

            // Second failure trips lockout.
            assertThat(bean.tryReservePending(at(2), 2, MAX_DURATION_MINUTES)).isTrue();
            bean.commitPendingFailure(at(2));
            assertThat(bean.getTimes()).isEqualTo(2);
            assertThat(bean.getStatus()).isEqualTo(STATUS_BLOCKED);

            // A pending attempt that finishes after the prior window expires starts a fresh window.
            LoginInfoBean rollover = LoginInfoBean.forPendingReservation(at(0), 1, MAX_DURATION_MINUTES);
            GregorianCalendar afterWindow = at(MAX_DURATION_MINUTES + 5);
            rollover.commitPendingFailure(afterWindow);
            assertThat(rollover.getStarttime()).isEqualTo(afterWindow);
            assertThat(rollover.getTimes()).isOne();
            assertThat(rollover.getStatus()).isEqualTo(STATUS_BLOCKED);
            assertThat(rollover.getTimeOutStatus(at(MAX_DURATION_MINUTES + 6))).isFalse();
        }

        @Test
        @DisplayName("should tell an entry full of in-flight attempts from one locked by failures")
        void shouldReportHeldOnlyByPendingAttempts_untilAFailureLocksTheEntry() {
            LoginInfoBean bean = LoginInfoBean.forPendingReservation(at(0), 2, MAX_DURATION_MINUTES);
            assertThat(bean.isHeldOnlyByPendingAttempts()).isTrue();
            assertThat(bean.tryReservePending(at(0), 2, MAX_DURATION_MINUTES)).isTrue();
            // Full, but only because two attempts are in flight: a caller may wait for them.
            assertThat(bean.isBlocked()).isTrue();
            assertThat(bean.isHeldOnlyByPendingAttempts()).isTrue();

            bean.commitPendingFailure(at(1));
            assertThat(bean.isHeldOnlyByPendingAttempts()).isTrue();
            bean.commitPendingFailure(at(1));
            // Two committed failures locked it: no waiting turns this into an admission.
            assertThat(bean.getStatus()).isEqualTo(STATUS_BLOCKED);
            assertThat(bean.isHeldOnlyByPendingAttempts()).isFalse();

            LoginInfoBean idle = new LoginInfoBean(at(0), 3, MAX_DURATION_MINUTES);
            assertThat(idle.isHeldOnlyByPendingAttempts()).isFalse();
        }

        @Test
        @DisplayName("should not let a caller wait on an entry whose committed failures already fill it")
        void shouldNotReportHeldOnlyByPendingAttempts_whenCommittedFailuresExceedTheLimit() {
            LoginInfoBean bean = LoginInfoBean.forPendingReservation(at(0), 2, MAX_DURATION_MINUTES);
            // The legacy public setters can leave the status normal while the failures exceed the limit.
            bean.setTimes(2);

            assertThat(bean.getStatus()).isEqualTo(STATUS_NORMAL);
            assertThat(bean.isBlocked()).isTrue();
            assertThat(bean.isHeldOnlyByPendingAttempts()).isFalse();
        }
    }
}
