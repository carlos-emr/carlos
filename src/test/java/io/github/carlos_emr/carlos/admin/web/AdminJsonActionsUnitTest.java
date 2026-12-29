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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.PublicKeyDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceAccessTokenDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceClientDao;
import io.github.carlos_emr.carlos.commn.model.PublicKey;
import io.github.carlos_emr.carlos.commn.model.ServiceAccessToken;
import io.github.carlos_emr.carlos.commn.model.ServiceClient;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.security.CarlosMethodSecurity;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit coverage for admin JSON endpoints that replaced legacy JSP-backed Ajax
 * handlers.
 *
 * @since 2026-05-21
 */
@Tag("unit")
@Tag("admin")
@DisplayName("Admin JSON 2Action unit tests")
class AdminJsonActionsUnitTest extends CarlosUnitTestBase {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private MockedStatic<LoggedInInfo> loggedInInfoStatic;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private ServiceClientDao serviceClientDao;
    private ServiceAccessTokenDao serviceAccessTokenDao;
    private io.github.carlos_emr.carlos.admin.service.OAuthClientRevocationService oauthClientRevocationService;
    private CarlosMethodSecurity methodSecurity;
    private SecurityInfoManager securityInfoManager;
    private PublicKeyDao publicKeyDao;
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        serviceClientDao = mock(ServiceClientDao.class);
        serviceAccessTokenDao = mock(ServiceAccessTokenDao.class);
        oauthClientRevocationService = mock(io.github.carlos_emr.carlos.admin.service.OAuthClientRevocationService.class);
        methodSecurity = mock(CarlosMethodSecurity.class);
        securityInfoManager = mock(SecurityInfoManager.class);
        publicKeyDao = mock(PublicKeyDao.class);
        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        registerMock(ServiceClientDao.class, serviceClientDao);
        registerMock(ServiceAccessTokenDao.class, serviceAccessTokenDao);
        registerMock(io.github.carlos_emr.carlos.admin.service.OAuthClientRevocationService.class, oauthClientRevocationService);
        registerMock(CarlosMethodSecurity.class, methodSecurity);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(PublicKeyDao.class, publicKeyDao);

        loggedInInfoStatic = mockStatic(LoggedInInfo.class);
        loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoStatic != null) {
            loggedInInfoStatic.close();
        }
    }

    @Test
    @DisplayName("should allow read privilege for client list")
    void shouldAllowReadPrivilege_forClientList() throws Exception {
        request.setMethod("GET");
        request.addParameter("method", "list");
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin"), eq("r"), nullable(String.class)))
                .thenReturn(true);
        when(serviceClientDao.findAll()).thenReturn(List.of(client()));

        String result = PageRequests.answer(newController(ClientManageController.class), "execute", securityInfoManager, request, response);

        assertThat(result).isEqualTo(PageSupport.NONE);
        verify(methodSecurity, never()).hasPrivilege("_admin", "w");
        JsonNode json = MAPPER.readTree(response.getContentAsString());
        assertThat(json.get(0).get("name").asText()).isEqualTo("client");
    }

    @Test
    @DisplayName("should omit client secret from list response")
    void shouldOmitClientSecret_fromListResponse() throws Exception {
        request.setMethod("GET");
        request.addParameter("method", "list");
        when(serviceClientDao.findAll()).thenReturn(List.of(client()));

        newController(ClientManageController.class).execute(request, response);

        JsonNode json = MAPPER.readTree(response.getContentAsString()).get(0);
        assertThat(json.has("secret")).isFalse();
        assertThat(json.get("key").asText()).isEqualTo("client-key");
    }

    @Test
    @DisplayName("should omit token credentials from listTokens response")
    void shouldOmitTokenCredentials_fromListTokensResponse() throws Exception {
        request.setMethod("GET");
        request.addParameter("method", "listTokens");
        when(serviceAccessTokenDao.findAll()).thenReturn(List.of(accessToken()));

        newController(ClientManageController.class).execute(request, response);

        JsonNode json = MAPPER.readTree(response.getContentAsString()).get(0);
        assertThat(json.has("tokenId")).isFalse();
        assertThat(json.has("tokenSecret")).isFalse();
        assertThat(json.get("id").asInt()).isEqualTo(42);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"-1,-1", "0,0", "1,1", "59,59", "86400,86400", "'',0", "invalid,0"})
    @DisplayName("should retain the O19 lifetime input choices without caps or a new default")
    void shouldPreserveO19LifetimeInput_whenAddingClient(String input, int stored) throws Exception {
        request.setMethod("POST");
        request.addParameter("method", "add");
        request.addParameter("name", "O19 client");
        request.addParameter("uri", "https://integration.example/callback");
        request.addParameter("lifetime", input);
        when(methodSecurity.hasPrivilege("_admin", "w")).thenReturn(true);
        org.mockito.ArgumentCaptor<ServiceClient> capture = org.mockito.ArgumentCaptor.forClass(ServiceClient.class);
        org.mockito.Mockito.doAnswer(call -> {
            ServiceClient saved = call.getArgument(0);
            org.springframework.test.util.ReflectionTestUtils.setField(saved, "id", 71);
            return null;
        }).when(serviceClientDao).persist(any(ServiceClient.class));
        newController(ClientManageController.class).execute(request, response);
        verify(serviceClientDao).persist(capture.capture());
        assertThat(capture.getValue().getLifetime()).isEqualTo(stored);
        assertThat(MAPPER.readTree(response.getContentAsString()).get("success").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("should reject client add when caller only has delegated userAdmin write without full _admin w")
    void shouldRejectClientAdd_whenCallerLacksFullAdminWrite() {
        request.setMethod("POST");
        request.addParameter("method", "add");
        request.addParameter("name", "Delegated client");
        when(methodSecurity.hasPrivilege("_admin.userAdmin", "w")).thenReturn(true);
        when(methodSecurity.hasPrivilege("_admin", "w")).thenReturn(false);

        ClientManageController action = newController(ClientManageController.class);

        assertThatThrownBy(() -> action.execute(request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin)");
        verifyNoInteractions(serviceClientDao, serviceAccessTokenDao);
    }

    @Test
    @DisplayName("should reject GET for client add mutation")
    void shouldRejectGet_forClientAddMutation() throws Exception {
        request.setMethod("GET");
        request.addParameter("method", "add");
        when(methodSecurity.hasPrivilege("_admin", "w")).thenReturn(true);

        String result = newController(ClientManageController.class).execute(request, response);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verifyNoInteractions(serviceClientDao, serviceAccessTokenDao);
    }

    @Test
    @DisplayName("should return delete failure for empty client id")
    void shouldReturnDeleteFailure_forEmptyClientId() throws Exception {
        request.setMethod("POST");
        request.addParameter("method", "delete");
        when(methodSecurity.hasPrivilege("_admin", "w")).thenReturn(true);

        newController(ClientManageController.class).execute(request, response);

        JsonNode json = MAPPER.readTree(response.getContentAsString());
        assertThat(json.get("success").asBoolean()).isFalse();
        assertThat(json.get("error").asText()).startsWith("Delete Failure:");
    }

    @Test
    @DisplayName("should cascade delete client access and request tokens and audit when deleting client")
    void shouldCascadeDeleteTokensAndAudit_whenDeletingClient() throws Exception {
        request.setMethod("POST");
        request.addParameter("method", "delete");
        request.addParameter("id", "7");
        when(methodSecurity.hasPrivilege("_admin", "w")).thenReturn(true);
        when(oauthClientRevocationService.deleteClient(7))
                .thenReturn(new io.github.carlos_emr.carlos.admin.service.OAuthClientRevocationService.DeletionResult(true, 2, 1));

        newController(ClientManageController.class).execute(request, response);

        JsonNode json = MAPPER.readTree(response.getContentAsString());
        assertThat(json.get("success").asBoolean()).isTrue();
        verify(oauthClientRevocationService).deleteClient(7);
        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLogSynchronous(
                eq("999998"),
                eq(io.github.carlos_emr.carlos.log.LogConst.DELETE),
                eq("OAuthClient.delete"),
                eq("clientId=7 accessTokens=2 requestTokens=1"),
                any()));
    }

    @Test
    @DisplayName("should report delete failure without audit when client does not exist")
    void shouldReportDeleteFailureWithoutAudit_whenClientNotFound() throws Exception {
        request.setMethod("POST");
        request.addParameter("method", "delete");
        request.addParameter("id", "999");
        when(methodSecurity.hasPrivilege("_admin", "w")).thenReturn(true);
        when(oauthClientRevocationService.deleteClient(999))
                .thenReturn(io.github.carlos_emr.carlos.admin.service.OAuthClientRevocationService.DeletionResult.notFound());

        newController(ClientManageController.class).execute(request, response);

        JsonNode json = MAPPER.readTree(response.getContentAsString());
        assertThat(json.get("success").asBoolean()).isFalse();
        assertThat(json.get("error").asText()).contains("Client not found");
        logActionMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should revoke standalone OAuth access token and audit without logging secrets")
    void shouldRevokeAccessTokenAndAudit_whenPostRevokeToken() throws Exception {
        request.setMethod("POST");
        request.addParameter("method", "revokeToken");
        request.addParameter("id", "42");
        when(methodSecurity.hasPrivilege("_admin", "w")).thenReturn(true);
        ServiceAccessToken token = accessToken();
        when(serviceAccessTokenDao.find(42)).thenReturn(token);

        String result = newController(ClientManageController.class).execute(request, response);

        assertThat(result).isEqualTo(PageSupport.NONE);
        JsonNode json = MAPPER.readTree(response.getContentAsString());
        assertThat(json.get("success").asBoolean()).isTrue();
        verify(serviceAccessTokenDao).remove(token);
        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLogSynchronous(
                eq("999998"),
                eq(io.github.carlos_emr.carlos.log.LogConst.DELETE),
                eq("OAuthAccessToken.revoke"),
                eq("tokenDbId=42 clientId=1 providerNo=999999"),
                any()));
    }

    @Test
    @DisplayName("should return revoke failure when token is missing or id is invalid")
    void shouldReturnRevokeFailure_whenTokenNotFoundOrIdInvalid() throws Exception {
        request.setMethod("POST");
        request.addParameter("method", "revokeToken");
        request.addParameter("id", "999");
        when(methodSecurity.hasPrivilege("_admin", "w")).thenReturn(true);
        when(serviceAccessTokenDao.find(999)).thenReturn(null);

        newController(ClientManageController.class).execute(request, response);

        JsonNode json = MAPPER.readTree(response.getContentAsString());
        assertThat(json.get("success").asBoolean()).isFalse();
        assertThat(json.get("error").asText()).contains("not found");
        verify(serviceAccessTokenDao, never()).remove(any(ServiceAccessToken.class));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"", "0", "-3", "not-a-number"})
    @DisplayName("should refuse a revoke with an empty, non-positive or non-numeric id without reading any token")
    void shouldRefuseRevoke_whenTokenIdIsEmptyOrInvalid(String id) throws Exception {
        request.setMethod("POST");
        request.addParameter("method", "revokeToken");
        request.addParameter("id", id);
        when(methodSecurity.hasPrivilege("_admin", "w")).thenReturn(true);

        newController(ClientManageController.class).execute(request, response);

        JsonNode json = MAPPER.readTree(response.getContentAsString());
        assertThat(json.get("success").asBoolean()).isFalse();
        assertThat(json.get("error").asText()).startsWith("Revoke Failure:");
        verifyNoInteractions(serviceAccessTokenDao);
        logActionMock.verifyNoInteractions();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"0", "-7"})
    @DisplayName("should refuse a delete with a non-positive client id without touching the client")
    void shouldRefuseDelete_whenClientIdIsNotPositive(String id) throws Exception {
        request.setMethod("POST");
        request.addParameter("method", "delete");
        request.addParameter("id", id);
        when(methodSecurity.hasPrivilege("_admin", "w")).thenReturn(true);

        newController(ClientManageController.class).execute(request, response);

        JsonNode json = MAPPER.readTree(response.getContentAsString());
        assertThat(json.get("success").asBoolean()).isFalse();
        assertThat(json.get("error").asText()).isEqualTo("Delete Failure: Invalid client identifier.");
        verifyNoInteractions(oauthClientRevocationService);
        logActionMock.verifyNoInteractions();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    @DisplayName("should audit a revocation under an empty actor when the session has no login or provider number")
    void shouldAuditWithEmptyActor_whenSessionHasNoLoggedInProvider(boolean loginPresent) throws Exception {
        request.setMethod("POST");
        request.addParameter("method", "revokeToken");
        request.addParameter("id", "42");
        when(methodSecurity.hasPrivilege("_admin", "w")).thenReturn(true);
        when(serviceAccessTokenDao.find(42)).thenReturn(accessToken());
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn(null);
        if (!loginPresent) {
            loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(null);
        }

        newController(ClientManageController.class).execute(request, response);

        assertThat(MAPPER.readTree(response.getContentAsString()).get("success").asBoolean()).isTrue();
        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLogSynchronous(
                eq(""), eq(io.github.carlos_emr.carlos.log.LogConst.DELETE), eq("OAuthAccessToken.revoke"), any(), any()));
    }

    @Test
    @DisplayName("should still report the committed revocation when writing its audit row fails")
    void shouldReportRevocation_whenAuditWriteFails() throws Exception {
        request.setMethod("POST");
        request.addParameter("method", "revokeToken");
        request.addParameter("id", "42");
        when(methodSecurity.hasPrivilege("_admin", "w")).thenReturn(true);
        ServiceAccessToken token = accessToken();
        when(serviceAccessTokenDao.find(42)).thenReturn(token);
        logActionMock.when(() -> io.github.carlos_emr.carlos.log.LogAction.addLogSynchronous(
                        any(), any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("FAKE-audit-store-unavailable"));

        String result = newController(ClientManageController.class).execute(request, response);

        assertThat(result).isEqualTo(PageSupport.NONE);
        JsonNode json = MAPPER.readTree(response.getContentAsString());
        assertThat(json.get("success").asBoolean()).isTrue();
        verify(serviceAccessTokenDao).remove(token);
    }

    @Test
    @DisplayName("should reject GET for standalone revokeToken dispatch")
    void shouldRejectGet_forRevokeTokenDispatch() throws Exception {
        request.setMethod("GET");
        request.addParameter("method", "revokeToken");
        request.addParameter("id", "42");
        when(methodSecurity.hasPrivilege("_admin", "w")).thenReturn(true);

        String result = newController(ClientManageController.class).execute(request, response);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verifyNoInteractions(serviceAccessTokenDao);
    }

    @Test
    @DisplayName("should require full _admin write, not delegated userAdmin write, for standalone revokeToken dispatch")
    void shouldRequireAdminWrite_forRevokeTokenDispatch() {
        request.setMethod("POST");
        request.addParameter("method", "revokeToken");
        request.addParameter("id", "42");
        when(methodSecurity.hasPrivilege("_admin.userAdmin", "w")).thenReturn(true);
        when(methodSecurity.hasPrivilege("_admin", "w")).thenReturn(false);

        ClientManageController action = newController(ClientManageController.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> action.execute(request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin)");
        verifyNoInteractions(serviceAccessTokenDao);
    }

    @Test
    @DisplayName("should return bad request for missing public key id")
    void shouldReturnBadRequest_forMissingPublicKeyId() throws Exception {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin"), eq("w"), nullable(String.class)))
                .thenReturn(true);

        String result = newController(GetPublicKeyController.class).execute(request, response);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        JsonNode json = MAPPER.readTree(response.getContentAsString());
        assertThat(json.get("success").asBoolean()).isFalse();
        assertThat(json.get("error").asText()).contains("required");
    }

    @Test
    @DisplayName("should require write privilege for public key details")
    void shouldRequireWritePrivilege_forPublicKeyDetails() {
        request.addParameter("id", "service");
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin"), eq("w"), nullable(String.class)))
                .thenReturn(false);

        GetPublicKeyController action = newController(GetPublicKeyController.class);

        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", securityInfoManager, request))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_admin");
        verifyNoInteractions(publicKeyDao);
    }

    @Test
    @DisplayName("should return not found for unknown public key id")
    void shouldReturnNotFound_forUnknownPublicKeyId() throws Exception {
        request.addParameter("id", "unknown");
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin"), eq("w"), nullable(String.class)))
                .thenReturn(true);

        newController(GetPublicKeyController.class).execute(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        JsonNode json = MAPPER.readTree(response.getContentAsString());
        assertThat(json.get("success").asBoolean()).isFalse();
        assertThat(json.get("error").asText()).contains("not found");
    }

    @Test
    @DisplayName("should return public key details for known public key id")
    void shouldReturnPublicKeyDetails_forKnownPublicKeyId() throws Exception {
        request.addParameter("id", "service");
        PublicKey publicKey = new PublicKey();
        publicKey.setService("service");
        publicKey.setType("type");
        publicKey.setBase64EncodedPrivateKey("private-key");
        publicKey.setMatchingProfessionalSpecialistId(7);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin"), eq("w"), nullable(String.class)))
                .thenReturn(true);
        when(publicKeyDao.find("service")).thenReturn(publicKey);

        newController(GetPublicKeyController.class).execute(request, response);

        JsonNode json = MAPPER.readTree(response.getContentAsString());
        assertThat(json.get("success").asBoolean()).isTrue();
        assertThat(json.get("base64EncodedPrivateKey").asText()).isEqualTo("private-key");
        assertThat(json.get("matchingProfessionalSpecialistId").asInt()).isEqualTo(7);
        assertThat(response.getHeader("Cache-Control")).contains("no-store").contains("no-cache");
        assertThat(response.getHeader("Pragma")).isEqualTo("no-cache");
        logActionMock.verify(() -> LogAction.addLog(
                eq(loggedInInfo),
                eq(LogConst.READ),
                eq("PublicKey"),
                eq("service"),
                eq(""),
                eq("private key accessed via API")));
    }

    private static ServiceClient client() {
        ServiceClient client = new ServiceClient();
        client.setId(1);
        client.setName("client");
        client.setKey("client-key");
        client.setSecret("secret");
        client.setUri("https://example.invalid");
        client.setLifetime(3600);
        return client;
    }

    private static ServiceAccessToken accessToken() {
        ServiceAccessToken token = new ServiceAccessToken();
        token.setId(42);
        token.setClientId(1);
        token.setTokenId("token-id");
        token.setTokenSecret("token-secret");
        token.setLifetime(3600);
        token.setIssued(1234);
        token.setProviderNo("999999");
        return token;
    }
}
