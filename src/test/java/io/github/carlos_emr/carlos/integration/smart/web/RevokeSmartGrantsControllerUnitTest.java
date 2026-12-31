/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.smart.web;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAdminService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/** Which requests may end the access of applications. */
@Tag("unit")
@Tag("security")
@DisplayName("Revoking SMART grants")
class RevokeSmartGrantsControllerUnitTest {

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final SmartAdminService service = mock(SmartAdminService.class);

    /** A number stands for a target of that many characters. */
    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {"-, -, -", "'', -, -", "unknown, -, -", "PROVIDER, 6, -",
            "provider, -, -", "provider, 0, -", "provider, ' ', -", "provider, '\u0001', -", "provider, 17, -",
            "provider, 6, 6", "provider, 6, 0",
            "client, -, -", "client, -, 0", "client, -, ' '", "client, -, 129", "client, 6, 6", "client, 0, 6",
            "all, 6, -", "all, 0, -", "all, -, 6", "all, -, 0", "oneId, 0, -", "oneId, -, 6"})
    @DisplayName("should refuse a request that leaves open whose access ends")
    void shouldAnswer400_whenTheTargetDoesNotFitTheScope(String scope, String provider, String client) throws Exception {
        assertThat(send(true, scope, provider, client).getStatus()).isEqualTo(400);
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {"provider, 16, -", "client, -, 128", "all, -, -"})
    @DisplayName("should end the access that the scope names")
    void shouldRevoke_whenTheTargetFitsTheScope(String scope, String provider, String client) throws Exception {
        assertThat(send(true, scope, provider, client).getStatus()).isEqualTo(303);
        verify(service).revokeGrants(any(), eq(target(client)), eq(target(provider)), eq("all".equals(scope)));
    }

    @Test
    @DisplayName("should end the access that came with ONE ID")
    void shouldRevokeOneIdGrants_forTheirScope() throws Exception {
        assertThat(send(true, "oneId", null, null).getStatus()).isEqualTo(303);
        verify(service).revokeOneIdGrants(any());
    }

    @Test
    @DisplayName("should ask for the right before the form is looked at")
    void shouldAnswer403_withoutTheRight() throws Exception {
        assertThat(send(false, "unknown", null, null).getStatus()).isEqualTo(403);
        verifyNoInteractions(service);
    }

    private MockHttpServletResponse send(boolean allowed, String scope, String provider, String client) throws Exception {
        when(rights.hasPrivilege(any(), eq(SmartPrivileges.SMART_ADMIN), eq("w"), isNull())).thenReturn(allowed);
        try (MockedStatic<LogAction> log = mockStatic(LogAction.class);
             PageServletFixture pages = PageServletFixture.with(rights, RevokeSmartGrantsController.class,
                     () -> new RevokeSmartGrantsController(rights, providerOf(service)))) {
            MockHttpServletRequest request = pages.signedIn("POST", "/admin/smart/revokeGrants");
            add(request, "scope", scope);
            add(request, "targetProviderNo", target(provider));
            add(request, "targetClientId", target(client));
            return pages.send(request);
        }
    }

    private static String target(String given) {
        return StringUtils.isNumeric(given) ? "9".repeat(Integer.parseInt(given)) : given;
    }

    private static void add(MockHttpServletRequest request, String field, String text) {
        if (text != null) {
            request.addParameter(field, text);
        }
    }
}
