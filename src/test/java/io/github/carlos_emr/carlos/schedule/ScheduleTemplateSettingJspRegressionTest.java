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
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA
 * 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.schedule;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.web.ScheduleTemplateSettingViewModel;
import io.github.carlos_emr.carlos.schedule.web.ScheduleTemplateSettingViewModelAssembler;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Pins the visibility gate of the Holiday Setting and Template Code Setting links on Schedule
 * Setting (issue #4528): the seeded admin role carries {@code _site_access_privacy}, which must
 * not hide install-wide settings; the links follow {@code _admin.schedule} write access when
 * {@code _admin.schedule.curprovider_only} is absent.
 *
 * @since 2026-10-15
 */
@DisplayName("Schedule template setting JSP regressions")
@Tag("unit")
@Tag("schedule")
class ScheduleTemplateSettingJspRegressionTest {

    private static final Path JSP = Path.of("src/main/webapp/WEB-INF/jsp/schedule/scheduletemplatesetting.jsp");

    @Test
    @DisplayName("global setting links should not be hidden by site or team access privacy")
    void shouldNotGateGlobalSettingLinks_bySiteOrTeamPrivacy() throws IOException {
        String jsp = Files.readString(JSP, StandardCharsets.UTF_8);
        assertThat(jsp).doesNotContain("isSiteAccessPrivacy")
                .doesNotContain("isTeamAccessPrivacy")
                .doesNotContain("_site_access_privacy")
                .doesNotContain("<security:oscarSec");

        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        ProviderDao providers = mock(ProviderDao.class);
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(rights.hasPrivilege(user, "_admin.schedule", SecurityInfoManager.WRITE, null)).thenReturn(true);
        when(rights.hasPrivilege(user, "_admin.schedule.curprovider_only", SecurityInfoManager.READ, null))
                .thenReturn(false);
        when(providers.getActiveProviders()).thenReturn(List.of());

        ScheduleTemplateSettingViewModel model =
                new ScheduleTemplateSettingViewModelAssembler(rights, providers).assemble(user);

        assertThat(model.showGlobalSettings()).isTrue();
        verify(rights, never()).hasPrivilege(user, "_site_access_privacy", SecurityInfoManager.READ, null);
        verify(rights, never()).hasPrivilege(user, "_team_access_privacy", SecurityInfoManager.READ, null);
    }

    @Test
    @DisplayName("global setting links should follow _admin.schedule write access and curprovider_only")
    void shouldGateGlobalSettingLinks_byAdminSchedulePrivilege() throws IOException {
        String jsp = Files.readString(JSP, StandardCharsets.UTF_8);
        String gate = "<c:if test=\"${page.showGlobalSettings}\">";
        int gateStart = jsp.indexOf(gate);
        assertThat(gateStart).as("gate condition present").isGreaterThanOrEqualTo(0);
        int gateEnd = jsp.indexOf("</c:if>", gateStart);
        assertThat(gateEnd).as("gate block closed").isGreaterThan(gateStart);
        String gated = jsp.substring(gateStart, gateEnd);
        assertThat(gated).contains("holidaySettingUrl").contains("templateCodeSettingUrl");
        String ungated = jsp.substring(0, gateStart) + jsp.substring(gateEnd);
        assertThat(ungated).doesNotContain("holidaySettingUrl").doesNotContain("templateCodeSettingUrl");

        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        ProviderDao providers = mock(ProviderDao.class);
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("990001");
        Provider self = new Provider("990001");
        self.setLastName("FAKE-Self");
        self.setFirstName("Dana");
        when(providers.getProvider("990001")).thenReturn(self);

        when(rights.hasPrivilege(user, "_admin.schedule", SecurityInfoManager.WRITE, null)).thenReturn(true);
        when(rights.hasPrivilege(user, "_admin.schedule.curprovider_only", SecurityInfoManager.READ, null))
                .thenReturn(true);
        ScheduleTemplateSettingViewModel restricted =
                new ScheduleTemplateSettingViewModelAssembler(rights, providers).assemble(user);
        assertThat(restricted.showGlobalSettings()).isFalse();
        assertThat(restricted.providers()).extracting(ScheduleTemplateSettingViewModel.ProviderOption::providerNo)
                .containsExactly("990001");

        when(rights.hasPrivilege(user, "_admin.schedule", SecurityInfoManager.WRITE, null)).thenReturn(false);
        when(rights.hasPrivilege(user, "_admin.schedule.curprovider_only", SecurityInfoManager.READ, null))
                .thenReturn(false);
        ScheduleTemplateSettingViewModel readOnly =
                new ScheduleTemplateSettingViewModelAssembler(rights, providers).assemble(user);
        assertThat(readOnly.showGlobalSettings()).isFalse();
    }
}
