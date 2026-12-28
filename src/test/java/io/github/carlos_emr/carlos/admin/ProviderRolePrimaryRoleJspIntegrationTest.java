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
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramProviderService;
import io.github.carlos_emr.carlos.admin.service.ProviderRoleUpdateService;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.RecycleBinDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.daos.security.SecuserroleDao;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.WebApplicationContext;

/**
 * Renders Assign Role to Provider in a database that has a program named OSCAR, where the page also keeps the
 * provider's primary role. The role assignments, the program membership and the audit rows live in lists here.
 */
@DisplayName("Primary role on the Assign Role page")
@Tag("integration")
@Tag("web")
@Tag("admin")
class ProviderRolePrimaryRoleJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/admin/providerRole.jsp";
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
    private static final WebApplicationContext SPRING = mock(WebApplicationContext.class);

    @BeforeAll
    static void startServer() throws Exception {
        when(SPRING.getBean("programProviderService")).thenReturn(mock(ProgramProviderService.class));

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
        when(providers.findProviderSecUserRoles(any(), any())).thenAnswer(call -> assignments.stream()
                .map(assignment -> new Object[]{assignment.getId(), assignment.getRoleName(), PROVIDER, "FAKE-First", "FAKE-Last"})
                .toList());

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

        UserAdminTargetValidator targets = mock(UserAdminTargetValidator.class);
        when(targets.isSuperAdmin(any())).thenReturn(true);
        when(targets.assignableRoleNames(any())).thenReturn(CONFIGURED);
        when(targets.changeStaffRole(any(), any(), any(), any(), any()))
                .thenAnswer(call -> call.<Function<String, String>>getArgument(4).apply(null));

        ProviderRoleUpdateService updates = mock(ProviderRoleUpdateService.class);
        when(updates.replace(any(), any(), anyInt(), any(), any())).thenAnswer(call -> {
            assignments.stream().filter(assignment -> call.getArgument(2).equals(assignment.getId()))
                    .forEach(assignment -> assignment.setRoleName(call.getArgument(4)));
            return true;
        });
        when(updates.delete(any(), any(), anyInt(), any())).thenAnswer(call ->
                assignments.removeIf(assignment -> call.getArgument(2).equals(assignment.getId())));
        doAnswer(call -> {
            hold(assignments.size() + 1, call.getArgument(2), 1);
            return null;
        }).when(updates).add(any(), any(), any());

        OscarLogDao log = mock(OscarLogDao.class);
        doAnswer(call -> audit.add(call.getArgument(0))).when(log).persist(any(OscarLog.class));
        previousLogDao = ReflectionTestUtils.getField(LogAction.class, "oscarLogDao");
        ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", log);

        server = JspRenderServer.builder(directory)
                .jsp(PAGE)
                .grantRole("admin", "x")
                .bean(ProgramDao.class, programs)
                .bean(ProgramProviderDAO.class, programProviders)
                .bean(SecRoleDao.class, configured)
                .bean(SecuserroleDao.class, held)
                .bean(RecycleBinDao.class, mock(RecycleBinDao.class))
                .bean(ProviderDataDao.class, providers)
                .bean(ProviderRoleUpdateService.class, updates)
                .bean(UserAdminTargetValidator.class, targets)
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

    private static JspRenderServer.RenderedPage render(JspRenderServer.Request request) throws Exception {
        return request.render(setup -> {
            setup.getServletContext().setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, SPRING);
            setup.getServletContext().setAttribute("CaseMgmtUsers", new ArrayList<>(List.of("999998")));
            setup.getSession().setAttribute("userrole", "admin");
            setup.getSession().setAttribute("user", "999998");
        }).assertOk();
    }

    private static String messageAfter(JspRenderServer.Request request) throws Exception {
        return render(request.post()).document().select(".alert").text();
    }

    private static JspRenderServer.Request setPrimary(String roleName) {
        return server.request(PAGE).parameter("buttonSetPrimaryRole", "Update").parameter("primaryRoleProvider", PROVIDER)
                .parameter("primaryRoleRole", roleName);
    }

    @Test
    void shouldAuditAndConfirm_whenThePrimaryRoleIsSet() throws Exception {
        hold(1, "doctor", 1);
        hold(2, "nurse", 1);
        primaryIs("doctor");

        assertThat(messageAfter(setPrimary("nurse"))).contains("Role nurse is updated. (990001)");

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
            assertThat(messageAfter(setPrimary(notHeld))).as(notHeld).contains("Role " + notHeld + " is NOT updated");
        }

        assertThat(primary()).containsExactly("receptionist");
        assertThat(audit).isEmpty();
    }

    private static JspRenderServer.Request addRole(String roleName) {
        return server.request(PAGE).parameter("submit", "Add").parameter("providerId", PROVIDER)
                .parameter("roleId", "").parameter("roleOld", "").parameter("roleNew", roleName);
    }

    private static JspRenderServer.Request changeRole(int id, String from, String to) {
        return server.request(PAGE).parameter("buttonUpdate", "Update").parameter("providerId", PROVIDER)
                .parameter("roleId", String.valueOf(id)).parameter("roleOld", from).parameter("roleNew", to);
    }

    @Test
    void shouldKeepThePrimaryRole_whenASecondRoleIsAddedOrChanged() throws Exception {
        hold(1, "doctor", 1);
        primaryIs("doctor");

        assertThat(messageAfter(addRole("receptionist"))).contains("Role receptionist is added");
        assertThat(primary()).containsExactly("doctor");

        assertThat(messageAfter(changeRole(2, "receptionist", "nurse"))).contains("Role nurse is updated");
        assertThat(primary()).containsExactly("doctor");
        assertThat(assignments).extracting(Secuserrole::getRoleName).containsExactly("doctor", "nurse");
    }

    @Test
    void shouldFollowTheChangedRole_whenItIsThePrimaryRole() throws Exception {
        hold(1, "doctor", 1);
        hold(2, "nurse", 1);
        primaryIs("doctor");

        render(changeRole(1, "doctor", "receptionist").post());

        assertThat(primary()).containsExactly("receptionist");
    }

    @Test
    void shouldMakeTheRolePrimary_whenTheProviderHasNoPrimaryRole() throws Exception {
        render(addRole("doctor").post());
        assertThat(primary()).containsExactly("doctor");

        memberships.clear();
        render(changeRole(1, "doctor", "nurse").post());
        assertThat(primary()).containsExactly("nurse");
    }

    private static JspRenderServer.Request deleteRole(int id, String roleName) {
        return server.request(PAGE).parameter("submit", "Delete").parameter("providerId", PROVIDER)
                .parameter("roleId", String.valueOf(id)).parameter("roleOld", roleName).parameter("roleNew", roleName);
    }

    @Test
    void shouldPassThePrimaryRoleToAnActiveRole_whenItIsDeleted() throws Exception {
        hold(1, "nurse", 0);
        hold(2, "doctor", 1);
        hold(3, "receptionist", 1);
        primaryIs("doctor");

        assertThat(messageAfter(deleteRole(2, "doctor"))).contains("Role doctor is deleted");
        assertThat(primary()).containsExactly("receptionist");

        assertThat(messageAfter(deleteRole(3, "receptionist"))).contains("Role receptionist is deleted");
        assertThat(primary()).isEmpty();
    }

    /** The page's script fills the role list of the primary-role form from these items. */
    @Test
    void shouldOfferOnlyActiveRoles_asThePrimaryRole() throws Exception {
        hold(41, "doctor", 1);
        hold(42, "nurse", 0);

        String script = render(server.request(PAGE)).document().select("script").html();

        assertThat(script).contains("role_id: \"41\"").doesNotContain("role_id: \"42\"");
    }
}
