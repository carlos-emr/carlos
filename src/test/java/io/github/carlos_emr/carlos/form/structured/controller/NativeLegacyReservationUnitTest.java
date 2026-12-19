/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.structured.controller;

import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("form")
class NativeLegacyReservationUnitTest {
    @Test
    void reservationSurvivesOpeningEvictionsAndCanBeRetriedAfterRollback() {
        var account = new Security();
        account.setSecurityNo(78);
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInSecurity()).thenReturn(account);
        when(actor.getLoggedInProviderNo()).thenReturn("125");
        var editors = NativeEditors.forSession(new MockHttpSession());
        String view = "formBCAR2020pg1";
        editors.legacy(actor, view, 11, 3, false);
        assertThatThrownBy(() -> editors.saveLegacy(actor, view, 11, 3, true, () -> {
            for (int source = 4; source < 100; source++) editors.legacy(actor, view, 11, source, false);
            throw new IllegalStateException("rollback");
        })).hasMessage("rollback");
        assertThat(editors.saveLegacy(actor, view, 11, 3, true, () -> 100)).isEqualTo(100);
        assertThatThrownBy(() -> editors.saveLegacy(actor, view, 11, 3, true, () -> 101))
                .isInstanceOf(RehabSubmission.Stale.class);
    }

    @Test
    void failedWriteCanRetryButAnInFlightOrCommittedOpeningCannotBeUsedAgain() throws Exception {
        var account = new Security();
        account.setSecurityNo(78);
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInSecurity()).thenReturn(account);
        when(actor.getLoggedInProviderNo()).thenReturn("125");
        var editors = NativeEditors.forSession(new MockHttpSession());
        String view = "formBCAR2020pg1";
        editors.legacy(actor, view, 11, 3, false);
        assertThatThrownBy(() -> editors.saveLegacy(actor, view, 11, 3, true, () -> {
            throw new IllegalStateException("rollback");
        })).isInstanceOf(IllegalStateException.class).hasMessage("rollback");
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var attempt = executor.submit(() -> editors.saveLegacy(actor, view, 11, 3, true, () -> {
                started.countDown();
                try {
                    assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(ex);
                }
                return 4;
            }));
            try {
                assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(() -> editors.saveLegacy(actor, view, 11, 3, true, () -> 5))
                        .isInstanceOf(RehabSubmission.Stale.class);
            } finally {
                release.countDown();
            }
            assertThat(attempt.get(10, TimeUnit.SECONDS)).isEqualTo(4);
        }
        assertThatThrownBy(() -> editors.saveLegacy(actor, view, 11, 3, true, () -> 5))
                .isInstanceOf(RehabSubmission.Stale.class);
    }
}
