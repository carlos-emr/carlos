/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv.oauth;

import io.github.carlos_emr.carlos.webserv.rest.RestRequestContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("unit")
class OAuthRequestScopeUnitTest {
    @Test
    void shouldRestoreTheOuterProvider_whenANestedRequestFails() {
        var service = new AbstractServiceImpl() { };
        var outer = new MockHttpServletRequest();
        var inner = new MockHttpServletRequest();
        outer.setAttribute("oauth.provider.no", "101");
        inner.setAttribute("oauth.provider.no", "202");

        RestRequestContext.bind(outer, new MockHttpServletResponse()).run(() -> {
            assertThat(service.getOAuthProviderNo()).isEqualTo("101");
            assertThatThrownBy(service::getLoggedInInfo).isInstanceOf(IllegalStateException.class)
                    .hasMessage("Authentication info is not available.");
            assertThatThrownBy(() -> RestRequestContext.bind(inner, new MockHttpServletResponse()).run(() -> {
                assertThat(service.getOAuthProviderNo()).isEqualTo("202");
                throw new IllegalStateException("fixture");
            })).isInstanceOf(IllegalStateException.class).hasMessage("fixture");
            assertThat(service.getOAuthProviderNo()).isEqualTo("101");
        });
        assertThat(service.getHttpServletRequest()).isNull();
        assertThatThrownBy(service::getOAuthProviderNo).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(service::getLoggedInInfo).isInstanceOf(IllegalStateException.class);
        assertThat(RestRequestContext.response()).isNull();
    }
}
