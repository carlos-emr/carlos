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
 */
package io.github.carlos_emr.carlos.eform.actions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.eform.EFormInstanceService;
import io.github.carlos_emr.carlos.eform.EFormInstanceService.EFormInstanceException;
import io.github.carlos_emr.carlos.eform.EFormInstanceService.InstanceAccessDeniedException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for {@link RemEFormController} verifying HTTP method gating, privilege checks,
 * object-level authorization delegation to {@link EFormInstanceService}, and HTTP status mapping.
 *
 * @since 2026-12-13
 */
@DisplayName("RemEFormController")
@Tag("unit")
@Tag("eform")
@Tag("security")
class RemEFormControllerUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private EFormInstanceService instanceService;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<CurrentRequest> servletActionContextMock;

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        instanceService = createAndRegisterMock(EFormInstanceService.class);
        loggedInInfo = mock(LoggedInInfo.class);

        request = new MockHttpServletRequest("POST", "/eform/removeEForm");
        response = new MockHttpServletResponse();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_eform", "w", null)).thenReturn(true);

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
    }

    @AfterEach
    void tearDown() {
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    @Test
    @DisplayName("should return 405 with Allow POST when invoked via GET")
    void shouldReturn405_whenMethodIsGet() {
        request.setMethod("GET");

        String result = newController(RemEFormController.class).execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(instanceService);
    }

    @Test
    @DisplayName("should throw SecurityException when global _eform write privilege is missing")
    void shouldThrowSecurityException_whenGlobalEformWriteMissing() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_eform", "w", null)).thenReturn(false);
        request.setParameter("fdid", "12");

        assertThatThrownBy(() -> newController(RemEFormController.class).execute())
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_eform");
        verifyNoInteractions(instanceService);
    }

    @Test
    @DisplayName("should return 400 when fdid is missing or non-positive")
    void shouldReturn400_whenFdidInvalid() {
        request.setParameter("fdid", "0");

        String result = newController(RemEFormController.class).execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(instanceService);
    }

    @Test
    @DisplayName("should return 409 when instance is missing or already retired")
    void shouldReturn409_whenInstanceMissingOrRetired() {
        request.setParameter("fdid", "18");
        doThrow(new EFormInstanceException(EFormInstanceException.Reason.RETIRED))
                .when(instanceService).delete(loggedInInfo, 18);

        String result = newController(RemEFormController.class).execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        verify(instanceService).delete(loggedInInfo, 18);
    }

    @Test
    @DisplayName("should propagate InstanceAccessDeniedException when cross-patient or role authorization fails")
    void shouldPropagateSecurityException_whenInstanceAuthorizationDenied() {
        request.setParameter("fdid", "25");
        doThrow(new InstanceAccessDeniedException("Access to this patient record is restricted"))
                .when(instanceService).delete(loggedInInfo, 25);

        assertThatThrownBy(() -> newController(RemEFormController.class).execute())
                .isInstanceOf(InstanceAccessDeniedException.class);
        verify(instanceService).delete(loggedInInfo, 25);
    }

    @Test
    @DisplayName("should delegate deletion to EFormInstanceService and return to the list when authorized")
    void shouldReturnToList_whenAuthorizedInstanceDeleted() {
        request.setParameter("fdid", "19");

        String result = newController(RemEFormController.class).execute();

        assertThat(result).isEqualTo("redirect:/eform/efmpatientformlist");
        verify(instanceService).delete(eq(loggedInInfo), eq(19));
    }
}
