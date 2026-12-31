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
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link CpsoSearchController}, including redirect refusal, JSON sanitization,
 * input validation, and authorization checks.
 *
 * @since 2026-12-27
 */
@Tag("unit")
@DisplayName("CpsoSearchController unit tests")
class CpsoSearchControllerUnitTest extends CarlosUnitTestBase {

    private static final String NOBODY = "{\"totalcount\":0,\"results\":[]}";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final AtomicInteger redirectTargetHits = new AtomicInteger();
    private final AtomicReference<String> lastRequestBody = new AtomicReference<>();
    private final AtomicInteger responseStatus = new AtomicInteger(200);
    private final AtomicReference<String> responseBody =
            new AtomicReference<>("{\"totalcount\":1,\"results\":[{\"name\":\"FAKE Doctor\"}]}");
    private final AtomicReference<String> redirectLocation = new AtomicReference<>();
    private HttpServer server;
    private String baseUrl;
    private PageServletFixture pages;

    @BeforeEach
    void setUp() throws IOException {
        when(rights.hasPrivilege(any(), eq("_admin.consult"), eq("w"), isNull())).thenReturn(true);

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/search", exchange -> {
            lastRequestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            if (redirectLocation.get() != null) {
                exchange.getResponseHeaders().set("Location", redirectLocation.get());
            }
            byte[] payload = responseBody.get().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(responseStatus.get(), payload.length);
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
        // The test's own server answers instead of the register of the CPSO.
        CpsoPhysicianLoader physicians = new CpsoPhysicianLoader(URI.create(baseUrl + "/search"));
        pages = PageServletFixture.with(rights, CpsoSearchController.class, () -> new CpsoSearchController(physicians));
    }

    @AfterEach
    void tearDown() {
        pages.close();
        server.stop(0);
    }

    private MockHttpServletResponse search(String lastName, String firstName) throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", "/encounter/CpsoSearch");
        if (lastName != null) {
            request.setParameter("lastName", lastName);
        }
        if (firstName != null) {
            request.setParameter("firstName", firstName);
        }
        return pages.send(request);
    }

    @Test
    @DisplayName("should refuse HTTP redirects without following Location header")
    void shouldRefuseHttpRedirects_whenUpstreamRespondsWith302() throws Exception {
        responseStatus.set(302);
        redirectLocation.set(baseUrl + "/redirected");
        responseBody.set("");

        assertThat(search("Smith", "Jo").getContentAsString()).contains("CPSO_SERVICE_UNAVAILABLE");

        assertThat(redirectTargetHits).hasValue(0);
    }

    @Test
    void shouldSayThatTheRegisterIsUnavailable_whenItsAnswerIsNotJson() throws Exception {
        responseBody.set("<html>FAKE maintenance</html>");

        assertThat(search("Smith", "Jo").getContentAsString())
                .isEqualTo("{\"totalcount\":0,\"results\":[],\"errorCode\":\"CPSO_SERVICE_UNAVAILABLE\"}");
    }

    @Test
    @DisplayName("should return validated JSON when upstream responds 200 OK")
    void shouldReturnValidatedJson_whenUpstreamSucceeds() throws Exception {
        MockHttpServletResponse response = search("Smith", "Jo");

        assertThat(lastRequestBody).hasValue("doctorType=Any&lastName=Smith&firstName=Jo");
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString()).isEqualTo("{\"totalcount\":1,\"results\":[{\"name\":\"FAKE Doctor\"}]}");
    }

    @Test
    @DisplayName("should return empty JSON when both query parameters are blank")
    void shouldReturnEmptyJson_whenQueryParametersAreBlank() throws Exception {
        assertThat(search("   ", "").getContentAsString()).isEqualTo(NOBODY);
        assertThat(lastRequestBody).hasNullValue();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("should return empty JSON when input exceeds max length")
    void shouldReturnEmptyJson_whenInputExceedsMaxLength(boolean lastName) throws Exception {
        String tooLong = "A".repeat(101);

        assertThat(search(lastName ? tooLong : null, lastName ? null : tooLong).getContentAsString()).isEqualTo(NOBODY);
        assertThat(lastRequestBody).hasNullValue();
    }

    @Test
    @DisplayName("should return empty JSON when upstream response exceeds 512 KiB")
    void shouldReturnEmptyJson_whenUpstreamResponseExceedsSizeLimit() throws Exception {
        responseBody.set("{\"data\":\"" + "x".repeat(520 * 1024) + "\"}");

        assertThat(search("Smith", null).getContentAsString()).isEqualTo(NOBODY);
    }

    @Test
    void shouldNeedOneOfTheTwoRights_toSearch() {
        DeclaredRights.assertNeeds(new CpsoSearchController(new CpsoPhysicianLoader()), "search",
                SecurityInfoManager.WRITE, "_admin", "_admin.consult");
    }
}
