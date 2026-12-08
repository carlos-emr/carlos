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
 * The gate half of four BC billing "mutation gate" actions: each refuses anything but a POST with a 405 and
 * {@code Allow: POST} before it asks about a privilege, then asks for a privilege, then forwards to the page that
 * does the write. Three ask for {@code _billing} write ({@link BillingDiagNewUpdate2Action},
 * {@link BillingCodeNewUpdate2Action}, {@link ViewBillingReferCodeUpdate2Action}); {@link ViewBillingDiagUpdate2Action}
 * takes {@code _admin.billing} write or {@code _admin} write.
 *
 * <p>None of the four had a test: {@code BcBillingAdminPageGatesUnitTest} builds its gates from an explicit class
 * list that does not include them. Only the gate is pinned here. The write itself happens in the page the gate
 * forwards to and needs an end-to-end scenario, so nothing here fakes a DAO or claims the write is covered.
 * All values are made up.</p>
 */
@Tag("unit")
@Tag("billing")
class BcBillingUpdateGateActionsUnitTest extends CarlosUnitTestBase {

    private static final String[] REFUSED_METHODS = {"GET", "HEAD", "PUT", "DELETE"};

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

    static Stream<Gate> billingWriteGates() {
        return Stream.of(
                new Gate("BillingDiagNewUpdate2Action", BillingDiagNewUpdate2Action::new),
                new Gate("BillingCodeNewUpdate2Action", BillingCodeNewUpdate2Action::new),
                new Gate("ViewBillingReferCodeUpdate2Action", ViewBillingReferCodeUpdate2Action::new));
    }

    static Stream<Gate> allGates() {
        return Stream.concat(billingWriteGates(),
                Stream.of(new Gate("ViewBillingDiagUpdate2Action", ViewBillingDiagUpdate2Action::new)));
    }

    static Stream<Arguments> everyGateWithEveryRefusedMethod() {
        return allGates().flatMap(gate -> Stream.of(REFUSED_METHODS).map(method -> Arguments.of(gate, method)));
    }

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        loggedInInfo = mock(LoggedInInfo.class);
        request = new MockHttpServletRequest("POST", "/carlos/billing/CA/BC/update");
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

    // ---- every gate: the method check -------------------------------------------------------------------------

    @ParameterizedTest(name = "{0} refuses a {1}")
    @MethodSource("everyGateWithEveryRefusedMethod")
    void shouldAnswer405WithAllowPost_forAnythingButAPost(Gate gate, String method) throws Exception {
        grant("_billing", "w");
        grant("_admin.billing", "w");
        grant("_admin", "w");
        request.setMethod(method);

        assertThat(gate.factory().get().execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        // The method is refused before anyone is asked about a privilege, even a user who holds every one.
        verifyNoInteractions(securityInfoManager);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("allGates")
    void shouldTreatALowerCasePostAsAPost_andForwardToSuccess(Gate gate) throws Exception {
        // HTTP method names are case-sensitive on the wire, but a servlet container may hand the action a
        // lower-case "post"; the gates compare without regard to case, so it is neither refused with a 405 nor
        // skipped past the privilege check (the user here holds the privilege each gate asks for).
        grant("_billing", "w");
        grant("_admin.billing", "w");
        request.setMethod("post");

        assertThat(gate.factory().get().execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(response.getHeader("Allow")).isNull();
    }

    // ---- the three _billing write gates -----------------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @MethodSource("billingWriteGates")
    void shouldThrowSecurityException_whenAPostLacksBillingWrite(Gate gate) {
        ActionSupport action = gate.factory().get();

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_billing)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_billing", "w", null);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("billingWriteGates")
    void shouldThrowSecurityException_whenAPostHoldsOnlyOtherObjectsOrOnlyRead(Gate gate) {
        grant("_billing", "r");
        grant("_admin.billing", "w");
        grant("_admin", "w");
        ActionSupport action = gate.factory().get();

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_billing)");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("billingWriteGates")
    void shouldForwardToSuccess_whenAPostHoldsBillingWrite(Gate gate) throws Exception {
        grant("_billing", "w");

        assertThat(gate.factory().get().execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(response.getHeader("Allow")).isNull();
    }

    // ---- ViewBillingDiagUpdate2Action: _admin.billing write or _admin write ------------------------------------

    @Test
    void shouldThrowSecurityException_whenAPostHoldsNeitherAdminBillingNorAdminWrite() {
        // Holding _billing write, or only read on the two admin objects, is not enough for this page.
        grant("_billing", "w");
        grant("_admin.billing", "r");
        grant("_admin", "r");
        ViewBillingDiagUpdate2Action action = new ViewBillingDiagUpdate2Action();

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.billing or _admin)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_admin.billing", "w", null);
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_admin", "w", null);
    }

    @Test
    void shouldForwardToSuccess_whenAPostHoldsAdminBillingWriteAlone() throws Exception {
        grant("_admin.billing", "w");

        assertThat(new ViewBillingDiagUpdate2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
    }

    @Test
    void shouldForwardToSuccess_whenAPostHoldsAdminWriteAlone() throws Exception {
        grant("_admin", "w");

        assertThat(new ViewBillingDiagUpdate2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
    }
}
