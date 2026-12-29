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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.on.service.OhipReportGenerationService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Unit coverage for {@code ViewGenSimulationController} simulation-page result setup. */
@DisplayName("ViewGenSimulationController")
@Tag("unit")
@Tag("billing")
class ViewGenSimulationControllerUnitTest {

    @Test
    void shouldEncodeErrorMessage_beforeEmbeddingInSimulationHtml() {
        OhipReportGenerationService.SimulationResult result =
                new OhipReportGenerationService.SimulationResult(
                        "<table><tr><td>preview</td></tr></table>",
                        "bad <script>alert(1)</script><br>",
                        "2026-04-01",
                        "2026-04-30");

        String html = ViewGenSimulationController.formatSimulationHtml(result);

        assertThat(html).contains("bad &lt;script&gt;alert(1)&lt;/script&gt;<br>");
        assertThat(html).doesNotContain("<script>");
        assertThat(html).endsWith("<table><tr><td>preview</td></tr></table>");
    }

    @Test
    void shouldThrowSecurityException_whenBillingReadPrivilegeMissing() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        OhipReportGenerationService service = mock(OhipReportGenerationService.class);
        MockHttpServletRequest request = new MockHttpServletRequest();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("r"), isNull()))
                .thenReturn(false);

        try (MockedStatic<CurrentRequest> servlet = mockStatic(CurrentRequest.class);
             MockedStatic<LoggedInInfo> loggedIn = mockStatic(LoggedInInfo.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            loggedIn.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(loggedInInfo);

            assertThatThrownBy(() -> new ViewGenSimulationController(securityInfoManager, service).execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("_billing");
        }
    }

    @Test
    void shouldGenerateSimulation_whenBillingReadPrivilegePresent() throws Exception {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        OhipReportGenerationService service = mock(OhipReportGenerationService.class);
        MockHttpServletRequest request = new MockHttpServletRequest();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("r"), isNull()))
                .thenReturn(true);
        when(service.generateSimulation(any()))
                .thenReturn(new OhipReportGenerationService.SimulationResult("<table></table>", "", "", ""));

        try (MockedStatic<CurrentRequest> servlet = mockStatic(CurrentRequest.class);
             MockedStatic<LoggedInInfo> loggedIn = mockStatic(LoggedInInfo.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            loggedIn.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(loggedInInfo);

            String result = new ViewGenSimulationController(securityInfoManager, service).execute();

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            assertThat(request.getAttribute("html")).isEqualTo("<table></table>");
            verify(service).generateSimulation(request);
        }
    }
}
