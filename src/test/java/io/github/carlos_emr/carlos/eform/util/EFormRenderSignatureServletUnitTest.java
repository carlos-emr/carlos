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
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Unit tests for {@link EFormRenderSignatureController}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("eform")
@DisplayName("EFormRenderSignatureController Unit Tests")
class EFormRenderSignatureServletUnitTest extends CarlosUnitTestBase {

    private EFormValueDao eFormValueDao;
    private EFormDataDao eFormDataDao;
    private DigitalSignatureManager digitalSignatureManager;
    private EFormRenderSignatureController controller;

    @BeforeEach
    void setUp() {
        eFormValueDao = createAndRegisterMock(EFormValueDao.class);
        eFormDataDao = createAndRegisterMock(EFormDataDao.class);
        digitalSignatureManager = createAndRegisterMock(DigitalSignatureManager.class);
        controller = new EFormRenderSignatureController(eFormValueDao, eFormDataDao, digitalSignatureManager);
    }

    @Test
    void shouldStreamBoundPngSignatureWithSecurityHeaders_whenAllChecksPass() throws Exception {
        byte[] pngBytes = new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00};
        EFormValue sigVal = value("signatureValue", "/imageRenderingServlet?source=signature_stored&amp;digitalSignatureId=42");
        EFormData formData = formDataWithDemographic(1001);
        DigitalSignature metadata = signatureMetadata(ModuleType.E_FORM, 1001);
        DigitalSignature fullSig = signatureWithBytes(ModuleType.E_FORM, 1001, pngBytes);

        when(eFormValueDao.findByFormDataId(300)).thenReturn(List.of(sigVal));
        when(eFormDataDao.findByFormDataId(300)).thenReturn(formData);
        when(digitalSignatureManager.getDigitalSignatureMetadata(42)).thenReturn(metadata);
        when(digitalSignatureManager.getDigitalSignature(42)).thenReturn(fullSig);

        EFormRenderTokenService tokenService = EFormRenderTokenService.getInstance();
        try (EFormRenderTokenService.RenderLease lease = tokenService.lease(300, "999998")) {
            EFormRenderTokenService.RenderSession session = tokenService.exchange(lease.token(), null);
            MockHttpServletRequest request = requestWithCookie(session, "42");
            MockHttpServletResponse response = new MockHttpServletResponse();

            controller.renderSignature(request, response);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(response.getContentType()).isEqualTo("image/png");
            assertThat(response.getContentLength()).isEqualTo(pngBytes.length);
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(response.getHeader("Pragma")).isEqualTo("no-cache");
            assertThat(response.getHeader("Referrer-Policy")).isEqualTo("no-referrer");
            assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(response.getContentAsByteArray()).isEqualTo(pngBytes);
        }
    }

    @Test
    void shouldDecodeRichTextLetterReferenceAndRejectMalformedQueryPrefix_inPreFilter() {
        EFormValue rtlLetter = value(
                "Letter",
                "&lt;img src=&quot;/imageRenderingServlet?source=signature_stored&amp;digitalSignatureId=77&quot;/&gt;");
        assertThat(EFormRenderSignatureController.formReferencesSignatureId(List.of(rtlLetter), "77"))
                .isTrue();
        assertThat(EFormRenderSignatureController.formReferencesSignatureId(List.of(rtlLetter), "7"))
                .isFalse();

        EFormValue malformed = value(
                "signatureValue",
                "/imageRenderingServlet?amp;digitalSignatureId=77");
        assertThat(EFormRenderSignatureController.formReferencesSignatureId(List.of(malformed), "77"))
                .isFalse();
        assertThat(EFormRenderSignatureController.formReferencesSignatureId(null, "77"))
                .isFalse();
    }

    @Test
    void shouldRejectInvalidSignatureIdsCrossPatientAndZeroBytePayloads_withExpectedStatuses() throws Exception {
        EFormRenderTokenService tokenService = EFormRenderTokenService.getInstance();
        try (EFormRenderTokenService.RenderLease lease = tokenService.lease(301, "999998")) {
            EFormRenderTokenService.RenderSession session = tokenService.exchange(lease.token(), null);

            // Overflow 32-bit int -> 400
            MockHttpServletResponse overflowResp = new MockHttpServletResponse();
            controller.renderSignature(requestWithCookie(session, "999999999999"), overflowResp);
            assertThat(overflowResp.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);

            // Cross-patient signature -> 403
            when(eFormValueDao.findByFormDataId(301))
                    .thenReturn(List.of(value("signatureValue", "/imageRenderingServlet?digitalSignatureId=88")));
            when(eFormDataDao.findByFormDataId(301)).thenReturn(formDataWithDemographic(1001));
            when(digitalSignatureManager.getDigitalSignatureMetadata(88))
                    .thenReturn(signatureMetadata(ModuleType.E_FORM, 2002));

            MockHttpServletResponse crossPatientResp = new MockHttpServletResponse();
            controller.renderSignature(requestWithCookie(session, "88"), crossPatientResp);
            assertThat(crossPatientResp.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);

            // Zero-byte signature -> 404
            when(digitalSignatureManager.getDigitalSignatureMetadata(88))
                    .thenReturn(signatureMetadata(ModuleType.E_FORM, 1001));
            when(digitalSignatureManager.getDigitalSignature(88))
                    .thenReturn(signatureWithBytes(ModuleType.E_FORM, 1001, new byte[0]));

            MockHttpServletResponse emptyResp = new MockHttpServletResponse();
            controller.renderSignature(requestWithCookie(session, "88"), emptyResp);
            assertThat(emptyResp.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        }
    }

    @Test
    void shouldServeImportedSignature_onlyForItsOwnFormAndPatient() throws Exception {
        byte[] pngBytes = new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00};
        when(eFormValueDao.findByFormDataId(302)).thenReturn(List.of(value(
                "signatureValue", "/oscar/imageRenderingServlet?source=signature_stored&digitalSignatureId=91")));
        when(eFormDataDao.findByFormDataId(302)).thenReturn(formDataWithDemographic(1001));
        when(digitalSignatureManager.getDigitalSignature(91))
                .thenReturn(signatureWithBytes(ModuleType.E_FORM, 1001, pngBytes));
        when(digitalSignatureManager.getDigitalSignatureMetadata(91))
                .thenReturn(signatureMetadata(ModuleType.E_FORM, 1001))
                .thenReturn(signatureMetadata(ModuleType.E_FORM, 2002));

        EFormRenderTokenService tokenService = EFormRenderTokenService.getInstance();
        try (EFormRenderTokenService.RenderLease lease = tokenService.lease(302, "999998")) {
            EFormRenderTokenService.RenderSession session = tokenService.exchange(lease.token(), null);

            MockHttpServletResponse own = new MockHttpServletResponse();
            controller.renderSignature(requestWithCookie(session, "91"), own);
            assertThat(own.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(own.getContentAsByteArray()).isEqualTo(pngBytes);

            MockHttpServletResponse otherPatient = new MockHttpServletResponse();
            controller.renderSignature(requestWithCookie(session, "91"), otherPatient);
            assertThat(otherPatient.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);

            // The form names signature 91 only; the same render may not read another one.
            MockHttpServletResponse otherSignature = new MockHttpServletResponse();
            controller.renderSignature(requestWithCookie(session, "92"), otherSignature);
            assertThat(otherSignature.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        }
    }

    @Test
    void shouldDetectMagicByteMimeTypesAndFallbackToJpeg_forImagePayloads() {
        assertThat(EFormRenderSignatureController.detectImageMimeType(
                new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A}))
                .isEqualTo("image/png");
        assertThat(EFormRenderSignatureController.detectImageMimeType(
                new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00}))
                .isEqualTo("image/jpeg");
        assertThat(EFormRenderSignatureController.detectImageMimeType(
                new byte[] {'G', 'I', 'F', '8', '9', 'a'}))
                .isEqualTo("image/gif");
        assertThat(EFormRenderSignatureController.detectImageMimeType(
                new byte[] {0x01, 0x02, 0x03}))
                .isEqualTo("image/jpeg");
    }

    private static MockHttpServletRequest requestWithCookie(
            EFormRenderTokenService.RenderSession session, String signatureId) {
        MockHttpServletRequest request =
                new MockHttpServletRequest("GET", "/EFormSignatureViewForPdfGenerationServlet");
        request.setRemoteAddr("127.0.0.1");
        request.setCookies(new Cookie(EFormRendererRequestAuthorization.COOKIE_NAME, session.cookieValue()));
        request.setParameter("digitalSignatureId", signatureId);
        return request;
    }

    private static EFormValue value(String name, String val) {
        EFormValue v = new EFormValue();
        v.setVarName(name);
        v.setVarValue(val);
        return v;
    }

    private static EFormData formDataWithDemographic(int demographicId) {
        EFormData data = new EFormData();
        data.setDemographicId(demographicId);
        return data;
    }

    private static DigitalSignature signatureMetadata(ModuleType moduleType, int demographicId) {
        DigitalSignature sig = new DigitalSignature();
        sig.setModuleType(moduleType);
        sig.setDemographicId(demographicId);
        return sig;
    }

    private static DigitalSignature signatureWithBytes(ModuleType moduleType, int demographicId, byte[] bytes) {
        DigitalSignature sig = signatureMetadata(moduleType, demographicId);
        sig.setSignatureImage(bytes);
        return sig;
    }
}
