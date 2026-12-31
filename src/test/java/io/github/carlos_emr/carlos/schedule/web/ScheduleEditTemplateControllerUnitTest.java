/*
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
package io.github.carlos_emr.carlos.schedule.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.service.ScheduleDayTemplateService;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;

@Tag("unit")
@Tag("schedule")
@DisplayName("Access to the day templates")
class ScheduleEditTemplateControllerUnitTest {
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ScheduleTemplateDao templates = mock(ScheduleTemplateDao.class);
    private final ScheduleDayTemplateService service = mock(ScheduleDayTemplateService.class);
    private final SiteDao sites = mock(SiteDao.class);
    private PageServletFixture servlet;

    @BeforeEach
    void startServlet() {
        allow("_admin.schedule", "w", true);
        servlet = PageServletFixture.with(rights, ScheduleEditTemplateController.class,
                () -> new ScheduleEditTemplateController(templates, mock(ScheduleTemplateCodeDao.class), service, rights, sites));
    }

    @AfterEach
    void stopServlet() {
        servlet.close();
    }

    private void allow(String object, String level, boolean allowed) {
        when(rights.hasPrivilege(any(), eq(object), eq(level), isNull())).thenReturn(allowed);
    }

    private MockHttpServletRequest request(String method, String operation, String owner) {
        MockHttpServletRequest request = servlet.signedIn(method,
                "/schedule/EditTemplate" + (operation == null ? "" : operation));
        request.setParameter("providerid", owner);
        request.setParameter("name", "FAKE day");
        return request;
    }

    @ParameterizedTest
    @CsvSource(value = {"GET,", "GET,Open", "POST,Open", "POST,Save", "POST,Delete"})
    void shouldRefuseEverybody_withoutTheRightToWrite(String method, String operation) throws Exception {
        allow("_admin.schedule", "w", false);
        allow("_admin.schedule", "r", true);

        assertThat(servlet.send(request(method, operation, "990001")).getStatus()).isEqualTo(403);
        verifyNoInteractions(templates, service);
    }

    @ParameterizedTest
    @CsvSource({"GET,Save", "HEAD,Save", "GET,Delete", "HEAD,Delete"})
    void shouldChangeNothing_byAnotherMethodThanPost(String method, String operation) throws Exception {
        assertThat(servlet.send(request(method, operation, "990001")).getStatus()).isEqualTo(405);
        verifyNoInteractions(service);
    }

    @Test
    void shouldRefuseAnOperation_atTheAddressOfThePage() throws Exception {
        MockHttpServletRequest request = request("POST", null, "990001");
        request.setParameter("dboperation", "Save");

        assertThat(servlet.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @CsvSource(value = {"GET,", "GET,Open", "POST,Open", "POST,Save", "POST,Delete"})
    void shouldRefuseTheTemplatesOfAnotherSite_toWhoMaySeeTheirOwnOnly(String method, String operation) throws Exception {
        allow("_site_access_privacy", "r", true);
        when(sites.getActiveSitesByProviderNo("999998")).thenReturn(List.of(site(1)));
        when(sites.getActiveSitesByProviderNo("990001")).thenReturn(List.of(site(2)));
        try (MockedStatic<IsPropertiesOn> settings = mockStatic(IsPropertiesOn.class)) {
            settings.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);

            assertThat(servlet.send(request(method, operation, "990001")).getStatus()).isEqualTo(403);
            assertThat(servlet.send(request(method, operation, null)).getStatus()).isEqualTo(403);
            verifyNoInteractions(templates, service);

            assertThat(servlet.send(request(method, operation, "Public")).getStatus()).isEqualTo(200);
            assertThat(servlet.send(request(method, operation, "999998")).getStatus()).isEqualTo(200);
        }
    }

    private static Site site(int id) {
        Site site = new Site("FAKE site " + id, "F" + id, "white", (byte) 1);
        site.setSiteId(id);
        return site;
    }

    @Test
    void shouldStoreTheLettersInTheirOrder_andUnderscoresForEmptyFields() throws Exception {
        MockHttpServletRequest request = request("POST", "Save", "990001");
        request.setParameter("summary", "FAKE");
        for (int field = 0; field < 12; field++) {
            request.setParameter("timecode" + field, field == 1 ? "A" : field == 10 ? "B" : field == 11 ? " " : "");
        }

        servlet.send(request);

        verify(service).save("990001", "FAKE day", "FAKE", "_A________B_");
    }
}
