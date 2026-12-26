/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.smart.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.LIST;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartKeyEnvelopeService;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartClientDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartSigningKeyDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartSigningKey;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAdminService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import javax.crypto.spec.SecretKeySpec;
import org.apache.struts2.ActionContext;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * What the buttons of the SMART administration page do on the server.
 *
 * @since 2026-12-24
 */
@DisplayName("SMART administration actions")
@Tag("unit")
class SmartAdminActionsUnitTest {

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final SmartFeatureAvailability ontario = new SmartFeatureAvailability(() -> "ON");
    private final SmartAdminService service = mock(SmartAdminService.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/admin/smart");
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final LoggedInInfo administrator = new LoggedInInfo();

    @BeforeEach
    void signIn() {
        when(security.hasPrivilege(any(), eq(SmartPrivileges.SMART_ADMIN), any(), eq((String) null))).thenReturn(true);
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        administrator.setLoggedInProvider(provider);
        request.setContextPath("/carlos");
        request.getSession(true).setAttribute(administrator.LOGGED_IN_INFO_KEY, administrator);
        ActionContext.of().bind();
        ServletActionContext.setRequest(request);
        ServletActionContext.setResponse(response);
    }

    @AfterEach
    void clearActionContext() {
        ActionContext.clear();
    }

    @Test
    @DisplayName("should hand the page the keys without their private part")
    void shouldShowSigningKeys_withoutPrivatePart() throws Exception {
        SmartKeyEnvelopeService envelopes = new SmartKeyEnvelopeService(new SecretKeySpec(new byte[32], "AES"));
        SmartSigningKeyDao keys = mock(SmartSigningKeyDao.class);
        SmartSigningKey key = envelopes.generateSigningKey("ES384", "999998", Instant.parse("2026-12-24T12:05:00Z"));
        when(keys.findActiveKeys()).thenReturn(List.of(key));
        SmartAdminService real = new SmartAdminService(
                ontario, mock(SmartClientDao.class), keys, envelopes, mock(SmartGrantRevocationCollaborator.class),
                null, security, null, null);
        request.setMethod("GET");

        assertThat(new ViewSmartClients2Action(security, ontario, real).execute()).isEqualTo("success");

        assertThat(request.getAttribute("smartSigningKeys")).asInstanceOf(LIST).singleElement()
                .hasToString("SmartSigningKeyDto[kid=" + key.getKid() + ", algorithm=ES384, created="
                        + DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault())
                                .format(key.getCreatedAt()) + ", until=null]");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "-", value = {
            "clientId|FAKE client|smart.admin.error.clientId",
            "displayName|-|smart.admin.error.displayName",
            "authMethod|none|smart.admin.error.authMethod",
            "clientSecret|FAKE-short|smart.admin.error.clientSecret",
            "clientSecret|-|smart.admin.error.clientSecret",
            "redirectUris|-|smart.admin.error.redirectUris",
            "redirectUris|http://partner.example.test/callback|smart.admin.error.redirectUris",
            "allowedScopes|everything|smart.admin.error.scopes",
            "allowedScopes|-|smart.admin.error.scopes",
            "jwksUri|http://partner.example.test/jwks|ereferral.admin.error.address",
            "jwksJson|not a key set|smart.admin.error.keySet"})
    @DisplayName("should show the form again and say which entry was refused")
    void shouldShowFormAgain_whenEntryIsRefused(String field, String entry, String messageKey) throws Exception {
        SmartClientDao clients = mock(SmartClientDao.class);
        SaveSmartClient2Action action = saveAction(clients);
        ReflectionTestUtils.setField(action, field, entry);

        assertThat(action.execute()).isEqualTo("invalid");

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("smartClientErrors")).isEqualTo(Map.of(field, messageKey));
        verify(clients, never()).persist(any());
        assertThat(request.getAttribute("canWriteSmart")).isEqualTo(true);
        assertThat(request.getAttribute("smartClients")).isEqualTo(List.of());
    }

    @Test
    @DisplayName("should ask for a key when the application signs its requests")
    void shouldAskForKeySet_whenApplicationSignsItsRequests() throws Exception {
        SaveSmartClient2Action action = saveAction(mock(SmartClientDao.class));
        action.setAuthMethod("private_key_jwt");
        action.setJwksUri(" ");

        assertThat(action.execute()).isEqualTo("invalid");

        assertThat(request.getAttribute("smartClientErrors"))
                .isEqualTo(Map.of("jwksJson", "smart.admin.error.keySetMissing"));
    }

    @Test
    @DisplayName("should keep the entries but never hand back a secret or key material")
    void shouldKeepEntries_withoutSecretAndKeySet() throws Exception {
        SaveSmartClient2Action action = saveAction(mock(SmartClientDao.class));
        action.setJwksJson("{\"keys\":[{\"kty\":\"oct\",\"k\":\"FAKE-shared\"}]}");

        assertThat(action.execute()).isEqualTo("invalid");

        assertThat(request.getAttribute("smartClientErrors"))
                .isEqualTo(Map.of("jwksJson", "smart.admin.error.privateKey"));
        assertThat(request.getAttribute("smartClientEntries")).isEqualTo(Map.of(
                "clientId", "FAKE-client", "displayName", "FAKE App", "authMethod", "client_secret_basic",
                "jwksUri", "https://partner.example.test/jwks",
                "redirectUris", "https://partner.example.test/callback", "allowedScopes", "launch openid"));
        for (String name : Collections.list(request.getAttributeNames())) {
            assertThat(String.valueOf(request.getAttribute(name))).doesNotContain("FAKE-shared", "FAKE-secret");
        }
    }

    /** The save button of a form with acceptable entries, on the real service. */
    private SaveSmartClient2Action saveAction(SmartClientDao clients) {
        SaveSmartClient2Action action = new SaveSmartClient2Action(security, ontario, new SmartAdminService(
                ontario, clients, mock(SmartSigningKeyDao.class),
                new SmartKeyEnvelopeService(new SecretKeySpec(new byte[32], "AES")),
                mock(SmartGrantRevocationCollaborator.class), null, security, null, null));
        action.setClientId("FAKE-client");
        action.setDisplayName("FAKE App");
        action.setAuthMethod("client_secret_basic");
        action.setClientSecret("FAKE-secret-0123456789");
        action.setJwksUri("https://partner.example.test/jwks");
        action.setRedirectUris("https://partner.example.test/callback");
        action.setAllowedScopes("launch openid");
        return action;
    }

    @Test
    @DisplayName("should create an RS256 key when the request names no signature type")
    void shouldCreateRs256Key_whenNoTypeIsNamed() throws Exception {
        new RotateSmartSigningKey2Action(security, ontario, service).execute();

        verify(service).rotateSigningKey(any(), eq("RS256"));
        assertThat(response.getStatus()).isEqualTo(303);
    }

    @Test
    @DisplayName("should refuse a signature type CARLOS cannot make instead of failing")
    void shouldRefuseRequest_whenTypeIsUnknown() throws Exception {
        RotateSmartSigningKey2Action action = new RotateSmartSigningKey2Action(security, ontario, service);
        action.setAlgorithm("HS256");

        action.execute();

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 7})
    @DisplayName("should tell the page how many grants were revoked")
    void shouldReportRevokedGrants_byTheirNumber(int revoked) throws Exception {
        SmartGrantRevocationCollaborator grants = mock(SmartGrantRevocationCollaborator.class);
        when(grants.revokeAllOneIdBacked(any())).thenReturn(revoked);

        SmartAuditService audit = mock(SmartAuditService.class);

        try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
            new RevokeSmartGrants2Action(security, ontario, grants, audit).execute();
            log.verify(() -> LogAction.addLogSynchronous(administrator, LogConst.DELETE, LogConst.CON_SMART_GRANTS,
                    "ONE ID", null, "revoked=" + revoked));
        }
        showPageAfterRedirect();

        verify(audit).record("999998", null, "SMART_ONEID_GRANTS_REVOKED", "ADMIN", null, "SUCCESS", null, null);
        assertThat(request.getAttribute("smartOutcome")).isEqualTo("smart.admin.done.revoked");
        assertThat(request.getAttribute("smartOutcomeCount")).isEqualTo(revoked);
    }

    @Test
    @DisplayName("should record whose grants were revoked, how many and by whom")
    void shouldRecordTarget_whenOneProviderIsRevoked() throws Exception {
        SmartGrantRevocationCollaborator grants = mock(SmartGrantRevocationCollaborator.class);
        when(grants.revokeByProviderNo(eq("999997"), any())).thenReturn(3);
        SmartAuditService audit = mock(SmartAuditService.class);
        RevokeSmartGrants2Action action = new RevokeSmartGrants2Action(security, ontario, grants, audit);
        action.setTargetProviderNo(" 999997 ");

        try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
            action.execute();
            log.verify(() -> LogAction.addLogSynchronous(administrator, LogConst.DELETE, LogConst.CON_SMART_GRANTS,
                    "provider 999997", null, "revoked=3"));
        }

        verify(audit).record("999998", null, "SMART_PROVIDER_GRANTS_REVOKED", "ADMIN", null, "SUCCESS", null, null);
        verify(grants, never()).revokeAllOneIdBacked(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAKE-client", ""})
    @DisplayName("should end the access of one application only, even when its id is missing")
    void shouldRevokeOneApplication_byItsClientId(String clientId) throws Exception {
        SmartGrantRevocationCollaborator grants = mock(SmartGrantRevocationCollaborator.class);
        when(grants.revokeByClientId(eq(clientId), any())).thenReturn(2);
        SmartAuditService audit = mock(SmartAuditService.class);
        RevokeSmartGrants2Action action = new RevokeSmartGrants2Action(security, ontario, grants, audit);
        action.setTargetClientId(clientId);

        try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
            action.execute();
            log.verify(() -> LogAction.addLogSynchronous(administrator, LogConst.DELETE, LogConst.CON_SMART_GRANTS,
                    "client " + clientId, null, "revoked=2"));
        }
        showPageAfterRedirect();

        verify(grants, never()).revokeAllOneIdBacked(any());
        verify(audit).record("999998", null, "SMART_CLIENT_GRANTS_REVOKED", "ADMIN", clientId, "SUCCESS", null, null);
        assertThat(request.getAttribute("smartOutcomeCount")).isEqualTo(2);
    }

    @Test
    @DisplayName("should tell the page what the other buttons did")
    void shouldReportOutcome_forEachButton() throws Exception {
        saveAction(mock(SmartClientDao.class)).execute();
        showPageAfterRedirect();
        assertThat(request.getAttribute("smartOutcome")).isEqualTo("smart.admin.done.saved");

        new RotateSmartSigningKey2Action(security, ontario, service).execute();
        showPageAfterRedirect();
        assertThat(request.getAttribute("smartOutcome")).isEqualTo("smart.admin.done.rotated");

        WithdrawSmartSigningKey2Action withdraw = new WithdrawSmartSigningKey2Action(security, ontario, service);
        withdraw.setKid("FAKE-key");
        withdraw.execute();
        showPageAfterRedirect();
        assertThat(request.getAttribute("smartOutcome")).isEqualTo("smart.admin.done.withdrawn");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "revoked=", "revoked=-1", "revoked=FAKE", "revoked=99999999999", "rotated=0", "saved=true"})
    @DisplayName("should show no outcome when the address holds none of the known ones")
    void shouldReportNothing_forOtherParameters(String query) throws Exception {
        showPage(query);

        assertThat(request.getAttribute("smartOutcome")).isNull();
        assertThat(request.getAttribute("smartOutcomeCount")).isNull();
    }

    /** Opens the page the last action sent the browser to. */
    private void showPageAfterRedirect() throws Exception {
        String location = response.getHeader("Location");
        assertThat(location).startsWith("/carlos/admin/smart/viewClients?");
        showPage(location.substring(location.indexOf('?') + 1));
    }

    private void showPage(String query) throws Exception {
        request.setMethod("GET");
        request.removeAllParameters();
        for (String pair : query.split("&")) {
            request.setParameter(pair.replaceFirst("=.*", ""), pair.replaceFirst("[^=]*=?", ""));
        }
        assertThat(new ViewSmartClients2Action(security, ontario, service).execute()).isEqualTo("success");
        request.setMethod("POST");
        response.reset();
    }
}
