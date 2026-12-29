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
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.eform.actions;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link RestoreEFormController} input validation (issue #3571).
 *
 * @since 2026-10-07
 */
@DisplayName("RestoreEFormController — fid validation")
@Tag("integration")
@Tag("eform")
@Tag("security")
@Tag("update")
class RestoreEFormControllerIntegrationTest extends CarlosWebTestBase {

    private static final String FID = "42";

    private RestoreEFormController action;

    @BeforeEach
    void setUp() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), any()))
                .thenReturn(false);
        mockRequest.setMethod("POST");
        mockRequest.setParameter("fid", FID);
        action = new RestoreEFormController();
    }

    @Test
    @DisplayName("should restore eForm when fid is a positive integer and provider has _eform write")
    void shouldRestoreEForm_whenFidIsPositiveInteger() throws Exception {
        allowPrivilege("_admin.eform", SecurityInfoManager.WRITE);

        try (MockedStatic<EFormUtil> eformUtils = mockStatic(EFormUtil.class)) {
            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);
            eformUtils.verify(() -> EFormUtil.restoreEForm(FID));
        }
    }

    @Test
    @DisplayName("should reject restore when provider lacks _eform write privilege")
    void shouldRejectRestore_whenProviderLacksEFormPrivilege() {
        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", mockSecurityInfoManager, mockRequest))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.eform)");
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "4x", "0", "-5", "1.5", "9999999999999", "  "})
    @DisplayName("should return 400 and not restore when fid is invalid")
    void shouldReturn400_whenFidIsInvalid(String badFid) throws Exception {
        allowPrivilege("_admin.eform", SecurityInfoManager.WRITE);
        mockRequest.setParameter("fid", badFid);

        try (MockedStatic<EFormUtil> eformUtils = mockStatic(EFormUtil.class)) {
            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            eformUtils.verifyNoInteractions();
        }
    }

    @Test
    @DisplayName("should return 400 and not restore when fid is missing")
    void shouldReturn400_whenFidIsMissing() throws Exception {
        allowPrivilege("_admin.eform", SecurityInfoManager.WRITE);
        mockRequest.removeParameter("fid");

        try (MockedStatic<EFormUtil> eformUtils = mockStatic(EFormUtil.class)) {
            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            eformUtils.verifyNoInteractions();
        }
    }

    @Test
    @DisplayName("should reject GET with 405 and not restore")
    void shouldReturn405_whenMethodIsGet() throws Exception {
        allowPrivilege("_admin.eform", SecurityInfoManager.WRITE);
        mockRequest.setMethod("GET");

        try (MockedStatic<EFormUtil> eformUtils = mockStatic(EFormUtil.class)) {
            DeclaredMethods.refuse(action, "execute", mockRequest, mockResponse);
            assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            eformUtils.verifyNoInteractions();
        }
    }
}
