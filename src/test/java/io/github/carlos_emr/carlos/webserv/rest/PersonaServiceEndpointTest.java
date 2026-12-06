/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.webserv.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;

import jakarta.ws.rs.core.Response;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;

import io.github.carlos_emr.carlos.commn.model.Dashboard;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.AppManager;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.PreferenceManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosRestTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.PersonaRightsResponse;

/**
 * CXF local-transport endpoint tests for {@link PersonaService} using CXF local transport.
 *
 * <p>These tests verify path routing, JSON serialization, and HTTP status codes
 * for persona/user-context REST endpoints. All dependencies are mocked.</p>
 *
 * @since 2026-03-31
 * @see CarlosRestTestBase
 */
@Tag("unit")
@Tag("endpoint")
@Tag("rest")
@DisplayName("PersonaService REST endpoint tests")
class PersonaServiceEndpointTest extends CarlosRestTestBase {

    @Mock
    private ProgramManager2 mockProgramManager2;

    @Mock
    private MessagingManager mockMessagingManager;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Mock
    private ConsultationManager mockConsultationManager;

    @Mock
    private PreferenceManager mockPreferenceManager;

    @Mock
    private AppManager mockAppManager;

    @Mock
    private DashboardManager mockDashboardManager;

    @Override
    protected Object getServiceBean() {
        PersonaService service = new PersonaService();
        injectDependency(service, "programManager2", mockProgramManager2);
        injectDependency(service, "messagingManager", mockMessagingManager);
        injectDependency(service, "securityInfoManager", mockSecurityInfoManager);
        injectDependency(service, "consultationManager", mockConsultationManager);
        injectDependency(service, "preferenceManager", mockPreferenceManager);
        injectDependency(service, "appManager", mockAppManager);
        injectDependency(service, "dashboardManager", mockDashboardManager);
        return service;
    }

    /** Tests for GET /persona/rights endpoint. */
    @Nested
    @DisplayName("GET /persona/rights")
    class GetMyRights {

        @Test
        @DisplayName("should return 200 with rights response")
        void shouldReturn200WithRights_whenCalled() {
            when(mockSecurityInfoManager.getRoles(any(LoggedInInfo.class)))
                .thenReturn(Collections.emptyList());
            when(mockSecurityInfoManager.getSecurityObjects(any(LoggedInInfo.class)))
                .thenReturn(Collections.emptyList());

            Response response = request().path("/persona/rights").get();

            assertThat(response.getStatus()).isEqualTo(200);
            PersonaRightsResponse body = response.readEntity(PersonaRightsResponse.class);
            assertThat(body).isNotNull();
            assertThat(body.getRoles()).isEmpty();
            assertThat(body.getPrivileges()).isEmpty();
        }
    }

    /** Tests for GET /persona/hasRight endpoint. */
    @Nested
    @DisplayName("GET /persona/hasRight")
    class HasRight {

        @Test
        @DisplayName("should return success response when privilege is granted")
        void shouldReturnSuccess_whenPrivilegeGranted() {
            when(mockSecurityInfoManager.hasPrivilege(
                any(LoggedInInfo.class), eq("_demographic"), eq("r"), eq("123")))
                .thenReturn(true);

            Response response = request().path("/persona/hasRight")
                .query("objectName", "_demographic")
                .query("privilege", "r")
                .query("demographicNo", "123")
                .get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/status").textValue()).isEqualTo("SUCCESS");
        }

        @Test
        @DisplayName("should return error response when privilege is denied")
        void shouldReturnError_whenPrivilegeDenied() {
            when(mockSecurityInfoManager.hasPrivilege(
                any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq("123")))
                .thenReturn(false);

            Response response = request().path("/persona/hasRight")
                .query("objectName", "_demographic")
                .query("privilege", "w")
                .query("demographicNo", "123")
                .get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/error/message").textValue()).isEqualTo("Access denied");
            assertThat(wireJson.at("/status").textValue()).isEqualTo("ERROR");
        }
    }

    /** Tests for GET /persona/navbar endpoint. */
    @Nested
    @DisplayName("GET /persona/navbar")
    class GetMyNavbar {

        @Test

        @DisplayName("should return 200 with navbar response when provider has programs")
        void shouldReturn200WithNavbar_whenProviderHasPrograms() {
            Provider testProvider = new Provider();
            testProvider.setProviderNo("100");
            testProvider.setPractitionerNo("P100");
            when(mockLoggedInInfo.getLoggedInProvider()).thenReturn(testProvider);

            when(mockProgramManager2.getProgramDomain(any(LoggedInInfo.class), eq("100")))
                .thenReturn(Collections.emptyList());
            when(mockProgramManager2.getCurrentProgramInDomain(any(LoggedInInfo.class), eq("100")))
                .thenReturn(null);
            when(mockMessagingManager.getMyInboxMessageCount(any(LoggedInInfo.class), eq("100"), eq(false)))
                .thenReturn(0);
            when(mockMessagingManager.getMyInboxMessageCount(any(LoggedInInfo.class), eq("100"), eq(true)))
                .thenReturn(0);
            when(mockConsultationManager.isConsultResponseEnabled()).thenReturn(false);
            when(mockConsultationManager.isConsultRequestEnabled()).thenReturn(false);
            when(mockDashboardManager.getActiveDashboards(any(LoggedInInfo.class)))
                .thenReturn(Collections.emptyList());

            Response response = request().path("/persona/navbar").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/menus/patientSearchMenu/items").isArray()).isTrue();
            assertThat(wireJson.at("/menus/patientSearchMenu/items")).hasSize(2);
            assertThat(wireJson.at("/menus/patientSearchMenu/items/0/id").intValue()).isEqualTo(0);
            assertThat(wireJson.at("/menus/patientSearchMenu/items/0/label").textValue()).isEqualTo("New patient");
            assertThat(wireJson.at("/menus/patientSearchMenu/items/1/id").intValue()).isEqualTo(1);
            assertThat(wireJson.at("/menus/patientSearchMenu/items/1/label").textValue()).isEqualTo("Advanced search");
            assertThat(wireJson.at("/menus/menu/items").isArray()).isTrue();
            assertThat(wireJson.at("/menus/menu/items")).hasSize(7);
            assertThat(wireJson.at("/menus/menu/items/0/id").intValue()).isEqualTo(0);
            assertThat(wireJson.at("/menus/menu/items/0/label").textValue()).isEqualTo("Schedule");
            assertThat(wireJson.at("/menus/menu/items/1/id").intValue()).isEqualTo(1);
            assertThat(wireJson.at("/menus/menu/items/1/label").textValue()).isEqualTo("Inbox");
            assertThat(wireJson.at("/menus/userMenu/items").isArray()).isTrue();
            assertThat(wireJson.at("/menus/userMenu/items")).hasSize(3);
            assertThat(wireJson.at("/menus/userMenu/items/0/id").intValue()).isEqualTo(0);
            assertThat(wireJson.at("/menus/userMenu/items/0/label").textValue()).isEqualTo("Settings");
            assertThat(wireJson.at("/menus/userMenu/items/1/id").intValue()).isEqualTo(1);
            assertThat(wireJson.at("/menus/userMenu/items/1/label").textValue()).isEqualTo("Support");
            assertThat(wireJson.at("/menus/messengerMenu/items").isArray()).isTrue();
            assertThat(wireJson.at("/menus/messengerMenu/items")).hasSize(2);
            assertThat(wireJson.at("/menus/messengerMenu/items/0/id").intValue()).isEqualTo(0);
            assertThat(wireJson.at("/menus/messengerMenu/items/0/label").textValue()).isEqualTo("Patient messages");
            assertThat(wireJson.at("/menus/messengerMenu/items/1/id").intValue()).isEqualTo(1);
            assertThat(wireJson.at("/menus/messengerMenu/items/1/label").textValue()).isEqualTo("Messages");
            assertThat(wireJson.at("/program").isArray()).isTrue();
            assertThat(wireJson.at("/program")).hasSize(0);
        }
    }
    private void currentFooterProvider() {
        var provider=new Provider("100","FAKE Endpoint","doctor","U","","Fixture");
        when(mockLoggedInInfo.getLoggedInProvider()).thenReturn(provider);
        when(mockSecurityInfoManager.hasPrivilege(any(),eq("_pref"),eq("u"),org.mockito.ArgumentMatchers.isNull()))
                .thenReturn(true);
    }
    @Test void shouldReturnForbidden_forLegacyFooterWithoutEmailWritePermission() {
        currentFooterProvider();
        var properties=org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO.class,properties);
        var response=request().path("/persona/updatePreference").post("{\"key\":\"email_footer\",\"value\":\"FAKE Personal\",\"personalFooterRevision\":\"" + io.github.carlos_emr.carlos.email.core.EmailFooterService.revisionOf("100", "") + "\"}");
        assertThat(response.getStatus()).isEqualTo(403);
        org.mockito.Mockito.verifyNoInteractions(properties);
    }
    @Test void shouldRequirePost_forLegacyFooterUpdate() {
        var properties=org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO.class,properties);
        var response=request().path("/persona/updatePreference").get();
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeaderString("Allow")).contains("POST");
        org.mockito.Mockito.verifyNoInteractions(properties);
    }
    @ParameterizedTest @ValueSource(strings={"email_footer","EMAIL_FOOTER","email_footer ","émail_footér"})
    void shouldUseAuthenticatedOwner_forAuthorizedLegacyFooterPost(String alias) {
        currentFooterProvider();
        when(mockSecurityInfoManager.hasPrivilege(any(),eq("_email"),eq(SecurityInfoManager.WRITE),org.mockito.ArgumentMatchers.isNull()))
                .thenReturn(true);
        var properties=org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO.class);
        var footer=org.mockito.Mockito.mock(io.github.carlos_emr.carlos.email.core.EmailFooterService.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO.class,properties);
        registerMock(io.github.carlos_emr.carlos.email.core.EmailFooterService.class,footer);
        var row=new io.github.carlos_emr.carlos.commn.model.UserProperty();
        row.setId(7);
        row.setName(alias);
        when(properties.getProp("100",alias)).thenReturn(row);
        when(properties.isPersonalEmailFooterRow("100",7)).thenReturn(true);
        var json=new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode();
        json.put("key",alias);
        json.put("value","FAKE Personal");
        json.put("providerNo","202");
        json.put("personalFooterRevision", io.github.carlos_emr.carlos.email.core.EmailFooterService.revisionOf("100", ""));
        var response=request().path("/persona/updatePreference").post(json);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(responseJson(response).at("/status").asText()).isEqualTo("SUCCESS");
        org.mockito.Mockito.verify(footer).saveOwnFooter("100","FAKE Personal", io.github.carlos_emr.carlos.email.core.EmailFooterService.revisionOf("100", ""));
        org.mockito.Mockito.verify(properties,org.mockito.Mockito.never()).merge(org.mockito.ArgumentMatchers.any());
    }

    @ParameterizedTest @ValueSource(strings={"EMAIL_FOOTER","email_footer ","émail_footér"})
    void shouldReturnForbidden_forResolvedStoredFooterAlias(String alias) {
        currentFooterProvider();
        var properties=org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO.class);
        var footer=org.mockito.Mockito.mock(io.github.carlos_emr.carlos.email.core.EmailFooterService.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO.class,properties);
        registerMock(io.github.carlos_emr.carlos.email.core.EmailFooterService.class,footer);
        var row=new io.github.carlos_emr.carlos.commn.model.UserProperty();
        row.setId(7);
        row.setName(alias);
        when(properties.getProp("100",alias)).thenReturn(row);
        when(properties.isPersonalEmailFooterRow("100",7)).thenReturn(true);
        var json=new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode();
        json.put("key",alias);
        json.put("value","FAKE Forged Personal");
        var response=request().path("/persona/updatePreference").post(json);
        assertThat(response.getStatus()).isEqualTo(403);
        org.mockito.Mockito.verify(properties,org.mockito.Mockito.never()).merge(org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.verifyNoInteractions(footer);
    }


    @ParameterizedTest
    @CsvSource({"navbar, Dashboard - Synthetic dashboard", "dashboardMenu, Synthetic dashboard"})
    void shouldShowActiveDashboard_whenProviderOpensMenu(String endpoint, String label) {
        Provider provider = new Provider();
        provider.setProviderNo("100");
        when(mockLoggedInInfo.getLoggedInProvider()).thenReturn(provider);
        Dashboard dashboard = new Dashboard();
        dashboard.setId(123);
        dashboard.setName("Synthetic dashboard");
        dashboard.setActive(true);
        when(mockDashboardManager.getActiveDashboards(any(LoggedInInfo.class))).thenReturn(List.of(dashboard));

        Response response = request().path("/persona/" + endpoint).get();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(responseJson(response).at("/menus/menu/items").findValues("dropdownItems"))
                .anySatisfy(items -> assertThat(items).anySatisfy(item -> {
                    assertThat(item.path("id").intValue()).isEqualTo(123);
                    assertThat(item.path("label").textValue()).isEqualTo(label);
                }));
    }
}
