/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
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
package io.github.carlos_emr.carlos.signature.action;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.DigitalSignatureUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.apache.commons.codec.binary.Base64;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.*;
import org.owasp.encoder.Encode;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for {@link SaveSignatureUploadController}.
 *
 * <p>Covers the documented response contract: method gating, authorization,
 * signatureKey validation, IPAD Base64 branch, raw-stream size cap + cleanup,
 * DB-persist success/failure, and the HTML-fragment response.
 */
@DisplayName("SaveSignatureUploadController Unit Tests")
@Tag("unit")
@Tag("signature")
class SaveSignatureUploadControllerTest extends CarlosUnitTestBase {


    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private DigitalSignatureManager mockDigitalSignatureManager;
    @Mock private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;

    private SaveSignatureUploadController action;
    private String signatureKey;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);

        // Fresh alphanumeric key per test so parallel runs don't collide on /tmp.


        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();
        mockRequest.setMethod("POST");

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(mockResponse);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(DigitalSignatureManager.class, mockDigitalSignatureManager);

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("w"), isNull()))
                .thenReturn(true);

        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(mockLoggedInInfo.getSession()).thenReturn(mockRequest.getSession());
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_con", "w", "42")).thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_rx", "w", (String) null)).thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_rx", "w", "42")).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 42)).thenReturn(true);
        signatureKey = DigitalSignatureUtils.issue(mockRequest.getSession(), "999998", ModuleType.CONSULTATION, 42);
        action = newController(SaveSignatureUploadController.class);
    }

    private void assertNoStoredImage() throws java.io.IOException {
        var draft = DigitalSignatureUtils.find(mockRequest.getSession(), "999998", signatureKey);
        if (draft != null) assertThat(draft.read()).isNull();
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (servletActionContextMock != null) servletActionContextMock.close();
        mockRequest.getSession().invalidate();
        // Release the inline mock-maker state from openMocks(this); leaving it open across every
        // test in the class accumulates registrations and corrupts later mockStatic stubbing.
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    @Nested
    @DisplayName("HTTP method gate")
    class MethodGate {

        @Test
        @DisplayName("should send 405 with Allow: POST on GET")
        void shouldReturn405_whenMethodIsGet() throws Exception {
            mockRequest.setMethod("GET");

            String result = action.execute();

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        }

        @Test
        @DisplayName("should send 405 on DELETE")
        void shouldSend405_onDelete() throws Exception {
            mockRequest.setMethod("DELETE");
            assertThat(action.execute()).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        }
    }

    @Nested
    @DisplayName("Source-param validation")
    class SourceValidation {

        @ParameterizedTest
        @ValueSource(strings = {"BROWSER", "\u0131PAD"})
        @DisplayName("should return 400 when source is unknown")
        void shouldReturn400_whenSourceUnknown(String source) throws Exception {
            mockRequest.setParameter(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY, signatureKey);
            mockRequest.setParameter("source", source);
            mockRequest.setParameter("signatureImage", "data:image/png;base64,AQID");
            action.execute();
            assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        }

        @Test
        @DisplayName("should return 400 when source is IPAD but signatureImage missing")
        void shouldReturn400_whenIpadSourceMissingImage() throws Exception {
            mockRequest.setParameter(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY, signatureKey);
            mockRequest.setParameter("source", "IPAD");
            action.execute();
            assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        }

        @Test
        @DisplayName("should return 413 when IPAD base64 payload exceeds encoded cap")
        void shouldReturn413_whenIpadBase64TooLarge() throws Exception {
            // MAX_BASE64_CHARS ≈ 5 MB * 4/3 ≈ 6.99 MB. Build a payload one char over.
            int maxBase64Chars = ((5 * 1024 * 1024 + 2) / 3) * 4;
            StringBuilder sb = new StringBuilder(maxBase64Chars + 10);
            sb.append("data:image/png;base64,");
            for (int i = 0; i < maxBase64Chars + 1; i++) sb.append('A');
            mockRequest.setParameter(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY, signatureKey);
            mockRequest.setParameter("source", "IPAD");
            mockRequest.setParameter("signatureImage", sb.toString());

            action.execute();

            assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
            assertNoStoredImage();
        }
    }

    @Nested
    @DisplayName("Authorization gate")
    class AuthzGate {

        @Test
        @DisplayName("should throw SecurityException when session is missing")
        void shouldThrowSecurityException_whenLoggedInInfoIsNull() {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(null);
            mockRequest.setParameter(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY, signatureKey);

            assertThatThrownBy(() -> action.execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("authenticated provider");
        }

        @Test
        @DisplayName("should throw SecurityException when _con w is denied")
        void shouldRefuseUpload_whenMissingConWritePrivilege() throws Exception {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("w"), isNull()))
                    .thenReturn(false);
            mockRequest.setParameter(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY, signatureKey);

            action.execute();
            assertThat(mockResponse.getStatus()).isEqualTo(403);
        }
    }

    @Nested
    @DisplayName("signatureKey validation")
    class KeyValidation {

        @Test
        @DisplayName("should return 400 when signatureKey is missing")
        void shouldReturn400_whenSignatureKeyIsNull() throws Exception {
            action.execute();
            assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        }

        @ParameterizedTest
        @ValueSource(strings = {"../foo", "foo/bar", "foo.bar", ""})
        @DisplayName("should return 400 when signatureKey is empty or contains non-alphanumeric characters")
        void shouldReturn400_whenSignatureKeyIsEmptyOrContainsNonAlphanumeric(String invalidSignatureKey) throws Exception {
            mockRequest.setParameter(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY, invalidSignatureKey);
            action.execute();
            assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        }

        @Test
        void shouldRefuseAnotherSession_evenForTheSameProvider() throws Exception {
            var other = new org.springframework.mock.web.MockHttpSession();
            String token = DigitalSignatureUtils.issue(other, "999998", ModuleType.CONSULTATION, 42);
            try {
                mockRequest.setParameter(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY, token);
                action.execute();
                assertThat(mockResponse.getStatus()).isEqualTo(403);
                verifyNoInteractions(mockDigitalSignatureManager);
            } finally {
                other.invalidate();
            }
        }

        @Test
        void shouldRefuseDifferentModule_evenWithTheSamePatient() throws Exception {
            mockRequest.setParameter(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY, signatureKey);
            mockRequest.setParameter(ModuleType.class.getSimpleName(), ModuleType.PRESCRIPTION.name());
            action.execute();
            assertThat(mockResponse.getStatus()).isEqualTo(403);
            verifyNoInteractions(mockDigitalSignatureManager);
        }
    }

    @Test
    void shouldRemovePendingImage_whenCancelled() throws Exception {
        var session = mockRequest.getSession();
        var capture = DigitalSignatureUtils.find(session, "999998", signatureKey);
        capture.write(new byte[]{1, 2});
        mockRequest.setParameter(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY, signatureKey);
        mockRequest.setParameter("source", "cancel");
        action.execute();
        assertThat(mockResponse.getStatus()).isEqualTo(204);
        assertThat(capture.read()).isNull();
        assertThat(DigitalSignatureUtils.find(session, "999998", signatureKey)).isNull();
        verifyNoInteractions(mockDigitalSignatureManager);
    }

    @Test
    void shouldRejectPreviewUpload_whenPatientDiffersFromCapture() throws Exception {
        mockRequest.setParameter(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY, signatureKey);
        mockRequest.setParameter("demographicNo", "43");
        action.execute();
        assertThat(mockResponse.getStatus()).isEqualTo(403);
        assertThat(DigitalSignatureUtils.find(mockRequest.getSession(), "999998", signatureKey)).isNull();
        verifyNoInteractions(mockDigitalSignatureManager);
    }

    @Nested
    @DisplayName("IPAD Base64 branch")
    class IpadBranch {

        @Test
        @DisplayName("should return 400 when Base64 payload decodes to empty bytes")
        void shouldReturn400_whenBase64DecodesToEmpty() throws Exception {
            mockRequest.setParameter(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY, signatureKey);
            mockRequest.setParameter("source", "IPAD");
            // commons-codec Base64 ignores non-alphabet chars; input with no base64
            // chars at all decodes to a zero-length byte[].
            mockRequest.setParameter("signatureImage", "data:image/png;base64,!@#$%^");

            action.execute();

            assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            assertNoStoredImage();
        }

        @Test
        @DisplayName("should return 400 when Base64 decode throws")
        void shouldReturn400_whenBase64DecodeFails() throws Exception {
            mockRequest.setParameter(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY, signatureKey);
            mockRequest.setParameter("source", "IPAD");
            mockRequest.setParameter("signatureImage", "data:image/png;base64,garbage");

            mockRequest.setParameter("signatureImage", "%%%");
            action.execute();
            assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            assertNoStoredImage();
        }

        @ParameterizedTest
        @ValueSource(strings = {"IPAD", "iPad"})
        @DisplayName("should write file and return 200 with signatureId empty when saveToDB is false")
        void shouldWriteFile_andReturn200_whenSaveToDbFalse(String source) throws Exception {
            // 1x1 PNG pixel
            String dataUri = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABAQAAAAA3bvkkAAAAC0lEQVR42mNgAAIAAAUAAeImBZsAAAAASUVORK5CYII=";
            mockRequest.setParameter(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY, signatureKey);
            mockRequest.setParameter("source", source);
            mockRequest.setParameter("signatureImage", dataUri);

            String result = action.execute();

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(mockResponse.getContentAsString())
                    .contains("name=\"signatureId\"")
                    .contains("value=\"\"");
            assertThat(DigitalSignatureUtils.find(mockRequest.getSession(), "999998", signatureKey).read()).isNotEmpty();
            verifyNoInteractions(mockDigitalSignatureManager);
        }
    }

    @Nested
    @DisplayName("Raw-stream branch")
    class RawStreamBranch {

        @Test
        @DisplayName("should return 413 and delete partial file when upload exceeds 5 MB")
        void shouldReturn413_whenRawStreamUploadExceeds5MB() throws Exception {
            mockRequest.setParameter(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY, signatureKey);
            // 5 MB + 1 byte
            byte[] oversized = new byte[(5 * 1024 * 1024) + 1];
            mockRequest.setContent(oversized);

            action.execute();

            assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
            assertNoStoredImage();
        }

        @Test
        @DisplayName("should delete temp file when IOException occurs during write")
        void shouldDeleteTempFile_whenIOExceptionDuringWrite() throws Exception {
            MockHttpServletRequest failingRequest = new MockHttpServletRequest() {
                @Override
                public ServletInputStream getInputStream() {
                    return new ServletInputStream() {
                        private final byte[] prefix = "abc".getBytes(StandardCharsets.US_ASCII);
                        private boolean firstRead = true;

                        @Override
                        public int read(byte[] b, int off, int len) throws IOException {
                            if (firstRead) {
                                firstRead = false;
                                System.arraycopy(prefix, 0, b, off, Math.min(len, prefix.length));
                                return Math.min(len, prefix.length);
                            }
                            throw new IOException("Simulated stream failure");
                        }

                        @Override
                        public int read() throws IOException {
                            throw new IOException("Single-byte read not supported by this test stream");
                        }

                        @Override
                        public boolean isFinished() {
                            return false;
                        }

                        @Override
                        public boolean isReady() {
                            return true;
                        }

                        @Override
                        public void setReadListener(ReadListener listener) {
                            // This test exercises blocking reads, so no async listener is used.
                        }
                    };
                }
            };
            failingRequest.setSession(mockRequest.getSession());
            failingRequest.setMethod("POST");
            failingRequest.setParameter(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY, signatureKey);
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(failingRequest);

            action.execute();

            assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            assertNoStoredImage();
        }

        @Test
        @DisplayName("should write file and return 200 when upload is under the size cap")
        void shouldWriteFile_andReturn200_whenUnderCap() throws Exception {
            mockRequest.setParameter(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY, signatureKey);
            byte[] payload = "hello signature".getBytes(StandardCharsets.US_ASCII);
            mockRequest.setContent(payload);

            action.execute();

            assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(DigitalSignatureUtils.find(mockRequest.getSession(), "999998", signatureKey).read()).isEqualTo(payload);
        }
    }

    @Nested
    @DisplayName("saveToDB branch")
    class SaveToDbBranch {

        @Test
        void shouldReturnSavedIdOnce_whenRetryFollowsLostResponse() throws Exception {
            primeIpadUpload();
            mockRequest.setParameter("demographicNo", "42");
            var signed = mock(DigitalSignature.class);
            when(signed.getId()).thenReturn(711);
            when(mockDigitalSignatureManager.processAndSaveDigitalSignature(mockLoggedInInfo, signatureKey, 42,
                    ModuleType.CONSULTATION)).thenReturn(signed);
            action.execute();
            String nextToken = mockResponse.getHeader("X-Carlos-Next-Signature");
            assertThat(nextToken).matches("[0-9a-f]{32}").isNotEqualTo(signatureKey);
            assertThat(DigitalSignatureUtils.find(mockRequest.getSession(), "999998", nextToken)).isNotNull();
            mockResponse = new MockHttpServletResponse();
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(mockResponse);
            action.execute();
            assertThat(mockResponse.getContentAsString()).contains("711");
            verify(mockDigitalSignatureManager).processAndSaveDigitalSignature(mockLoggedInInfo, signatureKey, 42,
                    ModuleType.CONSULTATION);
            mockRequest.setParameter("signatureImage", "data:image/png;base64,AAAB");
            mockResponse = new MockHttpServletResponse();
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(mockResponse);
            action.execute();
            assertThat(mockResponse.getStatus()).isEqualTo(409);
        }

        private void primeIpadUpload() {
            String dataUri = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABAQAAAAA3bvkkAAAAC0lEQVR42mNgAAIAAAUAAeImBZsAAAAASUVORK5CYII=";
            mockRequest.setParameter(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY, signatureKey);
            mockRequest.setParameter("source", "IPAD");
            mockRequest.setParameter("signatureImage", dataUri);
            mockRequest.setParameter("saveToDB", "true");
        }

        @Test
        @DisplayName("should return 400 when demographicNo is non-numeric")
        void shouldReturn400_whenDemographicNoIsNotInteger() throws Exception {
            primeIpadUpload();
            var capture = DigitalSignatureUtils.find(mockRequest.getSession(), "999998", signatureKey);
            capture.write(new byte[]{1, 2});
            mockRequest.setParameter("demographicNo", "not-a-number");

            action.execute();
            assertThat(capture.read()).isNull();

            assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            verifyNoInteractions(mockDigitalSignatureManager);
        }

        @Test
        @DisplayName("should refuse a missing or sentinel patient before writing an upload")
        void shouldRefuseNewSignature_whenPatientIsUnassigned() throws Exception {
            for (String patient : new String[] {null, "-1", "0"}) {
                mockRequest = new MockHttpServletRequest();
                mockResponse = new MockHttpServletResponse();
                mockRequest.setMethod("POST");
                servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(mockRequest);
                servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(mockResponse);
                signatureKey = DigitalSignatureUtils.issue(mockRequest.getSession(), "999998", ModuleType.CONSULTATION, 42);
                primeIpadUpload();
                if (patient != null) {
                    mockRequest.setParameter("demographicNo", patient);
                }
                action.execute();
                assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
                assertNoStoredImage();
            }
            verifyNoInteractions(mockDigitalSignatureManager);
        }

        @Test
        @DisplayName("should return 500 and delete temp file when manager returns null")
        void shouldReturn500_whenManagerReturnsNull() throws Exception {
            primeIpadUpload();
            mockRequest.setParameter("demographicNo", "42");
            when(mockDigitalSignatureManager.processAndSaveDigitalSignature(
                    any(LoggedInInfo.class), anyString(), anyInt(), any()))
                    .thenReturn(null);

            action.execute();

            assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            assertNoStoredImage();
        }

        @Test
        @DisplayName("should return 500 and delete temp file when manager throws")
        void shouldReturn500_whenManagerThrows() throws Exception {
            primeIpadUpload();
            mockRequest.setParameter("demographicNo", "42");
            when(mockDigitalSignatureManager.processAndSaveDigitalSignature(
                    any(LoggedInInfo.class), anyString(), anyInt(), any()))
                    .thenThrow(new RuntimeException("db down"));

            action.execute();

            assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            assertNoStoredImage();
        }

        @Test
        @DisplayName("should encode signatureId for HTML attribute when save succeeds")
        void shouldEncodeSignatureIdForHtmlAttribute_whenSaveSucceeds() throws Exception {
            signatureKey = DigitalSignatureUtils.issue(mockRequest.getSession(), "999998", ModuleType.PRESCRIPTION, 42);
            primeIpadUpload();
            mockRequest.setParameter("demographicNo", "42");
            mockRequest.setParameter(ModuleType.class.getSimpleName(), ModuleType.PRESCRIPTION.name());
            DigitalSignature saved = mock(DigitalSignature.class);
            when(saved.getId()).thenReturn(777);
            when(mockDigitalSignatureManager.processAndSaveDigitalSignature(
                    any(LoggedInInfo.class), eq(signatureKey), eq(42), eq(ModuleType.PRESCRIPTION)))
                    .thenReturn(saved);

            // CALLS_REAL_METHODS: the action's logging path (LogSafe.sanitize -> Encode.forJava)
            // legitimately calls other Encode methods. A blanket mockStatic nulls them out and NPEs
            // inside LogSafe, so override only forHtmlAttribute and let the rest run for real. The
            // output assertion below already proves forHtmlAttribute("777") was called (its stubbed
            // value appears verbatim); a separate verify lambda would re-invoke the real method.
            try (MockedStatic<Encode> encodeMock = mockStatic(Encode.class, CALLS_REAL_METHODS)) {
                encodeMock.when(() -> Encode.forHtmlAttribute("777")).thenReturn("encoded-777");

                action.execute();

                assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
                assertThat(mockResponse.getContentType()).startsWith("text/html");
                assertThat(mockResponse.getContentAsString()).isEqualTo(
                        "<input type=\"hidden\" name=\"signatureId\" value=\"encoded-777\"/>");
            }
        }
    }
}
