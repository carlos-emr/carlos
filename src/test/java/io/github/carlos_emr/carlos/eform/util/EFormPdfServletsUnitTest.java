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
package io.github.carlos_emr.carlos.eform.util;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link LoopbackRequestGuard}, {@link EFormBrowserRenderPageServlet},
 * {@link EFormPdfAssetServlet}, and {@link EFormPdfSignatureServlet}.
 *
 * @since 2026-12-18
 */
@DisplayName("Batch 4a eForm PDF Servlets Unit Tests")
@Tag("unit")
class EFormPdfServletsUnitTest extends CarlosUnitTestBase {

    private EFormDataDao eFormDataDao;
    private EFormValueDao eFormValueDao;
    private DigitalSignatureManager digitalSignatureManager;

    @BeforeEach
    void setUpMocks() {
        createAndRegisterMock(SecurityInfoManager.class);
        eFormDataDao = createAndRegisterMock(EFormDataDao.class);
        eFormValueDao = createAndRegisterMock(EFormValueDao.class);
        digitalSignatureManager = createAndRegisterMock(DigitalSignatureManager.class);
    }

    @Test
    void shouldAcceptIpLiteralLoopbackAndRejectHostnamesAndPublicIps_whenCheckingLoopback() {
        assertThat(LoopbackRequestGuard.isLoopbackIpLiteral("127.0.0.1")).isTrue();
        assertThat(LoopbackRequestGuard.isLoopbackIpLiteral("::1")).isTrue();
        assertThat(LoopbackRequestGuard.isLoopbackIpLiteral("0:0:0:0:0:0:0:1")).isTrue();
        assertThat(LoopbackRequestGuard.isLoopbackIpLiteral("::ffff:127.0.0.1")).isTrue();
        assertThat(LoopbackRequestGuard.isLoopbackIpLiteral("localhost")).isFalse();
        assertThat(LoopbackRequestGuard.isLoopbackIpLiteral("192.0.2.10")).isFalse();
        assertThat(LoopbackRequestGuard.isLoopbackIpLiteral(null)).isFalse();
        assertThat(LoopbackRequestGuard.isLoopbackIpLiteral("   ")).isFalse();
    }

    @Test
    void shouldNormalizeContextPathAndBuildLoopbackConnectSrcWithoutHostReflection_forBrowserCsp() {
        assertThat(LoopbackRequestGuard.normalizeEffectiveContextPath("")).isEmpty();
        assertThat(LoopbackRequestGuard.normalizeEffectiveContextPath("/")).isEmpty();
        assertThat(LoopbackRequestGuard.normalizeEffectiveContextPath("/carlos/")).isEqualTo("/carlos");

        MockHttpServletRequest ipv6Req = new MockHttpServletRequest("GET", "/EFormViewForPdfGenerationServlet");
        ipv6Req.setScheme("http");
        ipv6Req.setLocalAddr("::1");
        ipv6Req.setLocalPort(8080);
        ipv6Req.setServerName("evil.example");
        ipv6Req.addHeader("Host", "evil.example");

        String csp = EFormBrowserRenderPageServlet.buildBrowserRenderCsp(ipv6Req, "");
        assertThat(csp)
                .contains("frame-src 'none'")
                .contains("child-src 'none'")
                .contains("worker-src 'none'")
                .contains("connect-src http://[::1]:8080/EFormApCacheForPdfGenerationServlet")
                .doesNotContain("evil.example")
                .doesNotContain("//EFormApCache");

        MockHttpServletRequest nonLoopbackLocal = new MockHttpServletRequest("GET", "/EFormViewForPdfGenerationServlet");
        nonLoopbackLocal.setScheme("http");
        nonLoopbackLocal.setLocalAddr("10.0.0.5");
        nonLoopbackLocal.setLocalPort(8080);
        assertThat(EFormBrowserRenderPageServlet.resolveConnectSource(nonLoopbackLocal, "/carlos"))
                .isEqualTo("'none'");
    }

    @Test
    void shouldStreamAuthorizedCookieAssetAndRejectForwardedRequests_onPdfAssetServlet(@TempDir Path tempDir)
            throws Exception {
        Path pngFile = tempDir.resolve("bg.png");
        byte[] pngBytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        Files.write(pngFile, pngBytes);

        String previousDir = CarlosProperties.getInstance().getProperty("EFORM_IMAGES_DIR");
        CarlosProperties.getInstance().setProperty("EFORM_IMAGES_DIR", tempDir.toString());
        try (EFormRenderTokenService.RenderLease lease =
                     EFormRenderTokenService.getInstance().lease(501, "999998")) {
            EFormRenderTokenService.getInstance().authorizeAssets(lease.token(), List.of("bg.png"));
            EFormRenderTokenService.RenderSession session =
                    EFormRenderTokenService.getInstance().exchange(lease.token(), null);

            EFormPdfAssetServlet servlet = new EFormPdfAssetServlet();

            MockHttpServletRequest okReq = new MockHttpServletRequest("GET", "/EFormImageViewForPdfGenerationServlet");
            okReq.setRemoteAddr("127.0.0.1");
            okReq.setParameter("imagefile", "bg.png");
            okReq.setCookies(new Cookie(EFormRendererRequestAuthorization.COOKIE_NAME, session.cookieValue()));
            MockHttpServletResponse okResp = new MockHttpServletResponse();
            servlet.service(okReq, okResp);
            assertThat(okResp.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(okResp.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(okResp.getContentAsByteArray()).isEqualTo(pngBytes);

            MockHttpServletRequest forwardedReq = new MockHttpServletRequest("GET", "/EFormImageViewForPdfGenerationServlet");
            forwardedReq.setRemoteAddr("127.0.0.1");
            forwardedReq.addHeader("X-Forwarded-For", "203.0.113.9");
            forwardedReq.setParameter("imagefile", "bg.png");
            forwardedReq.setCookies(new Cookie(EFormRendererRequestAuthorization.COOKIE_NAME, session.cookieValue()));
            MockHttpServletResponse forwardedResp = new MockHttpServletResponse();
            servlet.service(forwardedReq, forwardedResp);
            assertThat(forwardedResp.getStatus()).isEqualTo(HttpServletResponse.SC_UNAUTHORIZED);
        } finally {
            if (previousDir == null) {
                CarlosProperties.getInstance().remove("EFORM_IMAGES_DIR");
            } else {
                CarlosProperties.getInstance().setProperty("EFORM_IMAGES_DIR", previousDir);
            }
        }
    }

    @Test
    void shouldStreamMagicTypedSignatureAndEnforcePatientModuleAndReferenceChecks_onPdfSignatureServlet()
            throws Exception {
        byte[] pngBytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2};
        EFormValue sigVal = new EFormValue();
        sigVal.setVarName("signatureValue");
        sigVal.setVarValue("/imageRenderingServlet?source=signature_stored&amp;digitalSignatureId=42");

        EFormData formData = new EFormData();
        formData.setDemographicId(1001);

        DigitalSignature meta = new DigitalSignature();
        meta.setModuleType(ModuleType.E_FORM);
        meta.setDemographicId(1001);

        DigitalSignature full = new DigitalSignature();
        full.setSignatureImage(pngBytes);

        when(eFormValueDao.findByFormDataId(777)).thenReturn(List.of(sigVal));
        when(eFormDataDao.findByFormDataId(777)).thenReturn(formData);
        when(digitalSignatureManager.getDigitalSignatureMetadata(42)).thenReturn(meta);
        when(digitalSignatureManager.getDigitalSignature(42)).thenReturn(full);

        try (EFormRenderTokenService.RenderLease lease =
                     EFormRenderTokenService.getInstance().lease(777, "999998")) {
            EFormRenderTokenService.RenderSession session =
                    EFormRenderTokenService.getInstance().exchange(lease.token(), null);

            EFormPdfSignatureServlet servlet = new EFormPdfSignatureServlet();
            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/EFormSignatureViewForPdfGenerationServlet");
            req.setRemoteAddr("::ffff:127.0.0.1");
            req.setParameter("digitalSignatureId", "42");
            req.setCookies(new Cookie(EFormRendererRequestAuthorization.COOKIE_NAME, session.cookieValue()));
            MockHttpServletResponse resp = new MockHttpServletResponse();
            servlet.service(req, resp);

            assertThat(resp.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(resp.getContentType()).isEqualTo("image/png");
            assertThat(resp.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(resp.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(resp.getHeader("Referrer-Policy")).isEqualTo("no-referrer");
            assertThat(resp.getContentAsByteArray()).isEqualTo(pngBytes);

            // Zero-byte signature must return 404
            full.setSignatureImage(new byte[0]);
            MockHttpServletResponse emptyResp = new MockHttpServletResponse();
            servlet.service(req, emptyResp);
            assertThat(emptyResp.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        }
    }

    @Test
    void shouldRejectMalformedQueryDelimiterAndDetectJpegAndGifMagicBytes_inSignatureHelpers() {
        assertThat(EFormPdfSignatureServlet.containsSignatureIdParam(
                "/imageRenderingServlet?amp;digitalSignatureId=42", "42")).isFalse();
        assertThat(EFormPdfSignatureServlet.containsSignatureIdParam(
                "/imageRenderingServlet?source=x&amp;digitalSignatureId=42", "42")).isTrue();
        assertThat(EFormPdfSignatureServlet.containsSignatureIdParam(
                "/imageRenderingServlet?digitalSignatureId=420", "42")).isFalse();

        assertThat(EFormPdfSignatureServlet.detectImageMimeType(
                new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00})).isEqualTo("image/jpeg");
        assertThat(EFormPdfSignatureServlet.detectImageMimeType(
                "GIF89a123".getBytes(StandardCharsets.US_ASCII))).isEqualTo("image/gif");
    }
}
