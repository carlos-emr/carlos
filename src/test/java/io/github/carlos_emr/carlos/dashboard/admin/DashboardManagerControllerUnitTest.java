/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.dashboard.admin;

import java.util.List;

import jakarta.servlet.http.HttpSession;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.Dashboard;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("dashboard")
@DisplayName("Indicator Dashboard Manager administration")
class DashboardManagerControllerUnitTest extends CarlosUnitTestBase {
    private static final String LIST = "/web/dashboard/admin/DashboardManager";
    private static final String SAVE = "/web/dashboard/admin/DashboardManagerSave";
    private static final String SET_ACTIVE = "/web/dashboard/admin/DashboardManagerSetActive";
    private static final String PAGE = "/WEB-INF/jsp/web/dashboard/admin/DashboardManager.jsp";

    private final DashboardManager manager = mock(DashboardManager.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final RecordingTransactionManager transactions = new RecordingTransactionManager();
    private final Dashboard existing = new Dashboard();
    private PageServletFixture pages;
    private HttpSession session;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        existing.setId(17);
        existing.setName("Original");
        existing.setCreator("999998");
        existing.setActive(false);
        when(manager.getDashboards(any())).thenReturn(List.of(existing));
        when(security.hasPrivilege(any(), eq("_dashboardManager"), any(), any())).thenReturn(true);
        pages = PageServletFixture.with(security, DashboardManagerController.class,
                () -> new DashboardManagerController(manager, security, transactions));
        open("GET", LIST);
        session = request.getSession();
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    private void open(String method, String address) {
        request = pages.signedIn(method, address);
        if (session != null) {
            request.setSession(session);
        }
    }

    private int send() throws Exception {
        response = pages.send(request);
        return response.getStatus();
    }

    /** The form for a new dashboard, as the page has drawn it. */
    private void openCreateForm(String name) {
        open("POST", SAVE);
        request.setParameter(FormSubmissionGuard.PARAMETER,
                FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.DASHBOARD_CREATE, null));
        request.setParameter("name", name);
    }

    private void openFormOfExisting(String address) {
        open("POST", address);
        request.setParameter("dashboardId", "17");
        request.setParameter("dashboardRevision", existing.getAdministrationRevision());
    }

    /** What a browser does when the form is sent a second time: the same fields, a new request. */
    private int sendAgain() throws Exception {
        MockHttpServletRequest first = request;
        open(first.getMethod(), first.getServletPath());
        request.setParameters(first.getParameterMap());
        return send();
    }

    private Dashboard created() {
        ArgumentCaptor<Dashboard> dashboard = ArgumentCaptor.forClass(Dashboard.class);
        verify(manager).addDashboard(any(), dashboard.capture());
        return dashboard.getValue();
    }

    private void assertNothingChanged() {
        verify(manager, never()).addDashboard(any(), any());
        verify(manager, never()).addDashboard(any(), any(), any());
        verify(manager, never()).toggleDashboardActive(any(), anyInt(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should list active and inactive dashboards for a reader")
    void shouldListDashboards_whenReader(String method) throws Exception {
        when(security.hasPrivilege(any(), eq("_dashboardManager"), eq("w"), any())).thenReturn(false);
        open(method, LIST);

        assertThat(send()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo(PAGE);
        assertThat(request.getAttribute("dashboards")).isEqualTo(List.of(existing));
        assertThat(request.getAttribute("dashboardCanWrite")).isEqualTo(false);
    }

    @Test
    @DisplayName("should refuse access when the manager denies a read after the right was checked")
    void shouldRefuseRead_whenManagerDeniesAccess() throws Exception {
        when(manager.getDashboards(any())).thenReturn(null);

        assertThat(send()).isEqualTo(403);
    }

    @ParameterizedTest
    @CsvSource({"no-id,400", "2147483648,400", "-1,404", "0,404", "18,404"})
    @DisplayName("should refuse a number that no dashboard has")
    void shouldRefuseTheForm_whenTheNumberIsUnknown(String id, int status) throws Exception {
        request.setParameter("dashboardId", id);

        assertThat(send()).isEqualTo(status);
    }

    @ParameterizedTest
    @CsvSource({"r," + LIST + ",GET,Dashboard read access denied", "w," + SAVE + ",POST,Dashboard write access denied",
            "w," + SET_ACTIVE + ",POST,Dashboard write access denied"})
    @DisplayName("should record a refused user before accessing dashboards")
    void shouldRecordTheRefusal_withoutTheRight(String level, String address, String method, String recorded) throws Exception {
        when(security.hasPrivilege(any(), eq("_dashboardManager"), eq(level), any())).thenReturn(false);
        open(method, address);
        request.setParameter("dashboardId", "17");
        request.setParameter("dashboardRevision", existing.getAdministrationRevision());
        request.setParameter("active", "true");

        assertThat(send()).isEqualTo(403);
        logActionMock.verify(() -> LogAction.addLog(any(LoggedInInfo.class), eq("DashboardManager2Action"), eq("Dashboard"),
                any(), any(), eq(recorded)));
        verifyNoInteractions(manager);
    }

    @Test
    @DisplayName("should create a dashboard and redirect so refresh does not repeat the save")
    void shouldSaveNewDashboard_whenValid() throws Exception {
        openCreateForm("  New <dashboard> & name  ");
        request.setParameter("description", " Description ");
        when(manager.addDashboard(any(), any())).thenReturn(true);

        assertThat(send()).isEqualTo(302);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos" + LIST);
        Dashboard dashboard = created();
        assertThat(dashboard.getId()).isNull();
        assertThat(dashboard.getName()).isEqualTo("New <dashboard> & name");
        assertThat(dashboard.getDescription()).isEqualTo("Description");
    }

    enum LineBreak {
        WINDOWS("\r\n"), OLD_MAC("\r"), UNIX("\n");

        private final String text;

        LineBreak(String text) {
            this.text = text;
        }
    }

    @ParameterizedTest
    @EnumSource
    @DisplayName("should count a line break as one character, as the browser does")
    void shouldSaveALongDescription_withLineBreaks(LineBreak lineBreak) throws Exception {
        String line = "a".repeat(127);
        openCreateForm("FAKE dashboard");
        request.setParameter("description", line + lineBreak.text + line);
        when(manager.addDashboard(any(), any())).thenReturn(true);

        assertThat(send()).isEqualTo(302);
        assertThat(created().getDescription()).isEqualTo(line + "\n" + line);
    }

    @Test
    void shouldLeadToTheFirstResult_whenTheCreateFormIsSentAgain() throws Exception {
        openCreateForm("New dashboard");
        when(manager.addDashboard(any(), any())).thenReturn(true);
        send();

        assertThat(sendAgain()).isEqualTo(302);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos" + LIST);
        verify(manager, times(1)).addDashboard(any(), any());
    }

    @Test
    void shouldRefuseWithoutCreating_whenTheCreateTokenIsMissing() throws Exception {
        openCreateForm("New dashboard");
        request.removeParameter(FormSubmissionGuard.PARAMETER);

        assertThat(send()).isEqualTo(409);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/common/formSubmissionRefused.jsp");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertNothingChanged();
    }

    @Test
    void shouldPermitCreateRetry_whenValidationWroteNothing() throws Exception {
        openCreateForm("");
        assertThat(send()).isEqualTo(400);
        request.setParameter("name", "FAKE corrected name");
        when(manager.addDashboard(any(), any())).thenReturn(true);

        assertThat(sendAgain()).isEqualTo(302);
        verify(manager, times(1)).addDashboard(any(), any());
    }

    @Test
    void shouldRefuseCreateRetry_whenStorageOutcomeIsUnknown() throws Exception {
        openCreateForm("FAKE new dashboard");
        when(manager.addDashboard(any(), any())).thenReturn(true);
        transactions.failCommit = true;
        assertThat(send()).isEqualTo(500);

        assertThat(sendAgain()).isEqualTo(409);
        verify(manager, times(1)).addDashboard(any(), any());
    }

    @Test
    void shouldAllowCreateRetry_whenTheFirstAttemptRolledBack() throws Exception {
        openCreateForm("FAKE dashboard for a confirmed rollback");
        when(manager.addDashboard(any(), any())).thenReturn(true);
        transactions.rollBackOnCommit = true;
        assertThat(send()).isEqualTo(500);
        assertThat(transactions.rollbacks).isEqualTo(1);

        transactions.rollBackOnCommit = false;
        assertThat(sendAgain()).isEqualTo(302);
        assertThat(transactions.commits).isEqualTo(1);
    }

    @Test
    @DisplayName("should pass only editable fields and leave the loaded dashboard untouched")
    void shouldEditMetadataOnly_whenExisting() throws Exception {
        openFormOfExisting(SAVE);
        request.setParameter("name", "Renamed");
        request.setParameter("active", "true");
        request.setParameter("creator", "attacker");
        request.setParameter("locked", "true");
        when(manager.addDashboard(any(), any(), eq(existing.getAdministrationRevision()))).thenReturn(true);

        assertThat(send()).isEqualTo(302);
        ArgumentCaptor<Dashboard> changed = ArgumentCaptor.forClass(Dashboard.class);
        verify(manager).addDashboard(any(), changed.capture(), eq(existing.getAdministrationRevision()));
        assertThat(changed.getValue().getId()).isEqualTo(17);
        assertThat(changed.getValue().getName()).isEqualTo("Renamed");
        assertThat(changed.getValue().getCreator()).isNull();
        assertThat(changed.getValue().isActive()).isFalse();
        assertThat(changed.getValue().isLocked()).isFalse();
        assertThat(existing.getName()).isEqualTo("Original");
    }

    @Test
    @DisplayName("should keep submitted fields visible when a new dashboard cannot be stored")
    void shouldKeepTheForm_whenANewDashboardIsNotStored() throws Exception {
        openCreateForm("Submitted");

        assertThat(send()).isEqualTo(500);
        assertRefusedForm("Submitted", "dashboard.dashboardmanager.saveFailed");
        assertThat(transactions.rollbacks).isEqualTo(1);
    }

    @Test
    @DisplayName("should keep submitted fields visible when somebody else has changed the dashboard")
    void shouldKeepTheForm_whenTheChangeConflicts() throws Exception {
        openFormOfExisting(SAVE);
        request.setParameter("name", "Submitted");

        assertThat(send()).isEqualTo(409);
        assertRefusedForm("Submitted", "dashboard.dashboardmanager.conflict");
        assertThat(request.getAttribute("editedDashboard")).isSameAs(existing);
    }

    private void assertRefusedForm(String name, String reason) {
        assertThat(response.getForwardedUrl()).isEqualTo(PAGE);
        assertThat(((DashboardForm) request.getAttribute("dashboardForm")).name()).isEqualTo(name);
        assertThat(request.getAttribute("dashboardManagerError")).isEqualTo(reason);
    }

    @ParameterizedTest
    @CsvSource({"'',''", "' ',''", "oversize,''", "Valid,oversize"})
    @DisplayName("should save nothing when the name is missing or a text is wider than its column")
    void shouldKeepTheForm_whenATextIsInvalid(String name, String description) throws Exception {
        String tooLong = "x".repeat(256);
        openCreateForm(name.replace("oversize", tooLong));
        request.setParameter("description", description.replace("oversize", tooLong));

        assertThat(send()).isEqualTo(400);
        assertRefusedForm(name.trim().replace("oversize", tooLong), "dashboard.dashboardmanager.invalid");
        assertNothingChanged();
    }

    @ParameterizedTest
    @ValueSource(strings = {SAVE, SET_ACTIVE})
    void shouldRefuseAChange_withoutTheRevisionThatWasShown(String address) throws Exception {
        openFormOfExisting(address);
        request.setParameter("dashboardRevision", "");
        request.setParameter("name", "Renamed");
        request.setParameter("active", "true");

        assertThat(send()).isEqualTo(400);
        assertNothingChanged();
    }

    @ParameterizedTest
    @ValueSource(strings = {SAVE, SET_ACTIVE})
    @DisplayName("should not turn a change of a dashboard that is gone into a new dashboard")
    void shouldRefuseAChange_whenTheDashboardIsMissing(String address) throws Exception {
        openFormOfExisting(address);
        request.setParameter("dashboardId", "18");
        request.setParameter("active", "true");

        assertThat(send()).isEqualTo(404);
        assertNothingChanged();
    }

    @ParameterizedTest
    @ValueSource(strings = {SAVE, SET_ACTIVE})
    @DisplayName("should refuse to edit or change status on a locked dashboard")
    void shouldRefuseAChange_whenLocked(String address) throws Exception {
        openFormOfExisting(address);
        request.setParameter("active", "true");
        existing.setLocked(true);

        assertThat(send()).isEqualTo(409);
        assertNothingChanged();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("should explicitly set active status rather than flip it on repeated submission")
    void shouldSetStatus_whenValid(boolean active) throws Exception {
        openFormOfExisting(SET_ACTIVE);
        request.setParameter("active", String.valueOf(active));
        when(manager.toggleDashboardActive(any(), eq(17), eq(active), eq(existing.getAdministrationRevision()))).thenReturn(true);

        assertThat(send()).isEqualTo(302);
        verify(manager).toggleDashboardActive(any(), eq(17), eq(active), eq(existing.getAdministrationRevision()));
    }

    @Test
    void shouldLeaveTheStatus_whenTheWantedOneIsUnknown() throws Exception {
        openFormOfExisting(SET_ACTIVE);
        request.setParameter("active", "unknown");

        assertThat(send()).isEqualTo(400);
        assertNothingChanged();
    }

    @Test
    @DisplayName("should report a status conflict when the dashboard was locked or removed after loading")
    void shouldReportConflict_whenStatusUpdateRefused() throws Exception {
        openFormOfExisting(SET_ACTIVE);
        request.setParameter("active", "false");

        assertThat(send()).isEqualTo(409);
    }
}
