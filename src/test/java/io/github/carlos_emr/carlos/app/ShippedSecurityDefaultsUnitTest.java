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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.app;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;

import jakarta.servlet.FilterConfig;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Runs the real {@link RateLimitFilter} against the shipped {@code carlos.properties}.
 * A deployment with no override must throttle credential guessing on the pre-authentication routes,
 * yet must not throttle a clinic whose staff share one NAT address, and must not treat a private
 * address range as trusted for the login PIN and lockout checks.
 *
 * @since 2026-12-04
 */
@Tag("unit")
@Tag("security")
@DisplayName("shipped security defaults")
class ShippedSecurityDefaultsUnitTest extends CarlosUnitTestBase {

    private static final Path SHIPPED_PROPERTIES = Path.of("src/main/resources/carlos.properties");
    private static final Set<String> ACTIVE = Set.of("true", "yes", "on");
    private static final String CLIENT = "198.51.100.7";

    private Properties shipped;
    private MockedStatic<CarlosProperties> propertiesStatic;
    private RateLimitFilter filter;

    @BeforeEach
    void setUp() throws Exception {
        shipped = new Properties();
        try (Reader reader = Files.newBufferedReader(SHIPPED_PROPERTIES, StandardCharsets.ISO_8859_1)) {
            shipped.load(reader);
        }
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty(anyString())).thenAnswer(call -> shipped.getProperty(call.getArgument(0)));
        when(properties.isPropertyActive(anyString())).thenAnswer(call -> ACTIVE.contains(
                shipped.getProperty(call.getArgument(0), "").trim().toLowerCase(Locale.ROOT)));
        propertiesStatic = mockStatic(CarlosProperties.class);
        propertiesStatic.when(CarlosProperties::getInstance).thenReturn(properties);
        filter = new RateLimitFilter();
        filter.init(mock(FilterConfig.class));
    }

    @AfterEach
    void tearDown() {
        filter.destroy();
        propertiesStatic.close();
    }

    @ParameterizedTest(name = "{0} allows {1} per minute")
    @CsvSource({
            "/login, 30",
            "/mfa/loginMfa, 30",
            "/forcepasswordresetSubmit, 10",
            "/ws/LoginService, 30"
    })
    @DisplayName("should refuse a credential route once one address exceeds its tier")
    void shouldRefuseCredentialRoute_whenAddressExceedsTier(String route, int allowed) throws Exception {
        for (int i = 0; i < allowed; i++) {
            assertThat(post(route).getStatus()).as("attempt %d", i + 1).isEqualTo(200);
        }

        MockHttpServletResponse refused = post(route);

        assertThat(refused.getStatus()).isEqualTo(429);
        assertThat(refused.getHeader("Retry-After")).isNotBlank();
    }

    @Test
    @DisplayName("should not throttle a busy clinic sharing one address during ordinary use")
    void shouldNotThrottleClinicTraffic_withSharedAddress() throws Exception {
        for (int i = 0; i < 1500; i++) {
            MockHttpServletRequest request = request("GET", i % 2 == 0
                    ? "/provider/providercontrol" : "/library/bootstrap/5.3.8/css/bootstrap.min.css");
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertThat(chain.getRequest()).as("request %d", i + 1).isNotNull();
        }
    }

    @Test
    @DisplayName("should trust no address range for the login PIN and lockout checks")
    void shouldTrustNoAddressRange_forLoginChecks() {
        assertThat(shipped.getProperty("login_local_ip")).isNotNull().isBlank();
    }

    private MockHttpServletResponse post(String route) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request("POST", route), response, new MockFilterChain());
        return response;
    }

    private static MockHttpServletRequest request(String method, String route) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/carlos" + route);
        request.setContextPath("/carlos");
        request.setServletPath(route);
        request.setRemoteAddr(CLIENT);
        return request;
    }
}
