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
package io.github.carlos_emr.carlos.chartspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

/**
 * Unit tests for {@link ChartSpaceNoteSearchController}: POST only, the legacy note list's privilege
 * checks, the query's limits, and the JSON answer.
 */
@Tag("unit")
@Isolated
@DisplayName("ChartSpaceNoteSearchController")
class ChartSpaceNoteSearchControllerUnitTest {

    private static final String SESSION_KEY = LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY";
    private static final ObjectMapper JSON = new ObjectMapper();

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo info;
    private SecurityInfoManager securityInfoManager;
    private ChartSpaceNoteSearchLoader loader;
    private CaseManagementManager caseManagementManager;
    private ChartSpaceNoteSearchController action;

    private static final String DOMAIN_KEY = "program_domain.show_echart";

    /** Raw original value on the shared singleton (null when undefined), restored after each test. */
    private Object originalDomainValue;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        MockHttpSession session = new MockHttpSession();
        request.setSession(session);
        request.setMethod("POST");
        info = mock(LoggedInInfo.class);
        session.setAttribute(SESSION_KEY, info);
        session.setAttribute("userrole", "doctor");
        session.setAttribute("user", "carlosdoc");
        securityInfoManager = mock(SecurityInfoManager.class);
        caseManagementManager = mock(CaseManagementManager.class);
        // Hashtable read: getProperty(String) would log a missing-key warning and apply defaults.
        originalDomainValue = CarlosProperties.getInstance().get(DOMAIN_KEY);
        CarlosProperties.getInstance().remove(DOMAIN_KEY);
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        // The login's live active role, as release/2026.08's note list reads it (#6958).
        Secuserrole doctor = new Secuserrole();
        doctor.setRoleName("doctor");
        when(securityInfoManager.getRoles(info)).thenReturn(List.of(doctor));
        when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("2"))).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("2"))).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_casemgmt.notes"), eq("r"), eq("2"))).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(2))).thenReturn(true);
        when(caseManagementManager.isClientInProgramDomain("999998", "2")).thenReturn(true);
        loader = mock(ChartSpaceNoteSearchLoader.class);
        action = new ChartSpaceNoteSearchController(new ChartSpaceRequestValidator(securityInfoManager, caseManagementManager),
                securityInfoManager, loader) {
            @Override
            String chartProgram(HttpServletRequest request, LoggedInInfo login) {
                return "10016";
            }
        };
        request.setParameter("demographicNo", "2");
        request.setParameter("q", " Chest Pain ");
    }

    @AfterEach
    void tearDown() {
        if (originalDomainValue == null) {
            CarlosProperties.getInstance().remove(DOMAIN_KEY);
        } else {
            CarlosProperties.getInstance().setProperty(DOMAIN_KEY, (String) originalDomainValue);
        }
    }

    @Test
    @DisplayName("should answer the matching notes as JSON, never cached")
    void shouldWriteJson_whenAuthorized() throws Exception {
        when(loader.search(info, 2, "doctor", "999998", "10016", "chest pain")).thenReturn(
                new ChartSpaceNoteSearchLoader.Result(1, List.of(
                        new ChartSpaceNoteSearchLoader.Hit("11", "2025-06-09", "FAKE-doctor, FAKE", "FAKE <b>chest pain</b>"))));

        assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("total").asInt()).isEqualTo(1);
        assertThat(body.get("hits").get(0).get("anchor").asText()).isEqualTo("11");
        assertThat(body.get("hits").get(0).get("snippet").asText()).isEqualTo("FAKE <b>chest pain</b>");
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT"})
    @DisplayName("should refuse anything but POST, so the words never ride in a URL")
    void shouldRefuseMethod_whenNotPost(String method) throws Exception {
        request.setMethod(method);

        assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(loader);
    }

    @Test
    @DisplayName("should refuse a provider without the notes privilege, as the legacy note list does")
    void shouldRefuse_whenNotesPrivilegeMissing() {
        when(securityInfoManager.hasPrivilege(any(), eq("_casemgmt.notes"), eq("r"), eq("2"))).thenReturn(false);

        assertThatThrownBy(() -> action.execute(request, response)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_casemgmt.notes)");
        verifyNoInteractions(loader);
    }

    @Test
    @DisplayName("should refuse a patient outside the program domain even where the chart may open, as the legacy note list does")
    void shouldRefuse_whenPatientOutsideProgramDomain() {
        CarlosProperties.getInstance().setProperty(DOMAIN_KEY, "true");
        when(caseManagementManager.isClientInProgramDomain("999998", "2")).thenReturn(false);

        assertThatThrownBy(() -> action.execute(request, response)).isInstanceOf(SecurityException.class)
                .hasMessage("patient outside program domain");
        verifyNoInteractions(loader);
    }

    @Test
    @DisplayName("should refuse a provider without eChart access")
    void shouldRefuse_whenEChartPrivilegeMissing() {
        when(securityInfoManager.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("2"))).thenReturn(false);

        assertThatThrownBy(() -> action.execute(request, response)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(loader);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "c", " x "})
    @DisplayName("should answer 400 to a query too short to search, without searching")
    void shouldRefuseQuery_whenTooShort(String query) throws Exception {
        request.setParameter("q", query);

        assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(loader);
    }

    @Test
    @DisplayName("should answer 401 when the session has no role names to filter by")
    void shouldRefuse_whenSessionHasNoRole() throws Exception {
        request.getSession().removeAttribute("userrole");

        assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(401);
        verifyNoInteractions(loader);
    }

    @Test
    @DisplayName("should never echo the query in an error")
    void shouldNotEchoQuery_inError() throws Exception {
        request.setParameter("q", "c");

        action.execute(request, response);

        assertThat(response.getContentAsString()).doesNotContain("c\"").isEmpty();
        assertThat(response.getErrorMessage()).isNull();
    }

    @Test
    @DisplayName("should search with the chart's program")
    void shouldPassProgram_toLoader() throws Exception {
        when(loader.search(any(), anyInt(), anyString(), anyString(), any(), anyString()))
                .thenReturn(new ChartSpaceNoteSearchLoader.Result(0, List.of()));

        action.execute(request, response);

        verify(loader).search(info, 2, "doctor", "999998", "10016", "chest pain");
    }

    @Test
    @DisplayName("should filter by the login's live roles and provider number, not the names the session stored at sign-in")
    void shouldSearchWithLiveRoles_notSessionRoleNames() throws Exception {
        request.getSession().setAttribute("userrole", "FAKE-stale-role");
        when(loader.search(any(), anyInt(), anyString(), anyString(), any(), anyString()))
                .thenReturn(new ChartSpaceNoteSearchLoader.Result(0, List.of()));

        action.execute(request, response);

        verify(loader).search(info, 2, "doctor", "999998", "10016", "chest pain");
    }

    @Test
    @DisplayName("should reload the notes for a new search (fresh=1), and keep them otherwise")
    void shouldForgetKeptNotes_whenFresh() throws Exception {
        when(loader.search(any(), anyInt(), anyString(), anyString(), any(), anyString()))
                .thenReturn(new ChartSpaceNoteSearchLoader.Result(0, List.of()));

        action.execute(request, response);
        org.mockito.Mockito.verify(loader, org.mockito.Mockito.never()).forget(anyInt());

        request.setParameter("fresh", "1");
        action.execute(request, response);
        org.mockito.Mockito.verify(loader).forget(2);
    }
}
