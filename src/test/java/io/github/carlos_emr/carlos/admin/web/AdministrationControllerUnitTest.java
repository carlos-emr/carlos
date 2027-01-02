/*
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
package io.github.carlos_emr.carlos.admin.web;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("admin")
@Tag("security")
@DisplayName("The two ways into the administration")
class AdministrationControllerUnitTest extends CarlosUnitTestBase {

    private static final String MENU = "/administration";
    private static final String LIST = "/admin/ViewAdmin";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private PageServletFixture servlet;

    @BeforeEach
    void setUp() {
        @SuppressWarnings("unchecked")
        org.springframework.beans.factory.ObjectProvider<io.github.carlos_emr.carlos.integration.hrm.dao.HrmAlertEventDao> alerts =
                mock(org.springframework.beans.factory.ObjectProvider.class);
        servlet = PageServletFixture.with(rights, AdministrationController.class,
                () -> new AdministrationController(rights, alerts, new AdministrationIndexViewModelAssembler(rights)));
    }

    @AfterEach
    void tearDown() {
        servlet.close();
    }

    /** Whoever may use one entry has to reach it, also a person who only confirms ONE ID links. */
    @ParameterizedTest
    @ValueSource(strings = {"_admin", "_admin.userAdmin", "_admin.schedule", "_admin.billing", "_admin.resource",
            "_admin.reporting", "_admin.misc", "_admin.flowsheet", "_admin.systemMessage", "_admin.issueEditor",
            "_admin.programs", "_admin.oneid.recovery"})
    void shouldShowTheMenu_forEachRightOfAnEntry(String right) throws Exception {
        grant(right);

        for (String method : new String[] {"GET", "HEAD"}) {
            MockHttpServletResponse response = servlet.send(servlet.signedIn(method, MENU));
            assertThat(response.getStatus()).as(method).isEqualTo(200);
            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/administration/index.jsp");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/administration", "/administration/", "/administration/index"})
    void shouldShowTheMenu_atEachOfItsAddresses(String address) throws Exception {
        grant("_admin");

        assertThat(servlet.send(servlet.signedIn("GET", address)).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/administration/index.jsp");
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin", "_admin.userAdmin", "_admin.schedule", "_admin.billing", "_admin.invoices",
            "_admin.resource", "_admin.reporting", "_admin.backup", "_admin.messenger", "_admin.eform", "_admin.encounter",
            "_admin.misc", "_admin.flowsheet", "_admin.systemMessage", "_admin.issueEditor", "_admin.programs"})
    void shouldShowTheList_forEachRightOfAnEntry(String right) throws Exception {
        grant(right);

        assertThat(servlet.send(servlet.signedIn("GET", LIST)).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/admin/admin.jsp");
    }

    @ParameterizedTest
    @ValueSource(strings = {MENU, LIST})
    void shouldRefuse_withoutARightOfTheAdministration(String address) throws Exception {
        grant("_demographic");

        assertThat(servlet.send(servlet.signedIn("GET", address)).getStatus()).isEqualTo(403);
        assertThat(servlet.send(servlet.request("GET", address)).getStatus()).isEqualTo(403);
    }

    @ParameterizedTest
    @ValueSource(strings = {MENU, LIST})
    void shouldAnswerOnlyToReading_atBothAddresses(String address) throws Exception {
        grant("_admin");

        MockHttpServletResponse response = servlet.send(servlet.signedIn("POST", address));

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD");
    }

    private void grant(String right) {
        when(rights.hasPrivilege(any(), eq(right), eq("r"), isNull())).thenReturn(true);
    }
}
