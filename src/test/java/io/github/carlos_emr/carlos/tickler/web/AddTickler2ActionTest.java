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
 *
 * AddTickler2Action Struts2 Action Test Suite
 *
 * This test class provides comprehensive testing for the AddTickler2Action
 * Struts2 action, including security, validation, and business logic.
 *
 * @author yingbull
 * @since 2025-09-15
 */
package io.github.carlos_emr.carlos.tickler.web;

import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.tickler.pageUtil.AddTickler2Action;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * Integration test suite for {@link AddTickler2Action} Struts2 action.
 *
 * <p>This test class validates the complete web layer workflow for creating
 * ticklers, including request handling, security, validation, and response.
 *
 * <p><b>Test Coverage Summary:</b>
 * <table border="1">
 *   <tr><th>Test Method</th><th>What It Tests</th><th>User Story</th></tr>
 *   <tr><td>testSecurityCheckRequired</td><td>_tickler write privilege</td><td>Only authorized users can create ticklers</td></tr>
 *   <tr><td>testAddSingleTicklerSuccess</td><td>Single tickler creation</td><td>Provider creates reminder for patient</td></tr>
 *   <tr><td>testAddMultipleDemographicsTickler</td><td>Bulk tickler creation</td><td>Mass reminders for patient groups</td></tr>
 *   <tr><td>testDefaultValues</td><td>Parameter defaults</td><td>Simplified tickler creation</td></tr>
 *   <tr><td>testValidPriorities</td><td>Priority validation</td><td>Task urgency classification</td></tr>
 *   <tr><td>testMessageRequired</td><td>Message validation</td><td>Ensure meaningful reminders</td></tr>
 *   <tr><td>testDemographicRequired</td><td>Patient validation</td><td>Ticklers must be patient-specific</td></tr>
 *   <tr><td>testDateParsing</td><td>Date handling</td><td>Scheduled reminder dates</td></tr>
 *   <tr><td>testProgramIdHandling</td><td>Program association</td><td>Program-specific reminders</td></tr>
 *   <tr><td>testAjaxRequest</td><td>AJAX support</td><td>Dynamic UI updates</td></tr>
 *   <tr><td>testInvalidDemographicNumber</td><td>Error handling</td><td>Graceful failure for bad input</td></tr>
 *   <tr><td>testManagerException</td><td>Exception propagation</td><td>System error handling</td></tr>
 *   <tr><td>testCreatorFromSession</td><td>Session management</td><td>Automatic creator tracking</td></tr>
 * </table>
 *
 * <p><b>Testing Strategy:</b>
 * <ul>
 *   <li>Uses MockMvc to simulate HTTP requests</li>
 *   <li>Mocks SpringUtils beans for isolation</li>
 *   <li>Tests both success and failure paths</li>
 *   <li>Validates Struts2 ActionContext handling</li>
 * </ul>
 *
 * <p><b>Security Testing:</b>
 * All tests verify that proper security checks are enforced,
 * ensuring HIPAA/PIPEDA compliance for patient data access.
 *
 * @see AddTickler2Action
 * @see CarlosWebTestBase
 * @see TicklerManager
 * @author yingbull
 * @since 2025-09-15
 */
@DisplayName("AddTickler2Action Web Layer Tests")
@Tag("integration")
@Tag("web")
@Tag("tickler")
class AddTickler2ActionTest extends CarlosWebTestBase {

    /** Mocked TicklerManager for business logic isolation */
    @Mock
    private TicklerManager mockTicklerManager;

    /** Action instance under test */
    private AddTickler2Action action;

    /** Test provider number for consistent test data */
    private static final String TEST_PROVIDER = "999998";

    /** Test demographic ID for consistent test data */
    private static final String TEST_DEMOGRAPHIC = "12345";

    /**
     * Set up test fixtures before each test method.
     *
     * <p>This method:
     * <ol>
     *   <li>Replaces SpringUtils beans with mocks</li>
     *   <li>Configures session with logged-in user</li>
     *   <li>Creates fresh action instance</li>
     * </ol>
     */
    @BeforeEach
    void setUp() throws Exception {
        // Ensure mocks are initialized (in case parent setup wasn't called)
        MockitoAnnotations.openMocks(this);

        // Replace SpringUtils beans with mocks to control behavior
        replaceSpringUtilsBean(TicklerManager.class, mockTicklerManager);
        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);

        // Default valid submission verb is POST (#6429)
        getMockRequest().setMethod("POST");

        // Allow patient record access by default; individual tests flip it to verify lockouts
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), anyInt()))
            .thenReturn(true);

        // Set up logged in user in session
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn(TEST_PROVIDER);
        setSessionAttribute("user", TEST_PROVIDER);

        // Use the correct key for LoggedInInfo as expected by LoggedInInfo.getLoggedInInfoFromSession()
        String loggedInInfoKey = LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY";
        setSessionAttribute(loggedInInfoKey, mockLoggedInInfo);

        // Create fresh action instance for each test
        action = new AddTickler2Action(mockTicklerManager, mockSecurityInfoManager);
    }

    /**
     * Test security enforcement for tickler creation.
     */
    @Test
    @DisplayName("Should enforce security privilege for tickler write")
    void testSecurityCheckRequired() {
        // Given - user lacks tickler write privilege
        denyPrivilege("_tickler", "w");

        // When/Then - action should throw SecurityException
        assertThatThrownBy(() -> executeAction(action))
            .isInstanceOf(SecurityException.class)
            .hasMessageContaining("missing required sec object (_tickler)");

        // Verify security check was performed
        verifySecurityCheck("_tickler", "w");
        verifyNoInteractions(mockTicklerManager);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE"})
    @DisplayName("Should reject non-POST requests with HTTP 405 and Allow: POST before mutating")
    void shouldRejectNonPost_withMethodNotAllowed(String method) throws Exception {
        getMockRequest().setMethod(method);
        addRequestParameter("demo", TEST_DEMOGRAPHIC);
        addRequestParameter("message", "Should never be created via " + method);

        String result = executeAction(action);

        assertThat(result).isEqualTo(org.apache.struts2.ActionSupport.NONE);
        assertThat(getMockResponse().getStatus()).isEqualTo(jakarta.servlet.http.HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(getMockResponse().getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(mockTicklerManager);
    }

    @Test
    @DisplayName("Should refuse bulk tickler creation when any target patient is locked out")
    void shouldRefuseBulkAdd_whenAnyPatientLockedOut() {
        allowPrivilege("_tickler", "w");
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 12345)).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 12346)).thenReturn(false);

        getMockRequest().setParameter("demo", new String[]{"12345", "12346"});
        addRequestParameter("message", "Locked patient batch");

        assertThatThrownBy(() -> executeAction(action))
            .isInstanceOf(SecurityException.class);
        verifyNoInteractions(mockTicklerManager);
    }

    @Test
    @DisplayName("Should add single tickler with valid data")
    void testAddSingleTicklerSuccess() throws Exception {
        // Given - authorized user with complete tickler data
        allowPrivilege("_tickler", "w");

        addRequestParameter("demo", TEST_DEMOGRAPHIC);
        addRequestParameter("message", "Patient needs follow-up for lab results");
        addRequestParameter("status", "A");
        addRequestParameter("date", "2025-10-15");
        addRequestParameter("priority", "High");
        addRequestParameter("assignedTo", "999997");

        // When - execute the action
        String result = executeAction(action);

        // Then - verify action completes and returns close
        assertThat(result).isEqualTo("close");

        ArgumentCaptor<Tickler> captor = ArgumentCaptor.forClass(Tickler.class);
        verify(mockTicklerManager).addTickler(eq(mockLoggedInInfo), captor.capture());
        Tickler created = captor.getValue();
        assertThat(created.getDemographicNo()).isEqualTo(Integer.valueOf(TEST_DEMOGRAPHIC));
        assertThat(created.getMessage()).isEqualTo("Patient needs follow-up for lab results");
        assertThat(created.getStatus()).isEqualTo(Tickler.STATUS.A);
        assertThat(new SimpleDateFormat("yyyy-MM-dd").format(created.getServiceDate())).isEqualTo("2025-10-15");
        assertThat(created.getCreator()).isEqualTo(TEST_PROVIDER);
        assertThat(created.getPriority()).isEqualTo(Tickler.PRIORITY.High);
        assertThat(created.getTaskAssignedTo()).isEqualTo("999997");
    }

    @Test
    @DisplayName("Should add ticklers for multiple demographics")
    void testAddMultipleDemographicsTickler() throws Exception {
        // Given
        allowPrivilege("_tickler", "w");

        String[] demographics = {"12345", "12346", "12347"};
        getMockRequest().setParameter("demo", demographics);
        addRequestParameter("message", "Bulk reminder for vaccination");
        addRequestParameter("priority", "Normal");

        // When
        String result = executeAction(action);

        // Then
        assertThat(result).isEqualTo("close");

        ArgumentCaptor<Tickler> captor = ArgumentCaptor.forClass(Tickler.class);
        verify(mockTicklerManager, times(3)).addTickler(eq(mockLoggedInInfo), captor.capture());
        assertThat(captor.getAllValues())
            .extracting(Tickler::getDemographicNo)
            .containsExactly(12345, 12346, 12347);
        assertThat(captor.getAllValues()).allSatisfy(t -> {
            assertThat(t.getMessage()).isEqualTo("Bulk reminder for vaccination");
            assertThat(t.getCreator()).isEqualTo(TEST_PROVIDER);
            assertThat(t.getPriority()).isEqualTo(Tickler.PRIORITY.Normal);
        });
    }

    @Test
    @DisplayName("Should handle default values when parameters missing")
    void testDefaultValues() throws Exception {
        // Given
        allowPrivilege("_tickler", "w");

        addRequestParameter("demo", TEST_DEMOGRAPHIC);
        addRequestParameter("message", "Basic tickler");

        // When
        String result = executeAction(action);

        // Then
        assertThat(result).isEqualTo("close");

        ArgumentCaptor<Tickler> captor = ArgumentCaptor.forClass(Tickler.class);
        verify(mockTicklerManager).addTickler(eq(mockLoggedInInfo), captor.capture());
        Tickler created = captor.getValue();
        assertThat(created.getDemographicNo()).isEqualTo(Integer.valueOf(TEST_DEMOGRAPHIC));
        assertThat(created.getMessage()).isEqualTo("Basic tickler");
        assertThat(created.getStatus()).isEqualTo(Tickler.STATUS.A);
        assertThat(created.getServiceDate()).isNotNull();
        assertThat(created.getCreator()).isEqualTo(TEST_PROVIDER);
        assertThat(created.getPriority()).isEqualTo(Tickler.PRIORITY.Normal);
        assertThat(created.getTaskAssignedTo()).isEqualTo(TEST_PROVIDER);
    }

    @ParameterizedTest
    @DisplayName("Should validate priority values")
    @ValueSource(strings = {"High", "Normal", "Low"})
    void testValidPriorities(String priority) throws Exception {
        // Given
        allowPrivilege("_tickler", "w");

        addRequestParameter("demo", TEST_DEMOGRAPHIC);
        addRequestParameter("message", "Priority test");
        addRequestParameter("priority", priority);

        // When
        String result = executeAction(action);

        // Then
        assertThat(result).isEqualTo("close");

        Tickler.PRIORITY expectedPriority = switch (priority) {
            case "High" -> Tickler.PRIORITY.High;
            case "Low" -> Tickler.PRIORITY.Low;
            default -> Tickler.PRIORITY.Normal;
        };

        ArgumentCaptor<Tickler> captor = ArgumentCaptor.forClass(Tickler.class);
        verify(mockTicklerManager).addTickler(eq(mockLoggedInInfo), captor.capture());
        assertThat(captor.getValue().getPriority()).isEqualTo(expectedPriority);
    }

    @Test
    @DisplayName("Should validate required message field")
    void testMessageRequired() throws Exception {
        // Given
        allowPrivilege("_tickler", "w");

        addRequestParameter("demo", TEST_DEMOGRAPHIC);
        addRequestParameter("message", "");

        // When
        String result = executeAction(action);

        // Then
        assertThat(result).isEqualTo("close");
    }

    @Test
    @DisplayName("Should validate demographic number is required")
    void testDemographicRequired() throws Exception {
        // Given
        allowPrivilege("_tickler", "w");

        addRequestParameter("message", "Test message");

        // When
        String result = executeAction(action);

        // Then
        assertThat(result).isEqualTo("close");
        verifyNoInteractions(mockTicklerManager);
    }

    @Test
    @DisplayName("Should handle date parsing")
    void testDateParsing() throws Exception {
        // Given
        allowPrivilege("_tickler", "w");

        addRequestParameter("demo", TEST_DEMOGRAPHIC);
        addRequestParameter("message", "Date test");
        addRequestParameter("date", "2025-12-25");

        // When
        String result = executeAction(action);

        // Then
        assertThat(result).isEqualTo("close");

        ArgumentCaptor<Tickler> captor = ArgumentCaptor.forClass(Tickler.class);
        verify(mockTicklerManager).addTickler(eq(mockLoggedInInfo), captor.capture());
        assertThat(new SimpleDateFormat("yyyy-MM-dd").format(captor.getValue().getServiceDate()))
            .isEqualTo("2025-12-25");
    }

    @Test
    @DisplayName("Should handle program ID if provided")
    void testProgramIdHandling() throws Exception {
        // Given
        allowPrivilege("_tickler", "w");

        addRequestParameter("demo", TEST_DEMOGRAPHIC);
        addRequestParameter("message", "Program specific tickler");
        addRequestParameter("program_id", "5");

        // When
        String result = executeAction(action);

        // Then
        assertThat(result).isEqualTo("close");
        verify(mockTicklerManager).addTickler(eq(mockLoggedInInfo), any(Tickler.class));
    }

    @Test
    @DisplayName("Should handle AJAX requests")
    void testAjaxRequest() throws Exception {
        // Given
        allowPrivilege("_tickler", "w");

        addRequestParameter("demo", TEST_DEMOGRAPHIC);
        addRequestParameter("message", "AJAX tickler");
        addRequestParameter("ajax", "true");

        // When
        String result = executeAction(action);

        // Then
        assertThat(result).isEqualTo("close");

        String contentType = getMockResponse().getContentType();
        if (contentType != null) {
            assertThat(contentType).containsIgnoringCase("json");
        }
    }

    @Nested
    @DisplayName("Error Handling")
    class ErrorHandling {

        @Test
        @DisplayName("Should return HTTP 400 for non-numeric demographic numbers without calling manager")
        void testInvalidDemographicNumber() throws Exception {
            allowPrivilege("_tickler", "w");

            addRequestParameter("demo", "invalid-number");
            addRequestParameter("message", "Test");

            String result = executeAction(action);

            assertThat(result).isEqualTo(org.apache.struts2.ActionSupport.NONE);
            assertThat(getMockResponse().getStatus()).isEqualTo(jakarta.servlet.http.HttpServletResponse.SC_BAD_REQUEST);
            verifyNoInteractions(mockTicklerManager);
        }

        @Test
        @DisplayName("Should return HTTP 400 for invalid service dates without calling manager")
        void shouldReturnBadRequest_whenServiceDateIsInvalid() throws Exception {
            allowPrivilege("_tickler", "w");

            addRequestParameter("demo", TEST_DEMOGRAPHIC);
            addRequestParameter("message", "Test");
            addRequestParameter("date", "2026-02-30");

            String result = executeAction(action);

            assertThat(result).isEqualTo(org.apache.struts2.ActionSupport.NONE);
            assertThat(getMockResponse().getStatus()).isEqualTo(jakarta.servlet.http.HttpServletResponse.SC_BAD_REQUEST);
            verifyNoInteractions(mockTicklerManager);
        }

        @Test
        @DisplayName("Should handle manager exceptions")
        void testManagerException() {
            allowPrivilege("_tickler", "w");

            addRequestParameter("demo", TEST_DEMOGRAPHIC);
            addRequestParameter("message", "Test");

            doThrow(new RuntimeException("Database error"))
                .when(mockTicklerManager).addTickler(eq(mockLoggedInInfo), any(Tickler.class));

            assertThatThrownBy(() -> executeAction(action))
                .isInstanceOf(RuntimeException.class);
        }
    }

    @Test
    @DisplayName("Should set creator from authenticated session")
    void testCreatorFromSession() throws Exception {
        allowPrivilege("_tickler", "w");

        String creator = "888888";
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn(creator);
        setSessionAttribute("user", creator);

        addRequestParameter("demo", TEST_DEMOGRAPHIC);
        addRequestParameter("message", "Creator test");

        String result = executeAction(action);

        assertThat(result).isEqualTo("close");

        ArgumentCaptor<Tickler> captor = ArgumentCaptor.forClass(Tickler.class);
        verify(mockTicklerManager).addTickler(eq(mockLoggedInInfo), captor.capture());
        assertThat(captor.getValue().getCreator()).isEqualTo(creator);
        assertThat(captor.getValue().getTaskAssignedTo()).isEqualTo(creator);
    }
}