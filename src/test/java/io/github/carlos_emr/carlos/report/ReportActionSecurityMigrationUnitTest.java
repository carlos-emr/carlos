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
package io.github.carlos_emr.carlos.report;

import java.util.Properties;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.ReportByExamplesDao;
import io.github.carlos_emr.carlos.commn.dao.ReportByExamplesFavoriteDao;
import io.github.carlos_emr.carlos.commn.dao.ReportTemplatesDao;
import io.github.carlos_emr.carlos.commn.model.ReportByExamples;
import io.github.carlos_emr.carlos.commn.model.ReportByExamplesFavorite;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.RptByExampleData;
import io.github.carlos_emr.carlos.report.data.QueryByExampleAccessDeniedException;
import io.github.carlos_emr.carlos.report.data.ReportingAccountUnavailableException;
import io.github.carlos_emr.carlos.report.data.ReportingConnectionService;
import io.github.carlos_emr.carlos.report.gate.ViewReportController;
import io.github.carlos_emr.carlos.report.pageUtil.RptByExampleController;
import io.github.carlos_emr.carlos.report.pageUtil.RptByExampleForm;
import io.github.carlos_emr.carlos.report.pageUtil.RptByExamplesAllFavoritesController;
import io.github.carlos_emr.carlos.report.pageUtil.RptByExamplesFavoriteController;
import io.github.carlos_emr.carlos.report.pageUtil.RptByExamplesFavoriteForm;
import io.github.carlos_emr.carlos.report.pageUtil.RptViewAllQueryByExamplesController;
import io.github.carlos_emr.carlos.report.pageUtil.RptViewAllQueryByExamplesForm;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportFactory;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.Reporter;
import io.github.carlos_emr.carlos.report.reportByTemplate.actions.ExportTemplateController;
import io.github.carlos_emr.carlos.report.reportByTemplate.actions.GenerateOutFilesController;
import io.github.carlos_emr.carlos.report.reportByTemplate.actions.GenerateReportController;
import io.github.carlos_emr.carlos.report.reportByTemplate.actions.UploadTemplatesController;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@DisplayName("Report action security migration")
@Tag("unit")
@Tag("report")
class ReportActionSecurityMigrationUnitTest extends CarlosUnitTestBase {
    private static final String MISSING_ADMIN_OR_REPORT = "missing required sec object (_admin or _report)";

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager securityInfoManager;
    private LoggedInInfo loggedInInfo;
    private ReportByExamplesDao reportByExamplesDao;
    private ReportByExamplesFavoriteDao favoritesDao;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        reportByExamplesDao = mock(ReportByExamplesDao.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(ReportByExamplesDao.class, reportByExamplesDao);
        favoritesDao = mock(ReportByExamplesFavoriteDao.class);
        registerMock(ReportByExamplesFavoriteDao.class, favoritesDao);
        ReportTemplatesDao reportTemplatesDao = mock(ReportTemplatesDao.class);
        io.github.carlos_emr.carlos.commn.model.ReportTemplates storedTemplate =
                new io.github.carlos_emr.carlos.commn.model.ReportTemplates();
        storedTemplate.setId(42);
        storedTemplate.setActive(1);
        storedTemplate.setType("mock");
        when(reportTemplatesDao.find(42)).thenReturn(storedTemplate);
        registerMock(ReportTemplatesDao.class, reportTemplatesDao);

        request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        response = new MockHttpServletResponse();

        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(favoritesDao.findByProvider("999998")).thenReturn(java.util.Collections.emptyList());
    }

    @Test
    @DisplayName("template editor accepts delegated authoring access without report read access")
    void shouldOpenTemplateEditor_whenOnlyDelegatedAuthoringIsAllowed() throws Exception {
        request.setMethod("GET");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        when(securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_admin.reporting", SecurityInfoManager.WRITE, null))
                .thenReturn(true);

        ViewReportController action = newController(ViewReportController.class);
        assertThat(PageRequests.answer(action, "templateEditor", securityInfoManager, request, response)).isEqualTo(PageSupport.SUCCESS);
        assertThatThrownBy(() -> PageRequests.answer(action, securityInfoManager, request, response)).isInstanceOf(SecurityException.class);
    }

    @Test
    @DisplayName("template library only checks active template configuration for authors")
    void shouldCheckTemplateConfiguration_whenReportReaderCanAlsoAuthor() throws Exception {
        request.setMethod("GET");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", SecurityInfoManager.READ, null))
                .thenReturn(true);
        try (MockedConstruction<ReportManager> reportManagers = mockConstruction(ReportManager.class)) {
            assertThat(newController(ViewReportController.class).templateLibrary(request, response)).isEqualTo(PageSupport.SUCCESS);
            assertThat(reportManagers.constructed()).isEmpty();

            when(securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_admin.reporting", SecurityInfoManager.WRITE, null))
                    .thenReturn(true);
            assertThat(newController(ViewReportController.class).templateLibrary(request, response)).isEqualTo(PageSupport.SUCCESS);
            assertThat(reportManagers.constructed()).hasSize(1);
            verify(reportManagers.constructed().getFirst()).findRefusedTemplates();
        }
    }

    @Test
    void shouldOpenTemplateLibrary_whenOnlyDelegatedAuthoringIsAllowed() throws Exception {
        request.setMethod("GET");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        when(securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_admin.reporting", SecurityInfoManager.WRITE, null))
                .thenReturn(true);
        try (MockedConstruction<ReportManager> reportManagers = mockConstruction(ReportManager.class)) {
            var views = newController(ViewReportController.class);
            assertThat(PageRequests.answer(views, "templateLibrary", securityInfoManager, request, response)).isEqualTo(PageSupport.SUCCESS);
            assertThatThrownBy(() -> PageRequests.answer(views, securityInfoManager, request, response)).isInstanceOf(SecurityException.class);
            assertThat(reportManagers.constructed()).hasSize(1);
            verify(reportManagers.constructed().getFirst()).findRefusedTemplates();
        }
    }

    @Test
    @DisplayName("report view requires one of its allowed HTTP methods")
    void shouldRejectUnsupportedMethod_whenOpeningReportView() throws Exception {
        request.setMethod("PUT");

        assertThat(PageRequests.answer(newController(ViewReportController.class), securityInfoManager, request, response)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD, POST");
        verifyNoInteractions(securityInfoManager);
    }

    @Test
    @DisplayName("RptByExample redirects to logout when LoggedInInfo is missing")
    void shouldRedirectToLogout_whenRptByExampleHasNoLoggedInInfo() throws Exception {
        String result = PageRequests.answer(newController(RptByExampleController.class), "execute", securityInfoManager, request, response, new RptByExampleForm());

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/logout.htm");
        verifyNoInteractions(securityInfoManager);
    }

    @Test
    @DisplayName("report-template actions fail closed when LoggedInInfo is missing")
    void shouldFailClosed_whenReportTemplateActionsHaveNoLoggedInInfo() {
        assertMissingLoggedInInfoFails(newController(ExportTemplateController.class));
        assertMissingLoggedInInfoFails(newController(GenerateOutFilesController.class));
        assertMissingLoggedInInfoFails(newController(GenerateReportController.class));
        assertMissingLoggedInInfoFails(newController(UploadTemplatesController.class));
    }

    @Test
    @DisplayName("migrated actions require admin or report read privilege (and QBE requires _admin.reporting)")
    void shouldRequireAdminOrReportReadPrivilege_forMigratedActions() {
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.READ, null)).thenReturn(false);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", SecurityInfoManager.READ, null)).thenReturn(false);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.reporting", SecurityInfoManager.READ, null)).thenReturn(false);

        assertThatThrownBy(() -> DeclaredRights.check(newController(RptByExampleController.class), "execute", securityInfoManager, request))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin)");
        assertMissingPrivilegeFails(newController(RptViewAllQueryByExamplesController.class));
        assertMissingPrivilegeFails(newController(RptByExamplesAllFavoritesController.class));
        assertMissingPrivilegeFails(newController(RptByExamplesFavoriteController.class));
        assertMissingPrivilegeFails(newController(ExportTemplateController.class));
        assertMissingPrivilegeFails(newController(GenerateOutFilesController.class));
        assertMissingPrivilegeFails(newController(GenerateReportController.class));
        assertMissingPrivilegeFails(newController(UploadTemplatesController.class));

        verify(securityInfoManager, times(7))
                .hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.READ, null);
        verify(securityInfoManager, times(1))
                .hasPrivilege(loggedInInfo, "_admin.reporting", SecurityInfoManager.READ, null);
        verify(securityInfoManager, times(6))
                .hasPrivilege(loggedInInfo, "_report", SecurityInfoManager.READ, null);
        // The upload of a template asks for the right to write, which includes the right to read.
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.WRITE, null);
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_admin.reporting", SecurityInfoManager.WRITE, null);
    }

    @Test
    @DisplayName("migrated actions skip report privilege check when admin read is present")
    void shouldSkipReportReadPrivilege_whenAdminReadPrivilegeAllowsAccess() throws Exception {
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.READ, null)).thenReturn(true);

        assertAuthorizedMigrationGateAllowsActionBody();

        verify(securityInfoManager, times(6))
                .hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.READ, null);
        verify(securityInfoManager, never())
                .hasPrivilege(loggedInInfo, "_report", SecurityInfoManager.READ, null);
    }

    @Test
    @DisplayName("migrated actions allow report read privilege when admin read is missing (and QBE uses _admin.reporting)")
    void shouldAllowAccess_whenReportReadPrivilegeAllowsAccess() throws Exception {
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.READ, null)).thenReturn(false);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.reporting", SecurityInfoManager.READ, null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", SecurityInfoManager.READ, null)).thenReturn(true);

        assertAuthorizedMigrationGateAllowsActionBody();

        verify(securityInfoManager, times(6))
                .hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.READ, null);
        verify(securityInfoManager, times(1))
                .hasPrivilege(loggedInInfo, "_admin.reporting", SecurityInfoManager.READ, null);
        verify(securityInfoManager, times(5))
                .hasPrivilege(loggedInInfo, "_report", SecurityInfoManager.READ, null);
    }

    @Test
    @DisplayName("RptByExample keeps the form available but does not execute or save when disabled")
    void shouldKeepFormWithoutSaving_whenQueryByExampleIsDisabled() throws Exception {
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.READ, null)).thenReturn(false);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.reporting", SecurityInfoManager.READ, null)).thenReturn(true);
        request.setMethod("POST");
        RptByExampleController action = newController(RptByExampleController.class);
        RptByExampleForm form = new RptByExampleForm();
        form.setSql("select demographic_no from demographic");

        CarlosProperties properties = CarlosProperties.getInstance();
        String previousValue = properties.getProperty(RptByExampleController.ENABLED_PROPERTY);
        try (MockedConstruction<RptByExampleData> reportData = mockConstruction(RptByExampleData.class)) {
            properties.setProperty(RptByExampleController.ENABLED_PROPERTY, "false");
            assertThat(action.execute(request, form)).isEqualTo(PageSupport.SUCCESS);
            assertThat(reportData.constructed()).isEmpty();
        } finally {
            if (previousValue == null) {
                properties.remove(RptByExampleController.ENABLED_PROPERTY);
            } else {
                properties.setProperty(RptByExampleController.ENABLED_PROPERTY, previousValue);
            }
        }

        assertThat(request.getAttribute("queryDisabled")).isEqualTo(true);
        assertThat(request.getAttribute("submittedSql")).isEqualTo("select demographic_no from demographic");
        verifyNoInteractions(reportByExamplesDao);
        verify(favoritesDao).findByProvider("999998");
    }

    @Test
    @DisplayName("RptByExamplesFavorite rejects non-POST requests before writing")
    void shouldRejectNonPostMethods_beforeFavoriteWrite() throws Exception {
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.READ, null)).thenReturn(true);
        request.setMethod("GET");
        RptByExamplesFavoriteController getAction = spy(newController(RptByExamplesFavoriteController.class));
        RptByExamplesFavoriteForm form = new RptByExamplesFavoriteForm();
        form.setQuery("select demographic_no from demographic");

        DeclaredMethods.refuse(getAction, "execute", request, response);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verify(getAction, never()).write2Database(any(), any(), any());

        response = new MockHttpServletResponse();
        request.setMethod("HEAD");
        RptByExamplesFavoriteController headAction = spy(newController(RptByExamplesFavoriteController.class));
        RptByExamplesFavoriteForm headActionForm = new RptByExamplesFavoriteForm();
        headActionForm.setQuery("select demographic_no from demographic");

        DeclaredMethods.refuse(headAction, "execute", request, response);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verify(headAction, never()).write2Database(any(), any(), any());
        verifyNoInteractions(reportByExamplesDao, favoritesDao);
    }

    @Test
    @DisplayName("RptByExamplesFavorite permits an authorized POST mutation")
    void shouldAllowFavoriteWrite_whenAuthorizedPostIsSubmitted() throws Exception {
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.READ, null)).thenReturn(true);
        request.getSession().setAttribute("user", "999998");
        request.setMethod("POST");
        RptByExamplesFavoriteController action = spy(newController(RptByExamplesFavoriteController.class));
        RptByExamplesFavoriteForm form = new RptByExamplesFavoriteForm();
        form.setFavoriteName("Active patients");
        form.setQuery("select demographic_no from demographic");
        org.mockito.Mockito.doNothing().when(action).write2Database(
                "999998", "Active patients", "select demographic_no from demographic");

        assertThat(action.execute(request, form, new ExtendedModelMap())).isEqualTo(PageSupport.SUCCESS);

        verify(action).write2Database("999998", "Active patients", "select demographic_no from demographic");
        verify(favoritesDao).findByProvider("999998");
    }

    @Test
    @DisplayName("RptByExamplesFavorite deletes the verified ID rather than the detached entity")
    void shouldDeleteVerifiedFavoriteId_whenFavoriteBelongsToCurrentProvider() throws Exception {
        authorizeFavoritePost();
        ReportByExamplesFavorite favorite = favorite(42, "999998", "Mine", "select 1");
        when(favoritesDao.find(42)).thenReturn(favorite);
        when(favoritesDao.remove((Object) 42)).thenReturn(true);

        RptByExamplesFavoriteController action = newController(RptByExamplesFavoriteController.class);
        RptByExamplesFavoriteForm form = new RptByExamplesFavoriteForm();
        form.setToDelete("true");
        form.setId("42");

        assertThat(action.execute(request, form, new ExtendedModelMap())).isEqualTo(PageSupport.SUCCESS);
        verify(favoritesDao).remove((Object) 42);
        verify(favoritesDao, never()).remove(favorite);
        verify(favoritesDao).findByProvider("999998");
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-number", "2147483648"})
    void shouldRejectFavoriteDelete_whenIdentifierIsInvalid(String id) {
        authorizeFavoritePost();
        RptByExamplesFavoriteController action = newController(RptByExamplesFavoriteController.class);
        RptByExamplesFavoriteForm form = new RptByExamplesFavoriteForm();
        form.setToDelete("true");
        form.setId(id);

        assertThatThrownBy(() -> action.execute(request, form, new ExtendedModelMap())).isInstanceOf(SecurityException.class)
                .hasMessage("Invalid favorite selection");
        verifyNoInteractions(favoritesDao);
    }

    @Test
    @DisplayName("RptByExamplesFavorite rejects deletion of another provider's favorite")
    void shouldRejectFavoriteDelete_whenFavoriteBelongsToAnotherProvider() {
        authorizeFavoritePost();
        ReportByExamplesFavorite favorite = favorite(42, "100001", "Other provider", "select 1");
        when(favoritesDao.find(42)).thenReturn(favorite);

        RptByExamplesFavoriteController action = newController(RptByExamplesFavoriteController.class);
        RptByExamplesFavoriteForm form = new RptByExamplesFavoriteForm();
        form.setToDelete("true");
        form.setId("42");

        assertThatThrownBy(() -> action.execute(request, form, new ExtendedModelMap()))
                .isInstanceOf(SecurityException.class)
                .hasMessage("Favorite does not belong to the current provider");
        verify(favoritesDao, never()).remove(favorite);
        verify(favoritesDao, never()).remove((Object) 42);
    }

    @Test
    @DisplayName("RptByExamplesFavorite rejects editing another provider's favorite")
    void shouldRejectFavoriteEdit_whenFavoriteBelongsToAnotherProvider() {
        authorizeFavoritePost();
        ReportByExamplesFavorite favorite = favorite(42, "100001", "Other provider", "select 1");
        when(favoritesDao.find(42)).thenReturn(favorite);

        RptByExamplesFavoriteController action = newController(RptByExamplesFavoriteController.class);
        RptByExamplesFavoriteForm form = new RptByExamplesFavoriteForm();
        form.setId("42");
        form.setNewName("Spoofed name");
        form.setNewQuery("select 2");

        assertThatThrownBy(() -> action.execute(request, form, new ExtendedModelMap()))
                .isInstanceOf(SecurityException.class)
                .hasMessage("Favorite does not belong to the current provider");
        verify(favoritesDao, never()).merge(favorite);
    }

    @Test
    @DisplayName("RptByExamplesFavorite updates only the current provider's selected favorite")
    void shouldUpdateFavorite_whenFavoriteBelongsToCurrentProvider() throws Exception {
        authorizeFavoritePost();
        ReportByExamplesFavorite favorite = favorite(42, "999998", "Old name", "select 1");
        when(favoritesDao.find(42)).thenReturn(favorite);

        RptByExamplesFavoriteController action = newController(RptByExamplesFavoriteController.class);
        RptByExamplesFavoriteForm form = new RptByExamplesFavoriteForm();
        form.setId("42");
        form.setFavoriteName("New name");
        form.setQuery("select 2");

        assertThat(action.execute(request, form, new ExtendedModelMap())).isEqualTo(PageSupport.SUCCESS);

        assertThat(favorite.getName()).isEqualTo("New name");
        assertThat(favorite.getQuery()).isEqualTo("select 2");
        verify(favoritesDao).merge(favorite);
        verify(favoritesDao).findByProvider("999998");
    }

    @Test
    @DisplayName("RptByExamplesFavorite preserves the saved query when an edit submits no query")
    void shouldPreserveFavoriteQuery_whenEditedQueryIsEmpty() throws Exception {
        authorizeFavoritePost();
        ReportByExamplesFavorite favorite = favorite(42, "999998", "Old name", "select 1");
        when(favoritesDao.find(42)).thenReturn(favorite);

        RptByExamplesFavoriteController action = newController(RptByExamplesFavoriteController.class);
        RptByExamplesFavoriteForm form = new RptByExamplesFavoriteForm();
        form.setId("42");
        form.setFavoriteName("New name");
        form.setQuery("");

        assertThat(action.execute(request, form, new ExtendedModelMap())).isEqualTo(PageSupport.SUCCESS);

        assertThat(favorite.getName()).isEqualTo("New name");
        assertThat(favorite.getQuery()).isEqualTo("select 1");
        verify(favoritesDao).merge(favorite);
    }

    @Test
    @DisplayName("RptByExample keeps successful results when query history cannot be saved")
    void shouldKeepResults_whenQueryHistorySaveFails() throws Exception {
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.READ, null)).thenReturn(false);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.reporting", SecurityInfoManager.READ, null)).thenReturn(true);
        request.setMethod("POST");
        RptByExampleController action = newController(RptByExampleController.class);
        RptByExampleForm form = new RptByExampleForm();
        form.setSql("select demographic_no from demographic");
        doThrow(new IllegalStateException("history unavailable"))
                .when(reportByExamplesDao).persist(any(ReportByExamples.class));

        CarlosProperties properties = CarlosProperties.getInstance();
        String previousValue = properties.getProperty(RptByExampleController.ENABLED_PROPERTY);
        try (MockedConstruction<RptByExampleData> reportData = mockConstruction(
                RptByExampleData.class,
                (mock, context) -> when(mock.execute(
                        eq("select demographic_no from demographic"), any(Properties.class), eq("999998")))
                        .thenReturn(new RptByExampleData.QueryResult("<table></table>", 1, false, false, 23)))) {
            properties.setProperty(RptByExampleController.ENABLED_PROPERTY, " yes ");
            assertThat(action.execute(request, form)).isEqualTo(PageSupport.SUCCESS);
            assertThat(reportData.constructed()).hasSize(1);
        } finally {
            if (previousValue == null) {
                properties.remove(RptByExampleController.ENABLED_PROPERTY);
            } else {
                properties.setProperty(RptByExampleController.ENABLED_PROPERTY, previousValue);
            }
        }

        assertThat(request.getAttribute("results")).isEqualTo("<table></table>");
        assertThat(request.getAttribute("queryHistoryError")).isEqualTo(true);
        assertThat(request.getAttribute("queryExecutionError")).isNull();
        assertThat(request.getAttribute("resultLimit")).isEqualTo(RptByExampleData.MAX_ROWS);
        verify(reportByExamplesDao).persist(any(ReportByExamples.class));
    }

    @Test
    @DisplayName("RptByExample tells the user the reporting account is unavailable and saves no history")
    void shouldShowReportingUnavailable_whenReportingAccountCannotBeUsed() throws Exception {
        authorizeReportPost();
        RptByExampleController action = newController(RptByExampleController.class);
        RptByExampleForm form = new RptByExampleForm();
        form.setSql("select demographic_no from demographic");

        withProperties(java.util.Map.of(RptByExampleController.ENABLED_PROPERTY, "true"), () -> {
            try (MockedConstruction<RptByExampleData> reportData = mockConstruction(
                    RptByExampleData.class,
                    (mock, context) -> when(mock.execute(any(), any(Properties.class), any()))
                            .thenThrow(new ReportingAccountUnavailableException("db_reporting_username is not set")))) {
                assertThat(action.execute(request, form)).isEqualTo(PageSupport.SUCCESS);
                assertThat(reportData.constructed()).hasSize(1);
            }
        });

        assertThat(request.getAttribute("queryReportingUnavailable")).isEqualTo(true);
        assertThat(request.getAttribute("queryExecutionError")).isNull();
        assertThat(request.getAttribute("results")).isNull();
        verifyNoInteractions(reportByExamplesDao);
    }

    @Test
    @DisplayName("RptByExample tells the user the database refused part of the query and saves no history")
    void shouldShowAccessDenied_whenDatabaseRefusesQuery() throws Exception {
        authorizeReportPost();
        RptByExampleController action = newController(RptByExampleController.class);
        RptByExampleForm form = new RptByExampleForm();
        form.setSql("select * from qbe_unclassified");

        withProperties(java.util.Map.of(RptByExampleController.ENABLED_PROPERTY, "true"), () -> {
            try (MockedConstruction<RptByExampleData> reportData = mockConstruction(
                    RptByExampleData.class,
                    (mock, context) -> when(mock.execute(any(), any(Properties.class), any()))
                            .thenThrow(new QueryByExampleAccessDeniedException(
                                    new java.sql.SQLException("SELECT command denied", "42000", 1142))))) {
                assertThat(action.execute(request, form)).isEqualTo(PageSupport.SUCCESS);
                assertThat(reportData.constructed()).hasSize(1);
            }
        });

        assertThat(request.getAttribute("queryAccessDenied")).isEqualTo(true);
        assertThat(request.getAttribute("queryExecutionError")).isNull();
        assertThat(request.getAttribute("results")).isNull();
        verifyNoInteractions(reportByExamplesDao);
    }

    @Test
    @DisplayName("RptByExample warns on open when the reporting account is not configured")
    void shouldWarnOnOpen_whenReportingAccountIsNotConfigured() throws Exception {
        authorizeReportPost();
        request.setMethod("GET");

        withProperties(reportingSettings(""), () -> {
            assertThat(newController(RptByExampleController.class).execute(request, new RptByExampleForm())).isEqualTo(PageSupport.SUCCESS);
        });

        assertThat(request.getAttribute("queryReportingUnavailable")).isEqualTo(true);
    }

    @Test
    @DisplayName("RptByExample opens without a warning when the reporting account is configured")
    void shouldNotWarnOnOpen_whenReportingAccountIsConfigured() throws Exception {
        authorizeReportPost();
        request.setMethod("GET");

        try (MockedConstruction<RptByExampleData> reportData = mockConstruction(RptByExampleData.class)) {
            withProperties(reportingSettings("carlos_report"), () -> {
                assertThat(newController(RptByExampleController.class).execute(request, new RptByExampleForm())).isEqualTo(PageSupport.SUCCESS);
            });
            assertThat(reportData.constructed()).isEmpty();
        }

        assertThat(request.getAttribute("queryReportingUnavailable")).isNull();
    }

    @Test
    @DisplayName("RptByExample does not warn about the reporting account while the tool is disabled")
    void shouldNotWarnOnOpen_whenQueryByExampleIsDisabled() throws Exception {
        authorizeReportPost();
        request.setMethod("GET");
        java.util.Map<String, String> settings = new java.util.HashMap<>(reportingSettings(""));
        settings.put(RptByExampleController.ENABLED_PROPERTY, "false");

        withProperties(settings, () -> {
            assertThat(newController(RptByExampleController.class).execute(request, new RptByExampleForm())).isEqualTo(PageSupport.SUCCESS);
        });

        assertThat(request.getAttribute("queryReportingUnavailable")).isNull();
    }

    @Test
    @DisplayName("UploadTemplates passes LoggedInInfo and the uploaded document when adding and editing templates")
    void shouldPassLoggedInInfo_whenAddingAndEditingTemplates() throws Exception {
        authorizeTemplateUpload();
        String xml = "<report title=\"FAKE\" description=\"FAKE\"><query>SELECT 1</query></report>";

        try (MockedConstruction<ReportManager> reportManagers = mockConstruction(ReportManager.class, (mock, context) -> {
            when(mock.saveUploadedTemplate(null, xml, loggedInInfo)).thenReturn("added");
            when(mock.saveUploadedTemplate("42", xml, loggedInInfo)).thenReturn("updated");
        })) {
            request.setParameter("action", "add");
            UploadTemplatesController add = newController(UploadTemplatesController.class);
            add.setTemplateFile(uploadedTemplate(xml));
            assertThat(add.execute(request)).isEqualTo(PageSupport.SUCCESS);
            assertThat(request.getAttribute("message")).isEqualTo("added");

            request.setParameter("action", "edit");
            request.setParameter("templateid", "42");
            UploadTemplatesController edit = newController(UploadTemplatesController.class);
            edit.setTemplateFile(uploadedTemplate(xml));
            assertThat(edit.execute(request)).isEqualTo(PageSupport.SUCCESS);
            assertThat(request.getAttribute("message")).isEqualTo("updated");

            assertThat(reportManagers.constructed()).hasSize(2);
            verify(reportManagers.constructed().get(0)).saveUploadedTemplate(null, xml, loggedInInfo);
            verify(reportManagers.constructed().get(1)).saveUploadedTemplate("42", xml, loggedInInfo);
        }
    }

    @Test
    @DisplayName("UploadTemplates refuses GET before reading or storing anything")
    void shouldReturn405_whenUploadTemplatesIsNotPost() throws Exception {
        authorizeTemplateUpload();
        request.setMethod("GET");
        request.setParameter("action", "add");

        try (MockedConstruction<ReportManager> reportManagers = mockConstruction(ReportManager.class)) {
            DeclaredMethods.refuse(newController(UploadTemplatesController.class), "execute", request, response);
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            assertThat(reportManagers.constructed()).isEmpty();
        }
    }

    @Test
    @DisplayName("UploadTemplates names an empty file instead of parsing nothing")
    void shouldReportEmptyUpload_whenTemplateFileIsEmpty() throws Exception {
        authorizeTemplateUpload();
        request.setParameter("action", "add");

        try (MockedConstruction<ReportManager> reportManagers = mockConstruction(ReportManager.class)) {
            UploadTemplatesController upload = newController(UploadTemplatesController.class);
            upload.setTemplateFile(uploadedTemplate(""));
            assertThat(upload.execute(request)).isEqualTo(PageSupport.SUCCESS);
            assertThat(request.getAttribute("message")).isEqualTo("Error: The uploaded template file is empty");
            assertThat(request.getAttribute("submittedXml")).isNull();
            verifyNoInteractions(reportManagers.constructed().toArray());
        }
    }

    @Test
    @DisplayName("UploadTemplates shows a refused upload in the editor so it can be fixed")
    void shouldReshowUploadedXml_whenUploadRefused() throws Exception {
        authorizeTemplateUpload();
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.READ, null)).thenReturn(false);
        String xml = "<report title=\"FAKE\" description=\"FAKE\"><query>DELETE FROM demographic</query></report>";

        try (MockedConstruction<ReportManager> reportManagers = mockConstruction(ReportManager.class, (mock, context) ->
                when(mock.saveUploadedTemplate(null, xml, loggedInInfo))
                        .thenReturn("Error: The <query> was refused: Only SELECT statements are allowed"))) {
            request.setParameter("action", "add");
            UploadTemplatesController upload = newController(UploadTemplatesController.class);
            upload.setTemplateFile(uploadedTemplate(xml));
            assertThat(upload.execute(request)).isEqualTo(PageSupport.SUCCESS);
            assertThat(request.getAttribute("submittedXml")).isEqualTo(xml);
        }
    }

    @Test
    @DisplayName("UploadTemplates requires administrator write access to store a template")
    void shouldRequireAdministratorWrite_whenUploadingTemplates() {
        authorizeTemplateUpload();
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.reporting", SecurityInfoManager.WRITE, null)).thenReturn(false);
        request.setParameter("action", "add");

        try (MockedConstruction<ReportManager> reportManagers = mockConstruction(ReportManager.class)) {
            assertThatThrownBy(() -> DeclaredRights.check(newController(UploadTemplatesController.class), "execute", securityInfoManager, request))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin)");
            assertThat(reportManagers.constructed()).isEmpty();
        }
    }

    private void authorizeReportPost() {
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.READ, null)).thenReturn(false);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.reporting", SecurityInfoManager.READ, null)).thenReturn(true);
        request.setMethod("POST");
    }

    /** Complete reporting-account settings, with {@code username} as the reporting account (blank: unset). */
    private static java.util.Map<String, String> reportingSettings(String username) {
        return java.util.Map.of(
                RptByExampleController.ENABLED_PROPERTY, "true",
                "db_uri", "jdbc:mysql://127.0.0.1:3306/",
                "db_name", "carlos?zeroDateTimeBehavior=round",
                "db_username", "carlos",
                ReportingConnectionService.USERNAME_PROPERTY, username,
                ReportingConnectionService.PASSWORD_PROPERTY, username.isEmpty() ? "" : "test-" + java.util.UUID.randomUUID());
    }

    @FunctionalInterface
    private interface PropertyScopedCheck {
        void run() throws Exception;
    }

    /** Runs {@code check} with these CarlosProperties values, then restores the previous ones. */
    private static void withProperties(java.util.Map<String, String> values, PropertyScopedCheck check) throws Exception {
        CarlosProperties properties = CarlosProperties.getInstance();
        java.util.Map<String, String> previous = new java.util.HashMap<>();
        for (String key : values.keySet()) {
            previous.put(key, properties.getProperty(key));
        }
        try {
            values.forEach(properties::setProperty);
            check.run();
        } finally {
            previous.forEach((key, value) -> {
                if (value == null) {
                    properties.remove(key);
                } else {
                    properties.setProperty(key, value);
                }
            });
        }
    }

    private void authorizeTemplateUpload() {
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.READ, null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.reporting", SecurityInfoManager.WRITE, null)).thenReturn(true);
        request.setMethod("POST");
    }

    /** A multipart temp file as the page servlet names it (upload_*.tmp), in java.io.tmpdir, deleted on exit. */
    private static java.io.File uploadedTemplate(String xml) throws java.io.IOException {
        java.io.File file = java.io.File.createTempFile("upload_", ".tmp");
        file.deleteOnExit();
        java.nio.file.Files.writeString(file.toPath(), xml);
        return file;
    }

    private void assertMissingLoggedInInfoFails(PageSupport action) {
        assertThatThrownBy(() -> PageRequests.answer(action, "execute", securityInfoManager, request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessage(MISSING_ADMIN_OR_REPORT);
    }

    private void authorizeFavoritePost() {
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.READ, null))
                .thenReturn(true);
        request.setMethod("POST");
    }

    private static ReportByExamplesFavorite favorite(int id, String providerNo, String name, String query) {
        ReportByExamplesFavorite favorite = new ReportByExamplesFavorite();
        favorite.setId(id);
        favorite.setProviderNo(providerNo);
        favorite.setName(name);
        favorite.setQuery(query);
        return favorite;
    }

    private void assertMissingPrivilegeFails(PageSupport action) {
        assertThatThrownBy(() -> PageRequests.call(action, "execute", request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessage(MISSING_ADMIN_OR_REPORT);
    }

    private void assertAuthorizedMigrationGateAllowsActionBody() throws Exception {
        assertThat(PageRequests.answer(newController(RptByExampleController.class), "execute", securityInfoManager, request, response, new RptByExampleForm())).isEqualTo(PageSupport.SUCCESS);
        assertThat(PageRequests.answer(newController(RptViewAllQueryByExamplesController.class), "execute", securityInfoManager, request, response, new RptViewAllQueryByExamplesForm())).isEqualTo(PageSupport.SUCCESS);
        assertThat(PageRequests.answer(newController(RptByExamplesAllFavoritesController.class), "execute", securityInfoManager, request, response)).isEqualTo(PageSupport.SUCCESS);

        request.setParameter("templateid", "template-1");
        assertThat(PageRequests.answer(newController(ExportTemplateController.class), "execute", securityInfoManager, request, response)).isEqualTo(PageSupport.SUCCESS);
        assertThat(request.getAttribute("message"))
                .isEqualTo("The K2A export service has been discontinued and is no longer available");

        // No kept result named: the export asks the user to run the report again instead of downloading.
        request.setMethod("POST");
        request.setParameter("getCSV", "Export to CSV");
        assertThat(PageRequests.answer(newController(GenerateOutFilesController.class), "execute", securityInfoManager, request, response)).isEqualTo("unavailable");
        assertThat(response.getStatus()).isEqualTo(410);

        request.setParameter("templateId", "42");
        request.setParameter("type", "ignored");
        Reporter reporter = mock(Reporter.class);
        when(reporter.generateReport(request)).thenReturn(false);
        try (MockedStatic<ReportFactory> reportFactoryMock = org.mockito.Mockito.mockStatic(ReportFactory.class)) {
            reportFactoryMock.when(() -> ReportFactory.getReporter("mock")).thenReturn(reporter);

            assertThat(PageRequests.answer(newController(GenerateReportController.class), "execute", securityInfoManager, request, response)).isEqualTo("fail");
        }
        verify(reporter).generateReport(request);

        // Uploading independently requires POST and administrator write access.
        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.reporting", SecurityInfoManager.WRITE, null)).thenReturn(true);
        request.setParameter("action", "noop");
        DeclaredRights.check(newController(UploadTemplatesController.class), "execute", securityInfoManager, request);
        assertThat(PageRequests.answer(newController(UploadTemplatesController.class), "execute", securityInfoManager, request, response)).isEqualTo(PageSupport.SUCCESS);
        assertThat(request.getAttribute("message")).isEqualTo("Error: No file uploaded");
    }
}
