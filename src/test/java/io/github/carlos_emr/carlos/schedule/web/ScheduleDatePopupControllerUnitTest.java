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
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;

@Tag("unit")
@Tag("schedule")
@DisplayName("Access to the popup for one date of a schedule")
class ScheduleDatePopupControllerUnitTest {

    @ParameterizedTest
    @CsvSource({"_admin.schedule,w,GET,200", "_appointment,w,GET,200", "_admin.schedule,r,GET,403", "_appointment,r,GET,403",
        "_appointment,w,POST,405"})
    void shouldOpen_withOneOfTheTwoRightsToWrite(String object, String level, String method, int status) throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        SiteDao sites = mock(SiteDao.class);
        ScheduleDatePopupViewModelAssembler assembler = new ScheduleDatePopupViewModelAssembler(
                mock(ScheduleTemplateDao.class), mock(ScheduleDateDao.class), sites);
        when(rights.hasPrivilege(any(), eq(object), eq(level), isNull())).thenReturn(true);
        try (PageServletFixture servlet = PageServletFixture.with(rights, ScheduleDatePopupController.class,
                () -> new ScheduleDatePopupController(rights, sites, assembler))) {
            MockHttpServletRequest request = servlet.signedIn(method, "/schedule/DatePopup");
            request.setParameter("provider_no", "999998");

            assertThat(servlet.send(request).getStatus()).isEqualTo(status);
        }
    }
}
