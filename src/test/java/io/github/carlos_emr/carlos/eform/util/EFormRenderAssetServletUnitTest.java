/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 3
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

/**
 * Unit tests for {@link EFormRenderAssetController}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("eform")
@Isolated("Mutates global CarlosProperties EFORM_IMAGES_DIR during file streaming tests")
@DisplayName("EFormRenderAssetController Unit Tests")
class EFormRenderAssetServletUnitTest extends CarlosUnitTestBase {

    private static final String EFORM_IMAGES_DIR_PROP = "EFORM_IMAGES_DIR";

    private SecurityInfoManager securityInfoManager;
    private EFormRenderAssetController controller;

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        controller = new EFormRenderAssetController(securityInfoManager);
    }

    @Test
    void shouldRejectForwardedRequestsWithUnauthorized_evenWhenSessionIsPresent() throws Exception {
        MockHttpServletRequest request = authenticatedRequest("background.png");
        request.addHeader("X-Forwarded-For", "198.51.100.2");
        MockHttpServletResponse response = new MockHttpServletResponse();

        controller.renderAsset(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_UNAUTHORIZED);
    }

    @Test
    void shouldServeAuthorizedAssetViaRenderCookieAndRejectUnauthorizedAsset_withGrant(
            @TempDir Path tempDir) throws Exception {
        byte[] pngBytes = new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2};
        Files.write(tempDir.resolve("allowed.png"), pngBytes);
        Files.write(tempDir.resolve("other.png"), pngBytes);

        EFormRenderTokenService tokenService = EFormRenderTokenService.getInstance();
        String previousDir = CarlosProperties.getInstance().getProperty(EFORM_IMAGES_DIR_PROP);
        CarlosProperties.getInstance().setProperty(EFORM_IMAGES_DIR_PROP, tempDir.toString());
        try (EFormRenderTokenService.RenderLease lease = tokenService.lease(90, "999998")) {
            tokenService.authorizeAssets(lease.token(), List.of("allowed.png"));
            EFormRenderTokenService.RenderSession session = tokenService.exchange(lease.token(), null);

            MockHttpServletRequest okReq = new MockHttpServletRequest("GET", "/EFormImageViewForPdfGenerationServlet");
            okReq.setRemoteAddr("::1");
            okReq.setCookies(new Cookie(EFormRendererRequestAuthorization.COOKIE_NAME, session.cookieValue()));
            okReq.setParameter("imagefile", "allowed.png");
            MockHttpServletResponse okResp = new MockHttpServletResponse();
            controller.renderAsset(okReq, okResp);

            assertThat(okResp.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(okResp.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(okResp.getHeader("Content-Security-Policy")).isNull();
            assertThat(okResp.getContentType()).isEqualTo("image/png");
            assertThat(okResp.getContentAsByteArray()).isEqualTo(pngBytes);

            MockHttpServletRequest deniedReq = new MockHttpServletRequest("GET", "/EFormImageViewForPdfGenerationServlet");
            deniedReq.setRemoteAddr("::1");
            deniedReq.setCookies(new Cookie(EFormRendererRequestAuthorization.COOKIE_NAME, session.cookieValue()));
            deniedReq.setParameter("imagefile", "other.png");
            MockHttpServletResponse deniedResp = new MockHttpServletResponse();
            controller.renderAsset(deniedReq, deniedResp);

            assertThat(deniedResp.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        } finally {
            restoreProperty(EFORM_IMAGES_DIR_PROP, previousDir);
        }
    }

    @Test
    void shouldEmitSandboxCspForHtmlAndRejectUnsupportedExtensions_whenAuthenticated(
            @TempDir Path tempDir) throws Exception {
        Files.writeString(tempDir.resolve("letter.html"), "<p>Hi</p>", StandardCharsets.UTF_8);
        Files.writeString(tempDir.resolve("notes.exe"), "bin", StandardCharsets.UTF_8);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(true);

        String previousDir = CarlosProperties.getInstance().getProperty(EFORM_IMAGES_DIR_PROP);
        CarlosProperties.getInstance().setProperty(EFORM_IMAGES_DIR_PROP, tempDir.toString());
        try {
            MockHttpServletRequest htmlReq = authenticatedRequest("letter.html");
            MockHttpServletResponse htmlResp = new MockHttpServletResponse();
            controller.renderAsset(htmlReq, htmlResp);

            assertThat(htmlResp.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(htmlResp.getHeader("Content-Security-Policy")).isEqualTo("sandbox");
            assertThat(htmlResp.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");

            MockHttpServletRequest badExtReq = authenticatedRequest("notes.exe");
            MockHttpServletResponse badExtResp = new MockHttpServletResponse();
            controller.renderAsset(badExtReq, badExtResp);

            assertThat(badExtResp.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        } finally {
            restoreProperty(EFORM_IMAGES_DIR_PROP, previousDir);
        }
    }

    @Test
    void shouldSanitizeControlQuotesAndSemicolons_inContentDispositionFilename() {
        assertThat(EFormRenderAssetController.sanitizeDispositionFilename("a\"b'c;d\r\n.png"))
                .isEqualTo("abcd.png");
        assertThat(EFormRenderAssetController.sanitizeDispositionFilename("\"\";\r\n"))
                .isEqualTo("asset");
    }

    private static MockHttpServletRequest authenticatedRequest(String imageFile) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/EFormImageViewForPdfGenerationServlet");
        request.setRemoteAddr("127.0.0.1");
        request.setParameter("imagefile", imageFile);
        MockHttpSession session = new MockHttpSession();
        LoggedInInfo info = new LoggedInInfo();
        Provider provider = mock(Provider.class);
        when(provider.getProviderNo()).thenReturn("999998");
        info.setLoggedInProvider(provider);
        info.setLoggedInSecurity(mock(Security.class));
        session.setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", info);
        request.setSession(session);
        return request;
    }

    private static void restoreProperty(String key, String previousValue) {
        if (previousValue == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, previousValue);
        }
    }
}
