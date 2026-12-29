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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.gate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.ClinicNbrDao;
import io.github.carlos_emr.carlos.commn.model.ClinicNbr;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;

/**
 * Clean-room unit tests for {@link ClinicNbr} normalization and {@link ViewClinicNbrManageController}.
 *
 * @since 2026-12-19
 */
@DisplayName("ClinicNbr and ViewClinicNbrManageController Unit Tests")
@Tag("unit")
class ViewClinicNbrManageControllerUnitTest {

    @Test
    void shouldTrimAndCoalesceBlankFieldsWithActiveDefault_whenClinicNbrConstructed() {
        ClinicNbr entry = new ClinicNbr("  4567  ", "   ");
        assertThat(entry.getNbrValue()).isEqualTo("4567");
        assertThat(entry.getNbrString()).isNull();
        assertThat(entry.getNbrStatus()).isEqualTo(ClinicNbr.STATUS_ACTIVE);

        entry.setNbrString("  Main Clinic  ");
        assertThat(entry.getNbrString()).isEqualTo("Main Clinic");
    }

    @Test
    void shouldThrowSecurityExceptionWithoutCallingDao_whenAdminReadPrivilegeDenied() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        ClinicNbrDao dao = mock(ClinicNbrDao.class);
        LoggedInInfo info = mock(LoggedInInfo.class);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/admin/ViewClinicNbrManage");
        when(security.hasPrivilege(info, "_admin", "r", null)).thenReturn(false);

        try (MockedStatic<CurrentRequest> servletMock = mockStatic(CurrentRequest.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(CurrentRequest::getRequest).thenReturn(request);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(info);

            ViewClinicNbrManageController action = new ViewClinicNbrManageController(security, dao);
            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin)");
            verify(dao, never()).findAll();
        }
    }

    @Test
    void shouldPopulateImmutableViewModelWithoutMutableEntities_whenAdminAuthorized() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        ClinicNbrDao dao = mock(ClinicNbrDao.class);
        LoggedInInfo info = mock(LoggedInInfo.class);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/admin/ViewClinicNbrManage");
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userrole", "admin");
        session.setAttribute("user", "999998");
        request.setSession(session);

        ClinicNbr first = new ClinicNbr("1001", "North <Clinic>");
        first.setId(7);
        ArrayList<ClinicNbr> records = new ArrayList<>(List.of(first));

        when(security.hasPrivilege(eq(info), eq("_admin"), eq("r"), isNull())).thenReturn(true);
        when(dao.findAll()).thenReturn(records);

        try (MockedStatic<CurrentRequest> servletMock = mockStatic(CurrentRequest.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(CurrentRequest::getRequest).thenReturn(request);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(info);

            ViewClinicNbrManageController action = new ViewClinicNbrManageController(security, dao);
            String result = action.execute();

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            Object attr = request.getAttribute(ViewClinicNbrManageController.VIEW_MODEL_ATTR);
            assertThat(attr).isInstanceOf(ClinicNbrManageViewModel.class);

            ClinicNbrManageViewModel viewModel = (ClinicNbrManageViewModel) attr;
            assertThat(viewModel.getClinicNbrOptions()).hasSize(1);
            assertThat(viewModel.getClinicNbrOptions().get(0).getId()).isEqualTo(7);
            assertThat(viewModel.getClinicNbrOptions().get(0).getNbrValue()).isEqualTo("1001");
            assertThat(viewModel.getClinicNbrOptions().get(0).getNbrString()).isEqualTo("North <Clinic>");
            assertThatThrownBy(() -> viewModel.getClinicNbrOptions().clear())
                    .isInstanceOf(UnsupportedOperationException.class);
            assertThat(request.getAttribute(ViewClinicNbrManageController.ROLE_NAME_ATTR))
                    .isEqualTo("admin,999998");
        }
    }
}
