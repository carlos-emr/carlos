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
package io.github.carlos_emr.carlos.managers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import io.github.carlos_emr.carlos.commn.dao.DashboardDao;
import io.github.carlos_emr.carlos.commn.model.Dashboard;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("Dashboard administration service permissions and metadata")
class DashboardManagerAdministrationUnitTest {
    @Mock private SecurityInfoManager security;
    @Mock private DashboardDao dao;
    @Mock private io.github.carlos_emr.carlos.commn.dao.IndicatorTemplateDao indicators;
    @Mock private LoggedInInfo info;
    @InjectMocks private DashboardManagerImpl manager;

    @Test
    @DisplayName("should refuse saves and status changes for a read-only user before accessing the DAO")
    void shouldRefuseWrites_whenReadOnly() {
        try (var log = mockStatic(LogAction.class)) {
            assertThat(manager.addDashboard(info, new Dashboard())).isFalse();
            assertThat(manager.toggleDashboardActive(info, 17, false, null)).isFalse();
            verify(security, times(2)).hasPrivilege(info, "_dashboardManager", "w", null);
            verifyNoInteractions(dao);
            log.verify(() -> LogAction.addLog(info, "DashboardManager.addDashboard", null, null, null,
                    "User missing _dashboardManager role with write access"));
            log.verify(() -> LogAction.addLog(info, "DashboardManager.toggleDashboardActive", null, null, null,
                    "User missing _dashboardManager role with write access"));
        }
    }

    @Test
    @DisplayName("should preserve creator, lock, and current active state when editing metadata")
    void shouldPreserveMetadata_whenEditing() {
        when(security.hasPrivilege(info, "_dashboardManager", "w", null)).thenReturn(true);
        when(dao.updateMetadata(eq(17), eq("Renamed"), eq("Updated description"), any(), isNull())).thenReturn(true);
        Dashboard submitted = new Dashboard();
        submitted.setId(17);
        submitted.setName("Renamed");
        submitted.setDescription("Updated description");
        submitted.setActive(true);
        submitted.setCreator("untrusted");
        submitted.setLocked(true);
        try (var log = mockStatic(LogAction.class)) {
            assertThat(manager.addDashboard(info, submitted)).isTrue();
            log.verify(() -> LogAction.addLog(info, "DashboardManager.addDashboard", "Dashboard", "17", null,
                    "Dashboard updated"));
        }
        verify(dao).updateMetadata(eq(17), eq("Renamed"), eq("Updated description"), any(), isNull());
        verifyNoMoreInteractions(dao);
    }

    @Test
    @DisplayName("should return failure and emit no success audit when the guarded database update refuses a change")
    void shouldRefuseChanges_whenUpdateRefused() {
        when(security.hasPrivilege(info, "_dashboardManager", "w", null)).thenReturn(true);
        Dashboard stored = new Dashboard();
        stored.setId(17);
        stored.setName("Unchanged");
        stored.setDescription("Original");
        stored.setLocked(true);
        when(dao.updateMetadata(eq(17), eq("Unchanged"), eq("Original"), any(), isNull())).thenReturn(false);
        when(dao.updateActive(eq(17), eq(false), any(), isNull())).thenReturn(false);
        try (var log = mockStatic(LogAction.class)) {
            assertThat(manager.addDashboard(info, stored)).isFalse();
            assertThat(manager.toggleDashboardActive(info, 17, false, null)).isFalse();
            log.verifyNoInteractions();
        }
        verify(dao, never()).merge(any());
        verify(dao, never()).persist(any());
        verify(dao).updateMetadata(eq(17), eq("Unchanged"), eq("Original"), any(), isNull());
        verify(dao).updateActive(eq(17), eq(false), any(), isNull());
        verifyNoMoreInteractions(dao);
    }

    @Test
    @DisplayName("should stamp creator and time and create new dashboards active")
    void shouldStampMetadata_whenCreating() {
        when(security.hasPrivilege(info, "_dashboardManager", "w", null)).thenReturn(true);
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        Dashboard dashboard = new Dashboard();
        dashboard.setName("New dashboard");
        doAnswer(invocation -> { dashboard.setId(18); return null; }).when(dao).persist(dashboard);
        try (var log = mockStatic(LogAction.class)) {
            assertThat(manager.addDashboard(info, dashboard)).isTrue();
            log.verify(() -> LogAction.addLog(info, "DashboardManager.addDashboard", "Dashboard", "18", null,
                    "Dashboard created"));
        }
        assertThat(dashboard.isActive()).isTrue();
        assertThat(dashboard.getCreator()).isEqualTo("999998");
        assertThat(dashboard.getEdited()).isNotNull();
    }

    @Test
    @DisplayName("should audit the dashboard identifier and accepted active state")
    void shouldAuditStatus_whenUpdateAccepted() throws Exception {
        when(security.hasPrivilege(info, "_dashboardManager", "w", null)).thenReturn(true);
        when(dao.updateActive(eq(17), eq(false), any(), isNull())).thenReturn(true);
        try (var log = mockStatic(LogAction.class)) {
            // Preserve the published JVM method descriptor for callers compiled against the release.
            assertThat(DashboardManager.class.getMethod("toggleDashboardActive", LoggedInInfo.class,
                    int.class, Boolean.class).getReturnType()).isEqualTo(void.class);
            manager.toggleDashboardActive(info, 17, false);
            log.verify(() -> LogAction.addLog(info, "DashboardManager.toggleDashboardActive", "Dashboard", "17", null,
                    "Dashboard active state set to false"));
        }
        verify(dao).updateActive(eq(17), eq(false), any(), isNull());
        verifyNoMoreInteractions(dao);
    }

    @Test
    void shouldRequireDashboardWriteAccess_whenTogglingAnIndicator() {
        var indicator = new io.github.carlos_emr.carlos.commn.model.IndicatorTemplate();
        try (var log = mockStatic(LogAction.class)) {
            manager.toggleStatus(info, 37, DashboardManager.ObjectName.IndicatorTemplate, true);
            verifyNoInteractions(indicators);
            when(security.hasPrivilege(info, "_dashboardManager", "w", null)).thenReturn(true);
            when(indicators.find(37)).thenReturn(indicator);
            manager.toggleStatus(info, 37, DashboardManager.ObjectName.IndicatorTemplate, true);
            assertThat(indicator.isActive()).isTrue();
            verify(indicators).merge(indicator);
        }
    }

}
