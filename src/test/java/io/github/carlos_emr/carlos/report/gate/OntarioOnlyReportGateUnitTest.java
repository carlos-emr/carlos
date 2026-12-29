/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.gate;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.pageUtil.ObecController;
import io.github.carlos_emr.carlos.report.pageUtil.ObecForm;
import io.github.carlos_emr.carlos.report.pageUtil.RptFluBillingController;
import io.github.carlos_emr.carlos.report.pageUtil.RptFluBillingForm;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests verifying Ontario-only report endpoints return HTTP 404 under BC billing profiles (#6912 W3B-D02-03).
 *
 * @since 2026-12-13
 */
@DisplayName("Ontario-only report gates (#6912)")
@Tag("unit")
@Tag("report")
class OntarioOnlyReportGateUnitTest extends CarlosUnitTestBase {

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager securityInfoManager;
    private MockedStatic<LoggedInInfo> loggedInMock;
    private String previousBillRegion;

    @BeforeEach
    void setUp() {
        previousBillRegion = CarlosProperties.getInstance().getProperty("billregion");
        request = new MockHttpServletRequest("GET", "/oscarReport/obec");
        response = new MockHttpServletResponse();
        securityInfoManager = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);

        LoggedInInfo login = mock(LoggedInInfo.class);
        loggedInMock = mockStatic(LoggedInInfo.class);
        loggedInMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(login);
        when(securityInfoManager.hasPrivilege(eq(login), eq("_report"), eq("r"), isNull())).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        if (previousBillRegion == null) {
            CarlosProperties.getInstance().remove("billregion");
        } else {
            CarlosProperties.getInstance().setProperty("billregion", previousBillRegion);
        }
        loggedInMock.close();
    }

    @Test
    @DisplayName("ViewReportController.ontarioOnly should return 404 under BC billing profile")
    void shouldReturn404_whenViewReportOntarioOnlyRequestedInBcRegion() throws Exception {
        CarlosProperties.getInstance().setProperty("billregion", "BC");

        String result = newController(ViewReportController.class).ontarioOnly(request, response);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
    }

    @Test
    @DisplayName("ViewReportController.ontarioOnly should succeed under ON billing profile")
    void shouldReturnSuccess_whenViewReportOntarioOnlyRequestedInOntarioRegion() throws Exception {
        CarlosProperties.getInstance().setProperty("billregion", "ON");

        String result = newController(ViewReportController.class).ontarioOnly(request, response);

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
    }

    @Test
    @DisplayName("RptFluBillingController should return 404 under BC billing profile")
    void shouldReturn404_whenRptFluBillingRequestedInBcRegion() throws Exception {
        CarlosProperties.getInstance().setProperty("billregion", "BC");

        String result = newController(RptFluBillingController.class).execute(request, response, new RptFluBillingForm());

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
    }

    @Test
    @DisplayName("ObecController should return 404 under BC billing profile")
    void shouldReturn404_whenObecRequestedInBcRegion() throws Exception {
        CarlosProperties.getInstance().setProperty("billregion", "BC");

        String result = newController(ObecController.class).execute(request, response, new ObecForm(), PageRequests.noProblems(), PageRequests.messages());

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
    }
}
