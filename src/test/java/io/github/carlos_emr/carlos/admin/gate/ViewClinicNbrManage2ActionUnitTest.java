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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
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

import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;

import io.github.carlos_emr.carlos.commn.dao.ClinicNbrDao;
import io.github.carlos_emr.carlos.commn.model.ClinicNbr;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;

/**
 * Clean-room unit tests for {@link ViewClinicNbrManage2Action}.
 *
 * @since 2026-12-18
 */
@DisplayName("ViewClinicNbrManage2Action Unit Tests")
@Tag("unit")
class ViewClinicNbrManage2ActionUnitTest extends CarlosUnitTestBase {

    @Test
    void shouldRejectUnauthorizedUserBeforeQueryingDao() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        ClinicNbrDao dao = mock(ClinicNbrDao.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/admin/ViewClinicNbrManage");
        registerMock(SecurityInfoManager.class, security);
        registerMock(ClinicNbrDao.class, dao);
        when(security.hasPrivilege(loggedInInfo, "_admin", "r", null)).thenReturn(false);

        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);

            ViewClinicNbrManage2Action action = new ViewClinicNbrManage2Action();
            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin)");
            verify(dao, never()).findAll();
        }
    }

    @Test
    void shouldPopulateImmutableViewModelAndRoleName_whenAuthorized() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        ClinicNbrDao dao = mock(ClinicNbrDao.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/admin/ViewClinicNbrManage");
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userrole", "admin");
        session.setAttribute("user", "999998");
        request.setSession(session);

        ClinicNbr code = new ClinicNbr();
        code.setNbrValue("04");
        code.setNbrString("North Clinic");
        ArrayList<ClinicNbr> list = new ArrayList<>();
        list.add(code);

        registerMock(SecurityInfoManager.class, security);
        registerMock(ClinicNbrDao.class, dao);
        when(security.hasPrivilege(eq(loggedInInfo), eq("_admin"), eq("r"), isNull())).thenReturn(true);
        when(dao.findAll()).thenReturn(list);

        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);

            ViewClinicNbrManage2Action action = new ViewClinicNbrManage2Action();
            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(request.getAttribute(ViewClinicNbrManage2Action.ROLE_NAME_ATTRIBUTE)).isEqualTo("admin,999998");
            ClinicNbrManageViewModel model =
                    (ClinicNbrManageViewModel) request.getAttribute(ViewClinicNbrManage2Action.MODEL_ATTRIBUTE);
            assertThat(model).isNotNull();
            assertThat(model.getNbrList()).containsExactly(code);
            assertThat(model.getRoleName()).isEqualTo("admin,999998");
            assertThat(model.getStartTime()).isNotNull();
        }
    }
}
