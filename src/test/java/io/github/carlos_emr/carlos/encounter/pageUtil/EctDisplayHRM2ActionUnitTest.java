/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;

import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

/**
 * Clean-room unit tests for Tier B {@link EctDisplayHRM2Action}.
 *
 * @since 2026-12-18
 */
@Tag("unit")
@DisplayName("EctDisplayHRM2Action unit tests")
class EctDisplayHRM2ActionUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private OscarLogDao oscarLogDao;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockedStatic<ServletActionContext> servletActionContextMock;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        oscarLogDao = mock(OscarLogDao.class);
        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        request.addPreferredLocale(Locale.CANADA);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());
    }

    @AfterEach
    void tearDown() {
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    @Test
    void shouldRejectReDoSAndMalformedInputs_inEarlierVersionsParameter() {
        assertThat(EctDisplayHRM2Action.earlierVersionsParameter("1,2,3")).isEqualTo("&duplicateLabIds=1,2,3");
        assertThat(EctDisplayHRM2Action.earlierVersionsParameter("9".repeat(5000) + "!")).isEmpty();
        assertThat(EctDisplayHRM2Action.earlierVersionsParameter("1,,2")).isEmpty();
        assertThat(EctDisplayHRM2Action.earlierVersionsParameter(",1")).isEmpty();
        assertThat(EctDisplayHRM2Action.earlierVersionsParameter("1,")).isEmpty();
    }

    @Test
    void shouldHandleBadAndNullDatesAndReadMarkers_whenPopulatingNavbar() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        when(oscarLogDao.hasRead("999998", "hrm", "10")).thenReturn(true);
        when(oscarLogDao.hasRead("999998", "hrm", "11")).thenReturn(false);

        EctSessionBean bean = new EctSessionBean();
        bean.demographicNo = "101";
        NavBarDisplayDAO dao = new NavBarDisplayDAO();

        HashMap<String, Object> badDateDoc = new HashMap<>();
        badDateDoc.put("id", 10);
        badDateDoc.put("name", "Read Report");
        badDateDoc.put("report_date", "not-a-date");

        HashMap<String, Object> nullDateDoc = new HashMap<>();
        nullDateDoc.put("id", 11);
        nullDateDoc.put("name", "Unread <b>Report</b>");
        nullDateDoc.put("report_date", null);
        nullDateDoc.put("duplicateLabIds", "7,8");

        ArrayList<HashMap<String, ? extends Object>> docs = new ArrayList<>();
        docs.add(badDateDoc);
        docs.add(nullDateDoc);

        EctDisplayHRM2Action action = spy(new EctDisplayHRM2Action(securityInfoManager, oscarLogDao));
        doReturn("HRM").when(action).getText(anyString());

        try (MockedStatic<HRMUtil> hrmUtilMock = mockStatic(HRMUtil.class)) {
            hrmUtilMock.when(() -> HRMUtil.listHRMDocuments(eq(loggedInInfo), eq("report_date"), eq(false), eq("101"), eq(true)))
                    .thenReturn(docs);

            assertThat(action.getInfo(bean, request, dao)).isTrue();
            assertThat(dao.numItems()).isEqualTo(2);
            assertThat(dao.getLeftPopup()).isNotNull();
            assertThat(dao.getLeftPopup().url()).contains("/hospitalReportManager/ViewDocList?demographic_no=101");

            boolean foundUnread = false;
            for (int i = 0; i < dao.numItems(); i++) {
                NavBarDisplayDAO.Item item = dao.getItem(i);
                assertThat(item.getDate()).isNull();
                assertThat(item.getLinkTitle()).contains("Error");
                if (item.getTitle().startsWith("*")) {
                    foundUnread = true;
                    assertThat(item.getTitle()).contains("&lt;b&gt;").doesNotContain("<b>");
                    assertThat(item.getURL()).contains("duplicateLabIds=7,8");
                }
            }
            assertThat(foundUnread).isTrue();
        }
    }
}
