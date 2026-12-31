/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.smart.web;

import static io.github.carlos_emr.carlos.app.mvc.PageServletFixture.CONTEXT_PATH;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.LIST;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartKeyEnvelopeService;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartClientDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartSigningKeyDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** The requests that the buttons of the SMART administration send, and what the page says afterwards. */
@DisplayName("SMART administration")
@Tag("unit")
class SmartAdminControllerUnitTest {

    private static final String PAGE = "/WEB-INF/jsp/integration/smart/adminClients.jsp";
    private static final String VIEW = "/admin/smart/viewClients";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final SmartAdminService service = mock(SmartAdminService.class);
    private final ObjectProvider<SmartAdminService> administration = mock();
    private final PageServletFixture pages = PageServletFixture.with(rights, SmartAdminController.class,
            () -> new SmartAdminController(rights, administration), SmartFailures.class);
    private final LoggedInInfo administrator = new LoggedInInfo();
    private MockHttpServletRequest request;

    @BeforeEach
    void signIn() {
        when(rights.hasPrivilege(any(), eq(SmartPrivileges.SMART_ADMIN), anyString(), isNull())).thenReturn(true);
        when(administration.getObject()).thenReturn(service);
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        administrator.setLoggedInProvider(provider);
    }

    @AfterEach
    void close() {
        pages.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"saveConfig", "saveClient", "setClientEnabled", "rotateKey", "withdrawKey",
            "revokeGrantsOfClient", "revokeGrantsOfProvider", "revokeGrantsFromOneId", "revokeGrantsAll"})
    void shouldChangeNothing_forSomebodyWhoMayOnlyRead(String operation) throws Exception {
        when(rights.hasPrivilege(any(), eq(SmartPrivileges.SMART_ADMIN), eq("w"), isNull())).thenReturn(false);
        assertThat(get("").getForwardedUrl()).isEqualTo(PAGE);
        assertThat(request.getAttribute("canWriteSmart")).isEqualTo(false);

        assertThat(post(operation, Map.of()).getStatus()).isEqualTo(403);

        verify(service).listClients(administrator);
        verify(service).platformConfig(administrator);
        verify(service).listSigningKeys(administrator);
        verifyNoMoreInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"saveConfig", "saveClient", "setClientEnabled", "rotateKey", "withdrawKey",
            "revokeGrantsOfClient", "revokeGrantsOfProvider", "revokeGrantsFromOneId", "revokeGrantsAll"})
    void shouldChangeNothing_forALink(String operation) throws Exception {
        assertThat(send("GET", operation, Map.of()).getStatus()).isEqualTo(405);

        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldSwitchOnlyTheNamedApplication_onOrOff(boolean enabled) throws Exception {
        MockHttpServletResponse answer =
                post("setClientEnabled", Map.of("clientId", "FAKE-client", "enabled", String.valueOf(enabled)));

        verify(service).setClientEnabled(administrator, "FAKE-client", enabled);
        assertThat(answer.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + VIEW + "?saved=1");
    }

    @Test
    @DisplayName("should not take a missing choice for off, which would end the access of the application")
    void shouldRefuseTheSwitch_withoutTheNewState() throws Exception {
        assertThat(post("setClientEnabled", Map.of("clientId", "FAKE-client")).getStatus()).isEqualTo(400);

        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @CsvSource({"400, invalid_request", "404, not_found", "503, server_error"})
    @DisplayName("should answer with the status that the service gives its refusal")
    void shouldAnswerWithItsStatus_whenTheServiceRefuses(int status, String error) throws Exception {
        var refusal = new SmartProtocolException(status, error, "FAKE refusal");
        doThrow(refusal).when(service).setClientEnabled(administrator, "FAKE-gone", true);
        when(service.listClients(administrator)).thenThrow(refusal);

        assertThat(post("setClientEnabled", Map.of("clientId", "FAKE-gone", "enabled", "true")).getStatus())
                .isEqualTo(status);
        assertThat(get("").getStatus()).isEqualTo(status);
    }

    @ParameterizedTest
    @CsvSource({"true, true", "'', false"})
    @DisplayName("should save the settings and let the page say so")
    void shouldSaveTheSettings_asTheFormSendsThem(String checkbox, boolean enabled) throws Exception {
        Map<String, String> settings = new HashMap<>(Map.of("fhirBaseUrl", "https://emr.example.test/carlos/fhir/r4"));
        if (!checkbox.isEmpty()) {
            settings.put("smartEnabled", checkbox);
        }

        MockHttpServletResponse answer = post("saveConfig", settings);

        verify(service).savePlatformConfig(administrator, enabled, "https://emr.example.test/carlos/fhir/r4");
        assertThat(answer.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + VIEW + "?saved=1");
    }

    @Test
    @DisplayName("should hand the page the keys without their private part")
    void shouldShowSigningKeys_withoutPrivatePart() throws Exception {
        SmartKeyEnvelopeService envelopes = new SmartKeyEnvelopeService(new SecretKeySpec(new byte[32], "AES"));
        SmartSigningKeyDao keys = mock(SmartSigningKeyDao.class);
        SmartSigningKey key = envelopes.generateSigningKey("ES384", "999998", Instant.parse("2026-12-24T12:05:00Z"));
        when(keys.findActiveKeys()).thenReturn(List.of(key));
        use(new SmartAdminService(
                configuration(), mock(SmartClientDao.class), keys, envelopes, null, rights, null, null));

        assertThat(get("").getForwardedUrl()).isEqualTo(PAGE);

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
        SmartClientDao clients = useRealService();
        Map<String, String> form = acceptedForm();
        form.put(field, entry);

        MockHttpServletResponse answer = post("saveClient", form);

        assertThat(answer.getStatus()).isEqualTo(400);
        assertThat(answer.getForwardedUrl()).isEqualTo(PAGE);
        assertThat(request.getAttribute("smartClientErrors")).isEqualTo(Map.of(field, messageKey));
        verify(clients, never()).persist(any());
        assertThat(request.getAttribute("canWriteSmart")).isEqualTo(true);
        assertThat(request.getAttribute("smartClients")).isEqualTo(List.of());
    }

    @Test
    @DisplayName("should ask for a key when the application signs its requests")
    void shouldAskForKeySet_whenApplicationSignsItsRequests() throws Exception {
        useRealService();
        Map<String, String> form = acceptedForm();
        form.put("authMethod", "private_key_jwt");
        form.put("jwksUri", " ");

        assertThat(post("saveClient", form).getForwardedUrl()).isEqualTo(PAGE);

        assertThat(request.getAttribute("smartClientErrors"))
                .isEqualTo(Map.of("jwksJson", "smart.admin.error.keySetMissing"));
    }

    @Test
    @DisplayName("should keep the entries but never hand back a secret or key material")
    void shouldKeepEntries_withoutSecretAndKeySet() throws Exception {
        useRealService();
        Map<String, String> form = acceptedForm();
        form.put("jwksJson", "{\"keys\":[{\"kty\":\"oct\",\"k\":\"FAKE-shared\"}]}");

        assertThat(post("saveClient", form).getForwardedUrl()).isEqualTo(PAGE);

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

    @Test
    void shouldRegisterTheApplication_withEachAddressOfTheForm() throws Exception {
        Map<String, String> form = acceptedForm();
        form.put("redirectUris", " https://partner.example.test/a \r\n\r\nhttps://partner.example.test/b,https://partner.example.test/c");

        assertThat(post("saveClient", form).getRedirectedUrl()).isEqualTo(CONTEXT_PATH + VIEW + "?saved=1");

        verify(service).registerClient(administrator, "FAKE-client", "FAKE App", "client_secret_basic",
                "FAKE-secret-0123456789", "https://partner.example.test/jwks", null,
                List.of("https://partner.example.test/a", "https://partner.example.test/b", "https://partner.example.test/c"),
                "launch openid");
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {"-, RS256", "' ', RS256", "RS256, RS256", "RS384, RS384", "' ES384 ', ES384"})
    void shouldCreateAKey_ofTheChosenType(String chosen, String algorithm) throws Exception {
        MockHttpServletResponse answer = post("rotateKey", chosen == null ? Map.of() : Map.of("algorithm", chosen));

        verify(service).rotateSigningKey(administrator, algorithm);
        assertThat(answer.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + VIEW + "?rotated=1");
    }

    @Test
    @DisplayName("should refuse a signature type CARLOS cannot make instead of failing")
    void shouldRefuseRequest_whenTypeIsUnknown() throws Exception {
        assertThat(post("rotateKey", Map.of("algorithm", "HS256")).getStatus()).isEqualTo(400);

        verifyNoInteractions(service);
    }

    @Test
    void shouldMakeNoKey_whenTheFormerWayOfWithdrawingOneIsUsed() throws Exception {
        assertThat(post("rotateKey", Map.of("actionMode", "deactivate", "deactivateKid", "FAKE-key")).getStatus())
                .isEqualTo(400);

        verifyNoInteractions(service);
    }

    @Test
    void shouldWithdrawTheKey_whoseButtonWasPressed() throws Exception {
        MockHttpServletResponse answer = post("withdrawKey", Map.of("kid", "FAKE-key"));

        verify(service).withdrawSigningKey(administrator, "FAKE-key");
        assertThat(answer.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + VIEW + "?withdrawn=1");
    }

    @ParameterizedTest
    @CsvSource({
            "revokeGrantsOfClient,   targetClientId,   ' FAKE-client ', client FAKE-client, ADMIN_SMART_CLIENT_REVOKE",
            "revokeGrantsOfProvider, targetProviderNo, ' 999997 ',      provider 999997,    ADMIN_SMART_REVOKE",
            "revokeGrantsFromOneId,  '',               '',              ONE ID,             SMART_ONEID_GRANTS_REVOKED",
            "revokeGrantsAll,        '',               '',              all,                ADMIN_SMART_REVOKE_ALL"})
    @DisplayName("should end the access of only the target of the button and record whose, how many and by whom")
    void shouldRevokeOnlyTheTarget_ofTheButton(String operation, String field, String target, String recorded,
            String event) throws Exception {
        SmartGrantRevocationCollaborator grants = mock(SmartGrantRevocationCollaborator.class);
        when(grants.revokeByClientId(any(), any())).thenReturn(1);
        when(grants.revokeByProviderNo(any(), any())).thenReturn(2);
        when(grants.revokeAllOneIdBacked(any())).thenReturn(0);
        when(grants.revokeAll(any())).thenReturn(7);
        int revoked = switch (operation) {
            case "revokeGrantsOfClient" -> 1;
            case "revokeGrantsOfProvider" -> 2;
            case "revokeGrantsFromOneId" -> 0;
            default -> 7;
        };
        SmartAuditService audit = useRevocations(grants);

        MockHttpServletResponse answer;
        try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
            answer = post(operation, field.isEmpty() ? Map.of() : Map.of(field, target));
            log.verify(() -> LogAction.addLogSynchronous(administrator, LogConst.DELETE, LogConst.CON_SMART_GRANTS,
                    recorded, null, "revoked=" + revoked));
        }

        boolean client = field.equals("targetClientId");
        boolean provider = field.equals("targetProviderNo");
        verify(grants, times(client ? 1 : 0)).revokeByClientId("FAKE-client", event);
        verify(grants, times(provider ? 1 : 0)).revokeByProviderNo("999997", event);
        verify(grants, times(revoked == 0 ? 1 : 0)).revokeAllOneIdBacked(any());
        verify(grants, times(revoked == 7 ? 1 : 0)).revokeAll(event);
        verifyNoMoreInteractions(grants);
        verify(audit).recordSuccess("999998", null, event, "ADMIN",
                client ? "FAKE-client" : null, null, provider ? "999997" : null);

        assertThat(answer.getRedirectedUrl()).isEqualTo(CONTEXT_PATH + VIEW + "?revoked=" + revoked);
        get("?revoked=" + revoked);
        assertThat(request.getAttribute("smartOutcome")).isEqualTo("smart.admin.done.revoked");
        assertThat(request.getAttribute("smartOutcomeCount")).isEqualTo(revoked);
    }

    @ParameterizedTest
    @CsvSource({
            "revokeGrantsOfClient,   '',               ''",
            "revokeGrantsOfClient,   targetClientId,   ''",
            "revokeGrantsOfClient,   targetClientId,   '  '",
            "revokeGrantsOfClient,   targetProviderNo, 999997",
            "revokeGrantsOfProvider, '',               ''",
            "revokeGrantsOfProvider, targetProviderNo, ''",
            "revokeGrantsOfProvider, targetProviderNo, 99999999999999999",
            "revokeGrantsOfProvider, targetClientId,   FAKE-client",
            "revokeGrantsFromOneId,  targetClientId,   ''",
            "revokeGrantsFromOneId,  targetProviderNo, 999997",
            "revokeGrantsAll,        targetClientId,   FAKE-client",
            "revokeGrantsAll,        targetProviderNo, ''"})
    @DisplayName("should end nobody's access when the target is missing, unreadable or meant for another button")
    void shouldRevokeNothing_forAnotherTarget(String operation, String field, String target) throws Exception {
        SmartGrantRevocationCollaborator grants = mock(SmartGrantRevocationCollaborator.class);
        SmartAuditService audit = useRevocations(grants);

        assertThat(post(operation, field.isEmpty() ? Map.of() : Map.of(field, target)).getStatus()).isEqualTo(400);

        verifyNoInteractions(grants, audit);
    }

    @Test
    void shouldRevokeNothing_forAClientIdThatIsTooLong() throws Exception {
        SmartGrantRevocationCollaborator grants = mock(SmartGrantRevocationCollaborator.class);
        useRevocations(grants);

        assertThat(post("revokeGrantsOfClient", Map.of("targetClientId", "9".repeat(129))).getStatus()).isEqualTo(400);

        verifyNoInteractions(grants);
    }

    @ParameterizedTest
    @CsvSource({"saved=1, saved", "rotated=1, rotated", "withdrawn=1, withdrawn"})
    @DisplayName("should tell the page what the last button did")
    void shouldReportOutcome_forEachButton(String query, String done) throws Exception {
        get("?" + query);

        assertThat(request.getAttribute("smartOutcome")).isEqualTo("smart.admin.done." + done);
        assertThat(request.getAttribute("smartOutcomeCount")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "?revoked=", "?revoked=-1", "?revoked=FAKE", "?revoked=99999999999", "?rotated=0", "?saved=true"})
    @DisplayName("should show no outcome when the address holds none of the known ones")
    void shouldReportNothing_forOtherParameters(String query) throws Exception {
        assertThat(get(query).getForwardedUrl()).isEqualTo(PAGE);

        assertThat(request.getAttribute("smartOutcome")).isNull();
        assertThat(request.getAttribute("smartOutcomeCount")).isNull();
    }

    /** @param query empty, or a question mark with one parameter */
    private MockHttpServletResponse get(String query) throws Exception {
        String[] parameter = query.replace("?", "").split("=", 2);
        return send("GET", "viewClients", query.isEmpty() ? Map.of() : Map.of(parameter[0], parameter[1]));
    }

    private MockHttpServletResponse post(String operation, Map<String, String> form) throws Exception {
        return send("POST", operation, form);
    }

    private MockHttpServletResponse send(String method, String operation, Map<String, String> form) throws Exception {
        request = pages.request(method, "/admin/smart/" + operation);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), administrator);
        form.forEach((name, value) -> {
            if (value != null) {
                request.addParameter(name, value);
            }
        });
        return pages.send(request);
    }

    private static Map<String, String> acceptedForm() {
        return new HashMap<>(Map.of(
                "clientId", "FAKE-client",
                "displayName", "FAKE App",
                "authMethod", "client_secret_basic",
                "clientSecret", "FAKE-secret-0123456789",
                "jwksUri", "https://partner.example.test/jwks",
                "redirectUris", "https://partner.example.test/callback",
                "allowedScopes", "launch openid"));
    }

    private void use(SmartAdminService real) {
        when(administration.getObject()).thenReturn(real);
    }

    /** @return where the real service stores an application */
    private SmartClientDao useRealService() {
        SmartClientDao clients = mock(SmartClientDao.class);
        use(new SmartAdminService(configuration(), clients, mock(SmartSigningKeyDao.class),
                new SmartKeyEnvelopeService(new SecretKeySpec(new byte[32], "AES")), null, rights, null, null));
        return clients;
    }

    private SmartAuditService useRevocations(SmartGrantRevocationCollaborator grants) {
        SmartAuditService audit = mock(SmartAuditService.class);
        SmartAdminService real = new SmartAdminService(configuration(), mock(SmartClientDao.class),
                mock(SmartSigningKeyDao.class), mock(SmartKeyEnvelopeService.class), null, rights, audit, null);
        real.setRevocationCollaborator(grants);
        use(real);
        return audit;
    }

    private static SmartPlatformConfigDao configuration() {
        SmartPlatformConfigDao configs = mock(SmartPlatformConfigDao.class);
        SmartPlatformConfig config = new SmartPlatformConfig();
        config.setId(1);
        config.setSmartEnabled(true);
        config.setFhirBaseUrl("https://emr.example.test/carlos/fhir/r4");
        when(configs.findSingleton()).thenReturn(Optional.of(config));
        return configs;
    }
}
