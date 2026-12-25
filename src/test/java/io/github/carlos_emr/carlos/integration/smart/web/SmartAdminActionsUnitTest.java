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
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import javax.crypto.spec.SecretKeySpec;
import org.apache.struts2.ActionContext;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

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

    @BeforeEach
    void signIn() {
        when(security.hasPrivilege(any(), eq(SmartPrivileges.SMART_ADMIN), any(), eq((String) null))).thenReturn(true);
        LoggedInInfo administrator = new LoggedInInfo();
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
                ontario, mock(SmartClientDao.class), keys, envelopes, null, security, null, null);
        request.setMethod("GET");

        assertThat(new ViewSmartClients2Action(security, ontario, real).execute()).isEqualTo("success");

        assertThat(request.getAttribute("smartSigningKeys")).asInstanceOf(LIST).singleElement()
                .hasToString("SmartSigningKeyDto[kid=" + key.getKid() + ", algorithm=ES384, created="
                        + DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault())
                                .format(key.getCreatedAt()) + ", until=null]");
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
}
