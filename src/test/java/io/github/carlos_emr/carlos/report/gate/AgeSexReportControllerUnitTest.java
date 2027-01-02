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
package io.github.carlos_emr.carlos.report.gate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ConcurrentModel;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.commn.dao.ReportAgeSexDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.service.AgeSexReportService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;


/**
 * Unit tests for {@link AgeSexReportController} enforcing write privilege ({@code _report w} or
 * {@code _admin.reporting w}) and POST-only regeneration (source #6570, consolidated in #6882).
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("report")
@Tag("security")
@DisplayName("AgeSexReportController write privilege enforcement")
class AgeSexReportControllerUnitTest extends CarlosUnitTestBase {

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager securityInfoManager;
    private ReportAgeSexDao reportAgeSexDao;
    private LoggedInInfo loggedInInfo;
    private AgeSexReportController controller;

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        reportAgeSexDao = createAndRegisterMock(ReportAgeSexDao.class);
        org.springframework.transaction.PlatformTransactionManager txManager =
                mock(org.springframework.transaction.PlatformTransactionManager.class);
        when(txManager.getTransaction(org.mockito.ArgumentMatchers.any()))
                .thenAnswer(_ -> new org.springframework.transaction.support.SimpleTransactionStatus());
        controller = new AgeSexReportController(
                new AgeSexReportService(reportAgeSexDao, txManager),
                mock(AgeSexReportViewModelAssembler.class));
        request = new MockHttpServletRequest("POST", "/oscarReport/DbReportAgeSex");
        response = new MockHttpServletResponse();
        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
    }

    @Test
    @DisplayName("should reject GET with HTTP 405 before checking privileges or deleting rows")
    void shouldRejectGetWithMethodNotAllowed_beforeTouchingDao() throws Exception {
        request.setMethod("GET");

        DeclaredMethods.refuse(controller, "rebuild", request, response);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(securityInfoManager, reportAgeSexDao);
    }

    @Test
    @DisplayName("should reject read-only report privilege when regenerating age/sex data")
    void shouldRejectReadOnlyPrivilege_whenWriteIsMissing() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", SecurityInfoManager.READ, null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.reporting", SecurityInfoManager.READ, null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", SecurityInfoManager.WRITE, null)).thenReturn(false);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.reporting", SecurityInfoManager.WRITE, null)).thenReturn(false);

        assertThatThrownBy(() -> DeclaredRights.check(controller, "rebuild", securityInfoManager, request))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_report)");
        verifyNoInteractions(reportAgeSexDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_report", "_admin.reporting"})
    @DisplayName("should regenerate age/sex report data when caller holds write privilege")
    void shouldRegenerateData_whenWritePrivilegeHeld(String secObject) throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, secObject, SecurityInfoManager.WRITE, null)).thenReturn(true);
        LocalDate before = LocalDate.now();

        assertThat(controller.rebuild(new ConcurrentModel())).isEqualTo("oscarReport/oscarReportAgeSex");

        // One call, so that the old rows leave and the new ones arrive in one transaction.
        verify(reportAgeSexDao).rebuild(argThat(date -> !date.isBefore(before) && !date.isAfter(LocalDate.now())));
        verifyNoMoreInteractions(reportAgeSexDao);
    }
}
