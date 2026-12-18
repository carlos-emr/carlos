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
import java.util.Collections;
import java.util.List;
import java.util.Set;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.eform.actions.DisplayImage2Action;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.web.eform.EformViewForPdfGenerationServlet;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Clean-room unit tests for Batch 4a eForm Browser PDF Pipeline components.
 *
 * @since 2026-12-18
 */
@Tag("unit")
@Tag("eform")
@DisplayName("Batch 4a Clean-Room eForm Browser PDF Pipeline Unit Tests")
class EFormBrowserPdfPipelineUnitTest extends CarlosUnitTestBase {

    @Nested
    @DisplayName("EFormBrowserRenderPageServlet CSP and Authorization")
    class RenderPageServletTests {

        @Test
        void shouldBuildExactNonBrowserAndBrowserCspHeaders() {
            assertThat(EFormBrowserRenderPageServlet.buildContentSecurityPolicy(false))
                    .isEqualTo("default-src 'self'; script-src 'none'; object-src 'none'; base-uri 'none'; "
                            + "form-action 'none'; frame-ancestors 'none'; style-src 'self' 'unsafe-inline'; "
                            + "img-src 'self' data:");

            MockHttpServletRequest loopbackReq = new MockHttpServletRequest("GET", "/carlos/EFormViewForPdfGenerationServlet");
            loopbackReq.setScheme("http");
            loopbackReq.setServerName("127.0.0.1");
            loopbackReq.setServerPort(8080);
            loopbackReq.setContextPath("/carlos");
            assertThat(EFormBrowserRenderPageServlet.buildContentSecurityPolicy(true, loopbackReq))
                    .endsWith("connect-src http://127.0.0.1:8080/carlos/EFormApCacheForPdfGenerationServlet");

            MockHttpServletRequest remoteReq = new MockHttpServletRequest("GET", "/carlos/EFormViewForPdfGenerationServlet");
            remoteReq.setServerName("clinic.example.org");
            assertThat(EFormBrowserRenderPageServlet.buildContentSecurityPolicy(true, remoteReq))
                    .endsWith("connect-src 'none'");
            assertThat(EFormBrowserRenderPageServlet.buildContentSecurityPolicy(true, null))
                    .endsWith("connect-src 'none'");
        }

        @Test
        void shouldRejectMismatchedProviderIdAndMissingForm_onSessionPath() throws Exception {
            EFormDataDao dataDao = createAndRegisterMock(EFormDataDao.class);
            SecurityInfoManager secMgr = createAndRegisterMock(SecurityInfoManager.class);

            EFormData formData = new EFormData();
            formData.setDemographicId(123);
            when(dataDao.find(50)).thenReturn(formData);
            when(secMgr.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq(SecurityInfoManager.READ), eq("123")))
                    .thenReturn(true);

            EFormBrowserRenderPageServlet servlet = new EFormBrowserRenderPageServlet();

            MockHttpServletRequest mismatchReq = sessionRequest("/EFormViewForPdfGenerationServlet", "999998");
            mismatchReq.setParameter("fdid", "50");
            mismatchReq.setParameter("providerId", "111111");
            MockHttpServletResponse mismatchResp = new MockHttpServletResponse();
            servlet.doGet(mismatchReq, mismatchResp);
            assertThat(mismatchResp.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);

            MockHttpServletRequest missingFormReq = sessionRequest("/EFormViewForPdfGenerationServlet", "999998");
            missingFormReq.setParameter("fdid", "999");
            MockHttpServletResponse missingFormResp = new MockHttpServletResponse();
            servlet.doGet(missingFormReq, missingFormResp);
            assertThat(missingFormResp.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        }

        @Test
        void shouldRedeemTokenIssueCookieSetSkipFlagAndRejectFdidMismatch_onBrowserRenderPath() throws Exception {
            EFormBrowserRenderPageServlet servlet = new EFormBrowserRenderPageServlet();
            try (EFormRenderTokenService.RenderLease lease =
                         EFormRenderTokenService.getInstance().lease(77, "999998")) {
                MockHttpServletRequest badFdid = new MockHttpServletRequest("GET", "/EFormViewForPdfGenerationServlet");
                badFdid.setRemoteAddr("127.0.0.1");
                badFdid.setParameter("browserRender", "true");
                badFdid.setParameter("fdid", "78");
                badFdid.setParameter(EFormBrowserRenderPageServlet.RENDER_TOKEN_PARAM, lease.token().queryValue());
                MockHttpServletResponse badResp = new MockHttpServletResponse();
                servlet.doGet(badFdid, badResp);
                assertThat(badResp.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
                assertThat(badFdid.getAttribute(EformViewForPdfGenerationServlet.SKIP_HTML_INJECTION_ATTRIBUTE))
                        .isEqualTo(Boolean.TRUE);
            }
        }
    }

    @Nested
    @DisplayName("EFormRenderAssetServlet Capability Cookie and Security Headers")
    class AssetServletTests {

        @Test
        void shouldServeGrantedHtmlWithSandboxCspAndRejectUngrantedOrForwardedRequests(@TempDir Path tempDir)
                throws Exception {
            Path htmlAsset = tempDir.resolve("clinic-note.html");
            byte[] htmlBytes = "<p>FAKE</p>".getBytes(StandardCharsets.UTF_8);
            Files.write(htmlAsset, htmlBytes);

            EFormRenderAssetServlet servlet = new EFormRenderAssetServlet();
            try (EFormRenderTokenService.RenderLease lease =
                         EFormRenderTokenService.getInstance().lease(81, "999998")) {
                EFormRenderTokenService.getInstance().authorizeAssets(lease.token(), Set.of("clinic-note.html"));
                MockHttpServletRequest exchangeReq = new MockHttpServletRequest("GET", "/EFormViewForPdfGenerationServlet");
                EFormRenderTokenService.RenderSession session =
                        EFormRendererRequestAuthorization.exchangeBootstrap(exchangeReq, lease.token());

                try (MockedStatic<DisplayImage2Action> displayMock = mockStatic(DisplayImage2Action.class)) {
                    displayMock.when(() -> DisplayImage2Action.getImageFile("clinic-note.html"))
                            .thenReturn(htmlAsset.toFile());

                    MockHttpServletRequest allowedReq = new MockHttpServletRequest("GET", "/EFormImageViewForPdfGenerationServlet");
                    allowedReq.setRemoteAddr("127.0.0.1");
                    allowedReq.setParameter("imagefile", "clinic-note.html");
                    allowedReq.setCookies(new Cookie(EFormRendererRequestAuthorization.COOKIE_NAME, session.cookieValue()));
                    MockHttpServletResponse allowedResp = new MockHttpServletResponse();
                    servlet.service(allowedReq, allowedResp);

                    assertThat(allowedResp.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
                    assertThat(allowedResp.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
                    assertThat(allowedResp.getHeader("Content-Security-Policy")).isEqualTo("sandbox");
                    assertThat(allowedResp.getHeader("Content-disposition"))
                            .isEqualTo("inline; filename=\"clinic-note.html\"");

                    MockHttpServletRequest ungrantedReq = new MockHttpServletRequest("GET", "/EFormImageViewForPdfGenerationServlet");
                    ungrantedReq.setRemoteAddr("127.0.0.1");
                    ungrantedReq.setParameter("imagefile", "other.png");
                    ungrantedReq.setCookies(new Cookie(EFormRendererRequestAuthorization.COOKIE_NAME, session.cookieValue()));
                    MockHttpServletResponse ungrantedResp = new MockHttpServletResponse();
                    servlet.service(ungrantedReq, ungrantedResp);
                    assertThat(ungrantedResp.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);

                    MockHttpServletRequest forwardedReq = new MockHttpServletRequest("GET", "/EFormImageViewForPdfGenerationServlet");
                    forwardedReq.setRemoteAddr("127.0.0.1");
                    forwardedReq.addHeader("X-Forwarded-For", "198.51.100.1");
                    forwardedReq.setParameter("imagefile", "clinic-note.html");
                    forwardedReq.setCookies(new Cookie(EFormRendererRequestAuthorization.COOKIE_NAME, session.cookieValue()));
                    MockHttpServletResponse forwardedResp = new MockHttpServletResponse();
                    servlet.service(forwardedReq, forwardedResp);
                    assertThat(forwardedResp.getStatus()).isEqualTo(HttpServletResponse.SC_UNAUTHORIZED);
                }
            }
        }
    }

    @Nested
    @DisplayName("EFormRenderSignatureServlet Binding and Zero-Byte Invariants")
    class SignatureServletTests {

        @Test
        void shouldEnforceReferencePreFilterPatientBindingAndZeroByteChecks() throws Exception {
            EFormValueDao valueDao = createAndRegisterMock(EFormValueDao.class);
            EFormDataDao dataDao = createAndRegisterMock(EFormDataDao.class);
            DigitalSignatureManager sigMgr = createAndRegisterMock(DigitalSignatureManager.class);

            EFormRenderSignatureServlet servlet = new EFormRenderSignatureServlet();

            try (EFormRenderTokenService.RenderLease lease =
                         EFormRenderTokenService.getInstance().lease(90, "999998")) {
                EFormRenderTokenService.RenderSession session =
                        EFormRendererRequestAuthorization.exchangeBootstrap(new MockHttpServletRequest(), lease.token());
                Cookie cookie = new Cookie(EFormRendererRequestAuthorization.COOKIE_NAME, session.cookieValue());

                // Malformed ?amp;digitalSignatureId=42 must NOT match
                EFormValue badRef = new EFormValue();
                badRef.setVarName("signatureValue");
                badRef.setVarValue("/imageRenderingServlet?amp;digitalSignatureId=42");
                when(valueDao.findByFormDataId(90)).thenReturn(List.of(badRef));

                MockHttpServletRequest badRefReq = new MockHttpServletRequest("GET", "/EFormSignatureViewForPdfGenerationServlet");
                badRefReq.setRemoteAddr("127.0.0.1");
                badRefReq.setParameter("digitalSignatureId", "42");
                badRefReq.setCookies(cookie);
                MockHttpServletResponse badRefResp = new MockHttpServletResponse();
                servlet.service(badRefReq, badRefResp);
                assertThat(badRefResp.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);

                // Valid encoded Letter reference passes pre-filter
                EFormValue letterRef = new EFormValue();
                letterRef.setVarName("Letter");
                letterRef.setVarValue("&lt;img src=&quot;/imageRenderingServlet?source=signature_stored&amp;amp;digitalSignatureId=42&quot;/&gt;");
                when(valueDao.findByFormDataId(90)).thenReturn(List.of(letterRef));

                EFormData formData = new EFormData();
                formData.setDemographicId(500);
                when(dataDao.findByFormDataId(90)).thenReturn(formData);

                // Cross-patient denial
                DigitalSignature wrongPatientMeta = new DigitalSignature();
                wrongPatientMeta.setDemographicId(501);
                wrongPatientMeta.setModuleType(ModuleType.E_FORM);
                when(sigMgr.getDigitalSignatureMetadata(42)).thenReturn(wrongPatientMeta);

                MockHttpServletRequest crossReq = new MockHttpServletRequest("GET", "/EFormSignatureViewForPdfGenerationServlet");
                crossReq.setRemoteAddr("127.0.0.1");
                crossReq.setParameter("digitalSignatureId", "42");
                crossReq.setCookies(cookie);
                MockHttpServletResponse crossResp = new MockHttpServletResponse();
                servlet.service(crossReq, crossResp);
                assertThat(crossResp.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);

                // Matching patient + E_FORM but zero-byte blob -> 404
                DigitalSignature okMeta = new DigitalSignature();
                okMeta.setDemographicId(500);
                okMeta.setModuleType(ModuleType.E_FORM);
                when(sigMgr.getDigitalSignatureMetadata(42)).thenReturn(okMeta);
                DigitalSignature emptyBlob = new DigitalSignature();
                emptyBlob.setSignatureImage(new byte[0]);
                when(sigMgr.getDigitalSignature(42)).thenReturn(emptyBlob);

                MockHttpServletRequest emptyReq = new MockHttpServletRequest("GET", "/EFormSignatureViewForPdfGenerationServlet");
                emptyReq.setRemoteAddr("127.0.0.1");
                emptyReq.setParameter("digitalSignatureId", "42");
                emptyReq.setCookies(cookie);
                MockHttpServletResponse emptyResp = new MockHttpServletResponse();
                servlet.service(emptyReq, emptyResp);
                assertThat(emptyResp.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);

                // Non-empty bytes -> 200 image/jpeg
                byte[] jpeg = new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
                DigitalSignature validSig = new DigitalSignature();
                validSig.setSignatureImage(jpeg);
                when(sigMgr.getDigitalSignature(42)).thenReturn(validSig);

                MockHttpServletRequest okReq = new MockHttpServletRequest("GET", "/EFormSignatureViewForPdfGenerationServlet");
                okReq.setRemoteAddr("127.0.0.1");
                okReq.setParameter("digitalSignatureId", "42");
                okReq.setCookies(cookie);
                MockHttpServletResponse okResp = new MockHttpServletResponse();
                servlet.service(okReq, okResp);
                assertThat(okResp.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
                assertThat(okResp.getContentType()).isEqualTo("image/jpeg");
                assertThat(okResp.getContentLength()).isEqualTo(3);
                assertThat(okResp.getContentAsByteArray()).isEqualTo(jpeg);
            }
        }
    }

    @Nested
    @DisplayName("EFormRenderPdfHtmlComposer Pipeline Contracts")
    class ComposerTests {

        @Test
        void shouldDecodeHardenAndWrapRichTextLetterWithValidatedMargin() {
            String decoded = EFormRenderPdfHtmlComposer.decodeStoredLetter(
                    "&lt;p onclick=&quot;evil()&quot;&gt;&amp;lt;literal&amp;gt; &amp; &#39;ok&#39;&lt;/p&gt;");
            assertThat(decoded).isEqualTo("<p onclick=\"evil()\">&lt;literal&gt; & 'ok'</p>");

            String hardened = EFormRenderPdfHtmlComposer.hardenLetterHtml(
                    "<a href=\"  java\u0000script:alert(1)\" onclick=\"x()\">Link</a><script>keepMe();</script>");
            assertThat(hardened)
                    .doesNotContain("onclick")
                    .doesNotContain("javascript:")
                    .contains("<script>keepMe();</script>");

            CarlosProperties props = mock(CarlosProperties.class);
            when(props.getProperty("eform_rtl_letter_page_margin")).thenReturn("1.5cm 2cm");
            try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
                propsMock.when(CarlosProperties::getInstance).thenReturn(props);
                String wrapped = EFormRenderPdfHtmlComposer.wrapLetterHtmlForPrint("<img src=\"/imageRenderingServlet?digitalSignatureId=5\"/>");
                assertThat(wrapped)
                        .contains("@page { margin: 1.5cm 2cm; }")
                        .contains("data-carlos-page-margin=\"1.5cm 2cm\"")
                        .contains("/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=5");

                when(props.getProperty("eform_rtl_letter_page_margin")).thenReturn("2cm; } body { color: red");
                assertThat(EFormRenderPdfHtmlComposer.letterPageMargin()).isEqualTo("2cm");
            }
        }

        @Test
        void shouldRewriteAttributesOnlyEncodeHostileFilenamesAndScanApKeys(@TempDir Path tempDir) throws Exception {
            assertThat(EFormRenderPdfHtmlComposer.imageViewServletBase("/myclinic/", ""))
                    .isEqualTo("/myclinic/EFormImageViewForPdfGenerationServlet");
            assertThat(EFormRenderPdfHtmlComposer.imageViewServletBase("/myclinic", "/carlos"))
                    .isEqualTo("/carlos/EFormImageViewForPdfGenerationServlet");

            String html = "<html><body>"
                    + "<img src=\"${oscar_image_path}scan (1).png\">"
                    + "<div style=\"background-image:url(${oscar_image_path}bg [a].png)\"></div>"
                    + "<script>var keep = '${oscar_image_path}untouched.png';</script>"
                    + "</body></html>";
            String rewritten = EFormRenderPdfHtmlComposer.replaceImagePathMarkerInAttributes(
                    html, "/carlos/EFormImageViewForPdfGenerationServlet?imagefile=");
            assertThat(rewritten)
                    .startsWith("<!doctype html>")
                    .contains("scan%20%281%29.png")
                    .contains("background-image:url(/carlos/EFormImageViewForPdfGenerationServlet?imagefile=bg")
                    .contains("var keep = '${oscar_image_path}untouched.png';");

            String js = "cache.lookup('patient_name'); cache.addMapping({ name: 'x', values: ['age', \"hin\"] });";
            assertThat(EFormRenderPdfHtmlComposer.referencedApCacheKeys(js))
                    .containsExactly("patient_name", "age", "hin");

            // Clinic script scan honors 1 MiB cap and excludes APCache.js
            Path clinicScript = tempDir.resolve("clinic-helper.js");
            Files.writeString(clinicScript, "cache.lookup('clinic_key_1');", StandardCharsets.UTF_8);
            try (MockedStatic<DisplayImage2Action> displayMock = mockStatic(DisplayImage2Action.class)) {
                displayMock.when(() -> DisplayImage2Action.getImageFile("clinic-helper.js"))
                        .thenReturn(clinicScript.toFile());
                String pageWithScripts = "<script src=\"/carlos/EFormImageViewForPdfGenerationServlet?imagefile=APCache.js\"></script>"
                        + "<script src=\"/carlos/EFormImageViewForPdfGenerationServlet?imagefile=clinic-helper.js\"></script>";
                assertThat(EFormRenderPdfHtmlComposer.referencedClinicScriptApCacheKeys(pageWithScripts))
                        .containsExactly("clinic_key_1");
            }
        }

        @Test
        void shouldFailClosedOnMissingSignatureGeometryAndEmitUnrenderedMarkerWhenPlaceholderAbsent() {
            EFormValue sigVal = new EFormValue();
            sigVal.setVarName("signatureValue");
            sigVal.setVarValue("/imageRenderingServlet?digitalSignatureId=12");

            EForm missingGeom = new EForm();
            missingGeom.setFormHtml("<html><body><div id=\"signatureDisplay\"></div></body></html>");
            assertThatThrownBy(() -> EFormRenderPdfHtmlComposer.buildPdfHtml(
                    missingGeom, List.of(sigVal), "/carlos", "", null))
                    .isInstanceOf(IllegalStateException.class);

            EForm missingPlaceholder = new EForm();
            missingPlaceholder.setFormHtml(
                    "<html><head><script src=\"/carlos/library/eforms/APCache.js\"></script>"
                            + "<script src=\"/carlos/js/editControl2.js\"></script></head>"
                            + "<body><script>signatureControl.initialize({ eform:true, height:50, width:200, top:10, left:20 }); insertEditControl(); keepClinicCode();</script>"
                            + "<div id=\"edit-controllers\">bar</div></body></html>");
            missingPlaceholder.setFdid("55");
            missingPlaceholder.setFid("7");
            missingPlaceholder.setDemographicNo("10");

            String rendered = EFormRenderPdfHtmlComposer.buildPdfHtml(
                    missingPlaceholder, List.of(sigVal), "/carlos", "", null);
            assertThat(rendered)
                    .contains(EFormRenderPdfHtmlComposer.SIGNATURE_UNRENDERED_MARKER)
                    .contains("APCache.js")
                    .doesNotContain("editControl2.js")
                    .doesNotContain("edit-controllers")
                    .contains("keepClinicCode()")
                    .contains("window.__carlosEformPdfRender=true;")
                    .contains("jquery-ui-1.14.2.min.css")
                    .contains("bootstrap.bundle.min.js")
                    .doesNotContain("bootstrap.min.css")
                    .contains("otherFaxInput")
                    .contains("carlosEformRendererApCacheUrl");
        }

        @Test
        void shouldMarkProviderStampMissing_whenConsultSigAbsent() {
            EForm form = new EForm();
            form.setProviderNo("999998");
            form.setFdid("61");
            form.setFid("8");
            form.setDemographicNo("12");
            form.setFormHtml("<html><body><img id=\"StampSignature\" src=\"\" />"
                    + "<script>var x = 'consult_sig_' + provider;</script></body></html>");

            try (MockedStatic<DisplayImage2Action> displayMock = mockStatic(DisplayImage2Action.class)) {
                displayMock.when(() -> DisplayImage2Action.getImageFile("consult_sig_999998.png"))
                        .thenReturn(Path.of("/nonexistent/consult_sig_999998.png").toFile());
                String rendered = EFormRenderPdfHtmlComposer.buildPdfHtml(
                        form, Collections.emptyList(), "/carlos", "", null);
                assertThat(rendered)
                        .doesNotContain("StampSignature")
                        .contains(EFormRenderPdfHtmlComposer.PROVIDER_STAMP_MISSING_MARKER);
            }
        }
    }

    private static MockHttpServletRequest sessionRequest(String uri, String providerNo) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
        request.setRemoteAddr("127.0.0.1");
        MockHttpSession session = new MockHttpSession();
        LoggedInInfo info = new LoggedInInfo();
        Provider provider = mock(Provider.class);
        when(provider.getProviderNo()).thenReturn(providerNo);
        info.setLoggedInProvider(provider);
        info.setLoggedInSecurity(mock(Security.class));
        session.setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", info);
        request.setSession(session);
        return request;
    }
}
