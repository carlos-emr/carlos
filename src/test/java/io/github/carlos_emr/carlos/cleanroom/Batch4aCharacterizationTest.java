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
package io.github.carlos_emr.carlos.cleanroom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.eform.util.EFormBrowserRenderPageServlet;
import io.github.carlos_emr.carlos.eform.util.EFormRenderPdfHtmlComposer;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
 * Pure black-box characterization tests for Track 1 Batch 4a (eForm Browser PDF Pipeline).
 *
 * <p>Exercises the three mapped loopback PDF servlets strictly through their external Tier A
 * {@code web.xml} URL patterns via {@link WebXmlServletDispatchTestHarness} and exercises the
 * Tier B {@link EFormBrowserRenderPageServlet} and {@link EFormRenderPdfHtmlComposer} public
 * contracts.</p>
 *
 * @since 2026-12-18
 */
@Tag("unit")
@Tag("cleanroom")
@Isolated("Mutates global CarlosProperties EFORM_IMAGES_DIR during servlet file-streaming tests")
@DisplayName("Track 1 Batch 4a Clean-Room Characterization")
class Batch4aCharacterizationTest extends CarlosUnitTestBase {

    private static final String RENDER_PAGE_URL = "/EFormViewForPdfGenerationServlet";
    private static final String IMAGE_VIEW_URL = "/EFormImageViewForPdfGenerationServlet";
    private static final String SIGNATURE_VIEW_URL = "/EFormSignatureViewForPdfGenerationServlet";
    private static final String EFORM_IMAGES_DIR_PROP = "EFORM_IMAGES_DIR";

    private SecurityInfoManager securityInfoManager;

    @BeforeEach
    void setUpBatch4aMocks() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(EFormDataDao.class);
        createAndRegisterMock(EFormValueDao.class);
        createAndRegisterMock(DigitalSignatureManager.class);
    }

    @Test
    void shouldPreserveBrowserRenderServletContract_forExternalCallers() throws NoSuchMethodException {
        assertThat(Modifier.isFinal(EFormBrowserRenderPageServlet.class.getModifiers())).isTrue();
        assertThat(HttpServlet.class.isAssignableFrom(EFormBrowserRenderPageServlet.class)).isTrue();
        assertThat(EFormBrowserRenderPageServlet.class.getConstructor()).isNotNull();

        Method doGet = EFormBrowserRenderPageServlet.class.getMethod(
                "doGet", HttpServletRequest.class, HttpServletResponse.class);
        assertThat(Modifier.isFinal(doGet.getModifiers())).isTrue();
    }

    @Test
    void shouldResolveMappedServlets_forAllBatch4aPdfRoutes() throws Exception {
        assertThat(WebXmlServletDispatchTestHarness.resolveServletClassByUrlPattern(RENDER_PAGE_URL))
                .isPresent()
                .get()
                .asString()
                .isNotBlank();
        assertThat(WebXmlServletDispatchTestHarness.resolveServletClassByUrlPattern(IMAGE_VIEW_URL))
                .isPresent()
                .get()
                .asString()
                .isNotBlank();
        assertThat(WebXmlServletDispatchTestHarness.resolveServletClassByUrlPattern(SIGNATURE_VIEW_URL))
                .isPresent()
                .get()
                .asString()
                .isNotBlank();
    }

    @Test
    void shouldRejectNonLoopbackRequests_onRenderPageServlet() throws Exception {
        HttpServlet servlet = WebXmlServletDispatchTestHarness.instantiateServletByUrlPattern(RENDER_PAGE_URL);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", RENDER_PAGE_URL);
        request.setRemoteAddr("192.0.2.10");
        request.setParameter("fdid", "42");
        MockHttpServletResponse response = new MockHttpServletResponse();

        servlet.service(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
    }

    @Test
    void shouldRejectNonLoopbackRequests_onImageServlet() throws Exception {
        HttpServlet servlet = WebXmlServletDispatchTestHarness.instantiateServletByUrlPattern(IMAGE_VIEW_URL);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", IMAGE_VIEW_URL);
        request.setRemoteAddr("198.51.100.7");
        request.setParameter("imagefile", "background.png");
        MockHttpServletResponse response = new MockHttpServletResponse();

        servlet.service(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
    }

    @Test
    void shouldRejectNonLoopbackRequests_onSignatureServlet() throws Exception {
        HttpServlet servlet = WebXmlServletDispatchTestHarness.instantiateServletByUrlPattern(SIGNATURE_VIEW_URL);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", SIGNATURE_VIEW_URL);
        request.setRemoteAddr("203.0.113.5");
        request.setParameter("digitalSignatureId", "15");
        MockHttpServletResponse response = new MockHttpServletResponse();

        servlet.service(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
    }

    @Test
    void shouldReturnBadRequest_whenRenderPageMissingOrNonNumericFdid() throws Exception {
        HttpServlet servlet = WebXmlServletDispatchTestHarness.instantiateServletByUrlPattern(RENDER_PAGE_URL);

        MockHttpServletRequest missingRequest = new MockHttpServletRequest("GET", RENDER_PAGE_URL);
        missingRequest.setRemoteAddr("127.0.0.1");
        MockHttpServletResponse missingResponse = new MockHttpServletResponse();
        servlet.service(missingRequest, missingResponse);
        assertThat(missingResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);

        MockHttpServletRequest invalidRequest = new MockHttpServletRequest("GET", RENDER_PAGE_URL);
        invalidRequest.setRemoteAddr("::1");
        invalidRequest.setParameter("fdid", "not-a-number");
        MockHttpServletResponse invalidResponse = new MockHttpServletResponse();
        servlet.service(invalidRequest, invalidResponse);
        assertThat(invalidResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
    }

    @Test
    void shouldReturnForbidden_whenBrowserRenderTokenMissingOrInvalid() throws Exception {
        HttpServlet servlet = WebXmlServletDispatchTestHarness.instantiateServletByUrlPattern(RENDER_PAGE_URL);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", RENDER_PAGE_URL);
        request.setRemoteAddr("127.0.0.1");
        request.setParameter("browserRender", "true");
        request.setParameter("fdid", "123");
        request.setParameter("renderToken", "invalid-token");
        MockHttpServletResponse response = new MockHttpServletResponse();

        servlet.service(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
    }

    @Test
    void shouldReturnForbiddenWithoutCreatingSession_whenSessionRenderUnauthenticated() throws Exception {
        HttpServlet servlet = WebXmlServletDispatchTestHarness.instantiateServletByUrlPattern(RENDER_PAGE_URL);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", RENDER_PAGE_URL);
        request.setRemoteAddr("127.0.0.1");
        request.setParameter("fdid", "123");
        MockHttpServletResponse response = new MockHttpServletResponse();

        servlet.service(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(request.getSession(false)).isNull();
    }

    @Test
    @Tag("spec-fix")
    void shouldReturnUnauthorizedBeforeFilenameValidation_whenImageRequestIsUnauthenticated() throws Exception {
        HttpServlet servlet = WebXmlServletDispatchTestHarness.instantiateServletByUrlPattern(IMAGE_VIEW_URL);

        MockHttpServletRequest missingRequest = new MockHttpServletRequest("GET", IMAGE_VIEW_URL);
        missingRequest.setRemoteAddr("127.0.0.1");
        MockHttpServletResponse missingResponse = new MockHttpServletResponse();
        servlet.service(missingRequest, missingResponse);
        assertThat(missingResponse.getStatus()).isEqualTo(HttpServletResponse.SC_UNAUTHORIZED);
        assertThat(missingRequest.getSession(false)).isNull();

        MockHttpServletRequest traversalRequest = new MockHttpServletRequest("GET", IMAGE_VIEW_URL);
        traversalRequest.setRemoteAddr("127.0.0.1");
        traversalRequest.setParameter("imagefile", "../secret.png");
        MockHttpServletResponse traversalResponse = new MockHttpServletResponse();
        servlet.service(traversalRequest, traversalResponse);
        assertThat(traversalResponse.getStatus()).isEqualTo(HttpServletResponse.SC_UNAUTHORIZED);
        assertThat(traversalRequest.getSession(false)).isNull();
    }

    @Test
    void shouldReturnBadRequest_whenImageFileParamIsMissingOrTraversal() throws Exception {
        HttpServlet servlet = WebXmlServletDispatchTestHarness.instantiateServletByUrlPattern(IMAGE_VIEW_URL);

        MockHttpServletRequest missingRequest = authenticatedLoopbackRequest(IMAGE_VIEW_URL);
        MockHttpServletResponse missingResponse = new MockHttpServletResponse();
        servlet.service(missingRequest, missingResponse);
        assertThat(missingResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);

        MockHttpServletRequest traversalRequest = authenticatedLoopbackRequest(IMAGE_VIEW_URL);
        traversalRequest.setParameter("imagefile", "../secret.png");
        MockHttpServletResponse traversalResponse = new MockHttpServletResponse();
        servlet.service(traversalRequest, traversalResponse);
        assertThat(traversalResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
    }

    @Test
    void shouldReturnUnauthorizedWithoutCreatingSession_whenImageRequestHasNoSessionOrGrant() throws Exception {
        HttpServlet servlet = WebXmlServletDispatchTestHarness.instantiateServletByUrlPattern(IMAGE_VIEW_URL);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", IMAGE_VIEW_URL);
        request.setRemoteAddr("127.0.0.1");
        request.setParameter("imagefile", "background.png");
        MockHttpServletResponse response = new MockHttpServletResponse();

        servlet.service(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_UNAUTHORIZED);
        assertThat(request.getSession(false)).isNull();
    }

    @Test
    void shouldReturnNotFound_whenImageAssetIsZeroBytes(@TempDir Path tempDir) throws Exception {
        Path emptyAsset = tempDir.resolve("empty.png");
        Files.write(emptyAsset, new byte[0]);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(true);

        HttpServlet servlet = WebXmlServletDispatchTestHarness.instantiateServletByUrlPattern(IMAGE_VIEW_URL);
        MockHttpServletRequest request = authenticatedLoopbackRequest(IMAGE_VIEW_URL);
        request.setParameter("imagefile", "empty.png");
        MockHttpServletResponse response = new MockHttpServletResponse();

        String previousImagesDir = CarlosProperties.getInstance().getProperty(EFORM_IMAGES_DIR_PROP);
        CarlosProperties.getInstance().setProperty(EFORM_IMAGES_DIR_PROP, tempDir.toString());
        try {
            servlet.service(request, response);
        } finally {
            restoreProperty(EFORM_IMAGES_DIR_PROP, previousImagesDir);
        }

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldSetSandboxCspAndNosniff_whenServingSvgAsset(@TempDir Path tempDir) throws Exception {
        Path svgAsset = tempDir.resolve("diagram.svg");
        byte[] svgBytes = "<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>".getBytes(StandardCharsets.UTF_8);
        Files.write(svgAsset, svgBytes);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(true);

        HttpServlet servlet = WebXmlServletDispatchTestHarness.instantiateServletByUrlPattern(IMAGE_VIEW_URL);
        MockHttpServletRequest request = authenticatedLoopbackRequest(IMAGE_VIEW_URL);
        request.setParameter("imagefile", "diagram.svg");
        MockHttpServletResponse response = new MockHttpServletResponse();

        String previousImagesDir = CarlosProperties.getInstance().getProperty(EFORM_IMAGES_DIR_PROP);
        CarlosProperties.getInstance().setProperty(EFORM_IMAGES_DIR_PROP, tempDir.toString());
        try {
            servlet.service(request, response);
        } finally {
            restoreProperty(EFORM_IMAGES_DIR_PROP, previousImagesDir);
        }

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Content-Security-Policy")).isEqualTo("sandbox");
        assertThat(response.getContentType()).startsWith("image/svg+xml");
        assertThat(response.getContentAsByteArray()).isEqualTo(svgBytes);
    }

    @Test
    void shouldAllowPreventionRead_forVaccineBrandsJsonOnly(@TempDir Path tempDir) throws Exception {
        Path vaccineFile = tempDir.resolve("vaccine-brands.json");
        Path otherFile = tempDir.resolve("other.json");
        Files.writeString(vaccineFile, "[]", StandardCharsets.UTF_8);
        Files.writeString(otherFile, "{}", StandardCharsets.UTF_8);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(false);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_prevention"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(true);

        HttpServlet servlet = WebXmlServletDispatchTestHarness.instantiateServletByUrlPattern(IMAGE_VIEW_URL);

        MockHttpServletRequest vaccineReq = authenticatedLoopbackRequest(IMAGE_VIEW_URL);
        vaccineReq.setParameter("imagefile", "vaccine-brands.json");
        MockHttpServletResponse vaccineResp = new MockHttpServletResponse();

        MockHttpServletRequest otherReq = authenticatedLoopbackRequest(IMAGE_VIEW_URL);
        otherReq.setParameter("imagefile", "other.json");
        MockHttpServletResponse otherResp = new MockHttpServletResponse();

        String previousImagesDir = CarlosProperties.getInstance().getProperty(EFORM_IMAGES_DIR_PROP);
        CarlosProperties.getInstance().setProperty(EFORM_IMAGES_DIR_PROP, tempDir.toString());
        try {
            servlet.service(vaccineReq, vaccineResp);
            servlet.service(otherReq, otherResp);
        } finally {
            restoreProperty(EFORM_IMAGES_DIR_PROP, previousImagesDir);
        }

        assertThat(vaccineResp.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(otherResp.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
    }

    @Test
    void shouldReturnUnauthorized_whenSignatureRequestLacksRenderGrant() throws Exception {
        HttpServlet servlet = WebXmlServletDispatchTestHarness.instantiateServletByUrlPattern(SIGNATURE_VIEW_URL);
        MockHttpServletRequest request = authenticatedLoopbackRequest(SIGNATURE_VIEW_URL);
        request.setParameter("digitalSignatureId", "42");
        MockHttpServletResponse response = new MockHttpServletResponse();

        servlet.service(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_UNAUTHORIZED);
    }

    @Test
    void shouldNormalizeValidStoredSignatureUrls_forRootAndContextPath() {
        assertThat(EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl(
                "/imageRenderingServlet?source=signature_stored&digitalSignatureId=42", ""))
                .isEqualTo(SIGNATURE_VIEW_URL + "?digitalSignatureId=42");
        assertThat(EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl(
                "/imageRenderingServlet?source=signature_stored&amp;digitalSignatureId=42", ""))
                .isEqualTo(SIGNATURE_VIEW_URL + "?digitalSignatureId=42");
        assertThat(EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl(
                "/carlos/imageRenderingServlet?source=signature_stored&digitalSignatureId=99", "/carlos"))
                .isEqualTo("/carlos" + SIGNATURE_VIEW_URL + "?digitalSignatureId=99");
    }

    @Test
    void shouldRejectUnsafeOrExternalSignatureUrls_inNormalizer() {
        assertThat(EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl(null, "/carlos")).isNull();
        assertThat(EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl(
                "https://evil.example/imageRenderingServlet?digitalSignatureId=1", "/carlos")).isNull();
        assertThat(EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl(
                "//" + "evil.example" + SIGNATURE_VIEW_URL + "?digitalSignatureId=1", "/carlos")).isNull();
        assertThat(EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl(
                "/other/app/imageRenderingServlet?digitalSignatureId=1", "/carlos")).isNull();
        assertThat(EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl(
                "/imageRenderingServlet?digitalSignatureId=1#frag", "")).isNull();
        assertThat(EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl(
                "/imageRenderingServlet?digitalSignatureId=abc", "")).isNull();
        assertThat(EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl(
                "/imageRenderingServlet?digitalSignatureId=1\" onclick=\"x", "")).isNull();
    }

    private static void restoreProperty(String key, String previousValue) {
        if (previousValue == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, previousValue);
        }
    }

    private static MockHttpServletRequest authenticatedLoopbackRequest(String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
        request.setRemoteAddr("127.0.0.1");
        MockHttpSession session = new MockHttpSession();
        LoggedInInfo loggedInInfo = new LoggedInInfo();
        Provider provider = mock(Provider.class);
        when(provider.getProviderNo()).thenReturn("999998");
        loggedInInfo.setLoggedInProvider(provider);
        loggedInInfo.setLoggedInSecurity(mock(Security.class));
        session.setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", loggedInInfo);
        request.setSession(session);
        return request;
    }
}
