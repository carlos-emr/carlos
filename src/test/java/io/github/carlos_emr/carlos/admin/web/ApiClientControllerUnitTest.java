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
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;
import java.util.Optional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import io.github.carlos_emr.carlos.admin.service.OAuthClientRegistrationService;
import io.github.carlos_emr.carlos.admin.service.OAuthClientRevocationService;
import io.github.carlos_emr.carlos.admin.service.OAuthClientRevocationService.DeletionResult;
import io.github.carlos_emr.carlos.admin.service.OAuthClientRevocationService.RevokedToken;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.ServiceAccessTokenDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceClientDao;
import io.github.carlos_emr.carlos.commn.model.ServiceAccessToken;
import io.github.carlos_emr.carlos.commn.model.ServiceClient;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Programs that may use the REST services, and their access tokens.
 *
 * @since 2026-05-21
 */
@Tag("unit")
@Tag("admin")
@DisplayName("REST clients")
class ApiClientControllerUnitTest extends CarlosUnitTestBase {
    private static final String ADD = "/admin/api/clientManageAdd";
    private static final String DELETE = "/admin/api/clientManageDelete";
    private static final String REVOKE = "/admin/api/clientManageRevokeToken";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ServiceClientDao clients = mock(ServiceClientDao.class);
    private final ServiceAccessTokenDao tokens = mock(ServiceAccessTokenDao.class);
    private final OAuthClientRegistrationService registration = mock(OAuthClientRegistrationService.class);
    private final OAuthClientRevocationService revocation = mock(OAuthClientRevocationService.class);
    private PageServletFixture servlet;

    @BeforeEach
    void startServlet() {
        servlet = PageServletFixture.with(rights, ApiClientController.class,
                () -> new ApiClientController(clients, tokens, registration, revocation));
    }

    @AfterEach
    void stopServlet() {
        servlet.close();
    }

    private void grant(String object, String level) {
        when(rights.hasPrivilege(any(), eq(object), eq(level), isNull())).thenReturn(true);
    }

    /** @param fields names and values in turn */
    private MockHttpServletResponse send(String method, String address, String... fields) throws Exception {
        MockHttpServletRequest request = servlet.signedIn(method, address);
        for (int i = 0; i < fields.length; i += 2) {
            request.setParameter(fields[i], fields[i + 1]);
        }
        request.setRemoteAddr("10.0.0.7");
        return servlet.send(request);
    }

    private static JsonNode json(MockHttpServletResponse response) throws Exception {
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/json");
        return MAPPER.readTree(response.getContentAsString());
    }

    @Test
    void shouldShowThePage_forAReader() throws Exception {
        grant("_admin", "r");

        assertThat(send("GET", "/admin/ViewApiClients").getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/admin/api/clients.jsp");
    }

    @Test
    void shouldListTheClients_withoutTheirSecrets() throws Exception {
        grant("_admin", "r");
        ServiceClient client = new ServiceClient();
        client.setId(1);
        client.setName("FAKE client");
        client.setKey("FAKE-key");
        client.setSecret("FAKE-secret");
        client.setUri("https://example.invalid");
        client.setLifetime(3600);
        when(clients.findAll()).thenReturn(List.of(client));

        JsonNode answer = json(send("GET", "/admin/api/clientManageList"));

        assertThat(answer).isEqualTo(MAPPER.readTree("""
                [{"id": 1, "name": "FAKE client", "key": "FAKE-key", "uri": "https://example.invalid", "lifetime": 3600}]"""));
    }

    @Test
    void shouldListTheTokens_withoutWhatOpensAnAccount() throws Exception {
        grant("_admin", "r");
        ServiceAccessToken token = new ServiceAccessToken();
        token.setId(42);
        token.setClientId(1);
        token.setTokenId("FAKE-token");
        token.setTokenSecret("FAKE-token-secret");
        token.setLifetime(3600);
        token.setIssued(1234);
        token.setProviderNo("999999");
        when(tokens.findAll()).thenReturn(List.of(token));

        MockHttpServletResponse response = send("GET", "/admin/api/clientManageListTokens");

        assertThat(json(response)).isEqualTo(MAPPER.readTree("""
                [{"id": 42, "clientId": 1, "scopes": null, "lifetime": 3600, "issued": 1234, "dateCreated": null,
                  "providerNo": "999999"}]"""));
    }

    @ParameterizedTest
    @CsvSource({"-1,-1", "0,0", "1,1", "59,59", "86400,86400", "'',0", "invalid,0"})
    void shouldTakeTheLifetimeAsItIsTyped_withZeroForNoNumber(String typed, int seconds) throws Exception {
        grant("_admin", "w");
        when(registration.register(any(), eq("FAKE client"), eq("https://integration.example/callback"), eq(seconds))).thenReturn(true);

        JsonNode answer = json(send("POST", ADD, "name", "FAKE client", "uri", "https://integration.example/callback",
                "lifetime", typed));

        assertThat(answer).isEqualTo(MAPPER.readTree("""
                {"method": "add", "name": "FAKE client", "success": true, "error": ""}"""));
    }

    @Test
    void shouldReportTheFailure_whenTheNameIsTaken() throws Exception {
        grant("_admin", "w");

        JsonNode answer = json(send("POST", ADD, "name", "FAKE client"));

        assertThat(answer.path("success").asBoolean()).isFalse();
        assertThat(answer.path("error").asText())
                .isEqualTo("Add Failure: Could not add entry to database.Name already being used.");
    }

    @Test
    void shouldRegisterNothing_withoutAName() throws Exception {
        grant("_admin", "w");

        JsonNode answer = json(send("POST", ADD, "name", ""));

        assertThat(answer.path("success").asBoolean()).isFalse();
        assertThat(answer.path("error").asText()).isEqualTo("Add Failure: Cannot add Client with empty value.");
        verifyNoInteractions(registration);
    }

    @Test
    void shouldWriteAnAuditRow_whenAClientIsDeleted() throws Exception {
        grant("_admin", "w");
        when(revocation.deleteClient(7)).thenReturn(new DeletionResult(true, 2, 1));

        JsonNode answer = json(send("POST", DELETE, "id", "7"));

        assertThat(answer).isEqualTo(MAPPER.readTree("""
                {"method": "delete", "id": "7", "success": true, "error": ""}"""));
        logActionMock.verify(() -> LogAction.addLogSynchronous(eq("999998"), eq(LogConst.DELETE), eq("OAuthClient.delete"),
                eq("clientId=7 accessTokens=2 requestTokens=1"), eq("10.0.0.7")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"999", "0", "-7"})
    void shouldReportTheFailure_whenThereIsNoSuchClient(String number) throws Exception {
        grant("_admin", "w");
        when(revocation.deleteClient(Integer.parseInt(number))).thenReturn(DeletionResult.notFound());

        JsonNode answer = json(send("POST", DELETE, "id", number));

        assertThat(answer.path("success").asBoolean()).isFalse();
        assertThat(answer.path("error").asText()).isEqualTo("Delete Failure: Client not found.");
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldWriteAnAuditRow_whenATokenIsRevoked() throws Exception {
        grant("_admin", "w");
        when(revocation.revokeToken(42)).thenReturn(Optional.of(new RevokedToken(1, "999999")));

        JsonNode answer = json(send("POST", REVOKE, "id", "42"));

        assertThat(answer).isEqualTo(MAPPER.readTree("""
                {"method": "revokeToken", "id": "42", "success": true, "error": ""}"""));
        logActionMock.verify(() -> LogAction.addLogSynchronous(eq("999998"), eq(LogConst.DELETE), eq("OAuthAccessToken.revoke"),
                eq("tokenDbId=42 clientId=1 providerNo=999999"), eq("10.0.0.7")));
    }

    @Test
    void shouldReportTheFailure_whenThereIsNoSuchToken() throws Exception {
        grant("_admin", "w");
        when(revocation.revokeToken(999)).thenReturn(Optional.empty());

        JsonNode answer = json(send("POST", REVOKE, "id", "999"));

        assertThat(answer.path("success").asBoolean()).isFalse();
        assertThat(answer.path("error").asText()).isEqualTo("Revoke Failure: Access token not found.");
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldStillReportTheRevocation_whenItsAuditRowCannotBeWritten() throws Exception {
        grant("_admin", "w");
        when(revocation.revokeToken(42)).thenReturn(Optional.of(new RevokedToken(1, "999999")));
        logActionMock.when(() -> LogAction.addLogSynchronous(any(), any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("FAKE-audit-store-unavailable"));

        try (LogCapture log = LogCapture.forLogger(ApiClientController.class)) {
            JsonNode answer = json(send("POST", REVOKE, "id", "42"));

            assertThat(answer.path("success").asBoolean()).isTrue();
            assertThat(log.messages()).anyMatch(line -> line.contains("OAuthAccessToken.revoke"))
                    .noneMatch(line -> line.contains("FAKE-audit-store-unavailable"));
        }
    }

    @ParameterizedTest
    @CsvSource({DELETE + ",", DELETE + ",''", DELETE + ",x", REVOKE + ",", REVOKE + ",''", REVOKE + ",not-a-number"})
    void shouldAnswer400_forANumberThatIsNoNumber(String address, String number) throws Exception {
        grant("_admin", "w");

        MockHttpServletResponse response = number == null ? send("POST", address) : send("POST", address, "id", number);

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(revocation);
    }

    @ParameterizedTest
    @ValueSource(strings = {ADD, DELETE, REVOKE})
    void shouldChangeNothing_withoutTheRightToAdministerTheClinic(String address) throws Exception {
        grant("_admin", "r");
        grant("_admin.userAdmin", "w");

        assertThat(send("POST", address, "id", "42", "name", "FAKE client").getStatus()).isEqualTo(403);
        verifyNoInteractions(registration, revocation);
    }

    @ParameterizedTest
    @ValueSource(strings = {ADD, DELETE, REVOKE})
    void shouldChangeNothing_forAGet(String address) throws Exception {
        grant("_admin", "w");

        assertThat(send("GET", address, "id", "42", "name", "FAKE client").getStatus()).isEqualTo(405);
        verifyNoInteractions(registration, revocation);
    }
}
