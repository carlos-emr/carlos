/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import com.sun.net.httpserver.HttpServer;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link CpsoSearchController}, including redirect refusal, JSON sanitization,
 * input validation, and authorization checks.
 *
 * @since 2026-12-27
 */
@Tag("unit")
@DisplayName("CpsoSearchController unit tests")
class CpsoSearchControllerUnitTest {

    private HttpServer server;
    private SecurityInfoManager securityInfoManager;
    private LoggedInInfo loggedInInfo;
    private String baseUrl;
    private final AtomicInteger redirectTargetHits = new AtomicInteger();
    private final AtomicReference<String> lastRequestBody = new AtomicReference<>();
    private volatile int responseStatus = 200;
    private volatile String responseBody = "{\"totalcount\":1,\"results\":[{\"name\":\"FAKE Doctor\"}]}";
    private volatile String redirectLocation = null;

    @BeforeEach
    void setUp() throws IOException {
        securityInfoManager = mock(SecurityInfoManager.class);
        loggedInInfo = new LoggedInInfo();
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin,_admin.consult"), eq("w"), isNull()))
                .thenReturn(true);

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/search", exchange -> {
            lastRequestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            if (redirectLocation != null) {
                exchange.getResponseHeaders().set("Location", redirectLocation);
            }
            byte[] payload = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(responseStatus, payload.length);
            exchange.getResponseBody().write(payload);
            exchange.close();
        });
        server.createContext("/redirected", exchange -> {
            redirectTargetHits.incrementAndGet();
            byte[] payload = "{\"totalcount\":99,\"results\":[]}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, payload.length);
            exchange.getResponseBody().write(payload);
            exchange.close();
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    /** The controller for this request, asking the test's own server instead of the CPSO's. */
    private CpsoSearchController controller(MockHttpServletRequest request, MockHttpServletResponse response) {
        PageRequests.open(request, response);
        return new CpsoSearchController(securityInfoManager) {
            @Override
            String searchEndpointUrl() {
                return baseUrl + "/search";
            }
        };
    }

    @AfterEach
    void tearDown() {
        PageRequests.clear();
        if (server != null) {
            server.stop(0);
        }
    }

    private MockHttpServletRequest authenticatedRequest(String lastName, String firstName) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/CpsoSearchController");
        request.getSession(true).setAttribute(loggedInInfo.getLoggedInInfoKey(), loggedInInfo);
        if (lastName != null) {
            request.setParameter("lastName", lastName);
        }
        if (firstName != null) {
            request.setParameter("firstName", firstName);
        }
        return request;
    }

    @Test
    @DisplayName("should refuse HTTP redirects without following Location header")
    void shouldRefuseHttpRedirects_whenUpstreamRespondsWith302() throws Exception {
        responseStatus = 302;
        redirectLocation = baseUrl + "/redirected";
        responseBody = "";
        MockHttpServletRequest request = authenticatedRequest("Smith", "Jo");
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (var logs = mockStatic(LogAction.class)) {
            CpsoSearchController action = controller(request, response);
            assertThat(action.execute()).isNull();
        }

        assertThat(redirectTargetHits.get()).isZero();
        assertThat(response.getContentAsString()).contains("CPSO_SERVICE_UNAVAILABLE");
    }

    @Test
    @DisplayName("should return validated JSON when upstream responds 200 OK")
    void shouldReturnValidatedJson_whenUpstreamSucceeds() throws Exception {
        MockHttpServletRequest request = authenticatedRequest("Smith", "Jo");
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (var logs = mockStatic(LogAction.class)) {
            CpsoSearchController action = controller(request, response);
            assertThat(action.execute()).isNull();
        }

        assertThat(lastRequestBody.get()).isEqualTo("doctorType=Any&lastName=Smith&firstName=Jo");
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString()).isEqualTo("{\"totalcount\":1,\"results\":[{\"name\":\"FAKE Doctor\"}]}");
    }

    @Test
    @DisplayName("should return empty JSON when both query parameters are blank")
    void shouldReturnEmptyJson_whenQueryParametersAreBlank() throws Exception {
        MockHttpServletRequest request = authenticatedRequest("   ", "");
        MockHttpServletResponse response = new MockHttpServletResponse();

        CpsoSearchController action = controller(request, response);
        assertThat(action.execute()).isNull();
        assertThat(response.getContentAsString()).isEqualTo("{\"totalcount\":0,\"results\":[]}");
    }

    @Test
    @DisplayName("should return empty JSON when input exceeds max length")
    void shouldReturnEmptyJson_whenInputExceedsMaxLength() throws Exception {
        MockHttpServletRequest request = authenticatedRequest("A".repeat(101), null);
        MockHttpServletResponse response = new MockHttpServletResponse();

        CpsoSearchController action = controller(request, response);
        assertThat(action.execute()).isNull();
        assertThat(response.getContentAsString()).isEqualTo("{\"totalcount\":0,\"results\":[]}");
    }

    @Test
    @DisplayName("should return empty JSON when upstream response exceeds 512 KiB")
    void shouldReturnEmptyJson_whenUpstreamResponseExceedsSizeLimit() throws Exception {
        responseBody = "{\"data\":\"" + "x".repeat(520 * 1024) + "\"}";
        MockHttpServletRequest request = authenticatedRequest("Smith", null);
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (var logs = mockStatic(LogAction.class)) {
            CpsoSearchController action = controller(request, response);
            assertThat(action.execute()).isNull();
        }

        assertThat(response.getContentAsString()).isEqualTo("{\"totalcount\":0,\"results\":[]}");
    }

    @Test
    @DisplayName("should throw SecurityException when privilege is missing")
    void shouldThrowSecurityException_whenPrivilegeIsMissing() {
        when(securityInfoManager.hasPrivilege(any(), eq("_admin,_admin.consult"), eq("w"), isNull())).thenReturn(false);
        MockHttpServletRequest request = authenticatedRequest("Smith", null);
        MockHttpServletResponse response = new MockHttpServletResponse();

        CpsoSearchController action = controller(request, response);
        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_admin.consult");
    }
}
