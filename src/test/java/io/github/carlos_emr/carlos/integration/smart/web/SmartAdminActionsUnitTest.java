/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.smart.web;

import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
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

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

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
    /** The form of the controller that was made last. */
    private SaveSmartClientForm form;

    @BeforeEach
    void signIn() {
        when(security.hasPrivilege(any(), eq(SmartPrivileges.SMART_ADMIN), any(), eq((String) null))).thenReturn(true);
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        administrator.setLoggedInProvider(provider);
        request.setContextPath("/carlos");
        request.getSession(true).setAttribute(administrator.LOGGED_IN_INFO_KEY, administrator);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldChangeOnlyTheNamedClientAndRedirectAfterPost(boolean enabled) throws Exception {
        var action = new SetSmartClientEnabledController(security, providerOf(service));
        SetSmartClientEnabledForm actionForm = new SetSmartClientEnabledForm();
        actionForm.setClientId("FAKE-client");
        actionForm.setEnabled(enabled);

        action.execute(request, response, actionForm);

        verify(service).setClientEnabled(administrator, "FAKE-client", enabled);
        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(response.getHeader("Location")).isEqualTo("/carlos/admin/smart/viewClients?saved=1");
    }

    @Test
    void shouldRefuseClientChangesWithoutWriteAccess() {
        when(security.hasPrivilege(administrator, SmartPrivileges.SMART_ADMIN, "w", (String) null))
                .thenReturn(false);
        var action = new SetSmartClientEnabledController(security, providerOf(service));
        SetSmartClientEnabledForm actionForm = new SetSmartClientEnabledForm();
        actionForm.setClientId("FAKE-client");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> action.execute(request, response, actionForm)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("should hand the page the keys without their private part")
    void shouldShowSigningKeys_withoutPrivatePart() throws Exception {
        SmartKeyEnvelopeService envelopes = new SmartKeyEnvelopeService(new SecretKeySpec(new byte[32], "AES"));
        SmartSigningKeyDao keys = mock(SmartSigningKeyDao.class);
        SmartSigningKey key = envelopes.generateSigningKey("ES384", "999998", Instant.parse("2026-12-24T12:05:00Z"));
        when(keys.findActiveKeys()).thenReturn(List.of(key));
        SmartAdminService real = new SmartAdminService(
                configuration(),
                mock(SmartClientDao.class), keys, envelopes, null, security, null, null);
        request.setMethod("GET");

        assertThat(new ViewSmartClientsController(security, providerOf(real)).execute(request, response)).isEqualTo("success");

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
        SaveSmartClientController action = saveAction(clients);
        ReflectionTestUtils.setField(form, field, entry);

        assertThat(action.execute(request, response, form)).isEqualTo("invalid");

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("smartClientErrors")).isEqualTo(Map.of(field, messageKey));
        verify(clients, never()).persist(any());
        assertThat(request.getAttribute("canWriteSmart")).isEqualTo(true);
        assertThat(request.getAttribute("smartClients")).isEqualTo(List.of());
    }

    @Test
    @DisplayName("should ask for a key when the application signs its requests")
    void shouldAskForKeySet_whenApplicationSignsItsRequests() throws Exception {
        SaveSmartClientController action = saveAction(mock(SmartClientDao.class));
        form.setAuthMethod("private_key_jwt");
        form.setJwksUri(" ");

        assertThat(action.execute(request, response, form)).isEqualTo("invalid");

        assertThat(request.getAttribute("smartClientErrors"))
                .isEqualTo(Map.of("jwksJson", "smart.admin.error.keySetMissing"));
    }

    @Test
    @DisplayName("should keep the entries but never hand back a secret or key material")
    void shouldKeepEntries_withoutSecretAndKeySet() throws Exception {
        SaveSmartClientController action = saveAction(mock(SmartClientDao.class));
        form.setJwksJson("{\"keys\":[{\"kty\":\"oct\",\"k\":\"FAKE-shared\"}]}");

        assertThat(action.execute(request, response, form)).isEqualTo("invalid");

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
    private SaveSmartClientController saveAction(SmartClientDao clients) {
        SaveSmartClientController action = new SaveSmartClientController(security,
                providerOf(new SmartAdminService(
                configuration(), clients, mock(SmartSigningKeyDao.class),
                new SmartKeyEnvelopeService(new SecretKeySpec(new byte[32], "AES")),
                null, security, null, null)));
        form = new SaveSmartClientForm();
        form.setClientId("FAKE-client");
        form.setDisplayName("FAKE App");
        form.setAuthMethod("client_secret_basic");
        form.setClientSecret("FAKE-secret-0123456789");
        form.setJwksUri("https://partner.example.test/jwks");
        form.setRedirectUris("https://partner.example.test/callback");
        form.setAllowedScopes("launch openid");
        return action;
    }

    @Test
    @DisplayName("should create an RS256 key when the request names no signature type")
    void shouldCreateRs256Key_whenNoTypeIsNamed() throws Exception {
        RotateSmartSigningKeyController rotate = new RotateSmartSigningKeyController(security, providerOf(service));
        RotateSmartSigningKeyForm rotateForm = new RotateSmartSigningKeyForm();
        rotateForm.setActionMode("rotate");
        rotate.execute(request, response, rotateForm);

        verify(service).rotateSigningKey(any(), eq("RS256"));
        assertThat(response.getStatus()).isEqualTo(303);
    }

    @Test
    @DisplayName("should refuse a signature type CARLOS cannot make instead of failing")
    void shouldRefuseRequest_whenTypeIsUnknown() throws Exception {
        RotateSmartSigningKeyController action = new RotateSmartSigningKeyController(security, providerOf(service));
        RotateSmartSigningKeyForm actionForm = new RotateSmartSigningKeyForm();
        actionForm.setActionMode("rotate");
        actionForm.setAlgorithm("HS256");

        action.execute(request, response, actionForm);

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
            var action = new RevokeSmartGrantsController(security, providerOf(revocations(grants, audit)));
            RevokeSmartGrantsForm actionForm = new RevokeSmartGrantsForm();
            actionForm.setScope("oneId");
            action.execute(request, response, actionForm);
            log.verify(() -> LogAction.addLogSynchronous(administrator, LogConst.DELETE, LogConst.CON_SMART_GRANTS,
                    "ONE ID", null, "revoked=" + revoked));
        }
        showPageAfterRedirect();

        verify(audit).recordSuccess("999998", null, "SMART_ONEID_GRANTS_REVOKED", "ADMIN", null, null, null);
        assertThat(request.getAttribute("smartOutcome")).isEqualTo("smart.admin.done.revoked");
        assertThat(request.getAttribute("smartOutcomeCount")).isEqualTo(revoked);
    }

    @Test
    @DisplayName("should record whose grants were revoked, how many and by whom")
    void shouldRecordTarget_whenOneProviderIsRevoked() throws Exception {
        SmartGrantRevocationCollaborator grants = mock(SmartGrantRevocationCollaborator.class);
        when(grants.revokeByProviderNo(eq("999997"), any())).thenReturn(3);
        SmartAuditService audit = mock(SmartAuditService.class);
        RevokeSmartGrantsController action = new RevokeSmartGrantsController(security, providerOf(revocations(grants, audit)));
        RevokeSmartGrantsForm actionForm = new RevokeSmartGrantsForm();
        actionForm.setScope("provider");
        actionForm.setTargetProviderNo(" 999997 ");

        try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
            action.execute(request, response, actionForm);
            log.verify(() -> LogAction.addLogSynchronous(administrator, LogConst.DELETE, LogConst.CON_SMART_GRANTS,
                    "provider 999997", null, "revoked=3"));
        }

        verify(audit).recordSuccess("999998", null, "ADMIN_SMART_REVOKE", "ADMIN", null, null, "999997");
        verify(grants, never()).revokeAllOneIdBacked(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAKE-client", ""})
    @DisplayName("should require a client id and end the access of only that application")
    void shouldRevokeOneApplication_byItsClientId(String clientId) throws Exception {
        SmartGrantRevocationCollaborator grants = mock(SmartGrantRevocationCollaborator.class);
        when(grants.revokeByClientId(eq(clientId), any())).thenReturn(2);
        SmartAuditService audit = mock(SmartAuditService.class);
        RevokeSmartGrantsController action = new RevokeSmartGrantsController(security, providerOf(revocations(grants, audit)));
        RevokeSmartGrantsForm actionForm = new RevokeSmartGrantsForm();
        actionForm.setScope("client");
        actionForm.setTargetClientId(clientId);
        if (clientId.isEmpty()) {
            action.execute(request, response, actionForm);
            assertThat(response.getStatus()).isEqualTo(400);
            verifyNoInteractions(grants, audit);
            return;
        }

        try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
            action.execute(request, response, actionForm);
            log.verify(() -> LogAction.addLogSynchronous(administrator, LogConst.DELETE, LogConst.CON_SMART_GRANTS,
                    "client " + clientId, null, "revoked=2"));
        }
        showPageAfterRedirect();

        verify(grants, never()).revokeAllOneIdBacked(any());
        verify(audit).recordSuccess("999998", null, "ADMIN_SMART_CLIENT_REVOKE", "ADMIN", clientId, null, null);
        assertThat(request.getAttribute("smartOutcomeCount")).isEqualTo(2);
    }

    @Test
    @DisplayName("should tell the page what the other buttons did")
    void shouldReportOutcome_forEachButton() throws Exception {
        saveAction(mock(SmartClientDao.class)).execute(request, response, form);
        showPageAfterRedirect();
        assertThat(request.getAttribute("smartOutcome")).isEqualTo("smart.admin.done.saved");

        RotateSmartSigningKeyController rotate = new RotateSmartSigningKeyController(security, providerOf(service));
        RotateSmartSigningKeyForm rotateForm = new RotateSmartSigningKeyForm();
        rotateForm.setActionMode("rotate");
        rotate.execute(request, response, rotateForm);
        showPageAfterRedirect();
        assertThat(request.getAttribute("smartOutcome")).isEqualTo("smart.admin.done.rotated");

        WithdrawSmartSigningKeyController withdraw = new WithdrawSmartSigningKeyController(security, providerOf(service));
        WithdrawSmartSigningKeyForm withdrawForm = new WithdrawSmartSigningKeyForm();
        withdrawForm.setKid("FAKE-key");
        withdraw.execute(request, response, withdrawForm);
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
        assertThat(new ViewSmartClientsController(security, providerOf(service)).execute(request, response)).isEqualTo("success");
        request.setMethod("POST");
        response.reset();
    }

    private static SmartPlatformConfigDao configuration() {
        SmartPlatformConfigDao configs = mock(SmartPlatformConfigDao.class);
        SmartPlatformConfig config = new SmartPlatformConfig();
        config.setId(1);
        config.setSmartEnabled(true);
        config.setFhirBaseUrl("https://emr.example.test/carlos/fhir/r4");
        when(configs.findSingleton()).thenReturn(java.util.Optional.of(config));
        return configs;
    }

    private SmartAdminService revocations(SmartGrantRevocationCollaborator grants, SmartAuditService audit) {
        var admin = new SmartAdminService(configuration(), mock(SmartClientDao.class),
                mock(SmartSigningKeyDao.class), mock(SmartKeyEnvelopeService.class), null, security, audit, null);
        admin.setRevocationCollaborator(grants);
        return admin;
    }
}
