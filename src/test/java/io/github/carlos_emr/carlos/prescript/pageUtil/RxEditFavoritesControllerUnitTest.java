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
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;


/**
 * The list of favourites, {@link RxEditFavoritesController}: opening it writes nothing and stages nothing, and it needs the
 * right to the patient whose prescribing page it returns to.
 */
@Tag("unit")
@Tag("prescription")
@Tag("security")
@DisplayName("List of favourites: right to the patient")
class RxEditFavoritesControllerUnitTest extends CarlosUnitTestBase {

    private static final int DEMOGRAPHIC_NO = 42;

    private MockHttpServletRequest request;
    private SecurityInfoManager securityInfoManager;
    private LoggedInInfo loggedInInfo;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest("GET", "/rx/ViewEditFavorites2");
        request.addParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        securityInfoManager = mock(SecurityInfoManager.class);
        loggedInInfo = mock(LoggedInInfo.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_rx"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_rx", "r", DEMOGRAPHIC_NO)).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, DEMOGRAPHIC_NO)).thenReturn(true);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
    }

    @AfterEach
    void tearDown() {
        loggedInInfoMock.close();
    }

    @Test
    @DisplayName("should forward to the page when the caller may read the named patient's Rx")
    void shouldForward_whenNamedPatientIsAuthorised() throws Exception {
        assertThat(FavoritePages.send(request, "/rx/ViewEditFavorites2").getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/rx/EditFavorites2.jsp");
        assertThat(FavoritePages.send(request, "/carlosrx/ViewEditFavorites2").getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/carlosrx/EditFavorites2.jsp");
    }

    @Test
    @DisplayName("should refuse the page without global _rx read")
    void shouldRefuse_whenGlobalRxReadIsDenied() throws Exception {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_rx"), eq("r"), isNull())).thenReturn(false);

        assertThat(FavoritePages.send(request, "/rx/ViewEditFavorites2").getStatus()).isEqualTo(403);
    }

    @Test
    @DisplayName("should refuse a patient whose Rx the caller may not read, despite global _rx read")
    void shouldRefuse_whenPatientLevelRxReadIsDenied() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_rx", "r", DEMOGRAPHIC_NO)).thenReturn(false);

        assertThat(FavoritePages.send(request, "/rx/ViewEditFavorites2").getStatus()).isEqualTo(403);
    }

    @Test
    @DisplayName("should refuse a patient whose chart the caller may not open")
    void shouldRefuse_whenPatientRecordAccessIsDenied() throws Exception {
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, DEMOGRAPHIC_NO)).thenReturn(false);

        assertThat(FavoritePages.send(request, "/rx/ViewEditFavorites2").getStatus()).isEqualTo(403);
    }
}
