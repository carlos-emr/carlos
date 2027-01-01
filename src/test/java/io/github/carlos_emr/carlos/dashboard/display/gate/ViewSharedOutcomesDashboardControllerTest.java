/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * Maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.dashboard.display.gate;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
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

@DisplayName("ViewSharedOutcomesDashboardController Unit Tests")
@Tag("unit")
@Tag("gate")
class ViewSharedOutcomesDashboardControllerTest {

    private static final String ADDRESS = "/web/dashboard/display/sharedOutcomesDashboard";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final DashboardManager dashboards = mock(DashboardManager.class);
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), eq("_dashboardDisplay"), eq("r"), isNull())).thenReturn(true);
        when(dashboards.getSharedOutcomesDashboardLaunchURL(any())).thenReturn("https://dashboard.example.invalid?encodedParams=FAKE");
        pages = PageServletFixture.with(rights, ViewSharedOutcomesDashboardController.class,
                () -> new ViewSharedOutcomesDashboardController(dashboards));
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldShowThePage_whenAuthorized(String method) throws Exception {
        MockHttpServletRequest request = pages.signedIn(method, ADDRESS);
        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/web/dashboard/display/sharedOutcomesDashboard.jsp");
        assertThat(request.getAttribute("page")).isInstanceOf(SharedOutcomesDashboardViewModel.class);
        SharedOutcomesDashboardViewModel page = (SharedOutcomesDashboardViewModel) request.getAttribute("page");
        assertThat(page.launchUrl()).isEqualTo("https://dashboard.example.invalid?encodedParams=FAKE");
        assertThat(page.refreshUrl()).isEqualTo("/carlos/web/dashboard/OutcomesDashboard");
        assertThat(page.drilldownUrl()).isEqualTo("/carlos/web/dashboard/display/DrilldownDisplayBySharedMetricSet");
    }

    @Test
    void shouldAnswerWithForbidden_whenPrivilegeDenied() throws Exception {
        when(rights.hasPrivilege(any(), eq("_dashboardDisplay"), eq("r"), isNull())).thenReturn(false);

        assertThat(pages.send(pages.signedIn("GET", ADDRESS)).getStatus()).isEqualTo(403);
    }

    @Test
    void shouldAnswerWithMethodNotAllowed_onPost() throws Exception {
        assertThat(pages.send(pages.signedIn("POST", ADDRESS)).getStatus()).isEqualTo(405);
    }
}
