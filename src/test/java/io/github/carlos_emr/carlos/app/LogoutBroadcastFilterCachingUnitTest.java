/**
 * Copyright (C) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * You may redistribute it and/or modify it under the terms of the GNU Affero General Public License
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

import io.github.carlos_emr.CarlosProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Unit tests for reactive {@code INACTIVITY_LIMIT_MINS} caching and precompiled path-parameter
 * stripping in {@link LogoutBroadcastFilter}.
 *
 * @since 2026-12-25
 */
@Tag("unit")
@DisplayName("LogoutBroadcastFilter reactive caching and matrix-parameter stripping")
class LogoutBroadcastFilterCachingUnitTest {

    private LogoutBroadcastFilter filter;
    private CarlosProperties properties;
    private MockedStatic<CarlosProperties> staticProperties;

    @BeforeEach
    void setUp() throws Exception {
        properties = mock(CarlosProperties.class);
        staticProperties = mockStatic(CarlosProperties.class);
        staticProperties.when(CarlosProperties::getInstance).thenReturn(properties);

        filter = new LogoutBroadcastFilter();
        FilterConfig config = mock(FilterConfig.class);
        when(config.getInitParameter("exclusions")).thenReturn("/logoutPage,/status/SessionHeartbeat");
        filter.init(config);
    }

    @AfterEach
    void tearDown() {
        staticProperties.close();
    }

    @Test
    @DisplayName("should react immediately when INACTIVITY_LIMIT_MINS changes across requests")
    void shouldReactImmediately_whenInactivityLimitPropertyChanges() throws Exception {
        when(properties.getProperty("INACTIVITY_LIMIT_MINS")).thenReturn("45");
        assertThat(renderAuthenticatedHtml("/provider/providercontrol"))
                .contains("data-inactivity-minutes=\"45\"");

        // Same raw property value stays cached at 45.
        assertThat(renderAuthenticatedHtml("/provider/providercontrol"))
                .contains("data-inactivity-minutes=\"45\"");

        // Runtime property change invalidates the cached parse immediately.
        when(properties.getProperty("INACTIVITY_LIMIT_MINS")).thenReturn(" 15 ");
        assertThat(renderAuthenticatedHtml("/provider/providercontrol"))
                .contains("data-inactivity-minutes=\"15\"");

        // Malformed value falls back to default 60, and recovering to a valid value applies immediately.
        when(properties.getProperty("INACTIVITY_LIMIT_MINS")).thenReturn("not-a-number");
        assertThat(renderAuthenticatedHtml("/provider/providercontrol"))
                .contains("data-inactivity-minutes=\"60\"");

        when(properties.getProperty("INACTIVITY_LIMIT_MINS")).thenReturn("30");
        assertThat(renderAuthenticatedHtml("/provider/providercontrol"))
                .contains("data-inactivity-minutes=\"30\"");
    }

    @Test
    @DisplayName("should strip matrix parameters when checking exclusion paths")
    void shouldStripMatrixParameters_whenMatchingExclusions() throws Exception {
        when(properties.getProperty("INACTIVITY_LIMIT_MINS")).thenReturn("60");
        MockHttpServletRequest request = new MockHttpServletRequest("GET",
                "/carlos/status;v=1/SessionHeartbeat;jsessionid=ABC123");
        request.setContextPath("/carlos");
        request.setServletPath("");
        request.getSession(true).setAttribute("user", "999");

        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> {
            res.setContentType("text/html;charset=UTF-8");
            res.getWriter().write("<html><body>ok</body></html>");
        };

        filter.doFilter(request, response, chain);
        assertThat(response.getContentAsString()).doesNotContain("/share/javascript/logoutBroadcast.js");
    }

    private String renderAuthenticatedHtml(String servletPath) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos" + servletPath);
        request.setContextPath("/carlos");
        request.setServletPath(servletPath);
        request.getSession(true).setAttribute("user", "999");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> {
            res.setContentType("text/html;charset=UTF-8");
            res.getWriter().write("<html><body>ok</body></html>");
        });
        return response.getContentAsString();
    }
}
