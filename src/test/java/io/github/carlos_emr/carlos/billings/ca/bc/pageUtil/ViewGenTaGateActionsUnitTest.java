/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The gate half of the five BC Teleplan "generate TA" page gates. All five ask for {@code _admin.billing} write or
 * {@code _admin} write and fail with the same {@code SecurityException} message; they differ in one way:
 * {@link ViewGenTA2Action} first refuses anything but a POST with a 405 and {@code Allow: POST} (its page persists
 * Teleplan records), while {@link ViewGenTAS002Action}, {@link ViewGenTAS00ByOfficeNo2Action},
 * {@link ViewGenTAS012Action} and {@link ViewGenTAS222Action} have no method check at all (their pages only search
 * and list, and their forms are plain GET forms), so any method that holds the privilege is forwarded.
 *
 * <p>None of the five had a test. Only the gate is pinned here: what the page behind it does, and whether it
 * is right to ask for write rights to read a report, needs an end-to-end scenario, so nothing here fakes a DAO.
 * All values are made up.</p>
 */
@Tag("unit")
@Tag("billing")
class ViewGenTaGateActionsUnitTest extends CarlosUnitTestBase {

    private static final String DENIED = "missing required sec object (_admin.billing or _admin)";
    private static final String[] REFUSED_BY_THE_POST_GATE = {"GET", "HEAD", "PUT", "DELETE"};
    private static final String[] ANY_METHOD = {"GET", "POST", "HEAD", "PUT", "DELETE"};

    /** A gate to build after the mocks exist: the action reads its security manager when it is constructed. */
    private record Gate(String name, Supplier<ActionSupport> factory) {
        @Override
        public String toString() {
            return name;
        }
    }

    private SecurityInfoManager securityInfoManager;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<ServletActionContext> servletContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    static Stream<Gate> postGate() {
        return Stream.of(new Gate("ViewGenTA2Action", ViewGenTA2Action::new));
    }

    static Stream<Gate> viewGates() {
        return Stream.of(
                new Gate("ViewGenTAS002Action", ViewGenTAS002Action::new),
                new Gate("ViewGenTAS00ByOfficeNo2Action", ViewGenTAS00ByOfficeNo2Action::new),
                new Gate("ViewGenTAS012Action", ViewGenTAS012Action::new),
                new Gate("ViewGenTAS222Action", ViewGenTAS222Action::new));
    }

    static Stream<Gate> allGates() {
        return Stream.concat(postGate(), viewGates());
    }

    static Stream<Arguments> postGateWithEveryRefusedMethod() {
        return Stream.of(REFUSED_BY_THE_POST_GATE).map(method -> Arguments.of(new Gate("ViewGenTA2Action", ViewGenTA2Action::new), method));
    }

    static Stream<Arguments> viewGatesWithEveryMethod() {
        return viewGates().flatMap(gate -> Stream.of(ANY_METHOD).map(method -> Arguments.of(gate, method)));
    }

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        loggedInInfo = mock(LoggedInInfo.class);
        request = new MockHttpServletRequest("POST", "/carlos/billing/CA/BC/ViewGenTA");
        request.setContextPath("/carlos");
        response = new MockHttpServletResponse();

        servletContextMock = mockStatic(ServletActionContext.class);
        servletContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (servletContextMock != null) {
            servletContextMock.close();
        }
    }

    private void grant(String object, String level) {
        when(securityInfoManager.hasPrivilege(loggedInInfo, object, level, null)).thenReturn(true);
    }

    // ---- all five: the privilege -------------------------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @MethodSource("allGates")
    void shouldThrowSecurityException_whenNeitherAdminBillingNorAdminHoldsWrite(Gate gate) {
        // _billing write, and read on both admin objects, are not enough.
        grant("_billing", "w");
        grant("_admin.billing", "r");
        grant("_admin", "r");
        ActionSupport action = gate.factory().get();

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class).hasMessage(DENIED);

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_admin.billing", "w", null);
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_admin", "w", null);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("allGates")
    void shouldForwardToSuccess_whenOnlyAdminBillingWriteIsHeld(Gate gate) throws Exception {
        grant("_admin.billing", "w");

        assertThat(gate.factory().get().execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(response.getHeader("Allow")).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("allGates")
    void shouldForwardToSuccess_whenOnlyAdminWriteIsHeld(Gate gate) throws Exception {
        grant("_admin", "w");

        assertThat(gate.factory().get().execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(response.getHeader("Allow")).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("allGates")
    void shouldForwardToSuccess_whenBothAdminWritesAreHeld(Gate gate) throws Exception {
        grant("_admin.billing", "w");
        grant("_admin", "w");

        assertThat(gate.factory().get().execute()).isEqualTo(ActionSupport.SUCCESS);
    }

    // ---- ViewGenTA2Action: POST only, before the privilege ----------------------------------------------------

    @ParameterizedTest(name = "{0} refuses a {1}")
    @MethodSource("postGateWithEveryRefusedMethod")
    void shouldAnswer405WithAllowPost_forAnythingButAPost(Gate gate, String method) throws Exception {
        // Even a user who holds every privilege is refused first, and nobody is asked about a privilege.
        grant("_billing", "w");
        grant("_admin.billing", "w");
        grant("_admin", "w");
        request.setMethod(method);

        assertThat(gate.factory().get().execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(securityInfoManager);
    }

    @Test
    void shouldAnswer405RatherThanFailTheGate_whenAGetComesFromAUserWithNoPrivilege() throws Exception {
        request.setMethod("GET");

        assertThat(new ViewGenTA2Action().execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verifyNoInteractions(securityInfoManager);
    }

    @Test
    void shouldTreatALowerCasePostAsAPost_andForwardToSuccess() throws Exception {
        // The gate compares the method without regard to case: a servlet container may hand it a lower-case "post".
        grant("_admin.billing", "w");
        request.setMethod("post");

        assertThat(new ViewGenTA2Action().execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(response.getHeader("Allow")).isNull();
    }

    // ---- the four view gates: no method check ---------------------------------------------------------------

    @ParameterizedTest(name = "{0} forwards a {1}")
    @MethodSource("viewGatesWithEveryMethod")
    void shouldForwardToSuccessWithoutAMethodCheck_whenThePrivilegeIsHeld(Gate gate, String method) throws Exception {
        grant("_admin.billing", "w");
        request.setMethod(method);

        assertThat(gate.factory().get().execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(response.getHeader("Allow")).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("viewGates")
    void shouldStillRequireThePrivilege_whenAGetIsMade(Gate gate) {
        request.setMethod("GET");
        ActionSupport action = gate.factory().get();

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class).hasMessage(DENIED);
    }
}
