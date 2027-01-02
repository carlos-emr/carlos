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

import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.service.ReportProviderRoleService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The page with the clinical roles of the providers, and the changes of them. */
@Tag("unit")
@Tag("report")
@Tag("security")
class ReportProvidersControllerUnitTest {

    private static final String ROLES = "/report/ViewReportonbilledvisitprovider";
    private static final String UPDATE = "/report/ProviderRoleUpdate";
    private static final String ADD = "/report/ProviderRoleAdd";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ReportProviderRoleService roles = mock(ReportProviderRoleService.class);
    private final ReportProviderRolesViewModelAssembler assembler = mock(ReportProviderRolesViewModelAssembler.class);
    private final ReportProviderListViewModelAssembler listAssembler = mock(ReportProviderListViewModelAssembler.class);
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        pages = PageServletFixture.with(rights, ReportProvidersController.class,
                () -> new ReportProvidersController(roles, assembler, listAssembler));
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE"})
    void shouldRejectNonPost_beforeAnyService(String method) throws Exception {
        grant("_report", "r");
        grant("_admin", "w");
        for (String address : new String[]{UPDATE, ADD}) {
            MockHttpServletResponse response = send(method, address, "providerId", "999998", "role", "doctor", "type999998", "doctor");
            assertThat(response.getStatus()).as(address).isEqualTo(405);
        }
        verifyNoInteractions(roles);
    }

    @Test
    void shouldShowTheRoles_withoutTheRightToChangeThem() throws Exception {
        grant("_report", "r");

        MockHttpServletRequest request = pages.signedIn("GET", ROLES);
        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/report/reportonbilledvisitprovider.jsp");

        assertThat(request.getAttribute("canManageProviderRoles")).isEqualTo(false);
        verify(roles, never()).update(any(), any(), any());
        verify(roles, never()).add(any(), any());
    }

    /** A request with a button of the page asks for a change, which this address does not make. */
    @ParameterizedTest
    @CsvSource({"buttonUpdate,Update", "submit,Add Role(s)"})
    void shouldRefuseTheFormerButtons_onTheAddressOfThePage(String button, String value) throws Exception {
        grant("_report", "r");
        when(roles.canManage(any())).thenReturn(true);

        assertThat(send("GET", ROLES, button, value, "providerId", "999998").getStatus()).isEqualTo(400);
        assertThat(send("POST", ROLES, button, value, "providerId", "999998").getStatus()).isEqualTo(405);

        verifyNoInteractions(roles);
    }

    @Test
    void shouldRefuseAReportReader_beforeAnyRoleChanges() throws Exception {
        grant("_report", "r");

        assertThat(send("POST", UPDATE, "providerId", "999998", "role", "doctor").getStatus()).isEqualTo(403);
        assertThat(send("POST", ADD, "type999998", "doctor").getStatus()).isEqualTo(403);

        verify(roles, never()).update(any(), any(), any());
        verify(roles, never()).add(any(), any());
    }

    /** Administration of users alone does not open the reports. */
    @Test
    void shouldRefuseAnAdministrator_withoutTheRightToReadReports() throws Exception {
        grant("_admin", "w");
        when(roles.canManage(any())).thenReturn(true);

        assertThat(send("GET", ROLES).getStatus()).isEqualTo(403);
        assertThat(send("POST", UPDATE, "providerId", "999998", "role", "doctor").getStatus()).isEqualTo(403);
        assertThat(send("POST", ADD, "type999998", "doctor").getStatus()).isEqualTo(403);

        verifyNoInteractions(roles);
    }

    @Test
    void shouldChangeTheRoles_forAnAdministratorOfUsers() throws Exception {
        grant("_report", "r");
        when(roles.canManage(any())).thenReturn(true);

        assertThat(send("POST", UPDATE, "providerId", "999998", "role", "doctor").getForwardedUrl()).endsWith("/reportonbilledvisitprovider.jsp");
        verify(roles).update(any(), eq("999998"), eq("doctor"));

        assertThat(send("POST", ADD, "type990001", "nurse", "type990002", "social worker", "CSRF-TOKEN", "x").getStatus()).isEqualTo(200);
        verify(roles).add(any(), eq(Map.of("990001", "nurse", "990002", "social worker")));
    }

    @Test
    void shouldAnswerBadRequest_whenTheServiceRefusesTheSelection() throws Exception {
        grant("_report", "r");
        when(roles.canManage(any())).thenReturn(true);
        doThrow(new IllegalArgumentException("FAKE detail")).when(roles).update(any(), anyString(), anyString());

        MockHttpServletResponse refused = send("POST", UPDATE, "providerId", "999998", "role", "admin");

        assertThat(refused.getStatus()).isEqualTo(400);
        assertThat(String.valueOf(refused.getErrorMessage())).doesNotContain("FAKE detail");
        assertThat(send("POST", UPDATE, "providerId", "999998").getStatus()).isEqualTo(400);
    }

    private void grant(String object, String level) {
        when(rights.hasPrivilege(any(), eq(object), eq(level), any())).thenReturn(true);
    }

    private MockHttpServletResponse send(String method, String address, String... fields) throws Exception {
        MockHttpServletRequest request = pages.signedIn(method, address);
        for (int i = 0; i < fields.length; i += 2) {
            request.addParameter(fields[i], fields[i + 1]);
        }
        return pages.send(request);
    }
}
