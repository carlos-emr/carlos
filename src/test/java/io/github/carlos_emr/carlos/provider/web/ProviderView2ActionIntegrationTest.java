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
package io.github.carlos_emr.carlos.provider.web;

import io.github.carlos_emr.carlos.commn.dao.ViewDao;
import io.github.carlos_emr.carlos.commn.model.View;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Integration tests for {@link ProviderView2Action} against real {@link ViewDao}
 * persistence in H2.
 *
 * @since 2026-12-04
 */
@DisplayName("ProviderView2Action integration tests")
@Tag("integration")
@Tag("provider")
@Tag("security")
@Transactional
class ProviderView2ActionIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER = "990305";
    private static final String ROLE = "doctor";

    @Autowired
    private ViewDao viewDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private SecurityInfoManager securityInfoManager;
    private LoggedInInfo loggedInInfo;
    private MockedStatic<ServletActionContext> servletActionContext;
    private MockedStatic<LoggedInInfo> loggedInInfoStatic;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn(PROVIDER);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_pref"), eq("w"), isNull())).thenReturn(true);

        servletActionContext = mockStatic(ServletActionContext.class);
        loggedInInfoStatic = mockStatic(LoggedInInfo.class);
        loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
    }

    @AfterEach
    void tearDown() {
        loggedInInfoStatic.close();
        servletActionContext.close();
    }

    @Test
    void shouldPersistAndUpdateOnlyAllowlistedTicklerKeys_whenExecutedAgainstDatabase() throws Exception {
        MockHttpServletRequest initialRequest = new MockHttpServletRequest("POST", "/saveWorkView");
        MockHttpServletResponse initialResponse = new MockHttpServletResponse();
        initialRequest.getSession(true).setAttribute("userrole", ROLE);
        initialRequest.getSession(false).setAttribute("user", PROVIDER);
        initialRequest.addParameter("method", "save");
        initialRequest.addParameter("view_name", View.TICKLER_VIEW);
        initialRequest.addParameter("userrole", "spoofed_admin");
        initialRequest.addParameter("providerno", "000001");
        initialRequest.addParameter("CSRF-TOKEN", "csrf-123");
        initialRequest.addParameter("massAssignKey", "evil");
        initialRequest.addParameter("ticklerview", "A");
        initialRequest.addParameter("providerview", PROVIDER);
        initialRequest.addParameter("assignedTo", "all");
        initialRequest.addParameter("mrpview", "all");

        servletActionContext.when(ServletActionContext::getRequest).thenReturn(initialRequest);
        servletActionContext.when(ServletActionContext::getResponse).thenReturn(initialResponse);

        String firstResult = new ProviderView2Action(securityInfoManager, viewDao).execute();
        entityManager.flush();
        entityManager.clear();

        assertThat(firstResult).isEqualTo(ActionSupport.NONE);
        assertThat(initialResponse.getStatus()).isEqualTo(200);

        Map<String, View> stored = viewDao.getView(View.TICKLER_VIEW, ROLE, PROVIDER);
        assertThat(stored).containsOnlyKeys("ticklerview", "providerview", "assignedTo", "mrpview");
        assertThat(stored.get("ticklerview").getValue()).isEqualTo("A");

        // Second save updates existing row cleanly without creating duplicates
        MockHttpServletRequest updateRequest = new MockHttpServletRequest("POST", "/saveWorkView");
        MockHttpServletResponse updateResponse = new MockHttpServletResponse();
        updateRequest.getSession(true).setAttribute("userrole", ROLE);
        updateRequest.getSession(false).setAttribute("user", PROVIDER);
        updateRequest.addParameter("view_name", View.TICKLER_VIEW);
        updateRequest.addParameter("ticklerview", "C");
        updateRequest.addParameter("injected", "ignored");

        servletActionContext.when(ServletActionContext::getRequest).thenReturn(updateRequest);
        servletActionContext.when(ServletActionContext::getResponse).thenReturn(updateResponse);

        String secondResult = new ProviderView2Action(securityInfoManager, viewDao).execute();
        entityManager.flush();
        entityManager.clear();

        assertThat(secondResult).isEqualTo(ActionSupport.NONE);
        Map<String, View> updated = viewDao.getView(View.TICKLER_VIEW, ROLE, PROVIDER);
        assertThat(updated).containsOnlyKeys("ticklerview", "providerview", "assignedTo", "mrpview");
        assertThat(updated.get("ticklerview").getValue()).isEqualTo("C");
    }

    @Test
    void shouldRejectArbitraryViewName_withoutWritingToDatabase() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/saveWorkView");
        MockHttpServletResponse response = new MockHttpServletResponse();
        request.getSession(true).setAttribute("userrole", ROLE);
        request.getSession(false).setAttribute("user", PROVIDER);
        request.addParameter("view_name", "unknown_view");
        request.addParameter("arbitraryKey", "arbitraryValue");

        servletActionContext.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContext.when(ServletActionContext::getResponse).thenReturn(response);

        String result = new ProviderView2Action(securityInfoManager, viewDao).execute();
        entityManager.flush();
        entityManager.clear();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(viewDao.getView("unknown_view", ROLE, PROVIDER)).isEmpty();
    }
}
