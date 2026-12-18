/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.lab.gate;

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

import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Seven lab "view" gates that check one privilege and forward to the page that shows (or, for two of them, can
 * change) lab data: {@code ViewCumulativeLabValues}, {@code ViewCumulativeLabValues3}, {@code ViewDemoSelect},
 * {@code ViewDisplayLabValue} and {@code ViewLabBcSearchReports} ask for {@code _lab} read; {@code ViewLabBcReport}
 * and {@code ViewLinkReq} ask for {@code _lab} write and, once past that, answer 405 to a request that carries one
 * of the parameters their page writes on but did not arrive as a POST.
 *
 * <p>None of the seven had a test. The page each forwards to is not rendered and nothing it writes is covered.
 * The write gates' trigger lists differ: {@code ViewLabBcReport} watches {@code submit}, {@code action},
 * {@code method}, {@code linkChoice}, {@code buttonAction}, {@code cmd_save}, {@code cmd_sign} and {@code viewed};
 * {@code ViewLinkReq} watches the first five and a non-empty {@code linkReqId}. All values are made up.</p>
 */
@Tag("unit")
@Tag("lab")
@Tag("security")
class LabViewGatesUnitTest extends CarlosUnitTestBase {

    private static final String[] NON_POST_METHODS = {"GET", "HEAD", "PUT", "DELETE"};
    private static final List<String> FIVE_COMMON = List.of("submit", "action", "method", "linkChoice", "buttonAction");

    /** A gate to build after the mocks exist: the gate reads its security manager when it is constructed. */
    private record Gate(String name, Supplier<ActionSupport> factory, List<String> triggers) {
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

    static Stream<Gate> readGates() {
        return Stream.of(
                new Gate("ViewCumulativeLabValues2Action", ViewCumulativeLabValues2Action::new, List.of()),
                new Gate("ViewCumulativeLabValues32Action", ViewCumulativeLabValues32Action::new, List.of()),
                new Gate("ViewDemoSelect2Action", ViewDemoSelect2Action::new, List.of()),
                new Gate("ViewDisplayLabValue2Action", ViewDisplayLabValue2Action::new, List.of()),
                new Gate("ViewLabBcSearchReports2Action", ViewLabBcSearchReports2Action::new, List.of()));
    }

    static Stream<Gate> writeGates() {
        return Stream.of(
                new Gate("ViewLabBcReport2Action", ViewLabBcReport2Action::new,
                        List.of("submit", "action", "method", "linkChoice", "buttonAction", "cmd_save", "cmd_sign", "viewed")),
                new Gate("ViewLinkReq2Action", ViewLinkReq2Action::new,
                        List.of("submit", "action", "method", "linkChoice", "buttonAction", "linkReqId")));
    }

    static Stream<Arguments> writeGatesWithEachTriggerAndEachNonPost() {
        return writeGates().flatMap(gate -> gate.triggers().stream().flatMap(trigger ->
                Stream.of(NON_POST_METHODS).map(method -> Arguments.of(gate, trigger, method))));
    }

    static Stream<Arguments> writeGatesWithEachTrigger() {
        return writeGates().flatMap(gate -> gate.triggers().stream().map(trigger -> Arguments.of(gate, trigger)));
    }

    static Stream<Arguments> writeGatesWithAnIdleParameter() {
        // Parameters the other write gate watches but this one does not, and one nobody watches.
        return Stream.of(
                Arguments.of(writeGates().findFirst().orElseThrow(), "linkReqId", "7"),
                Arguments.of(writeGates().findFirst().orElseThrow(), "demographic_no", "7"),
                Arguments.of(writeGates().skip(1).findFirst().orElseThrow(), "cmd_save", "1"),
                Arguments.of(writeGates().skip(1).findFirst().orElseThrow(), "cmd_sign", "1"),
                Arguments.of(writeGates().skip(1).findFirst().orElseThrow(), "viewed", "1"),
                Arguments.of(writeGates().skip(1).findFirst().orElseThrow(), "demographic_no", "7"));
    }

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        loggedInInfo = mock(LoggedInInfo.class);
        request = new MockHttpServletRequest("GET", "/carlos/lab/view");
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

    private void grant(String level) {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_lab", level, null)).thenReturn(true);
        request.setParameter("demographic_no", "42");
        request.setParameter("demographicNo", "42");
        request.setParameter("pid", "7");
        var links = createAndRegisterMock(io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7LinkDao.class);
        var link = new io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Link();
        link.setDemographicNo(42);
        org.mockito.Mockito.lenient().when(links.find(7)).thenReturn(link);
        org.mockito.Mockito.lenient().when(securityInfoManager.hasPrivilege(loggedInInfo, "_lab", level, "42")).thenReturn(true);
        org.mockito.Mockito.lenient().when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 42)).thenReturn(true);
    }

    // ---- the five read gates ---------------------------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @MethodSource("readGates")
    void shouldThrowSecurityException_whenLabReadIsMissing(Gate gate) {
        // Lab write, or another object's read, is not the privilege these pages ask for.
        grant("w");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", null)).thenReturn(true);
        ActionSupport action = gate.factory().get();

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_lab)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_lab", "r", null);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("readGates")
    void shouldForwardToSuccess_whenLabReadIsHeld(Gate gate) throws Exception {
        grant("r");

        assertThat(gate.factory().get().execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("readGates")
    void shouldForwardToSuccess_whenAMutationParameterArrivesInAGet(Gate gate) throws Exception {
        // A read gate has no method rule: the parameters the write gates watch mean nothing to it.
        grant("r");
        request.addParameter("submit", "1");
        request.addParameter("action", "save");

        assertThat(gate.factory().get().execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
    }

    // ---- the two write gates: the privilege ------------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @MethodSource("writeGates")
    void shouldThrowSecurityException_whenLabWriteIsMissing(Gate gate) {
        grant("r");
        ActionSupport action = gate.factory().get();

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_lab)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_lab", "w", null);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("writeGates")
    void shouldThrowSecurityExceptionInsteadOf405_whenALabWriteIsMissingAndAMutationParameterArrivesInAGet(Gate gate) {
        grant("r");
        request.addParameter("submit", "1");
        ActionSupport action = gate.factory().get();

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
    }

    // ---- the two write gates: the method rule ----------------------------------------------------------------

    @ParameterizedTest(name = "{0}: {1} by {2}")
    @MethodSource("writeGatesWithEachTriggerAndEachNonPost")
    void shouldAnswer405AndRenderNothing_whenAMutationParameterArrivesInANonPost(
            Gate gate, String trigger, String method) throws Exception {
        grant("w");
        request.setMethod(method);
        request.addParameter(trigger, "1");

        assertThat(gate.factory().get().execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
    }

    @ParameterizedTest(name = "{0}: {1}")
    @MethodSource("writeGatesWithEachTrigger")
    void shouldForwardToSuccess_whenAMutationParameterArrivesInAPost(Gate gate, String trigger) throws Exception {
        grant("w");
        request.setMethod("POST");
        request.addParameter(trigger, "1");

        assertThat(gate.factory().get().execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("writeGates")
    void shouldForwardToSuccess_whenNoMutationParameterArrivesInAGet(Gate gate) throws Exception {
        grant("w");

        assertThat(gate.factory().get().execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
    }

    @ParameterizedTest(name = "{0}: {1}={2}")
    @MethodSource("writeGatesWithAnIdleParameter")
    void shouldForwardToSuccess_whenOnlyAParameterThisGateDoesNotWatchArrivesInAGet(
            Gate gate, String name, String value) throws Exception {
        grant("w");
        request.addParameter(name, value);

        assertThat(gate.factory().get().execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
    }

    @ParameterizedTest(name = "{0}: {1}")
    @MethodSource("fiveCommonTriggers")
    void shouldAnswer405_whenAMutationParameterArrivesWithAnEmptyValue(Gate gate, String trigger) throws Exception {
        // The mere presence of the parameter counts, not its value.
        grant("w");
        request.addParameter(trigger, "");

        assertThat(gate.factory().get().execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
    }

    static Stream<Arguments> fiveCommonTriggers() {
        return writeGates().flatMap(gate -> FIVE_COMMON.stream().map(trigger -> Arguments.of(gate, trigger)));
    }

    @Test
    void shouldAnswer405_whenTheLinkRequestIdIsOnlyWhitespaceInAGet() throws Exception {
        // LinkReq.jsp takes its write path for any linkReqId that is not null and not of length 0 (so for " "
        // too), so the gate must count such an id as a trigger as well.
        grant("w");
        request.addParameter("linkReqId", " ");

        assertThat(new ViewLinkReq2Action().execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("writeGates")
    void shouldForwardToSuccess_whenAMutationParameterArrivesInALowerCasePost(Gate gate) throws Exception {
        // Today's behaviour, pinned as such: the method name is compared without regard to case. Whether a
        // lower-case method should be refused instead is a question for the maintainers, not a defect shown here.
        grant("w");
        request.setMethod("post");
        request.addParameter("submit", "1");

        assertThat(gate.factory().get().execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
    }

    @Test
    void shouldForwardToSuccess_whenTheLinkRequestIdIsEmptyInAGet() throws Exception {
        // ViewLinkReq's page writes only when linkReqId is non-empty, so an empty one is no trigger.
        grant("w");
        request.addParameter("linkReqId", "");

        assertThat(new ViewLinkReq2Action().execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
    }
}
