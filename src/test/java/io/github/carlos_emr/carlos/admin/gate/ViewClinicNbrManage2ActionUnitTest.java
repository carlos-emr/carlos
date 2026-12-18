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

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.commn.dao.ClinicNbrDao;
import io.github.carlos_emr.carlos.commn.model.ClinicNbr;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.stereotype.Component;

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

/**
 * Unit tests for {@link ViewClinicNbrManage2Action}.
 *
 * @since 2026-12-18
 */
@DisplayName("ViewClinicNbrManage2Action Unit Tests")
@Tag("unit")
class ViewClinicNbrManage2ActionUnitTest {

    @Test
    void shouldUsePatternTwoPrototypeSpringBeanMetadata_whenInspected() {
        assertThat(Modifier.isFinal(ViewClinicNbrManage2Action.class.getModifiers())).isFalse();
        assertThat(ViewClinicNbrManage2Action.class.isAnnotationPresent(Component.class)).isTrue();
        Scope scope = ViewClinicNbrManage2Action.class.getAnnotation(Scope.class);
        assertThat(scope).isNotNull();
        assertThat(scope.value()).isEqualTo(ConfigurableBeanFactory.SCOPE_PROTOTYPE);
    }

    @Test
    void shouldThrowSecurityExceptionBeforeDaoRead_whenAdminReadPrivilegeDenied() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        ClinicNbrDao clinicNbrDao = mock(ClinicNbrDao.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/admin/ViewClinicNbrManage");
        when(security.hasPrivilege(loggedInInfo, "_admin", "r", null)).thenReturn(false);

        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);

            ViewClinicNbrManage2Action action = new ViewClinicNbrManage2Action(security, clinicNbrDao);
            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin)");
        }
        verify(clinicNbrDao, never()).findAll();
    }

    @Test
    void shouldPopulateImmutableViewModelWithDtos_whenAuthorized() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        ClinicNbrDao clinicNbrDao = mock(ClinicNbrDao.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/admin/ViewClinicNbrManage");
        ClinicNbr entry = new ClinicNbr("1001", "Clinic <One>");
        entry.setId(7);
        when(security.hasPrivilege(eq(loggedInInfo), eq("_admin"), eq("r"), isNull())).thenReturn(true);
        when(clinicNbrDao.findAll()).thenReturn(new ArrayList<>(List.of(entry)));

        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);

            ViewClinicNbrManage2Action action = new ViewClinicNbrManage2Action(security, clinicNbrDao);
            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            Object attr = request.getAttribute(ViewClinicNbrManage2Action.VIEW_MODEL_ATTR);
            assertThat(attr).isInstanceOf(ClinicNbrManageViewModel.class);
            ClinicNbrManageViewModel model = (ClinicNbrManageViewModel) attr;
            assertThat(model.getOptions()).containsExactly(new ClinicNbrOptionDto(7, "1001", "Clinic <One>"));
            assertThatThrownBy(() -> model.getOptions().add(new ClinicNbrOptionDto(8, "x", "y")))
                    .isInstanceOf(UnsupportedOperationException.class);
        }
    }
}
