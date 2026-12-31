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
package io.github.carlos_emr.carlos.admin.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.PublicKeyDao;
import io.github.carlos_emr.carlos.commn.model.PublicKey;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * The key pair that the page of the lab keys asks for.
 *
 * @since 2026-05-21
 */
@Tag("unit")
@Tag("admin")
@DisplayName("Details of a key pair")
class GetPublicKeyControllerUnitTest extends CarlosUnitTestBase {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private MockedStatic<LoggedInInfo> loggedInInfoStatic;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager securityInfoManager;
    private PublicKeyDao publicKeyDao;
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        securityInfoManager = mock(SecurityInfoManager.class);
        publicKeyDao = mock(PublicKeyDao.class);
        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(PublicKeyDao.class, publicKeyDao);
        loggedInInfoStatic = mockStatic(LoggedInInfo.class);
        loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoStatic != null) {
            loggedInInfoStatic.close();
        }
    }

    @Test
    @DisplayName("should return bad request for missing public key id")
    void shouldReturnBadRequest_forMissingPublicKeyId() throws Exception {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin"), eq("w"), nullable(String.class)))
                .thenReturn(true);

        String result = newController(GetPublicKeyController.class).execute(request, response);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        JsonNode json = MAPPER.readTree(response.getContentAsString());
        assertThat(json.get("success").asBoolean()).isFalse();
        assertThat(json.get("error").asText()).contains("required");
    }

    @Test
    @DisplayName("should require write privilege for public key details")
    void shouldRequireWritePrivilege_forPublicKeyDetails() {
        request.addParameter("id", "service");
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin"), eq("w"), nullable(String.class)))
                .thenReturn(false);

        GetPublicKeyController action = newController(GetPublicKeyController.class);

        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", securityInfoManager, request))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_admin");
        verifyNoInteractions(publicKeyDao);
    }

    @Test
    @DisplayName("should return not found for unknown public key id")
    void shouldReturnNotFound_forUnknownPublicKeyId() throws Exception {
        request.addParameter("id", "unknown");
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin"), eq("w"), nullable(String.class)))
                .thenReturn(true);

        newController(GetPublicKeyController.class).execute(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        JsonNode json = MAPPER.readTree(response.getContentAsString());
        assertThat(json.get("success").asBoolean()).isFalse();
        assertThat(json.get("error").asText()).contains("not found");
    }

    @Test
    @DisplayName("should return public key details for known public key id")
    void shouldReturnPublicKeyDetails_forKnownPublicKeyId() throws Exception {
        request.addParameter("id", "service");
        PublicKey publicKey = new PublicKey();
        publicKey.setService("service");
        publicKey.setType("type");
        publicKey.setBase64EncodedPrivateKey("private-key");
        publicKey.setMatchingProfessionalSpecialistId(7);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin"), eq("w"), nullable(String.class)))
                .thenReturn(true);
        when(publicKeyDao.find("service")).thenReturn(publicKey);

        newController(GetPublicKeyController.class).execute(request, response);

        JsonNode json = MAPPER.readTree(response.getContentAsString());
        assertThat(json.get("success").asBoolean()).isTrue();
        assertThat(json.get("base64EncodedPrivateKey").asText()).isEqualTo("private-key");
        assertThat(json.get("matchingProfessionalSpecialistId").asInt()).isEqualTo(7);
        assertThat(response.getHeader("Cache-Control")).contains("no-store").contains("no-cache");
        assertThat(response.getHeader("Pragma")).isEqualTo("no-cache");
        logActionMock.verify(() -> LogAction.addLog(
                eq(loggedInInfo),
                eq(LogConst.READ),
                eq("PublicKey"),
                eq("service"),
                eq(""),
                eq("private key accessed via API")));
    }
}
