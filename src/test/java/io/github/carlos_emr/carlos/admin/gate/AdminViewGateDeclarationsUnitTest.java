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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.admin.gate;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import jakarta.servlet.http.HttpServletRequest;

import java.util.ArrayList;
import java.util.List;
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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Pins the security object and right that each of twenty-one administration view gates declares
 * (the {@code admin/View*} routes in {@code admin/gate}), and that a gate with several objects
 * accepts any one of them.
 *
 * <p>Each gate is driven with a security manager that grants only one accepted object and the
 * declared right, with one that grants nothing, with one that grants everything except the accepted
 * objects at the declared right, and with one that grants only the other right on an accepted object.
 * A gate has no request-method rule: it is also driven with a POST. {@code ViewProviderUpdateProvider}
 * is not covered here: its gate is being rewritten in a separate change.</p>
 *
 * <p>This class pins the gates as they are. Two of them differ from the check on the page they open
 * (see the pull request description): {@code ViewProviderSearchRecordsHtm} asks plain read where its page
 * asks {@code *}, and {@code ViewLookupListsIndex} asks write on {@code _admin} where its page asks write
 * on {@code _admin.*} inside a reversed tag.</p>
 */
@Tag("unit")
@Tag("security")
@DisplayName("Administration view gates: declared objects and right")
class AdminViewGateDeclarationsUnitTest {

    /** The fourteen objects {@code ViewAdmin} accepts, any one at read. */
    private static final String[] VIEW_ADMIN_OBJECTS = {
            "_admin", "_admin.userAdmin", "_admin.schedule", "_admin.billing", "_admin.invoices",
            "_admin.resource", "_admin.reporting", "_admin.backup", "_admin.messenger", "_admin.eform",
            "_admin.encounter", "_admin.misc", "_admin.flowsheet",
            "_admin.systemMessage", "_admin.issueEditor", "_admin.programs"};

    /** One gate: the class, the right it asks and the objects it accepts (any one of them). */
    private record Gate(Class<? extends ActionSupport> type, String right, String... objects) {
        String refusalMessage() {
            return "missing required sec object (" + String.join(" or ", objects) + ")";
        }

        String otherRight() {
            return "r".equals(right) ? "w" : "r";
        }
    }

    private static List<Gate> gateList() {
        return List.of(
                new Gate(ViewAddQueue2Action.class, "r", "_admin"),
                new Gate(ViewAdmin2Action.class, "r", VIEW_ADMIN_OBJECTS),
                new Gate(ViewAdminBackupDownload2Action.class, "r", "_admin", "_admin.backup"),
                new Gate(ViewApiClients2Action.class, "r", "_admin"),
                new Gate(ViewClinicNbrManage2Action.class, "r", "_admin"),
                new Gate(ViewConfigureFax2Action.class, "w", "_admin.fax"),
                new Gate(ViewEformReportTool2Action.class, "w", "_admin", "_admin.reporting"),
                new Gate(ViewJobTypes2Action.class, "r", "_admin"),
                new Gate(ViewJobs2Action.class, "r", "_admin"),
                new Gate(ViewKeygenKeyManager2Action.class, "w", "_admin"),
                new Gate(ViewLookupListsIndex2Action.class, "w", "_admin"),
                new Gate(ViewLookupListsLookupList2Action.class, "w", "_admin"),
                new Gate(ViewLookupListsManageLookupLists2Action.class, "w", "_admin"),
                new Gate(ViewLotNrAddRecordHtm2Action.class, "w", "_admin"),
                new Gate(ViewLotNrDeleteRecordHtm2Action.class, "w", "_admin"),
                new Gate(ViewLotNrSearchRecordsHtm2Action.class, "w", "_admin"),
                new Gate(ViewManageFaxes2Action.class, "r", "_admin", "_admin.fax"),
                new Gate(ViewOscarLogging2Action.class, "r", "_admin", "_admin.reporting"),
                new Gate(ViewProviderAddARecordHtm2Action.class, "r", "_admin", "_admin.userAdmin"),
                new Gate(ViewProviderSearchRecordsHtm2Action.class, "r", "_admin", "_admin.userAdmin"),
                new Gate(ViewUsageReport2Action.class, "r", "_admin", "_admin.reporting"));
    }

    /** One row per gate. */
    static Stream<Arguments> gates() {
        return gateList().stream().map(gate -> Arguments.of(gate.type().getSimpleName(), gate));
    }

    /** One row per gate and accepted object. */
    static Stream<Arguments> gateObjects() {
        List<Arguments> rows = new ArrayList<>();
        for (Gate gate : gateList()) {
            for (String object : gate.objects()) {
                rows.add(Arguments.of(gate.type().getSimpleName(), object, gate));
            }
        }
        return rows.stream();
    }

    /** One request, a security manager and the static mocks the gates read. */
    private static final class Scenario implements AutoCloseable {
        final MockHttpServletRequest request;
        final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        final MockedStatic<ServletActionContext> servletContext = mockStatic(ServletActionContext.class);
        final MockedStatic<SpringUtils> springUtils = mockStatic(SpringUtils.class);
        final MockedStatic<LoggedInInfo> loggedInInfoStatic = mockStatic(LoggedInInfo.class);

        Scenario(String method) {
            request = new MockHttpServletRequest(method, "/admin/view");
            servletContext.when(ServletActionContext::getRequest).thenReturn(request);
            servletContext.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());
            springUtils.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(securityInfoManager);
            loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
        }

        /** Grants exactly one object at exactly one right. */
        void grantOnly(String object, String right) {
            when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), anyString(), anyString(), isNull()))
                    .thenAnswer(call -> object.equals(call.getArgument(1)) && right.equals(call.getArgument(2)));
        }

        /** Grants nothing. */
        void grantNothing() {
            when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), anyString(), anyString(), isNull()))
                    .thenReturn(false);
        }

        /** Grants every object and right except the given objects at the given right. */
        void grantEverythingBut(List<String> objects, String right) {
            when(securityInfoManager.hasPrivilege(nullable(LoggedInInfo.class), anyString(), anyString(), isNull()))
                    .thenAnswer(call -> !(objects.contains(call.<String>getArgument(1))
                            && right.equals(call.getArgument(2))));
        }

        ActionSupport newGate(Class<? extends ActionSupport> type) throws Exception {
            return type.getDeclaredConstructor().newInstance();
        }

        @Override
        public void close() {
            loggedInInfoStatic.close();
            springUtils.close();
            servletContext.close();
        }
    }

    @ParameterizedTest(name = "{0} admits a caller granted only {1} at its right")
    @MethodSource("gateObjects")
    @DisplayName("should admit the request when any one accepted object is granted at the declared right")
    void shouldAdmit_whenOneAcceptedObjectIsGrantedAtTheDeclaredRight(String name, String object, Gate gate)
            throws Exception {
        try (Scenario scenario = new Scenario("GET")) {
            scenario.grantOnly(object, gate.right());

            String result = scenario.newGate(gate.type()).execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        }
    }

    @ParameterizedTest(name = "{0} admits a POST as well as a GET")
    @MethodSource("gates")
    @DisplayName("should admit a POST too, because a view gate has no request-method rule")
    void shouldAdmitAPost_whenTheDeclaredPrivilegeIsGranted(String name, Gate gate) throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly(gate.objects()[0], gate.right());

            String result = scenario.newGate(gate.type()).execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        }
    }

    @ParameterizedTest(name = "{0} refuses naming its objects when nothing is granted")
    @MethodSource("gates")
    @DisplayName("should refuse naming every accepted object when nothing is granted")
    void shouldRefuseNamingTheObjects_whenNothingIsGranted(String name, Gate gate) throws Exception {
        try (Scenario scenario = new Scenario("GET")) {
            scenario.grantNothing();
            ActionSupport action = scenario.newGate(gate.type());

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(gate.refusalMessage());
        }
    }

    @ParameterizedTest(name = "{0} refuses when everything but its objects at {1} is granted")
    @MethodSource("gates")
    @DisplayName("should refuse when every other object and right is granted")
    void shouldRefuse_whenEveryOtherObjectAndRightIsGranted(String name, Gate gate) throws Exception {
        try (Scenario scenario = new Scenario("GET")) {
            scenario.grantEverythingBut(List.of(gate.objects()), gate.right());
            ActionSupport action = scenario.newGate(gate.type());

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(gate.refusalMessage());
        }
    }

    @ParameterizedTest(name = "{0} refuses a caller granted only the other right on {1}")
    @MethodSource("gateObjects")
    @DisplayName("should refuse when an accepted object is granted at the other right only")
    void shouldRefuse_whenAnAcceptedObjectIsGrantedAtTheOtherRightOnly(String name, String object, Gate gate)
            throws Exception {
        try (Scenario scenario = new Scenario("GET")) {
            scenario.grantOnly(object, gate.otherRight());
            ActionSupport action = scenario.newGate(gate.type());

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(gate.refusalMessage());
        }
    }
}
