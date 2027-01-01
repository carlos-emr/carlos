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
 */
package io.github.carlos_emr.carlos.admin.web;

import java.util.Locale;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmPageNoticeLoader;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link AdministrationIndexViewModelAssembler}.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("admin")
@Isolated("Temporarily configures billregion on CarlosProperties")
@DisplayName("AdministrationIndexViewModelAssembler")
class AdministrationIndexViewModelAssemblerUnitTest extends CarlosUnitTestBase {

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final AdministrationIndexViewModelAssembler assembler = new AdministrationIndexViewModelAssembler(rights);
    private String previousBillRegion;
    private LoggedInInfo user;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        previousBillRegion = CarlosProperties.getInstance().getProperty("billregion");
        CarlosProperties.getInstance().setProperty("billregion", "ON");
        user = new LoggedInInfo();
        Provider actorProvider = new Provider();
        actorProvider.setProviderNo("999998");
        user.setLoggedInProvider(actorProvider);
        request = new MockHttpServletRequest();
        request.addPreferredLocale(Locale.ENGLISH);
    }

    @AfterEach
    void tearDown() {
        if (previousBillRegion == null) {
            CarlosProperties.getInstance().remove("billregion");
        } else {
            CarlosProperties.getInstance().setProperty("billregion", previousBillRegion);
        }
    }

    @Test
    void shouldKeepSystemReportsClosed_whenOnlySecurityLogReportIsGranted() {
        when(rights.hasPrivilege(user, "_admin.securityLogReport", SecurityInfoManager.READ, null)).thenReturn(true);

        AdministrationIndexViewModel model = assembler.assemble(request, user);

        assertThat(model.canSeeSystemReports()).isFalse();
        assertThat(model.canSeeSecurityLogReport()).isTrue();
    }

    @Test
    void shouldOpenOnlyOneIdRecovery_whenOnlyOneIdRecoveryWriteIsGranted() {
        when(rights.hasPrivilege(user, "_admin.oneid.recovery", SecurityInfoManager.READ, null)).thenReturn(true);
        when(rights.hasPrivilege(user, "_admin.oneid.recovery", SecurityInfoManager.WRITE, null)).thenReturn(true);

        AdministrationIndexViewModel model = assembler.assemble(request, user);

        assertThat(model.canSeeOneId()).isTrue();
        assertThat(model.canSeeOneIdRecovery()).isTrue();
        assertThat(model.canSeeOneIdConfig()).isFalse();
        assertThat(model.canSeeOneIdAudit()).isFalse();
        assertThat(model.canSeeUserManagement()).isFalse();
    }

    @Test
    void shouldReadHrmAlertCountAndShellMessages_fromRequestAndBundle() {
        request.setParameter("scheduleNav", "1");
        request.setAttribute(HrmPageNoticeLoader.COUNT_ATTR, 7L);
        when(rights.hasPrivilege(user, "_admin.hrm", SecurityInfoManager.READ, null)).thenReturn(true);

        AdministrationIndexViewModel model = assembler.assemble(request, user);

        assertThat(model.showScheduleNav()).isTrue();
        assertThat(model.showDashboard()).isTrue();
        assertThat(model.canSeeHrmAdmin()).isTrue();
        assertThat(model.hrmOpenAlertCount()).isEqualTo(7L);
        assertThat(model.shellSettings().panelRequestFailed()).isNotBlank();
        assertThat(model.shellSettings().popupWindowName()).isNotBlank();
    }
}
