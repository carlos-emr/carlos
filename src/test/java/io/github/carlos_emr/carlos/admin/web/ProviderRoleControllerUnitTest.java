/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.admin.service.PrimaryRoleProgramResolver;
import io.github.carlos_emr.carlos.admin.service.PrivilegeChangeNotificationService;
import io.github.carlos_emr.carlos.admin.service.ProviderRoleListLoader;
import io.github.carlos_emr.carlos.admin.service.ProviderRoleListLoader.ProviderRoleList;
import io.github.carlos_emr.carlos.admin.service.ProviderRoleUpdateService;
import io.github.carlos_emr.carlos.admin.service.ProviderRoleUpdateService.Assignment;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("admin")
@Tag("security")
@DisplayName("Roles of the providers")
class ProviderRoleControllerUnitTest extends CarlosUnitTestBase {
    private static final String LIST = "/admin/ProviderRole";
    private static final String ADD = LIST + "Add";
    private static final String UPDATE = LIST + "Update";
    private static final String DELETE = LIST + "Delete";
    private static final String SET_PRIMARY = LIST + "SetPrimary";
    private static final String IP = "192.0.2.10";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ProviderRoleListLoader loader = mock(ProviderRoleListLoader.class);
    private final ProviderRoleUpdateService changes = mock(ProviderRoleUpdateService.class);
    private final PrimaryRoleProgramResolver programs = mock(PrimaryRoleProgramResolver.class);
    private final PrivilegeChangeNotificationService notices = mock(PrivilegeChangeNotificationService.class);
    private final ProviderRoleList list = new ProviderRoleList("", List.of(), List.of(), true, List.of());
    private PageServletFixture servlet;

    @BeforeEach
    void startServlet() {
        grant("_admin.userAdmin", "r", "w");
        when(programs.resolve(any())).thenReturn(10016L);
        when(loader.load(any(), any(), any())).thenReturn(list);
        servlet = PageServletFixture.with(rights, ProviderRoleController.class,
                () -> new ProviderRoleController(loader, changes, programs, notices));
    }

    @AfterEach
    void stopServlet() {
        servlet.close();
    }

    private void grant(String object, String... levels) {
        for (String level : levels) {
            when(rights.hasPrivilege(any(), eq(object), eq(level), isNull())).thenReturn(true);
        }
    }

    /** A request with every field that the forms of the page send. */
    private MockHttpServletRequest request(String method, String address) {
        MockHttpServletRequest request = servlet.signedIn(method, address);
        request.setRemoteAddr(IP);
        request.setParameters(Map.of("providerId", "200", "roleId", "77", "roleOld", "nurse", "roleNew", "doctor",
                "primaryRoleProvider", "200", "primaryRoleRole", "doctor"));
        return request;
    }

    private static LoggedInInfo administrator() {
        return argThat(user -> "999998".equals(user.getLoggedInProviderNo()));
    }

    /** Sends a form, which leads back to the list, and tells what the list will report. */
    private ChangeNotice noticeOf(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = servlet.send(request);
        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl()).startsWith("/carlos/admin/ProviderRole").doesNotContain("doctor", "200");
        return ChangeNotice.take(request, ProviderRoleController.class).orElseThrow();
    }

    private static ChangeNotice notice(String code, String role) {
        return new ChangeNotice(code, List.of(role, "200"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldShowTheList_withReadRights(String method) throws Exception {
        when(rights.hasPrivilege(any(), any(), eq("w"), isNull())).thenReturn(false);
        MockHttpServletRequest request = servlet.signedIn(method, LIST);
        request.setParameter("keyword", "FAKE, Ann");
        request.setParameter("search", "Filter");

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/admin/providerRole.jsp");

        verify(loader).load(administrator(), eq("FAKE, Ann"), eq(10016L));
        assertThat(request.getAttribute("roleList")).isSameAs(list);
        assertThat(request.getAttribute("roleResult")).isNull();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"added|Role <b> is added. (200)", "notAdded|Role <b> is NOT added!!! (200)",
            "held|The provider holds the role <b> already. Nothing was changed. (200)",
            "updated|Role <b> is updated. (200)", "notUpdated|Role <b> is NOT updated!!! (200)",
            "deleted|Role <b> is deleted. (200)", "notDeleted|Role <b> is NOT deleted!!! (200)"})
    void shouldSayWhatWasDone_afterAStep(String done, String text) throws Exception {
        MockHttpServletRequest request = servlet.signedIn("GET", LIST);
        ChangeNotice.leave(request, ProviderRoleController.class, done, "<b>", "200");

        servlet.send(request);

        assertThat(request.getAttribute("roleResult")).isEqualTo(text);

        MockHttpServletRequest again = servlet.signedIn("GET", LIST);
        again.setSession(request.getSession());
        servlet.send(again);
        assertThat(again.getAttribute("roleResult")).as("only once").isNull();
    }

    @Test
    void shouldSayNothing_forAResultInTheAddress() throws Exception {
        MockHttpServletRequest request = servlet.signedIn("GET", LIST);
        request.setParameters(Map.of("done", "added", "role", "doctor", "provider", "200"));

        assertThat(servlet.send(request).getStatus()).isEqualTo(200);

        assertThat(request.getAttribute("roleResult")).isNull();
    }

    @Test
    void shouldAddTheRole_andReturnToThePlaceInTheList() throws Exception {
        when(changes.add(any(), any(), any(), any(), any())).thenReturn(Assignment.STORED);
        MockHttpServletRequest request = request("POST", ADD);
        request.setParameter("keyword", "FAKE & Co");
        request.setParameter("scrollPosition", "120.5");

        assertThat(servlet.send(request).getRedirectedUrl())
                .isEqualTo("/carlos/admin/ProviderRole?keyword=FAKE+%26+Co&scrollPosition=120.5");
        assertThat(ChangeNotice.take(request, ProviderRoleController.class)).contains(notice("added", "doctor"));

        verify(changes).add(administrator(), eq("200"), eq("doctor"), eq(10016L), eq(IP));
    }

    @Test
    void shouldAddTheRole_whateverTheRowOfTheButtonHolds() throws Exception {
        when(changes.add(any(), any(), any(), any(), any())).thenReturn(Assignment.STORED);
        for (String row : new String[]{"", "not-a-number", "90"}) {
            MockHttpServletRequest request = request("POST", ADD);
            request.setParameter("roleId", row);

            assertThat(noticeOf(request)).isEqualTo(notice("added", "doctor"));
        }
    }

    @Test
    void shouldSayThatTheProviderHasTheRole_whenItIsAddedAgain() throws Exception {
        when(changes.add(any(), any(), any(), any(), any())).thenReturn(Assignment.HELD_ALREADY);

        assertThat(noticeOf(request("POST", ADD))).isEqualTo(notice("held", "doctor"));
    }

    @ParameterizedTest
    @CsvSource({"STORED, updated", "HELD_ALREADY, held", "ROW_CHANGED, notUpdated"})
    void shouldReplaceTheRole_thatTheAdministratorSaw(Assignment result, String code) throws Exception {
        when(changes.replace(any(), any(), anyInt(), any(), any(), any(), any())).thenReturn(result);

        assertThat(noticeOf(request("POST", UPDATE))).isEqualTo(notice(code, "doctor"));

        verify(changes).replace(administrator(), eq("200"), eq(77), eq("nurse"), eq("doctor"), eq(10016L), eq(IP));
    }

    @ParameterizedTest
    @CsvSource({"true, deleted", "false, notDeleted"})
    void shouldDeleteTheRole_thatTheAdministratorSaw(boolean deleted, String done) throws Exception {
        when(changes.delete(any(), any(), anyInt(), any(), any(), any())).thenReturn(deleted);

        assertThat(noticeOf(request("POST", DELETE))).isEqualTo(notice(done, "nurse"));

        verify(changes).delete(administrator(), eq("200"), eq(77), eq("nurse"), eq(10016L), eq(IP));
    }

    @ParameterizedTest
    @CsvSource({"true, updated", "false, notUpdated"})
    void shouldSetThePrimaryRole_ofTheChosenProvider(boolean changed, String done) throws Exception {
        when(changes.setPrimary(any(), any(), any(), anyLong(), any())).thenReturn(changed);

        assertThat(noticeOf(request("POST", SET_PRIMARY))).isEqualTo(notice(done, "doctor"));

        verify(changes).setPrimary(administrator(), eq("200"), eq("doctor"), eq(10016L), eq(IP));
    }

    @Test
    void shouldRefuseAPrimaryRole_whereProvidersHaveNone() throws Exception {
        when(programs.resolve(any())).thenReturn(null);

        assertThat(servlet.send(request("POST", SET_PRIMARY)).getStatus()).isEqualTo(400);

        verifyNoInteractions(changes);
    }

    @ParameterizedTest
    @CsvSource({ADD + ", notAdded", UPDATE + ", notUpdated"})
    void shouldChangeNothing_whenNoRoleWasChosen(String address, String done) throws Exception {
        MockHttpServletRequest request = request("POST", address);
        request.setParameter("roleNew", "-");

        assertThat(noticeOf(request)).isEqualTo(notice(done, "-"));

        verifyNoInteractions(changes);
    }

    @ParameterizedTest
    @ValueSource(strings = {UPDATE, DELETE})
    void shouldAnswer400_forAnAssignmentThatIsNoNumber(String address) throws Exception {
        for (String unreadable : new String[]{"", "x", "/", "2147483648", "99999999999"}) {
            MockHttpServletRequest request = request("POST", address);
            request.setParameter("roleId", unreadable);
            assertThat(servlet.send(request).getStatus()).as(unreadable).isEqualTo(400);
        }
        MockHttpServletRequest request = request("POST", address);
        request.removeParameter("roleId");
        assertThat(servlet.send(request).getStatus()).isEqualTo(400);

        verifyNoInteractions(changes);
    }

    @Test
    void shouldAnswer403_whenTheProviderOrTheRoleIsOutOfReach() throws Exception {
        SecurityException outOfScope = new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        when(changes.add(any(), any(), any(), any(), any())).thenThrow(outOfScope);
        when(changes.replace(any(), any(), anyInt(), any(), any(), any(), any())).thenThrow(outOfScope);
        when(changes.delete(any(), any(), anyInt(), any(), any(), any())).thenThrow(outOfScope);
        when(changes.setPrimary(any(), any(), any(), anyLong(), any())).thenThrow(outOfScope);

        for (String address : new String[]{ADD, UPDATE, DELETE, SET_PRIMARY}) {
            assertThat(servlet.send(request("POST", address)).getStatus()).as(address).isEqualTo(403);
        }
    }

    @ParameterizedTest
    @CsvSource({"GET," + ADD, "GET," + UPDATE, "GET," + DELETE, "GET," + SET_PRIMARY, "HEAD," + DELETE})
    void shouldChangeNothing_forARequestThatOnlyReads(String method, String address) throws Exception {
        MockHttpServletResponse response = servlet.send(request(method, address));

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(changes);
    }

    @ParameterizedTest
    @ValueSource(strings = {ADD, UPDATE, DELETE, SET_PRIMARY})
    void shouldChangeNothing_withReadRightsOnly(String address) throws Exception {
        when(rights.hasPrivilege(any(), any(), eq("w"), isNull())).thenReturn(false);

        assertThat(servlet.send(request("POST", address)).getStatus()).isEqualTo(403);

        verifyNoInteractions(changes);
    }

    /** Names that a button of an old page may still send to the address of the list. */
    @ParameterizedTest
    @ValueSource(strings = {"submit", "buttonUpdate", "buttonSetPrimaryRole"})
    void shouldRefuseAChange_atTheAddressOfTheList(String button) throws Exception {
        for (String method : new String[]{"GET", "POST"}) {
            MockHttpServletRequest request = request(method, LIST);
            request.setParameter(button, "Add");
            assertThat(servlet.send(request).getStatus()).as(method).isEqualTo(400);
        }
        verifyNoInteractions(changes, loader);
    }

    @Test
    void shouldTellOneId_onlyAboutAChangeThatWasMade() throws Exception {
        when(changes.add(any(), any(), any(), any(), any())).thenReturn(Assignment.HELD_ALREADY);
        when(changes.replace(any(), any(), anyInt(), any(), any(), any(), any()))
                .thenReturn(Assignment.HELD_ALREADY, Assignment.ROW_CHANGED);
        for (String address : new String[]{ADD, UPDATE, UPDATE, DELETE, SET_PRIMARY}) {
            servlet.send(request("POST", address));
        }
        verifyNoInteractions(notices);

        when(changes.add(any(), any(), any(), any(), any())).thenReturn(Assignment.STORED);
        when(changes.replace(any(), any(), anyInt(), any(), any(), any(), any())).thenReturn(Assignment.STORED);
        when(changes.delete(any(), any(), anyInt(), any(), any(), any())).thenReturn(true);
        when(changes.setPrimary(any(), any(), any(), anyLong(), any())).thenReturn(true);
        for (String address : new String[]{ADD, UPDATE, DELETE, SET_PRIMARY}) {
            servlet.send(request("POST", address));
            verify(notices).providerChanged(eq("200"), administrator(), eq(IP));
            clearInvocations(notices);
        }
    }
}
