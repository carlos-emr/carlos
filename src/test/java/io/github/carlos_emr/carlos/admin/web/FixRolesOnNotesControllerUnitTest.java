/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.admin.service.NoteRoleRepairService;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("admin")
@Tag("security")
@DisplayName("Repair of the notes without a role")
class FixRolesOnNotesControllerUnitTest {

    private static final String PAGE = "/admin/FixRolesOnNotes";
    private static final String RUN = "/admin/FixRolesOnNotesRun";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final SecRoleDao roles = mock(SecRoleDao.class);
    private final CaseManagementNoteDAO notes = mock(CaseManagementNoteDAO.class);
    private PageServletFixture servlet;
    private MockedStatic<LogAction> audit;

    @BeforeEach
    void setUp() throws Exception {
        audit = mockStatic(LogAction.class);
        when(rights.hasPrivilege(any(), eq("_admin"), eq("w"), isNull())).thenReturn(true);
        SecRole doctor = mock(SecRole.class);
        when(doctor.getId()).thenReturn(1200);
        when(roles.findAll()).thenReturn(List.of(doctor));
        NoteRoleRepairService repair = new NoteRoleRepairService(roles, notes);
        servlet = PageServletFixture.with(rights, FixRolesOnNotesController.class, () -> new FixRolesOnNotesController(repair));
    }

    @AfterEach
    void tearDown() {
        servlet.close();
        audit.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE"})
    void shouldRefuseRepair_whenMethodIsNotPost(String method) throws Exception {
        MockHttpServletRequest request = servlet.signedIn(method, RUN);
        request.setParameter("role_to", "1200");

        MockHttpServletResponse response = servlet.send(request);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(notes);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "POST"})
    void shouldRepairNothing_atTheAddressOfThePage(String method) throws Exception {
        MockHttpServletRequest request = servlet.signedIn(method, PAGE);
        request.setParameter("action", "run");
        request.setParameter("role_to", "1200");

        assertThat(servlet.send(request).getStatus()).isEqualTo("POST".equals(method) ? 405 : 400);
        verifyNoInteractions(notes);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRenderForm_whenNoRepairRequested(String method) throws Exception {
        MockHttpServletResponse response = servlet.send(servlet.signedIn(method, PAGE));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/admin/fixRolesOnNotes.jsp");
        verifyNoInteractions(notes);
    }

    @Test
    void shouldRepairOnceAndConfirm_afterAPost() throws Exception {
        when(notes.replaceUnassignedReporterRole(1200)).thenReturn(7);
        MockHttpServletRequest request = servlet.signedIn("POST", RUN);
        request.setParameter("role_to", "1200");

        assertThat(servlet.send(request).getRedirectedUrl()).isEqualTo("/carlos/admin/FixRolesOnNotes?fixed=true");

        verify(notes).replaceUnassignedReporterRole(1200);
        verifyNoMoreInteractions(notes);
        audit.verify(() -> LogAction.addLogStrict(argThat((LoggedInInfo user) -> "999998".equals(user.getLoggedInProviderNo())),
                eq(LogConst.UPDATE), eq("roles of chart notes"), eq("role=1200"), isNull(), eq("notes=7")));
    }

    /** The error page shows the reason, and no note is touched. */
    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "1201"})
    void shouldAskForAValidRole_whenTheClinicHasNoSuchRole(String role) throws Exception {
        MockHttpServletRequest request = servlet.signedIn("POST", RUN);
        request.setParameter("role_to", role);

        assertThat(servlet.send(request).getStatus()).isEqualTo(400);

        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("admin.fixRolesOnNotes.errorRole");
        verifyNoInteractions(notes);
        audit.verifyNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "FAKE", "1200x", "99999999999"})
    void shouldAnswerBadRequest_whenTheRoleIsNoNumber(String role) throws Exception {
        MockHttpServletRequest request = servlet.signedIn("POST", RUN);
        request.setParameter("role_to", role);

        assertThat(servlet.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(notes);
    }

    @Test
    void shouldKeepAdminWriteRequirement_forRepair() throws Exception {
        when(rights.hasPrivilege(any(), eq("_admin"), eq("w"), isNull())).thenReturn(false);
        when(rights.hasPrivilege(any(), eq("_admin"), eq("r"), isNull())).thenReturn(true);
        MockHttpServletRequest request = servlet.signedIn("POST", RUN);
        request.setParameter("role_to", "1200");

        assertThat(servlet.send(request).getStatus()).isEqualTo(403);
        assertThat(servlet.send(servlet.signedIn("GET", PAGE)).getStatus()).isEqualTo(403);
        verifyNoInteractions(notes, roles);
    }
}
