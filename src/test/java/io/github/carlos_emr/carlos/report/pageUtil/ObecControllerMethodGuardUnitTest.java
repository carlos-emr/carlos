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
package io.github.carlos_emr.carlos.report.pageUtil;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.utility.BoundedSessionAttributes;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ObecData;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Create Report on the OBEC page (oscarReport/obec) writes an OBEC file, so a request carrying a Begin Date comes
 * only as the page's POST form; opening the page with no date stays open to GET.
 *
 * @since 2026-10-20
 */
@DisplayName("ObecController request method")
@Tag("unit")
@Tag("report")
class ObecControllerMethodGuardUnitTest extends CarlosUnitTestBase {

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private MockedStatic<LoggedInInfo> loggedIn;
    /** The form of the controller that was made last. */
    private ObecForm form;

    @BeforeEach
    void setUp() {
        LoggedInInfo login = mock(LoggedInInfo.class);
        loggedIn = mockStatic(LoggedInInfo.class);
        loggedIn.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(login);
        registerMock(SecurityInfoManager.class, security);
        when(security.hasPrivilege(eq(login), eq("_report"), eq("r"), isNull())).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        loggedIn.close();
    }

    private ObecController action(String begin) {
        ObecController action = newController(ObecController.class);
        form = new ObecForm();
        form.setXml_vdate(begin);
        form.setNumDays(7);
        return action;
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should answer 405 and create no report when a Begin Date is not posted")
    void shouldCreateNoReport_whenBeginDateIsNotPosted(String method) throws Exception {
        request.setMethod(method);

        try (MockedConstruction<ObecData> obec = mockConstruction(ObecData.class)) {
            assertThat(action("2026-10-01").execute(request, response, form, PageRequests.noProblems(), PageRequests.messages())).isEqualTo(PageSupport.NONE);

            assertThat(obec.constructed()).isEmpty();
        }
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
    }

    @Test
    @DisplayName("should open the page by GET when no Begin Date is given")
    void shouldOpenPage_whenNoBeginDateIsGiven() throws Exception {
        request.setMethod("GET");

        try (MockedConstruction<ObecData> obec = mockConstruction(ObecData.class)) {
            assertThat(action(null).execute(request, response, form, PageRequests.noProblems(), PageRequests.messages())).isEqualTo(PageSupport.SUCCESS);
        }
        assertThat(request.getSession().getAttribute("obecdownload")).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @ValueSource(strings = {"0"})
    void shouldIssueNoDownload_whenNoObecFileWasCreated(String filename) throws Exception {
        request.setMethod("POST");
        try (var builder = mockConstruction(ObecData.class, (data, context) ->
                when(data.generateOBEC(eq("2026-10-01"), any(), any())).thenReturn(filename))) {
            assertThat(action("2026-10-01").execute(request, response, form, PageRequests.noProblems(), PageRequests.messages())).isEqualTo(PageSupport.SUCCESS);
            assertThat(builder.constructed()).hasSize(1);
        }
        assertThat(request.getSession().getAttribute("obecdownload")).isNull();
        assertThat(BoundedSessionAttributes.containsKey(request.getSession(), ObecController.DOWNLOAD_CATEGORY,
                ObecController.DOWNLOAD_PREFIX + filename)).isFalse();
    }

    @Test
    @DisplayName("should create the report when the form posts a Begin Date")
    void shouldCreateReport_whenBeginDateIsPosted() throws Exception {
        request.setMethod("POST");

        try (MockedConstruction<ObecData> obec = mockConstruction(ObecData.class,
                (data, context) -> when(data.generateOBEC(eq("2026-10-01"), any(), any())).thenReturn("OBECE1.TXT"))) {
            assertThat(action("2026-10-01").execute(request, response, form, PageRequests.noProblems(), PageRequests.messages())).isEqualTo(PageSupport.SUCCESS);

            assertThat(obec.constructed()).hasSize(1);
        }
        assertThat(request.getAttribute("obectxt")).isEqualTo("OBECE1.TXT");
        assertThat(request.getSession().getAttribute("obecdownload"))
                .isEqualTo(ObecData.resolveObecDirectory(CarlosProperties.getInstance()).getCanonicalPath());
        assertThat(BoundedSessionAttributes.containsKey(request.getSession(), ObecController.DOWNLOAD_CATEGORY,
                ObecController.DOWNLOAD_PREFIX + "OBECE1.TXT")).isTrue();
        assertThat(response.getStatus()).isEqualTo(200);
    }
}
