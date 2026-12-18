/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.demographic.gate;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.function.Function;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * The privilege each of twenty demographic "view" gates asks for: the security object, the right, and the
 * message of the refusal. Each gate is its own class with no shared base; it takes the logged-in user from the
 * request, asks {@link SecurityInfoManager#hasPrivilege} for one object and one right, throws
 * {@code SecurityException("missing required sec object (<object>)")} without it, and otherwise answers
 * {@code success}, the result that shows the page behind it.
 *
 * <p>These pages show patient data (the audit trail, the printed record, search results, the cohort and
 * health-care-team views), so which right opens each one is what this pins. The refusal of a request with no
 * logged-in user is pinned for the same classes by {@code DemographicLoggedInInfoSessionGuard2ActionUnitTest}, which
 * never reaches the privilege; the four print-label gates, the label-setting and enrollment-history gates and
 * {@code ViewZdemographicFullTitleSearch2Action} are not in this table. All values are made up.</p>
 */
@DisplayName("Demographic view gate declarations")
@Tag("unit")
@Tag("demographic")
class DemographicViewGateDeclarationsUnitTest extends CarlosUnitTestBase {

    /** One gate: how to build it, and the one object and right it asks for. */
    private record Gate(String name, Function<SecurityInfoManager, ActionSupport> factory, String object,
                        String right) {
        boolean patientScoped() {
            return switch (name) {
                case "ViewDemographicAudit", "ViewDisplayHealthCareTeam", "ViewManageHealthCareTeam",
                        "ViewDisplayFirstNationsModule", "ViewManageFirstNationsModule" -> true;
                default -> false;
            };
        }

        @Override
        public String toString() {
            return name + " (" + object + " " + right + ")";
        }
    }

    private static final String DEMOGRAPHIC = "_demographic";
    private static final String SEARCH = "_search";

    static Stream<Gate> gates() {
        return Stream.of(
                // _demographic write
                new Gate("ViewAddDemoToPatientSet", ViewAddDemoToPatientSet2Action::new, DEMOGRAPHIC, "w"),
                new Gate("ViewAddNewDemographicSwipe", ViewAddNewDemographicSwipe2Action::new, DEMOGRAPHIC, "w"),
                new Gate("ViewDemographicAddARecordHtm", ViewDemographicAddARecordHtm2Action::new, DEMOGRAPHIC, "w"),
                new Gate("ViewDemographicCohort", ViewDemographicCohort2Action::new, DEMOGRAPHIC, "w"),
                new Gate("ViewManageFirstNationsModule", ViewManageFirstNationsModule2Action::new, DEMOGRAPHIC, "w"),
                // The gate asks write; the page's earlier inline check asked read. This row pins the gate as it is.
                new Gate("ViewManageHealthCareTeam", ViewManageHealthCareTeam2Action::new, DEMOGRAPHIC, "w"),
                // _demographic read
                new Gate("ViewContact", ViewContact2Action::new, DEMOGRAPHIC, "r"),
                new Gate("ViewContactSearch", ViewContactSearch2Action::new, DEMOGRAPHIC, "r"),
                new Gate("ViewDemographicAudit", ViewDemographicAudit2Action::new, DEMOGRAPHIC, "r"),
                new Gate("ViewDemographicEditDemographicJs", ViewDemographicEditDemographicJs2Action::new, DEMOGRAPHIC, "r"),
                new Gate("ViewDemographicPrintDemographic", ViewDemographicPrintDemographic2Action::new, DEMOGRAPHIC, "r"),
                new Gate("ViewDisplayFirstNationsModule", ViewDisplayFirstNationsModule2Action::new, DEMOGRAPHIC, "r"),
                new Gate("ViewDisplayHealthCareTeam", ViewDisplayHealthCareTeam2Action::new, DEMOGRAPHIC, "r"),
                new Gate("ViewPrintEnvelope", ViewPrintEnvelope2Action::new, DEMOGRAPHIC, "r"),
                new Gate("ViewProContact", ViewProContact2Action::new, DEMOGRAPHIC, "r"),
                new Gate("ViewProContactSearch", ViewProContactSearch2Action::new, DEMOGRAPHIC, "r"),
                new Gate("ViewProfessionalSpecialistSearch", ViewProfessionalSpecialistSearch2Action::new, DEMOGRAPHIC, "r"),
                new Gate("ViewZdemographicSwipe", ViewZdemographicSwipe2Action::new, DEMOGRAPHIC, "r"),
                // _search read
                new Gate("ViewDemographicSearch2ReportResults", ViewDemographicSearch2ReportResults2Action::new, SEARCH, "r"),
                new Gate("ViewSearch", ViewSearch2Action::new, SEARCH, "r"));
    }

    private SecurityInfoManager securityInfoManager;
    private LoggedInInfo loggedInInfo;
    private MockedStatic<ServletActionContext> servletContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        loggedInInfo = mock(LoggedInInfo.class);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/demographic/view");

        request.setParameter("demographic_no", "42");
        request.setParameter("demographicNo", "42");
        request.setParameter("demo", "42");
        servletContextMock = mockStatic(ServletActionContext.class);
        servletContextMock.when(ServletActionContext::getRequest).thenReturn(request);

        // These gates take the user through the form that refuses an absent login; the stub stands for a user who is in.
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.requireLoggedInInfoFromSession(any(HttpServletRequest.class)))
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

    @ParameterizedTest(name = "{0}")
    @MethodSource("gates")
    void shouldForwardToSuccess_whenTheUserHoldsTheDeclaredRight(Gate gate) throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, gate.object(), gate.right(), null)).thenReturn(true);

        if (gate.patientScoped()) {
            when(securityInfoManager.hasPrivilege(loggedInInfo, gate.object(), gate.right(), "42")).thenReturn(true);
            when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 42)).thenReturn(true);
        }
        assertThat(gate.factory().apply(securityInfoManager).execute()).isEqualTo(ActionSupport.SUCCESS);
        if (gate.patientScoped()) {
            verify(securityInfoManager).hasPrivilege(loggedInInfo, gate.object(), gate.right(), "42");
            verify(securityInfoManager).isAllowedAccessToPatientRecord(loggedInInfo, 42);
        }

        // One question, about this user, this object and this right, and about no patient.
        verify(securityInfoManager).hasPrivilege(loggedInInfo, gate.object(), gate.right(), null);
        verifyNoMoreInteractions(securityInfoManager);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("gates")
    void shouldThrowSecurityException_whenTheUserHoldsNothing(Gate gate) {
        ActionSupport action = gate.factory().apply(securityInfoManager);

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (" + gate.object() + ")");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, gate.object(), gate.right(), null);
        verifyNoMoreInteractions(securityInfoManager);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("gates")
    void shouldThrowSecurityException_whenTheUserHoldsEveryOtherObjectAndRight(Gate gate) {
        // The user may do everything the page does not ask for: the other right on the same object, and both
        // rights on the other object. Only the declared pair is withheld, so a gate that asked for anything
        // else would let this user in.
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), isNull()))
                .thenAnswer(call -> !(gate.object().equals(call.getArgument(1))
                        && gate.right().equals(call.getArgument(2))));
        ActionSupport action = gate.factory().apply(securityInfoManager);

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (" + gate.object() + ")");
    }
}
