/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.eform.util;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Date;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.eform.EFormLoader;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.eform.data.DatabaseAP;
import io.github.carlos_emr.carlos.report.data.ParameterizedSql;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("EForm renderer APCache servlet")
@Tag("unit")
@Tag("fast")
@Tag("eform")
class EFormApCacheForPdfGenerationServletUnitTest extends CarlosUnitTestBase {

    @Test
    @DisplayName("should reject a key that was not discovered for the render")
    void shouldRejectApCacheKey_whenNotReferencedByTheForm() throws Exception {
        try (RenderFixture fixture = fixture("patient_name")) {
            MockHttpServletRequest request = fixture.request("different_key");
            MockHttpServletResponse response = new MockHttpServletResponse();

            new EFormApCacheForPdfGenerationServlet().doGet(request, response);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        }
    }

    @Test
    @DisplayName("should reject appointment-dependent AP keys without trusted appointment context")
    void shouldRejectApCacheKey_whenItRequiresAppointmentContext() throws Exception {
        String key = "renderer_test_appt_" + System.nanoTime();
        EFormLoader.addDatabaseAP(new DatabaseAP(
                key,
                "select ${appt_no}",
                "${appt_no}"));
        try (RenderFixture fixture = fixture(key)) {
            MockHttpServletRequest request = fixture.request(key);
            MockHttpServletResponse response = new MockHttpServletResponse();

            new EFormApCacheForPdfGenerationServlet().doGet(request, response);

            assertThat(response.getStatus()).isEqualTo(422);
            assertThat(response.getErrorMessage())
                    .isEqualTo("APCache key requires unavailable appointment context");
        }
    }

    @Test
    @DisplayName("should reject a non-loopback caller even with a valid renderer cookie")
    void shouldRejectApCacheRequest_whenCallerIsNotLoopback() throws Exception {
        // This gate is the only barrier between another local process and PHI-bearing AP output.
        try (RenderFixture fixture = fixture("patient_name")) {
            MockHttpServletRequest request = fixture.request("patient_name");
            request.setRemoteAddr("10.0.0.8");
            MockHttpServletResponse response = new MockHttpServletResponse();

            new EFormApCacheForPdfGenerationServlet().doGet(request, response);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        }
    }

    @Test
    @DisplayName("should stop cleanly when writing a rejection fails")
    void shouldNotThrow_whenSendErrorFails() {
        MockHttpServletRequest request = new MockHttpServletRequest(
                "GET", "/carlos/EFormApCacheForPdfGenerationServlet");
        request.setRemoteAddr("10.0.0.8");
        MockHttpServletResponse response = new SendErrorFailingResponse();

        assertThatCode(() ->
                new EFormApCacheForPdfGenerationServlet().doGet(request, response))
                .doesNotThrowAnyException();
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
    }

    @Test
    @DisplayName("should reject an APCache request carrying no renderer cookie")
    void shouldRejectApCacheRequest_whenRendererCookieMissing() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(
                "GET", "/carlos/EFormApCacheForPdfGenerationServlet");
        request.setRemoteAddr("127.0.0.1");
        request.setParameter("key", "patient_name");
        MockHttpServletResponse response = new MockHttpServletResponse();

        new EFormApCacheForPdfGenerationServlet().doGet(request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_UNAUTHORIZED);
    }

    @Test
    @DisplayName("should reject a malformed APCache key before it reaches the AP loader")
    void shouldRejectApCacheKey_whenItFailsThePatternCheck() throws Exception {
        try (RenderFixture fixture = fixture("patient_name")) {
            MockHttpServletRequest request = fixture.request("patient name'; drop--");
            MockHttpServletResponse response = new MockHttpServletResponse();

            new EFormApCacheForPdfGenerationServlet().doGet(request, response);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        }
    }

    @Test
    @DisplayName("should reject an APCache request asking for no keys at all")
    void shouldRejectApCacheRequest_whenNoKeysRequested() throws Exception {
        try (RenderFixture fixture = fixture("patient_name")) {
            MockHttpServletRequest request = new MockHttpServletRequest(
                    "GET", "/carlos/EFormApCacheForPdfGenerationServlet");
            request.setRemoteAddr("127.0.0.1");
            request.setCookies(new Cookie(
                    EFormRendererRequestAuthorization.COOKIE_NAME, fixture.session().cookieValue()));
            MockHttpServletResponse response = new MockHttpServletResponse();

            new EFormApCacheForPdfGenerationServlet().doGet(request, response);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        }
    }

    @Test
    @DisplayName("should reject an APCache key that is not configured on this server")
    void shouldRejectApCacheKey_whenTheApIsNotConfigured() throws Exception {
        // 422, not a blank 200: an unconfigured key means the field cannot be populated, and the
        // browser must see a failure rather than render an empty clinical value.
        String key = "renderer_missing_ap_" + System.nanoTime();
        try (RenderFixture fixture = fixture(key)) {
            MockHttpServletRequest request = fixture.request(key);
            MockHttpServletResponse response = new MockHttpServletResponse();

            new EFormApCacheForPdfGenerationServlet().doGet(request, response);

            assertThat(response.getStatus()).isEqualTo(422);
            assertThat(response.getErrorMessage())
                    .isEqualTo("APCache key is not configured");
        }
    }

    @Test
    @DisplayName("should name a rejected AP key in the operator log but not in the response")
    void shouldWarnWithKey_whenTheApIsNotConfigured() throws Exception {
        // The 422 body is a fixed text the render report can only count; the key that failed is
        // what an operator needs to find the apconfig.xml gap, so it goes to the log at WARN.
        String key = "renderer_missing_ap_" + System.nanoTime();
        try (LogCapture logs = LogCapture.forLogger(EFormApCacheForPdfGenerationServlet.class);
                RenderFixture fixture = fixture(key)) {
            MockHttpServletRequest request = fixture.request(key);
            MockHttpServletResponse response = new MockHttpServletResponse();

            new EFormApCacheForPdfGenerationServlet().doGet(request, response);

            assertThat(response.getStatus()).isEqualTo(422);
            assertThat(response.getErrorMessage()).doesNotContain(key);
            assertThat(logs.events())
                    .anyMatch(event -> event.getLevel() == Level.WARN
                            && event.getMessage().getFormattedMessage().contains("key=" + key)
                            && event.getMessage().getFormattedMessage().contains(
                                    "reason=APCache key is not configured"));
            // The fix is in apconfig.xml, not in any record: no patient-correlating id rides along.
            assertThat(logs.messages()).noneMatch(message -> message.contains("fdid="));
            // Never the throwable: its stack would be the only non-fixed text on the line.
            assertThat(logs.events()).allMatch(event -> event.getThrown() == null);
        }
    }

    @Test
    @DisplayName("should report unexpected lookup failures as server errors")
    void shouldReturnServerError_whenLookupFailsUnexpectedly() throws Exception {
        String key = addConstantAp();
        try (RenderFixture fixture = fixture(key)) {
            MockHttpServletRequest request = fixture.request(key);
            MockHttpServletResponse response = new MockHttpServletResponse();

            new EFormApCacheForPdfGenerationServlet().doGet(request, response);

            // No EFormDataDao is installed, deliberately making EForm construction fail. That is a
            // server defect, not an unusable AP result or another client-side 422 condition.
            assertThat(response.getStatus())
                    .isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }

    @Test
    @DisplayName("should stop cleanly when opening the response writer fails")
    void shouldNotThrow_whenGetWriterFails() throws Exception {
        String key = addConstantAp();
        EFormData data = new EFormData();
        data.setId(77);
        data.setDemographicId(123);
        data.setFormId(456);
        data.setFormName("Renderer test form");
        data.setSubject("Renderer test");
        data.setFormDate(new Date());
        data.setProviderNo("999998");
        data.setFormData("<html></html>");
        EFormDataDao dao = mock(EFormDataDao.class);
        // EForm(String) resolves the boxed persistence key through find(Object),
        // not the separate primitive convenience overload.
        when(dao.find((Object) Integer.valueOf(77))).thenReturn(data);
        registerMock(EFormDataDao.class, dao);

        try (MockedStatic<EFormUtil> eFormUtil = mockStatic(EFormUtil.class);
                RenderFixture fixture = fixture(key)) {
            eFormUtil.when(() -> EFormUtil.getValuesOrNull(
                    anyList(), any(ParameterizedSql.class), anyInt()))
                    .thenReturn(new ArrayList<>());
            MockHttpServletRequest request = fixture.request(key);
            HttpServletResponse response = mock(HttpServletResponse.class);
            when(response.getWriter()).thenThrow(new IOException("simulated client disconnect"));

            assertThatCode(() ->
                    new EFormApCacheForPdfGenerationServlet().doGet(request, response))
                    .doesNotThrowAnyException();
            verify(response).getWriter();
        }
    }

    private static String addConstantAp() {
        String key = "renderer_constant_ap_" + System.nanoTime();
        EFormLoader.addDatabaseAP(new DatabaseAP(key, "select 1", "constant"));
        return key;
    }

    private static RenderFixture fixture(String allowedKey) {
        EFormRenderTokenService service = EFormRenderTokenService.getInstance();
        EFormRenderTokenService.RenderToken token = service.issue(77, "999998");
        service.authorizeApKeys(token, java.util.Set.of(allowedKey));
        return new RenderFixture(service, token, service.exchange(token, null));
    }

    private record RenderFixture(
            EFormRenderTokenService service,
            EFormRenderTokenService.RenderToken token,
            EFormRenderTokenService.RenderSession session) implements AutoCloseable {

        MockHttpServletRequest request(String key) {
            MockHttpServletRequest request = new MockHttpServletRequest(
                    "GET", "/carlos/EFormApCacheForPdfGenerationServlet");
            request.setRemoteAddr("127.0.0.1");
            request.setParameter("key", key);
            request.setCookies(new Cookie(
                    EFormRendererRequestAuthorization.COOKIE_NAME, session.cookieValue()));
            return request;
        }

        @Override
        public void close() {
            service.invalidate(token);
        }
    }

    private static final class SendErrorFailingResponse extends MockHttpServletResponse {
        @Override
        public void sendError(int status) throws IOException {
            setStatus(status);
            throw new IOException("simulated response failure");
        }

        @Override
        public void sendError(int status, String errorMessage) throws IOException {
            setStatus(status);
            throw new IOException("simulated response failure");
        }
    }

}
