/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.commn.model.Provider;

/**
 * {@link LoggedInInfo#getLoggedInInfoFromSession(jakarta.servlet.http.HttpServletRequest)} reads the
 * signed-in user from an existing session and never creates one: an anonymous caller of any code
 * path that merely asks who is signed in must not be able to allocate a session that lives for the full
 * session timeout.
 */
@DisplayName("LoggedInInfo session lookup from a request")
@Tag("unit")
@Tag("security")
class LoggedInInfoSessionLookupUnitTest {

    /**
     * Every caller passes the request it is serving, so a missing one is a programming error. It fails
     * at once, naming the argument, rather than reading as "nobody is signed in".
     */
    @Test
    @DisplayName("should reject a missing request instead of treating it as anonymous")
    void shouldRejectMissingRequest_withNamedNullPointerException() {
        assertThatNullPointerException()
                .isThrownBy(() -> LoggedInInfo.getLoggedInInfoFromSession((HttpServletRequest) null))
                .withMessage("request");
    }

    @Test
    @DisplayName("should name the missing request when looking up a web service principal")
    void shouldRejectMissingRequest_whenLookingUpRequestAttribute() {
        assertThatNullPointerException()
                .isThrownBy(() -> LoggedInInfo.getLoggedInInfoFromRequest(null))
                .withMessage("request");
    }

    @Test
    @DisplayName("should use the existing request attribute key without creating a session")
    void shouldReadRequestPrincipal_withoutCreatingSession() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        LoggedInInfo principal = new LoggedInInfo();
        assertThat(LoggedInInfo.getLoggedInInfoFromRequest(request)).isNull();

        LoggedInInfo.setLoggedInInfoIntoRequest(request, principal);

        assertThat(request.getAttribute(principal.getLoggedInInfoKey())).isSameAs(principal);
        assertThat(LoggedInInfo.getLoggedInInfoFromRequest(request)).isSameAs(principal);
        assertThat(request.getSession(false)).isNull();
    }

    @Test
    @DisplayName("should answer null and leave no session behind for a request without one")
    void shouldNotCreateSession_whenRequestHasNoSession() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/ws/rs/providerService/current");

        LoggedInInfo info = LoggedInInfo.getLoggedInInfoFromSession(request);

        assertThat(info).isNull();
        assertThat(request.getSession(false)).isNull();
    }

    @Test
    @DisplayName("should return the signed-in user held by an existing session")
    void shouldReturnLoggedInInfo_whenSessionHoldsIt() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession session = new MockHttpSession();
        request.setSession(session);
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        LoggedInInfo signedIn = new LoggedInInfo();
        signedIn.setLoggedInProvider(provider);
        LoggedInInfo.setLoggedInInfoIntoSession(session, signedIn);

        assertThat(LoggedInInfo.getLoggedInInfoFromSession(request)).isSameAs(signedIn);
        assertThat(request.getSession(false)).isSameAs(session);
    }

    @Test
    @DisplayName("should answer null for an existing session that holds no signed-in user")
    void shouldReturnNull_whenSessionHoldsNoLoggedInInfo() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession session = new MockHttpSession();
        request.setSession(session);

        assertThat(LoggedInInfo.getLoggedInInfoFromSession(request)).isNull();
        assertThat(request.getSession(false)).isSameAs(session);
    }

    @Test
    @DisplayName("should answer null, not throw, once the request's session has been invalidated")
    void shouldReturnNull_whenSessionWasInvalidated() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession session = new MockHttpSession();
        request.setSession(session);
        session.invalidate();

        assertThat(LoggedInInfo.getLoggedInInfoFromSession(request)).isNull();
    }
}
