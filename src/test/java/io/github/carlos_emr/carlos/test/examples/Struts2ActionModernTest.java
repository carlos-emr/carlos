/**
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Magenta Health
 * Toronto, Ontario, Canada
 * Example Struts2 Action test using modern framework
 */
package io.github.carlos_emr.carlos.test.examples;

import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.tickler.pageUtil.AddTickler2Action;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.commn.model.Provider;

import org.junit.jupiter.api.*;
import org.mockito.Mock;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.Map;

/**
 * Example test for Struts2 2Actions showing how to handle
 * ServletActionContext and SpringUtils.getBean() patterns.
 */
@Tag("integration")
@DisplayName("Struts2 2Action Modern Test")
class Struts2ActionModernTest extends CarlosWebTestBase {

    @Mock
    private TicklerManager mockTicklerManager;

    private AddTickler2Action action;

    @BeforeEach
    void setUp() throws Exception {
        // Replace SpringUtils bean with mock
        replaceSpringUtilsBean(TicklerManager.class, mockTicklerManager);
        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);

        getMockRequest().setMethod("POST");
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), anyInt()))
            .thenReturn(true);

        // Create action instance
        action = new AddTickler2Action(mockTicklerManager, mockSecurityInfoManager);
    }

    @Test
    @DisplayName("Should enforce security privileges")
    void testSecurityCheck() throws Exception {
        // Given - deny the required privilege
        denyPrivilege("_tickler", "w");

        // When/Then - should throw SecurityException
        assertThatThrownBy(() -> executeAction(action))
            .isInstanceOf(SecurityException.class)
            .hasMessageContaining("missing required sec object");

        // Verify security was checked
        verifySecurityCheck("_tickler", "w");
    }

    @Test
    @DisplayName("Should reject GET requests with HTTP 405")
    void shouldRejectGetRequest_withMethodNotAllowed() throws Exception {
        getMockRequest().setMethod("GET");
        addRequestParameter("demo", "123");
        addRequestParameter("message", "Blocked GET");

        String result = executeAction(action);

        assertThat(result).isEqualTo(org.apache.struts2.ActionSupport.NONE);
        assertThat(getMockResponse().getStatus()).isEqualTo(jakarta.servlet.http.HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(getMockResponse().getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(mockTicklerManager);
    }

    @Test
    @DisplayName("Should add tickler with valid parameters")
    void testAddTicklerSuccess() throws Exception {
        // Given
        allowPrivilege("_tickler", "w");

        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("test_provider");
        setSessionAttribute("user", "test_provider");

        // AddTickler2Action uses "demo" not "demographic_no"
        addRequestParameter("demo", "123");
        addRequestParameter("message", "Test tickler message");
        addRequestParameter("priority", "High");
        addRequestParameter("assignedTo", "999998");
        addRequestParameter("date", "2025-01-15");

        // When
        String result = executeAction(action);

        // Then
        assertThat(result).isEqualTo("close");

        ArgumentCaptor<Tickler> captor = ArgumentCaptor.forClass(Tickler.class);
        verify(mockTicklerManager).addTickler(eq(mockLoggedInInfo), captor.capture());
        Tickler created = captor.getValue();
        assertThat(created.getDemographicNo()).isEqualTo(123);
        assertThat(created.getMessage()).isEqualTo("Test tickler message");
        assertThat(created.getStatus()).isEqualTo(Tickler.STATUS.A);
        assertThat(new java.text.SimpleDateFormat("yyyy-MM-dd").format(created.getServiceDate()))
            .isEqualTo("2025-01-15");
        assertThat(created.getCreator()).isEqualTo("test_provider");
        assertThat(created.getPriority()).isEqualTo(Tickler.PRIORITY.High);
        assertThat(created.getTaskAssignedTo()).isEqualTo("999998");
    }

    @Test
    @DisplayName("Should handle missing required parameters")
    void testMissingParameters() throws Exception {
        // Given
        allowPrivilege("_tickler", "w");

        // When
        String result = executeAction(action);

        // Then
        assertThat(result).isEqualTo("close");
    }

    @Test
    @DisplayName("Should handle ServletActionContext correctly")
    void testServletActionContext() throws Exception {
        allowPrivilege("_tickler", "w");
        addRequestParameter("test", "value");

        String result = executeAction(action);

        assertThat(result).isEqualTo("close");
        assertThat(getMockRequest().getParameter("test")).isEqualTo("value");
    }

    @Test
    @DisplayName("Should handle method-based routing")
    void testMethodBasedAction() throws Exception {
        allowPrivilege("_tickler", "w");
        addRequestParameter("demo", "12345");
        addRequestParameter("message", "Test");

        String result = executeAction(action);

        assertThat(result).isEqualTo("close");
    }

    @Nested
    @DisplayName("Session Management")
    class SessionManagementTest {

        @Test
        @DisplayName("Should access LoggedInInfo from session")
        void testLoggedInInfoAccess() throws Exception {
            allowPrivilege("_tickler", "w");
            setSessionAttribute("loggedInInfo", mockLoggedInInfo);
            Provider testProvider = new Provider();
            testProvider.setProviderNo("999998");
            when(mockLoggedInInfo.getLoggedInProvider()).thenReturn(testProvider);
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

            addRequestParameter("demographic_no", "123");
            addRequestParameter("message", "Session test");

            String result = executeAction(action);

            assertThat(result).isEqualTo("close");
        }

        @Test
        @DisplayName("Should handle missing session data")
        void testMissingSessionData() throws Exception {
            String loggedInInfoKey = LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY";
            getMockSession().removeAttribute(loggedInInfoKey);

            when(mockSecurityInfoManager.hasPrivilege(
                isNull(),
                eq("_tickler"),
                eq("w"),
                any()
            )).thenReturn(false);

            assertThatThrownBy(() -> executeAction(action))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing required sec object");
        }
    }

    @Test
    @DisplayName("Should verify constructor dependency injection")
    void testSpringUtilsAntiPattern() throws Exception {
        java.lang.reflect.Field ticklerManagerField = AddTickler2Action.class.getDeclaredField("ticklerManager");
        ticklerManagerField.setAccessible(true);
        TicklerManager managerInAction = (TicklerManager) ticklerManagerField.get(action);

        assertThat(managerInAction).isSameAs(mockTicklerManager);
    }

    @Test
    @DisplayName("Should handle AJAX response correctly")
    void testAjaxResponse() throws Exception {
        allowPrivilege("_tickler", "w");
        addRequestParameter("ajax", "true");
        addRequestParameter("demographic_no", "123");
        addRequestParameter("message", "Ajax test");

        String result = executeAction(action);

        assertThat(result).isEqualTo("close");
    }

    @Test
    @DisplayName("Should handle validation errors")
    void testValidationErrors() throws Exception {
        allowPrivilege("_tickler", "w");
        addRequestParameter("demographic_no", "invalid");
        addRequestParameter("message", "");

        String result = executeAction(action);

        assertThat(result).isEqualTo("close");
    }
}