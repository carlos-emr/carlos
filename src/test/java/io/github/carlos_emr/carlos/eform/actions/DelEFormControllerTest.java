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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link DelEFormController} privilege checks.
 *
 * <p>Deletion requires the {@code _admin.eform} write privilege; providers without
 * it are rejected regardless of form ownership.
 *
 * @since 2026-06-15
 */
@DisplayName("DelEFormController — privilege checks")
@Tag("integration")
@Tag("eform")
@Tag("security")
@Tag("delete")
class DelEFormControllerTest extends CarlosWebTestBase {

    private static final String FID = "42";

    private DelEFormController action;

    @BeforeEach
    void setUp() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), any()))
                .thenReturn(false);
        mockRequest.setMethod("POST");
        mockRequest.setParameter("fid", FID);
        action = new DelEFormController();
    }

    @Test
    @DisplayName("should delete eForm when provider has _admin.eform write privilege")
    void shouldDeleteEForm_whenProviderHasAdminEFormWritePrivilege() throws Exception {
        allowPrivilege("_admin.eform", SecurityInfoManager.WRITE);

        try (MockedStatic<EFormUtil> eformUtils = mockStatic(EFormUtil.class)) {
            String result = action.execute(mockRequest, mockResponse);
            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            eformUtils.verify(() -> EFormUtil.delEForm(FID));
        }
    }

    @Test
    @DisplayName("should reject delete when provider lacks _admin.eform write privilege")
    void shouldRejectDelete_whenProviderLacksAdminEFormPrivilege() {
        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", mockSecurityInfoManager, mockRequest))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.eform)");
    }

    @Test
    @DisplayName("should return 400 when fid parameter is missing")
    void shouldReturn400_whenFidIsMissing() throws Exception {
        mockRequest.removeParameter("fid");

        String result = action.execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(jakarta.servlet.http.HttpServletResponse.SC_BAD_REQUEST);
        verifyNoMoreInteractions(mockSecurityInfoManager);
    }

    @Test
    @DisplayName("should return 400 when fid parameter is non-numeric")
    void shouldReturn400_whenFidIsNonNumeric() throws Exception {
        mockRequest.setParameter("fid", "not-a-number");

        String result = action.execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(jakarta.servlet.http.HttpServletResponse.SC_BAD_REQUEST);
        verifyNoMoreInteractions(mockSecurityInfoManager);
    }

    @Test
    @DisplayName("should return 400 when fid overflows Integer range")
    void shouldReturn400_whenFidOverflowsIntegerRange() throws Exception {
        mockRequest.setParameter("fid", "9999999999999");

        String result = action.execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(jakarta.servlet.http.HttpServletResponse.SC_BAD_REQUEST);
        verifyNoMoreInteractions(mockSecurityInfoManager);
    }

    @Test
    @DisplayName("should reject GET with 405 and no mutation side-effects")
    void shouldReturn405_whenMethodIsGet() throws Exception {
        mockRequest.setMethod("GET");

        DeclaredMethods.refuse(action, "execute", mockRequest, mockResponse);

        assertThat(mockResponse.getStatus()).isEqualTo(jakarta.servlet.http.HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verifyNoMoreInteractions(mockSecurityInfoManager);
    }

    @Test
    @DisplayName("should reject HEAD with 405 and no mutation side-effects")
    void shouldReturn405_whenMethodIsHead() throws Exception {
        mockRequest.setMethod("HEAD");

        DeclaredMethods.refuse(action, "execute", mockRequest, mockResponse);

        assertThat(mockResponse.getStatus()).isEqualTo(jakarta.servlet.http.HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verifyNoMoreInteractions(mockSecurityInfoManager);
    }
}
