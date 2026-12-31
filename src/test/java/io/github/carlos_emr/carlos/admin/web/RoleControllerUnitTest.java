/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.PMmodule.utility.RoleCache;
import io.github.carlos_emr.carlos.admin.service.PrivilegeChangeNotificationService;
import io.github.carlos_emr.carlos.admin.service.ProviderPrivilegeService;
import io.github.carlos_emr.carlos.admin.service.ProviderPrivilegeService.Outcome;
import io.github.carlos_emr.carlos.admin.service.ProviderPrivilegeService.PrivilegeGrant;
import io.github.carlos_emr.carlos.admin.service.ProviderPrivilegeService.PrivilegeRow;
import io.github.carlos_emr.carlos.admin.service.ProviderPrivilegeService.PrivilegeWriteResult;
import io.github.carlos_emr.carlos.admin.service.RoleCatalogueService;
import io.github.carlos_emr.carlos.admin.service.RoleCatalogueService.NameSearch;
import io.github.carlos_emr.carlos.admin.service.RoleCatalogueService.NameState;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.admin.web.RoleController.RoleNamePage;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("admin")
@Tag("security")
@DisplayName("Roles and their rights")
class RoleControllerUnitTest extends CarlosUnitTestBase {

    private static final String NAMES = "/admin/ProviderAddRole";
    private static final String SEARCH = NAMES + "Search";
    private static final String ADD_NAME = NAMES + "Add";
    private static final String RENAME = NAMES + "Save";
    private static final String RIGHTS = "/admin/ProviderPrivilege";
    private static final String ADD_RIGHTS = RIGHTS + "Add";
    private static final String UPDATE_RIGHT = RIGHTS + "Update";
    private static final String DELETE_RIGHT = RIGHTS + "Delete";
    private static final String IP = "192.0.2.10";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final RoleCatalogueService catalogue = mock(RoleCatalogueService.class);
    private final ProviderPrivilegeService privileges = mock(ProviderPrivilegeService.class);
    private final PrivilegeChangeNotificationService notices = mock(PrivilegeChangeNotificationService.class);
    private PageServletFixture servlet;
    private MockedStatic<RoleCache> cache;

    @BeforeEach
    void startServlet() {
        when(catalogue.names()).thenReturn(List.of("doctor", "nurse"));
        cache = mockStatic(RoleCache.class);
        servlet = PageServletFixture.with(rights, RoleController.class,
                () -> new RoleController(catalogue, privileges, notices, rights));
    }

    @AfterEach
    void stopServlet() {
        servlet.close();
        cache.close();
    }

    private void grant(String object, String... levels) {
        for (String level : levels) {
            when(rights.hasPrivilege(any(), eq(object), eq(level), isNull())).thenReturn(true);
        }
    }

    private MockHttpServletRequest request(String method, String address, Map<String, String> fields) {
        MockHttpServletRequest request = servlet.signedIn(method, address);
        request.setRemoteAddr(IP);
        request.setParameters(fields);
        return request;
    }

    private int status(String method, String address, Map<String, String> fields) throws Exception {
        return servlet.send(request(method, address, fields)).getStatus();
    }

    private static LoggedInInfo administrator() {
        return argThat(user -> "999998".equals(user.getLoggedInProviderNo()));
    }

    @Nested
    @DisplayName("Names")
    class Names {

        private static final Map<String, String> FORM = Map.of("role_name", "Care Team", "searchedName", "Care Team");

        private RoleNamePage shown(MockHttpServletRequest request) throws Exception {
            assertThat(servlet.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/admin/providerAddRole.jsp");
            return (RoleNamePage) request.getAttribute("rolePage");
        }

        @ParameterizedTest
        @ValueSource(strings = {"_admin", "_admin.userAdmin"})
        void shouldShowTheForm_withReadRights(String object) throws Exception {
            grant(object, "r");

            assertThat(shown(request("GET", NAMES, Map.of()))).isEqualTo(new RoleNamePage("",
                    "admin.provideraddrole.title2", false, false, false, List.of("doctor", "nurse")));
        }

        @ParameterizedTest
        @CsvSource({"added, msgAdded", "updated, msgUpdated"})
        void shouldSayWhatWasStored_afterAChange(String done, String message) throws Exception {
            grant("_admin", "r");
            MockHttpServletRequest request = request("GET", NAMES, Map.of());
            ChangeNotice.leave(request, RoleController.class, done, "Care Team");

            assertThat(shown(request)).isEqualTo(new RoleNamePage("Care Team", "admin.provideraddrole." + message, true, false,
                    false, List.of("doctor", "nurse")));
        }

        @Test
        void shouldReportNothing_forAResultInTheAddress() throws Exception {
            grant("_admin", "r");

            assertThat(shown(request("GET", NAMES, Map.of("done", "added", "role_name", "Care Team")))).isEqualTo(
                    new RoleNamePage("", "admin.provideraddrole.title2", false, false, false, List.of("doctor", "nurse")));
        }

        @ParameterizedTest
        @CsvSource({"TOO_SHORT, msgTypeRole, false, false", "FREE, msgNewRole, true, false",
                "EDITABLE, msgCanEdit, false, true", "BLOCKED, msgCannotSave, false, false"})
        void shouldOfferWhatTheNameIsGoodFor_afterASearch(NameState state, String message, boolean addable, boolean renamable)
                throws Exception {
            grant("_admin.userAdmin", "r", "w");
            when(catalogue.search(any(), eq("care team"), eq(true))).thenReturn(new NameSearch("Care Team", state));

            for (String method : new String[]{"GET", "POST"}) {
                assertThat(shown(request(method, SEARCH, Map.of("role_name", "care team")))).as(method)
                        .isEqualTo(new RoleNamePage("Care Team", "admin.provideraddrole." + message, false, addable, renamable,
                                List.of("doctor", "nurse")));
            }
        }

        @ParameterizedTest
        @EnumSource(NameState.class)
        void shouldOfferNoChange_toAReader(NameState state) throws Exception {
            grant("_admin", "r");
            when(catalogue.search(any(), any(), eq(false))).thenReturn(new NameSearch("Care Team", state));

            RoleNamePage page = shown(request("POST", SEARCH, Map.of("role_name", "Care Team")));

            assertThat(page.addable() || page.renamable()).isFalse();
        }

        @Test
        void shouldOfferNoChange_toAnAdministratorOfSingleSites() throws Exception {
            grant("_admin", "r", "w");
            when(catalogue.isSiteScoped(any())).thenReturn(true);
            when(catalogue.search(any(), any(), anyBoolean())).thenReturn(new NameSearch("Care Team", NameState.FREE));

            assertThat(shown(request("POST", SEARCH, Map.of("role_name", "Care Team"))).addable()).isFalse();

            verify(catalogue).search(administrator(), eq("Care Team"), eq(false));
        }

        @ParameterizedTest
        @ValueSource(strings = {"_admin", "_admin.userAdmin"})
        void shouldAddTheName_thatWasLookedUp(String object) throws Exception {
            grant(object, "w");
            when(catalogue.add(any(), any(), any())).thenReturn(true);

            MockHttpServletRequest request = request("POST", ADD_NAME, FORM);

            assertThat(servlet.send(request).getRedirectedUrl()).isEqualTo("/carlos" + NAMES);

            assertThat(ChangeNotice.take(request, RoleController.class))
                    .contains(new ChangeNotice("added", List.of("Care Team")));

            verify(catalogue).add(administrator(), eq("Care Team"), eq(IP));
            cache.verify(RoleCache::reload);
        }

        @Test
        void shouldAddNothing_whenTheNameWasChangedAfterTheSearch() throws Exception {
            grant("_admin", "w");

            RoleNamePage page = shown(request("POST", ADD_NAME, Map.of("role_name", "Other", "searchedName", "Care Team")));

            assertThat(page.message()).isEqualTo("admin.provideraddrole.msgCannotSave");
            assertThat(page.name()).isEqualTo("Other");
            verify(catalogue, never()).add(any(), any(), any());
        }

        @Test
        void shouldRenameTheRole_thatWasLookedUp() throws Exception {
            grant("_admin", "w");
            when(catalogue.rename(any(), any(), any(), any())).thenReturn(true);

            MockHttpServletRequest request = request("POST", RENAME, Map.of("role_name", "Intake", "searchedName", "Care Team"));

            assertThat(servlet.send(request).getRedirectedUrl()).isEqualTo("/carlos" + NAMES);

            assertThat(ChangeNotice.take(request, RoleController.class))
                    .contains(new ChangeNotice("updated", List.of("Intake")));

            verify(catalogue).rename(administrator(), eq("Care Team"), eq("Intake"), eq(IP));
            cache.verify(RoleCache::reload);
        }

        @ParameterizedTest
        @ValueSource(strings = {ADD_NAME, RENAME})
        void shouldKeepTheTypedName_whenItCannotBeStored(String address) throws Exception {
            grant("_admin", "w");

            assertThat(shown(request("POST", address, FORM))).isEqualTo(new RoleNamePage("Care Team",
                    "admin.provideraddrole.msgCannotSave", false, false, false, List.of("doctor", "nurse")));

            cache.verifyNoInteractions();
        }

        @Test
        void shouldAnswer403_whenTheServiceRefusesTheAdministrator() throws Exception {
            grant("_admin", "w");
            SecurityException refused = new SecurityException("missing required sec object (_admin or _admin.userAdmin)");
            when(catalogue.add(any(), any(), any())).thenThrow(refused);
            when(catalogue.rename(any(), any(), any(), any())).thenThrow(refused);

            assertThat(status("POST", ADD_NAME, FORM)).isEqualTo(403);
            assertThat(status("POST", RENAME, FORM)).isEqualTo(403);
        }

        @ParameterizedTest
        @ValueSource(strings = {ADD_NAME, RENAME})
        void shouldStoreNothing_withoutWriteRightsOrPost(String address) throws Exception {
            grant("_admin", "r");
            grant("_admin.userAdmin", "r");
            assertThat(status("POST", address, FORM)).isEqualTo(403);

            grant("_admin", "w");
            for (String method : new String[]{"GET", "HEAD", "PUT"}) {
                assertThat(status(method, address, FORM)).as(method).isEqualTo(405);
            }

            verifyNoInteractions(catalogue);
        }

        @ParameterizedTest
        @ValueSource(strings = {NAMES, SEARCH})
        void shouldRefuseThePage_withoutReadRights(String address) throws Exception {
            assertThat(status("GET", address, Map.of("role_name", "Care Team"))).isEqualTo(403);
            verifyNoInteractions(catalogue);
        }

        @Test
        void shouldRefuseAButtonOfAnOldPage_atTheAddressOfThePage() throws Exception {
            grant("_admin", "r", "w");

            assertThat(status("GET", NAMES, Map.of("submit", "Save", "action", "addCare Team"))).isEqualTo(400);
            assertThat(status("POST", NAMES, Map.of("submit", "Save", "action", "addCare Team"))).isEqualTo(405);

            verifyNoInteractions(catalogue);
        }
    }

    @Nested
    @DisplayName("Rights")
    class Rights {

        private static final Map<String, String> ROW = Map.of("roleUserGroup", "doctor", "objectName", "_edoc", "priority", "3",
                "privileger", "on", "privilegew", "on", "keyword", "doctor");
        private static final Map<String, String> TICKED = Map.of("roleUserGroup", "", "roleUserGroup1", " 101 ",
                "object$_edoc", "on", "privilege$_edoc$r", "on", "priority$_edoc", "0",
                // A row whose box is not ticked.
                "privilege$_edoc.misc$x", "on", "priority$_edoc.misc", "1");

        @BeforeEach
        void changeNothing() {
            PrivilegeWriteResult nothing = new PrivilegeWriteResult(List.of(), false);
            when(privileges.addPrivileges(any(), any(), any(), any())).thenReturn(nothing);
            when(privileges.updatePrivilege(any(), any(), any(), any(), any(), any())).thenReturn(nothing);
            when(privileges.deletePrivilege(any(), any(), any(), any())).thenReturn(nothing);
        }

        private Object resultsShown(MockHttpServletRequest request) throws Exception {
            assertThat(servlet.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/admin/providerPrivilege.jsp");
            return request.getAttribute("privilegeResults");
        }

        @ParameterizedTest
        @CsvSource({"_admin, GET", "_admin, POST", "_admin.userAdmin, GET", "_admin.userAdmin, POST"})
        void shouldShowTheList_withWriteRights(String object, String method) throws Exception {
            grant(object, "w");

            assertThat(resultsShown(request(method, RIGHTS, Map.of("keyword", "doctor", "search", "Filter")))).isNull();

            verifyNoInteractions(privileges, notices);
        }

        @Test
        void shouldAddTheTickedObjects_forTheChosenProvider() throws Exception {
            grant("_admin", "w");
            when(privileges.addPrivileges(any(), any(), any(), any())).thenReturn(new PrivilegeWriteResult(List.of(
                    new PrivilegeRow("101", "_edoc", "r", Outcome.ADDED),
                    new PrivilegeRow("101", "_<b>", "r", Outcome.NOT_ADDED)), true));

            assertThat(resultsShown(request("POST", ADD_RIGHTS, TICKED))).isEqualTo(List.of(
                    "Role/Obj/Rights 101/_edoc/r is added.", "Role/Obj/Rights 101/_<b>/r is NOT updated!!!"));

            verify(privileges).addPrivileges(administrator(), eq("101"), eq(List.of(new PrivilegeGrant("_edoc", "r", "0"))), eq(IP));
            verify(notices).privilegesChanged(eq("101"), administrator(), eq(IP));
        }

        @Test
        void shouldPreferTheRole_whenAProviderIsChosenToo() throws Exception {
            grant("_admin", "w");
            MockHttpServletRequest request = request("POST", ADD_RIGHTS, TICKED);
            request.setParameter("roleUserGroup", "nurse");

            servlet.send(request);

            verify(privileges).addPrivileges(any(), eq("nurse"), any(), any());
        }

        @Test
        void shouldTakeATypedObject_unlessItIsBlank() throws Exception {
            grant("_admin", "w");
            MockHttpServletRequest request = request("POST", ADD_RIGHTS, Map.of("roleUserGroup", "nurse",
                    "object$Name1", " _custom ", "privilege$Name1$x", "on", "priority$Name1", "2"));

            servlet.send(request);
            verify(privileges).addPrivileges(any(), any(), eq(List.of(new PrivilegeGrant("_custom", "x", "2"))), any());

            request = request("POST", ADD_RIGHTS, Map.of("roleUserGroup", "nurse", "object$Name1", "  "));
            servlet.send(request);
            verify(privileges).addPrivileges(any(), any(), eq(List.of()), any());
        }

        @Test
        void shouldUpdateTheRow_withTheTickedLetters() throws Exception {
            grant("_admin", "w");
            when(privileges.updatePrivilege(any(), any(), any(), any(), any(), any())).thenReturn(new PrivilegeWriteResult(
                    List.of(new PrivilegeRow("doctor", "_edoc", "rw", Outcome.UPDATED)), true));

            assertThat(resultsShown(request("POST", UPDATE_RIGHT, ROW)))
                    .isEqualTo(List.of("Role/Obj/Rights doctor/_edoc/rw is updated."));

            verify(privileges).updatePrivilege(administrator(), eq("doctor"), eq("_edoc"),
                    argThat(letters -> letters.length() == 2 && letters.contains("r") && letters.contains("w")), eq("3"), eq(IP));
            verify(notices).privilegesChanged(eq("doctor"), administrator(), eq(IP));
        }

        @Test
        void shouldDeleteTheRow_inTheLanguageOfTheUser() throws Exception {
            grant("_admin", "w");
            when(privileges.deletePrivilege(any(), any(), any(), any())).thenReturn(new PrivilegeWriteResult(
                    List.of(new PrivilegeRow("doctor", "_edoc", "r", Outcome.DELETED)), true));
            MockHttpServletRequest request = request("POST", DELETE_RIGHT, ROW);
            request.addPreferredLocale(Locale.FRENCH);

            assertThat(resultsShown(request)).isEqualTo(List.of("Role/Obj/Rights doctor/_edoc/r a été supprimé."));

            verify(privileges).deletePrivilege(administrator(), eq("doctor"), eq("_edoc"), eq(IP));
            verify(notices).privilegesChanged(eq("doctor"), administrator(), eq(IP));
        }

        @Test
        void shouldTellNobody_whenNoRowWasChanged() throws Exception {
            grant("_admin", "w");
            when(privileges.updatePrivilege(any(), any(), any(), any(), any(), any())).thenReturn(new PrivilegeWriteResult(
                    List.of(new PrivilegeRow("doctor", "_edoc", "rw", Outcome.NOT_UPDATED)), false));
            when(privileges.deletePrivilege(any(), any(), any(), any())).thenReturn(new PrivilegeWriteResult(
                    List.of(new PrivilegeRow("doctor", "_edoc", "", Outcome.NOT_DELETED)), false));

            assertThat(resultsShown(request("POST", UPDATE_RIGHT, ROW)))
                    .isEqualTo(List.of("Role/Obj/Rights doctor/_edoc/rw is NOT updated!!!"));
            assertThat(resultsShown(request("POST", DELETE_RIGHT, ROW)))
                    .isEqualTo(List.of("Role/Obj/Rights doctor/_edoc/ is NOT deleted!!!"));
            assertThat(resultsShown(request("POST", ADD_RIGHTS, TICKED))).isEqualTo(List.of());

            verifyNoInteractions(notices);
        }

        @Test
        void shouldAnswer403_whenTheRoleOrTheObjectIsOutOfReach() throws Exception {
            grant("_admin", "w");
            when(privileges.deletePrivilege(any(), any(), any(), any()))
                    .thenThrow(new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE));

            assertThat(status("POST", DELETE_RIGHT, ROW)).isEqualTo(403);

            verifyNoInteractions(notices);
        }

        /** Somebody who administers the users may look at the rights, but not change them. */
        @ParameterizedTest
        @ValueSource(strings = {ADD_RIGHTS, UPDATE_RIGHT, DELETE_RIGHT})
        void shouldChangeNothing_withoutWriteOnTheWholeAdministration(String address) throws Exception {
            grant("_admin.userAdmin", "r", "w");
            grant("_admin", "r");

            assertThat(status("POST", address, ROW)).isEqualTo(403);

            verifyNoInteractions(privileges, notices);
        }

        @ParameterizedTest
        @ValueSource(strings = {ADD_RIGHTS, UPDATE_RIGHT, DELETE_RIGHT})
        void shouldChangeNothing_forARequestThatIsNotPosted(String address) throws Exception {
            grant("_admin", "w");

            for (String method : new String[]{"GET", "HEAD", "PUT"}) {
                MockHttpServletResponse response = servlet.send(request(method, address, ROW));
                assertThat(response.getStatus()).as(method).isEqualTo(405);
                assertThat(response.getHeader("Allow")).isEqualTo("POST");
            }

            verifyNoInteractions(privileges, notices);
        }

        @Test
        void shouldRefuseThePage_withoutWriteRights() throws Exception {
            grant("_admin", "r");
            grant("_admin.userAdmin", "r");

            assertThat(status("GET", RIGHTS, Map.of())).isEqualTo(403);
        }

        /** Names that a button of an old page may still send to the address of the list. */
        @ParameterizedTest
        @CsvSource({"submit, Add", "submit, Delete", "submit, ''", "buttonUpdate, Update", "buttonUpdate, ''"})
        void shouldRefuseAChange_atTheAddressOfTheList(String button, String value) throws Exception {
            grant("_admin", "w");

            for (String method : new String[]{"GET", "POST"}) {
                assertThat(status(method, RIGHTS, Map.of(button, value, "roleUserGroup", "doctor", "objectName", "_edoc")))
                        .as(method).isEqualTo(400);
            }

            verifyNoInteractions(privileges, notices);
        }
    }
}
