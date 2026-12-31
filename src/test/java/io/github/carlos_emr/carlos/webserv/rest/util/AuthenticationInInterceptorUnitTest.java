/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.webserv.rest.util;

import io.github.carlos_emr.carlos.webserv.rest.RestConfiguration;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.oauth.util.OAuthInterceptor.FailureAuditBudget;

/**
 * {@link AuthenticationInInterceptor} guards the session REST surface ({@code /ws/rs}). An anonymous call must
 * be refused without allocating an HTTP session, and the synchronous audit rows such refusals write must be
 * bounded by {@link FailureAuditBudget}, so a flood of anonymous calls can neither fill the heap with
 * sessions nor turn each request into a database write.
 */
@DisplayName("AuthenticationInInterceptor (/ws/rs session authentication)")
@Tag("unit")
@Tag("security")
class AuthenticationInInterceptorUnitTest extends CarlosUnitTestBase {

    private static final String REMOTE_IP = "198.51.100.23";
    private static final String NOT_AUTHORIZED = "REST WS: NOT AUTHORIZED";
    private static final String SUPPRESSED = "REST WS: NOT AUTHORIZED SUPPRESSED";

    private final AuthenticationInInterceptor interceptor = new AuthenticationInInterceptor();

    private static MockHttpServletRequest anonymousRequest(String remoteAddress) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/ws/rs/providerService/current");
        request.setServletPath("/ws");
        request.setPathInfo("/rs/providerService/current");
        request.setRemoteAddr(remoteAddress);
        return request;
    }

    private static ResponseEntity<?> dispatch(AuthenticationInInterceptor interceptor, MockHttpServletRequest request) {
        try {
            assertThat(interceptor.filter(request, null)).isSameAs(request);
            return null;
        } catch (RestHttpException refused) {
            return refused.getResponse();
        }
    }

    private List<OscarLog> auditRows(int expected) {
        ArgumentCaptor<OscarLog> captor = ArgumentCaptor.forClass(OscarLog.class);
        logActionMock.verify(() -> LogAction.addLogSynchronous(captor.capture()), times(expected));
        return captor.getAllValues();
    }

    @Test
    void shouldAuditUnauthorizedRequestEvenWhenTomcatCannotDecodeItsQuery() {
        var request = new MockHttpServletRequest("GET", "/ws/rs/probe") {
            @Override
            public java.util.Map<String, String[]> getParameterMap() {
                throw new org.apache.tomcat.util.http.InvalidParameterException("FAKE%ZZ");
            }
        };
        assertThat(dispatch(interceptor, request).getStatusCode().value()).isEqualTo(401);
        assertThat(auditRows(1).getFirst().getAction()).isEqualTo(NOT_AUTHORIZED);
    }

    @Test
    @DisplayName("should authenticate the session before Spring WebMVC handler selection")
    void shouldRegisterBeforeDispatch() throws Exception {
        assertThat(RestConfiguration.classes("jaxrServer", "filters"))
                .containsExactly(AuthenticationInInterceptor.class.getName());
    }

    @Test
    @DisplayName("should refuse an anonymous call with 401 and leave no HTTP session behind")
    void shouldRefuseWithoutCreatingSession_whenCallerIsAnonymous() {
        MockHttpServletRequest request = anonymousRequest(REMOTE_IP);
        request.setParameter("secret", "FAKE-do-not-audit");
        ResponseEntity<?> refusal = dispatch(interceptor, request);

        assertThat(refusal).isNotNull();
        assertThat(refusal.getStatusCode().value()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        assertThat(request.getSession(false)).isNull();
        OscarLog row = auditRows(1).get(0);
        assertThat(row.getAction()).isEqualTo(NOT_AUTHORIZED);
        assertThat(row.getIp()).isEqualTo(REMOTE_IP);
        assertThat(row.getContent()).endsWith("/carlos/ws/rs/providerService/current");
        assertThat(row.getData()).isNull();
    }

    @Test
    @DisplayName("should name the patient an anonymous call asked for in the data, not in the patient column")
    void shouldRecordRequestedIdentifiers_whenCallerIsAnonymous() {
        MockHttpServletRequest request = anonymousRequest(REMOTE_IP);
        request.addParameter("demographicNo", "880401");
        request.addParameter("query", "FAKE-Patient");

        ResponseEntity<?> refusal = dispatch(interceptor, request);

        assertThat(refusal.getStatusCode().value()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        OscarLog row = auditRows(1).get(0);
        assertThat(row.getData()).isEqualTo("demographicNo=880401");
        // The recent-patient lists read that column; asking without a session opened nothing.
        assertThat(row.getDemographicId()).isNull();
    }

    @Test
    @DisplayName("should skip form/multipart parameter parsing on unauthenticated POST refusals")
    void shouldSkipParameterParsing_whenUnauthenticatedPostIsFormOrMultipart() {
        MockHttpServletRequest formReq = anonymousRequest(REMOTE_IP);
        formReq.setMethod("POST");
        formReq.setContentType("application/x-www-form-urlencoded; charset=UTF-8");
        formReq.addParameter("demographicNo", "880401");

        MockHttpServletRequest multipartReq = anonymousRequest(REMOTE_IP);
        multipartReq.setMethod("POST");
        multipartReq.setContentType("multipart/form-data; boundary=abc");
        multipartReq.addParameter("demographicNo", "880401");

        MockHttpServletRequest jsonReq = anonymousRequest(REMOTE_IP);
        jsonReq.setMethod("POST");
        jsonReq.setContentType("application/json");
        jsonReq.addParameter("demographicNo", "880401");

        dispatch(interceptor, formReq);
        dispatch(interceptor, multipartReq);
        dispatch(interceptor, jsonReq);

        List<OscarLog> rows = auditRows(3);
        assertThat(rows.get(0).getData()).isNull();
        assertThat(rows.get(1).getData()).isNull();
        assertThat(rows.get(2).getData()).isEqualTo("demographicNo=880401");
    }

    @Test
    @DisplayName("should admit a call whose session holds a signed-in provider, writing no audit row")
    void shouldAdmitCall_whenSessionHoldsProvider() {
        MockHttpServletRequest request = anonymousRequest(REMOTE_IP);
        MockHttpSession session = new MockHttpSession();
        request.setSession(session);
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        LoggedInInfo signedIn = new LoggedInInfo();
        signedIn.setLoggedInProvider(provider);
        LoggedInInfo.setLoggedInInfoIntoSession(session, signedIn);
        ResponseEntity<?> refusal = dispatch(interceptor, request);

        assertThat(refusal).isNull();
        logActionMock.verify(() -> LogAction.addLogSynchronous(any(OscarLog.class)), never());
    }

    @Test
    @DisplayName("should admit a call whose session holds only a security record")
    void shouldAdmitCall_whenSessionHoldsSecurityOnly() {
        MockHttpServletRequest request = anonymousRequest(REMOTE_IP);
        MockHttpSession session = new MockHttpSession();
        request.setSession(session);
        LoggedInInfo signedIn = new LoggedInInfo();
        signedIn.setLoggedInSecurity(new Security());
        LoggedInInfo.setLoggedInInfoIntoSession(session, signedIn);
        ResponseEntity<?> refusal = dispatch(interceptor, request);

        assertThat(refusal).isNull();
    }

    @Test
    @DisplayName("should refuse a session that holds no signed-in user, keeping that session")
    void shouldRefuse_whenSessionHoldsNoSignedInUser() {
        MockHttpServletRequest request = anonymousRequest(REMOTE_IP);
        MockHttpSession session = new MockHttpSession();
        request.setSession(session);
        LoggedInInfo.setLoggedInInfoIntoSession(session, new LoggedInInfo());
        ResponseEntity<?> refusal = dispatch(interceptor, request);

        assertThat(refusal.getStatusCode().value()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        assertThat(request.getSession(false)).isSameAs(session);
    }

    @Test
    @DisplayName("should bound failure rows per address and record one suppression notice")
    void shouldSuppressFailureRows_afterPerAddressLimit() {
        int limit = FailureAuditBudget.PER_ADDRESS_LIMIT;

        for (int i = 0; i < limit + 5; i++) {
            ResponseEntity<?> refusal = dispatch(interceptor, anonymousRequest(REMOTE_IP));
            assertThat(refusal.getStatusCode().value()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        }

        List<OscarLog> rows = auditRows(limit + 1);
        assertThat(rows.subList(0, limit)).allSatisfy(row -> assertThat(row.getAction()).isEqualTo(NOT_AUTHORIZED));
        OscarLog notice = rows.get(limit);
        assertThat(notice.getAction()).isEqualTo(SUPPRESSED);
        assertThat(notice.getIp()).isEqualTo(REMOTE_IP);
        assertThat(notice.getContent()).isEqualTo("per-address limit reached");
    }

    @Test
    @DisplayName("should record one server-wide notice when many addresses exhaust the budget")
    void shouldWriteServerWideNotice_whenManyAddressesFail() {
        int limit = FailureAuditBudget.SERVER_WIDE_LIMIT;

        for (int i = 0; i < limit + 2; i++) {
            dispatch(interceptor, anonymousRequest("client-" + i));
        }

        List<OscarLog> rows = auditRows(limit + 1);
        assertThat(rows.subList(0, limit)).allSatisfy(row -> assertThat(row.getAction()).isEqualTo(NOT_AUTHORIZED));
        assertThat(rows.get(limit).getAction()).isEqualTo(SUPPRESSED);
        assertThat(rows.get(limit).getContent()).isEqualTo("server-wide limit reached");
    }

    @Test
    @DisplayName("should audit failures again once the suppression window has passed")
    void shouldAuditAgain_whenWindowElapses() {
        AtomicLong now = new AtomicLong(1_000_000L);
        var clockedInterceptor = new AuthenticationInInterceptor(new FailureAuditBudget(now::get));
        int limit = FailureAuditBudget.PER_ADDRESS_LIMIT;
        for (int i = 0; i < limit + 3; i++) {
            dispatch(clockedInterceptor, anonymousRequest(REMOTE_IP));
        }

        now.addAndGet(FailureAuditBudget.WINDOW_MILLIS);
        dispatch(clockedInterceptor, anonymousRequest(REMOTE_IP));

        List<OscarLog> rows = auditRows(limit + 2);
        assertThat(rows.get(limit + 1).getAction()).isEqualTo(NOT_AUTHORIZED);
    }

    @Test
    @DisplayName("should still refuse with 401 when the audit write itself fails")
    void shouldStillRefuse_whenAuditWriteFails() {
        logActionMock.when(() -> LogAction.addLogSynchronous(any(OscarLog.class)))
                .thenThrow(new IllegalStateException("log table unavailable"));
        ResponseEntity<?> refusal = dispatch(interceptor, anonymousRequest(REMOTE_IP));

        assertThat(refusal.getStatusCode().value()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
    }

    @Test
    @DisplayName("should refuse, not fail, a message that carries no servlet request")
    void shouldRefuse_whenServletRequestIsMissing() {
        ResponseEntity<?> refusal = dispatch(interceptor, null);

        assertThat(refusal.getStatusCode().value()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        OscarLog row = auditRows(1).get(0);
        assertThat(row.getAction()).isEqualTo(NOT_AUTHORIZED);
        assertThat(row.getIp()).isNull();
        assertThat(row.getContent()).isNull();
    }
}
