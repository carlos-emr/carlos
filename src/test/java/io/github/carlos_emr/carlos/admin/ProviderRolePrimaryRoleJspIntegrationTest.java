/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.admin.service.PrimaryRoleProgramResolver;
import io.github.carlos_emr.carlos.admin.service.PrivilegeChangeNotificationService;
import io.github.carlos_emr.carlos.admin.service.ProviderRoleListLoader;
import io.github.carlos_emr.carlos.admin.service.ProviderRoleUpdateService;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.admin.web.ProviderRoleController;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.RecycleBinDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.daos.security.SecuserroleDao;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.FormElement;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Presses the buttons of Assign Role to Provider in a database that has a program named OSCAR, where the page also
 * keeps the provider's primary role. The role assignments, the program membership and the audit rows live in lists here.
 */
@DisplayName("Primary role on the Assign Role page")
@Tag("integration")
@Tag("web")
@Tag("admin")
class ProviderRolePrimaryRoleJspIntegrationTest {
    private static final String PAGE = "/admin/ProviderRole?keyword=FAKE-Last";
    private static final String PROVIDER = "990001";
    private static final List<String> CONFIGURED = List.of("doctor", "nurse", "receptionist");
    private static final int PROGRAM = 10016;

    private static final List<Secuserrole> assignments = new ArrayList<>();
    private static final List<ProgramProvider> memberships = new ArrayList<>();
    private static final List<OscarLog> audit = new ArrayList<>();

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static Object previousLogDao;

    @BeforeAll
    static void startServer() throws Exception {
        ProgramDao programs = mock(ProgramDao.class);
        Program oscar = new Program();
        oscar.setId(PROGRAM);
        when(programs.getProgramByName("OSCAR")).thenReturn(oscar);

        SecRoleDao configured = mock(SecRoleDao.class);
        when(configured.findByName(any())).thenAnswer(call -> role(call.getArgument(0)));

        SecuserroleDao held = mock(SecuserroleDao.class);
        when(held.findAll()).thenAnswer(call -> List.copyOf(assignments));
        when(held.findActiveByProviderNo(PROVIDER)).thenAnswer(call -> assignments.stream()
                .filter(assignment -> Integer.valueOf(1).equals(assignment.getActiveyn())).toList());

        ProviderDataDao providers = mock(ProviderDataDao.class);
        when(providers.findProviderSecUserRoles("FAKE-Last%", "%")).thenAnswer(call -> assignments.isEmpty()
                ? List.<Object[]>of(new Object[]{null, null, PROVIDER, "FAKE-First", "FAKE-Last"})
                : assignments.stream().map(assignment ->
                        new Object[]{assignment.getId(), assignment.getRoleName(), PROVIDER, "FAKE-First", "FAKE-Last"}).toList());

        ProgramProviderDAO programProviders = mock(ProgramProviderDAO.class);
        when(programProviders.getProgramProvidersByProvider(any())).thenAnswer(call -> List.copyOf(memberships));
        when(programProviders.getProgramProvider(anyString(), anyLong()))
                .thenAnswer(call -> memberships.stream().findFirst().orElse(null));
        when(programProviders.getProgramProvider(anyString(), anyLong(), anyLong())).thenAnswer(call -> memberships.stream()
                .filter(membership -> call.getArgument(2).equals(membership.getRoleId())).findFirst().orElse(null));
        doAnswer(call -> {
            ProgramProvider saved = call.getArgument(0);
            if (memberships.stream().noneMatch(stored -> stored == saved)) {
                memberships.add(saved);
            }
            return null;
        }).when(programProviders).saveProgramProvider(any());
        doAnswer(call -> memberships.removeIf(membership -> call.getArgument(0).equals(membership.getId())))
                .when(programProviders).deleteProgramProvider(any());

        doAnswer(call -> {
            assignments.stream().filter(assignment -> call.getArgument(0).equals(assignment.getId()))
                    .forEach(assignment -> assignment.setRoleName(call.getArgument(1)));
            return null;
        }).when(held).updateRoleName(any(), any());
        doAnswer(call -> assignments.removeIf(assignment -> call.getArgument(0).equals(assignment.getId())) ? 1 : 0)
                .when(held).deleteById(any());
        doAnswer(call -> {
            Secuserrole saved = call.getArgument(0);
            saved.setId(assignments.size() + 1);
            assignments.add(saved);
            return null;
        }).when(held).save(any());

        UserAdminTargetValidator targets = mock(UserAdminTargetValidator.class);
        when(targets.isSuperAdmin(any())).thenReturn(true);
        when(targets.assignableRoleNames(any())).thenReturn(CONFIGURED);
        when(targets.mayAdministerProvider(any(), eq(PROVIDER))).thenReturn(true);
        when(targets.mayAssignRole(any(), any())).thenAnswer(call -> CONFIGURED.contains(call.<String>getArgument(1)));
        when(targets.mayManageExistingRole(any(), any())).thenReturn(true);

        EntityManager rows = mock(EntityManager.class);
        when(rows.find(ProviderData.class, PROVIDER, LockModeType.PESSIMISTIC_WRITE)).thenReturn(new ProviderData());
        when(rows.find(eq(Secuserrole.class), anyInt(), eq(LockModeType.PESSIMISTIC_WRITE))).thenAnswer(call ->
                assignments.stream().filter(assignment -> call.getArgument(1).equals(assignment.getId())).findFirst().orElse(null));
        ProviderRoleUpdateService changes =
                new ProviderRoleUpdateService(targets, held, configured, programProviders, mock(RecycleBinDao.class));
        ReflectionTestUtils.setField(changes, "entityManager", rows);
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);

        OscarLogDao log = mock(OscarLogDao.class);
        doAnswer(call -> audit.add(call.getArgument(0))).when(log).persist(any(OscarLog.class));
        previousLogDao = ReflectionTestUtils.getField(LogAction.class, "oscarLogDao");
        ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", log);

        server = JspRenderServer.builder(directory)
                .grantRole("doctor", "x", rights)
                .controller(ProviderRoleController.class, () -> new ProviderRoleController(
                        new ProviderRoleListLoader(targets, providers, held, configured, programProviders), changes,
                        new PrimaryRoleProgramResolver(programs), mock(PrivilegeChangeNotificationService.class)))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", previousLogDao);
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void startWithNothing() {
        assignments.clear();
        memberships.clear();
        audit.clear();
    }

    private static SecRole role(String name) {
        if (!CONFIGURED.contains(name)) {
            return null;
        }
        SecRole role = new SecRole();
        ReflectionTestUtils.setField(role, "id", CONFIGURED.indexOf(name) + 1);
        role.setName(name);
        return role;
    }

    private static void hold(int id, String roleName, Integer active) {
        Secuserrole assignment = new Secuserrole();
        assignment.setId(id);
        assignment.setProviderNo(PROVIDER);
        assignment.setRoleName(roleName);
        assignment.setActiveyn(active);
        assignments.add(assignment);
    }

    private static void primaryIs(String roleName) {
        ProgramProvider membership = new ProgramProvider();
        membership.setId(1L);
        membership.setProgramId((long) PROGRAM);
        membership.setProviderNo(PROVIDER);
        membership.setRoleId(role(roleName).getId().longValue());
        memberships.add(membership);
    }

    /** The role each stored membership names. */
    private static List<String> primary() {
        return memberships.stream().map(membership -> CONFIGURED.get(membership.getRoleId().intValue() - 1)).toList();
    }

    private static JspRenderServer.RenderedPage send(JspRenderServer.Request request) throws Exception {
        return request.render(setup -> {
            setup.getServletContext().setAttribute("CaseMgmtUsers", new ArrayList<>(List.of("999998")));
            PageServletFixture.signIn(setup.getSession());
            setup.getSession().setAttribute("userrole", "doctor");
        });
    }

    private static Document open(String address) throws Exception {
        return send(server.open(address)).assertOk().document();
    }

    /** A button in the row of one role; the rows are counted from 0. */
    private static Element button(Document page, int row, String name) {
        return page.select("[name=roleNew]").get(row).closest("tr").expectFirst(name);
    }

    /** Sends the form of a button as the page holds it, and opens the page that the answer leads to. */
    private static String messageAfterPressing(Document page, Element pressed) throws Exception {
        FormElement form = page.forms().stream().filter(each -> each.elements().contains(pressed)).findFirst().orElseThrow();
        String address = pressed.hasAttr("formaction") ? pressed.attr("formaction") : form.attr("action");
        JspRenderServer.Request request = server.open(address.substring(JspRenderServer.CONTEXT_PATH.length())).post();
        form.formData().forEach(field -> request.parameter(field.key(), field.value()));
        JspRenderServer.RenderedPage answer = send(request);
        assertThat(answer.status()).isEqualTo(302);
        String next = answer.header("Location").orElseThrow();
        String session = answer.header("Set-Cookie").orElseThrow().split(";")[0];
        return send(server.open(next.substring(next.indexOf(JspRenderServer.CONTEXT_PATH) + JspRenderServer.CONTEXT_PATH.length()))
                .header("Cookie", session)).assertOk().document().select(".alert").text();
    }

    /** The script of the page fills the list of roles from the provider that was chosen. */
    private static String setPrimary(String roleName) throws Exception {
        Document page = open(PAGE);
        page.selectFirst("#primaryRoleProvider option[value=" + PROVIDER + "]").attr("selected", true);
        page.selectFirst("#primaryRoleRole").appendElement("option").attr("selected", true).val(roleName);
        return messageAfterPressing(page, page.expectFirst(".set-primary-role"));
    }

    @Test
    void shouldAuditAndConfirm_whenThePrimaryRoleIsSet() throws Exception {
        hold(1, "doctor", 1);
        hold(2, "nurse", 1);
        primaryIs("doctor");

        assertThat(setPrimary("nurse")).contains("Role nurse is updated. (990001)");

        assertThat(primary()).containsExactly("nurse");
        assertThat(audit).singleElement().satisfies(entry -> {
            assertThat(entry.getProviderNo()).isEqualTo("999998");
            assertThat(entry.getAction()).isEqualTo("update");
            assertThat(entry.getContent()).isEqualTo("role");
            assertThat(entry.getContentId()).isEqualTo("990001|primaryRole>nurse");
        });
    }

    @Test
    void shouldRefuseThePrimaryRole_whenTheProviderDoesNotHoldItActively() throws Exception {
        hold(1, "receptionist", 1);
        hold(2, "nurse", 0);
        hold(3, "doctor", null);
        primaryIs("receptionist");

        for (String notHeld : List.of("nurse", "doctor")) {
            assertThat(setPrimary(notHeld)).as(notHeld).contains("Role " + notHeld + " is NOT updated");
        }

        assertThat(primary()).containsExactly("receptionist");
        assertThat(audit).isEmpty();
    }

    /** Chooses a role in the row of an assignment, or in the first row, and presses a button of that row. */
    private static String press(String button, int id, String roleName) throws Exception {
        Document page = open(PAGE);
        int row = page.select("[name=roleId]").eachAttr("value").indexOf(id == 0 ? "" : String.valueOf(id));
        Element choice = page.select("[name=roleNew]").get(Math.max(row, 0));
        choice.select("option").removeAttr("selected");
        choice.selectFirst("option[value=" + roleName + "]").attr("selected", true);
        return messageAfterPressing(page, button(page, Math.max(row, 0), button));
    }

    private static String addRole(String roleName) throws Exception {
        return press(".add-role", 0, roleName);
    }

    private static String changeRole(int id, String to) throws Exception {
        return press(".update-role", id, to);
    }

    private static String deleteRole(int id) throws Exception {
        return press(".delete-role", id, "-");
    }

    @Test
    void shouldKeepThePrimaryRole_whenASecondRoleIsAddedOrChanged() throws Exception {
        hold(1, "doctor", 1);
        primaryIs("doctor");

        assertThat(addRole("receptionist")).contains("Role receptionist is added");
        assertThat(primary()).containsExactly("doctor");

        assertThat(changeRole(2, "nurse")).contains("Role nurse is updated");
        assertThat(primary()).containsExactly("doctor");
        assertThat(assignments).extracting(Secuserrole::getRoleName).containsExactly("doctor", "nurse");
    }

    @Test
    void shouldFollowTheChangedRole_whenItIsThePrimaryRole() throws Exception {
        hold(1, "doctor", 1);
        hold(2, "nurse", 1);
        primaryIs("doctor");

        changeRole(1, "receptionist");

        assertThat(primary()).containsExactly("receptionist");
    }

    @Test
    void shouldMakeTheRolePrimary_whenTheProviderHasNoPrimaryRole() throws Exception {
        addRole("doctor");
        assertThat(primary()).containsExactly("doctor");

        memberships.clear();
        changeRole(1, "nurse");
        assertThat(primary()).containsExactly("nurse");
    }

    @Test
    void shouldPassThePrimaryRoleToAnActiveRole_whenItIsDeleted() throws Exception {
        hold(1, "nurse", 0);
        hold(2, "doctor", 1);
        hold(3, "receptionist", 1);
        primaryIs("doctor");

        assertThat(deleteRole(2)).contains("Role doctor is deleted");
        assertThat(primary()).containsExactly("receptionist");

        assertThat(deleteRole(3)).contains("Role receptionist is deleted");
        assertThat(primary()).isEmpty();
    }

    /** The page's script fills the role list of the primary-role form from these items. */
    @Test
    void shouldOfferOnlyActiveRoles_asThePrimaryRole() throws Exception {
        hold(41, "doctor", 1);
        hold(42, "nurse", 0);

        var roleIds = open(PAGE).select("[data-primary-role-item]").eachAttr("data-role-id");

        assertThat(roleIds).contains("41").doesNotContain("42");
    }

    @Test
    void shouldNameTheRoleThatStays_whenAColleagueWasFaster() throws Exception {
        hold(1, "doctor", 1);
        hold(2, "nurse", 1);
        primaryIs("doctor");
        Document old = open(PAGE);
        assignments.removeIf(assignment -> assignment.getId() == 2);

        assertThat(messageAfterPressing(old, button(old, 1, ".delete-role"))).contains("Role nurse is NOT deleted");

        assertThat(assignments).extracting(Secuserrole::getRoleName).containsExactly("doctor");
        assertThat(audit).isEmpty();
    }

    @Test
    void shouldGiveTheRoleOnce_whenAddIsSentTwice() throws Exception {
        hold(1, "nurse", 1);
        Document page = open(PAGE);
        page.selectFirst("tbody [name=roleNew] option[selected]").removeAttr("selected");
        page.selectFirst("tbody [name=roleNew] option[value=doctor]").attr("selected", true);

        assertThat(messageAfterPressing(page, button(page, 0, ".add-role"))).isEqualTo("Role doctor is added. (" + PROVIDER + ")");
        assertThat(messageAfterPressing(page, button(page, 0, ".add-role")))
                .isEqualTo("The provider holds the role doctor already. Nothing was changed. (" + PROVIDER + ")");

        assertThat(assignments).extracting(Secuserrole::getRoleName).containsExactly("nurse", "doctor");
        assertThat(audit).hasSize(1);
    }

    /** With two rows of one role, deleting one of them would leave its rights. */
    @Test
    void shouldGiveNoRoleTwice_whenARoleIsChangedIntoOneThatIsHeld() throws Exception {
        hold(1, "doctor", 1);
        hold(2, "nurse", 1);
        primaryIs("nurse");

        assertThat(changeRole(2, "doctor"))
                .isEqualTo("The provider holds the role doctor already. Nothing was changed. (" + PROVIDER + ")");

        assertThat(assignments).extracting(Secuserrole::getRoleName).containsExactly("doctor", "nurse");
        assertThat(primary()).containsExactly("nurse");
        assertThat(audit).isEmpty();
    }

    @Test
    void shouldChangeARole_intoOneThatWasTakenAwayBefore() throws Exception {
        hold(1, "doctor", 0);
        hold(2, "nurse", 1);

        assertThat(changeRole(2, "doctor")).isEqualTo("Role doctor is updated. (" + PROVIDER + ")");
    }

    @Test
    void shouldReportNoChange_forALinkThatNamesOne() throws Exception {
        assertThat(open(PAGE + "&done=added&role=doctor&provider=" + PROVIDER).select(".alert")).isEmpty();
    }

    @Test
    void shouldMarkThePrimaryRole_inTheList() throws Exception {
        hold(1, "doctor", 1);
        hold(2, "nurse", 1);
        primaryIs("nurse");

        Document page = open(PAGE);

        assertThat(page.select("tbody tr td:eq(4)").stream().map(Element::text)).containsExactly("", "Yes");
        assertThat(page.select("tbody [name=roleNew] option[selected]").eachAttr("value")).containsExactly("doctor", "nurse");
        assertThat(page.select("tbody [name=roleNew]").eachAttr("data-org")).containsExactly("doctor", "nurse");
        assertThat(page.select("#primaryRoleProvider option").eachText()).hasSize(2).contains("FAKE-Last,FAKE-First");
    }
}
