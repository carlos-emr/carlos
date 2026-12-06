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
 */
package io.github.carlos_emr.carlos.prescript.gate;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.util.stream.Stream;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Pins the security object and right that seventeen prescription view gates declare, and the
 * request-method rule of the two write gates that have one.
 *
 * <p>Each gate is driven with a security manager that grants only its declared object and right (at
 * the module level and, for the gates that authorise a named patient, at the patient level), and with
 * one that grants everything except them. The patient rules themselves (a patient must be named, the
 * patient-level right, access to the chart) are pinned for the patient gates in
 * {@code RxRequestedPatientAccessUnitTest}; this class pins what each gate asks for.</p>
 *
 * <p>The other eight prescription gates in this package ({@code ViewAddRxComment}, {@code ViewChartDrugProfile},
 * {@code ViewCompleteMedRec}, {@code ViewEditFavorites}, {@code ViewPreview2}, {@code ViewRenalDosing},
 * {@code ViewStaticScript}, {@code ViewUpdateForm}) each have their own {@code *2ActionUnitTest} and are
 * not repeated here.</p>
 */
@Tag("unit")
@Tag("prescript")
@Tag("security")
@DisplayName("Rx view gates: declared object and right")
class RxViewGateDeclarationsUnitTest {

    private static final int DEMOGRAPHIC_NO = 42;

    /** How the request must look to reach the gate's own check. */
    private enum Kind {
        /** A page that names a patient: the request carries a demographic number. */
        PATIENT,
        /** A page with no patient: a plain GET. */
        NONE,
        /** A write gate that also refuses any method but POST. */
        POST_ONLY
    }

    static Stream<Arguments> gates() {
        return Stream.of(
                Arguments.of(ViewDisplayMedHistory2Action.class, "_rx", "r", Kind.PATIENT),
                Arguments.of(ViewDisplayRxRecord2Action.class, "_rx", "r", Kind.NONE),
                Arguments.of(ViewDrugPrice2Action.class, "_rx", "r", Kind.NONE),
                Arguments.of(ViewInteractionDisplay2Action.class, "_rx", "r", Kind.PATIENT),
                Arguments.of(ViewLimitedUseCode2Action.class, "_rx", "r", Kind.NONE),
                Arguments.of(ViewListDrugs2Action.class, "_rx", "r", Kind.PATIENT),
                Arguments.of(ViewManagePharmacy22Action.class, "_rx", "w", Kind.PATIENT),
                Arguments.of(ViewPrint2Action.class, "_rx", "r", Kind.PATIENT),
                Arguments.of(ViewPrintDrugProfile22Action.class, "_rx", "r", Kind.PATIENT),
                Arguments.of(ViewSetDefaultAddr2Action.class, "_rx", "w", Kind.POST_ONLY),
                Arguments.of(ViewShowPreviousPrints2Action.class, "_rx", "r", Kind.PATIENT),
                Arguments.of(ViewSideLinksEditFavorites22Action.class, "_rx", "r", Kind.PATIENT),
                Arguments.of(ViewSideLinksNoEditFavorites2Action.class, "_rx", "r", Kind.PATIENT),
                Arguments.of(ViewSideLinksNoEditFavorites22Action.class, "_rx", "r", Kind.PATIENT),
                Arguments.of(ViewTopLinks2Action.class, "_newCasemgmt.doctorName", "r", Kind.NONE),
                Arguments.of(ViewUpdateHiddenResources2Action.class, "_rx", "w", Kind.POST_ONLY),
                // Pinned as it is: this gate asks _rx read, while the old ViewPharmacy page asked _rx write.
                // Whether the read right is intended is a question for the maintainers; see the pull request.
                Arguments.of(ViewViewPharmacy2Action.class, "_rx", "r", Kind.PATIENT));
    }

    static Stream<Arguments> patientGates() {
        return gates().filter(row -> row.get()[3] == Kind.PATIENT);
    }

    static Stream<Arguments> postOnlyGates() {
        return gates().filter(row -> row.get()[3] == Kind.POST_ONLY);
    }

    /** One request, a security manager and the static mocks the gates read. */
    private static final class Scenario implements AutoCloseable {
        final MockHttpServletRequest request;
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        final MockedStatic<ServletActionContext> servletContext = mockStatic(ServletActionContext.class);
        final MockedStatic<LoggedInInfo> loggedInInfoStatic = mockStatic(LoggedInInfo.class);

        Scenario(String method, Kind kind) {
            request = new MockHttpServletRequest(method, "/rx/view");
            if (kind == Kind.PATIENT) {
                request.addParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
            }
            servletContext.when(ServletActionContext::getRequest).thenReturn(request);
            servletContext.when(ServletActionContext::getResponse).thenReturn(response);
            loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), anyInt()))
                    .thenReturn(true);
        }

        /** Grants only one object and right, at the module level and for any named patient. */
        void grantOnly(String object, String right) {
            when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), isNull()))
                    .thenAnswer(call -> object.equals(call.getArgument(1)) && right.equals(call.getArgument(2)));
            when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), anyInt()))
                    .thenAnswer(call -> object.equals(call.getArgument(1)) && right.equals(call.getArgument(2)));
        }

        /** Grants every object and right except one, at the module level and for any named patient. */
        void grantEverythingBut(String object, String right) {
            when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), isNull()))
                    .thenAnswer(call -> !(object.equals(call.getArgument(1)) && right.equals(call.getArgument(2))));
            when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), anyInt()))
                    .thenAnswer(call -> !(object.equals(call.getArgument(1)) && right.equals(call.getArgument(2))));
        }

        /**
         * Grants the declared object and right for a named patient but refuses the module-level question
         * (no patient), the way a security manager may answer the two differently.
         */
        void grantOnlyForANamedPatient(String object, String right) {
            when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), isNull()))
                    .thenReturn(false);
            when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), anyInt()))
                    .thenAnswer(call -> object.equals(call.getArgument(1)) && right.equals(call.getArgument(2)));
        }

        ActionSupport newGate(Class<? extends ActionSupport> gate) throws Exception {
            return gate.getConstructor(SecurityInfoManager.class).newInstance(securityInfoManager);
        }

        @Override
        public void close() {
            loggedInInfoStatic.close();
            servletContext.close();
        }
    }

    private static String method(Kind kind) {
        return kind == Kind.POST_ONLY ? "POST" : "GET";
    }

    @ParameterizedTest(name = "{0} admits a caller granted only {1} {2}")
    @MethodSource("gates")
    @DisplayName("should admit the request when only the declared object and right are granted")
    void shouldAdmit_whenOnlyTheDeclaredObjectAndRightAreGranted(
            Class<? extends ActionSupport> gate, String object, String right, Kind kind) throws Exception {
        try (Scenario scenario = new Scenario(method(kind), kind)) {
            scenario.grantOnly(object, right);

            String result = scenario.newGate(gate).execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        }
    }

    @ParameterizedTest(name = "{0} refuses naming {1} when everything but {1} {2} is granted")
    @MethodSource("gates")
    @DisplayName("should refuse naming the declared object when any other object or right is granted")
    void shouldRefuseNamingTheObject_whenTheDeclaredPrivilegeIsMissing(
            Class<? extends ActionSupport> gate, String object, String right, Kind kind) throws Exception {
        try (Scenario scenario = new Scenario(method(kind), kind)) {
            scenario.grantEverythingBut(object, right);
            ActionSupport action = scenario.newGate(gate);

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (" + object + ")");
        }
    }

    @ParameterizedTest(name = "{0} refuses naming {1} when only the module-level question is refused")
    @MethodSource("patientGates")
    @DisplayName("should refuse naming the object when the module-level check refuses but the patient-level one grants")
    void shouldRefuseNamingTheObject_whenOnlyTheModuleLevelCheckRefuses(
            Class<? extends ActionSupport> gate, String object, String right, Kind kind) throws Exception {
        try (Scenario scenario = new Scenario(method(kind), kind)) {
            scenario.grantOnlyForANamedPatient(object, right);
            ActionSupport action = scenario.newGate(gate);

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (" + object + ")");
        }
    }

    @ParameterizedTest(name = "{0} answers 405 to a GET and asks for nothing more")
    @MethodSource("postOnlyGates")
    @DisplayName("should answer 405 when a write gate that is granted gets a GET")
    void shouldAnswer405_whenAGrantedWriteGateGetsAGet(
            Class<? extends ActionSupport> gate, String object, String right, Kind kind) throws Exception {
        try (Scenario scenario = new Scenario("GET", kind)) {
            scenario.grantOnly(object, right);

            String result = scenario.newGate(gate).execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        }
    }

    @ParameterizedTest(name = "{0} refuses a GET without the privilege rather than answering 405")
    @MethodSource("postOnlyGates")
    @DisplayName("should refuse for the privilege before it looks at the method")
    void shouldRefuseForThePrivilege_beforeLookingAtTheMethod(
            Class<? extends ActionSupport> gate, String object, String right, Kind kind) throws Exception {
        try (Scenario scenario = new Scenario("GET", kind)) {
            scenario.grantEverythingBut(object, right);
            ActionSupport action = scenario.newGate(gate);

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (" + object + ")");
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        }
    }

    @ParameterizedTest(name = "{0} admits a lower-case post")
    @MethodSource("postOnlyGates")
    @DisplayName("should admit a lower-case post, because the method is compared ignoring case")
    void shouldAdmitALowerCasePost_asTheMethodIsComparedIgnoringCase(
            Class<? extends ActionSupport> gate, String object, String right, Kind kind) throws Exception {
        try (Scenario scenario = new Scenario("post", kind)) {
            scenario.grantOnly(object, right);

            String result = scenario.newGate(gate).execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        }
    }
}
