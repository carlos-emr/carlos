/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.fail;

@Tag("unit")
class MobileProtocolUnitTest extends CarlosUnitTestBase {
    private final Properties properties = new Properties();
    private final MockHttpServletRequest request = new MockHttpServletRequest();

    private MockHttpServletResponse invoke(String path) throws Exception {
        request.setMethod("GET");
        request.setSecure(true);
        request.setServletPath(path);
        request.setRequestURI(request.getContextPath() + path);
        var response = new MockHttpServletResponse();
        var settings = new MobileSettings(properties);
        settings.initialized();
        new MobileProtocol(settings, null, null).doFilter(request, response,
                (req, res) -> fail("protocol must not reach a website filter"));
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(request.getSession(false)).isNull();
        return response;
    }

    @Test
    void shouldRecognizeOnlyFormMediaTypes_whenContentTypeHasParameters() {
        assertThat(MobileProtocol.formEncoded("application/x-www-form-urlencoded")).isTrue();
        assertThat(MobileProtocol.formEncoded("Application/X-Www-Form-Urlencoded; charset=UTF-8")).isTrue();
        assertThat(MobileProtocol.formEncoded(null)).isFalse();
        assertThat(MobileProtocol.formEncoded(";")).isFalse();
        assertThat(MobileProtocol.formEncoded("text/plain")).isFalse();
        assertThat(MobileProtocol.formEncoded("applıcation/x-www-form-urlencoded")).isFalse();
    }

    @Test
    void shouldStayUnavailable_whenNoMobileConfigurationExists() throws Exception {
        assertThat(invoke("/mobile/v1/capabilities").getStatus()).isEqualTo(404);
        properties.setProperty("mobile.enabled", "true");
        assertThat(invoke("/mobile/v1/capabilities").getStatus()).isEqualTo(503);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/carlos"})
    void shouldPublishOnlyImplementedMetadata_forConfiguredContext(String context) throws Exception {
        String issuer = "https://example.test" + context;
        properties.setProperty("mobile.enabled", "true");
        properties.setProperty("mobile.issuer", issuer);
        properties.setProperty("mobile.redirect", "https://app.example.test/callback");
        properties.setProperty("mobile.zone", "America/Toronto");
        request.setContextPath(context);
        request.addHeader("X-Forwarded-Host", "untrusted.invalid");
        var response = invoke("/.well-known/oauth-authorization-server");
        assertThat(response.getStatus()).isEqualTo(200);
        var json = new ObjectMapper().readTree(response.getContentAsByteArray());
        assertThat(json.path("issuer").asText()).isEqualTo(issuer);
        assertThat(json.path("authorization_endpoint").asText()).isEqualTo(issuer + "/oauth2/authorize");
        assertThat(json.path("token_endpoint").asText()).isEqualTo(issuer + "/oauth2/token");
        assertThat(json.path("authorization_response_iss_parameter_supported").asBoolean()).isTrue();
        assertThat(json.path("revocation_endpoint").isMissingNode()).isTrue();
        assertThat(json.path("grant_types_supported").toString()).isEqualTo("[\"authorization_code\"]");
    }
}
