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
import io.github.carlos_emr.carlos.form.FrmRecord;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.sql.SQLException;
import java.util.Optional;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("form")
class NativeLegacyReservationUnitTest {
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void failedLegacyWritesKeepTheOpeningUntilOnePositiveIdIsReturned(boolean installed) throws Exception {
        var account = new Security();
        account.setSecurityNo(78);
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInSecurity()).thenReturn(account);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        var request = new MockHttpServletRequest("POST", "/form/formname");
        request.setParameter("demographic_no", "11");
        request.setParameter("formId", "3");
        request.setParameter("form_class", "LabReq07");
        request.setParameter("submit", "save");
        String view = "formlabreq07";
        var editors = NativeEditors.forSession(request.getSession());
        editors.openLegacy(actor, view, 11, 3);
        var form = mock(FrmRecord.class);
        var fields = new Properties();
        when(form.saveFormRecord(actor, fields)).thenThrow(new SQLException("rollback")).thenReturn(0, -1, 42);
        var definition = mock(NativeFormRegistry.Definition.class);
        var adapter = mock(NativeFormAdapter.class);
        when(definition.adapter()).thenReturn(adapter);
        when(definition.view()).thenReturn(view);
        when(adapter.canFinishLegacyWindow()).thenReturn(true);
        try (var registry = mockStatic(NativeFormRegistry.class)) {
            registry.when(() -> NativeFormRegistry.previousView(form)).thenReturn(view);
            registry.when(() -> NativeFormRegistry.resolve(view, 11, 3))
                    .thenReturn(installed ? Optional.of(definition) : Optional.empty());
            for (int failure = 0; failure < 3; failure++) {
                var writer = NativeFormController.checkLegacy(request, actor, form);
                assertThatThrownBy(() -> writer.save(fields)).isInstanceOf(SQLException.class);
                editors.requireOpening(actor, view, 11, 3);
            }
            registry.when(() -> NativeFormRegistry.resolve(view, 11, 3)).thenReturn(Optional.of(definition));
            var first = NativeFormController.checkLegacy(request, actor, form);
            var concurrent = NativeFormController.checkLegacy(request, actor, form);
            assertThat(first.save(fields)).isEqualTo(42);
            assertThatThrownBy(() -> concurrent.save(fields)).isInstanceOf(RehabSubmission.Stale.class);
            assertThatThrownBy(() -> NativeFormController.checkLegacy(request, actor, form))
                    .isInstanceOf(RehabSubmission.Stale.class);
            verify(form, times(4)).saveFormRecord(actor, fields);
        }
    }

    @Test
    void reservationSurvivesOpeningEvictionsAndCanBeRetriedAfterRollback() {
        var account = new Security();
        account.setSecurityNo(78);
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInSecurity()).thenReturn(account);
        when(actor.getLoggedInProviderNo()).thenReturn("125");
        var editors = NativeEditors.forSession(new MockHttpSession());
        String view = "formBCAR2020pg1";
        editors.openLegacy(actor, view, 11, 3);
        assertThatThrownBy(() -> editors.saveLegacy(actor, view, 11, 3, true, () -> {
            for (int source = 4; source < 100; source++) editors.openLegacy(actor, view, 11, source);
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
        editors.openLegacy(actor, view, 11, 3);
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
