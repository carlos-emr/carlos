/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.smart.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import jakarta.servlet.http.HttpSessionEvent;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.util.HttpSessionMutexListener;
import org.springframework.web.util.WebUtils;

class SmartSessionBindingUnitTest {
    @Test
    void shouldGuardBindingLookupAndCreation_withTheSharedSessionMutex() {
        var session = new MockHttpSession() {
            @Override
            public Object getAttribute(String name) {
                if (SmartSessionBinding.class.getName().equals(name)) {
                    assertThat(Thread.holdsLock(WebUtils.getSessionMutex(this))).isTrue();
                }
                return super.getAttribute(name);
            }

            @Override
            public void setAttribute(String name, Object value) {
                if (value instanceof SmartSessionBinding) {
                    assertThat(Thread.holdsLock(WebUtils.getSessionMutex(this))).isTrue();
                }
                super.setAttribute(name, value);
            }
        };
        new HttpSessionMutexListener().sessionCreated(new HttpSessionEvent(session));
        assertThat(WebUtils.getSessionMutex(session)).isNotSameAs(session);
        var first = SmartSessionBinding.forSession(session);
        assertThat(SmartSessionBinding.forSession(session)).isSameAs(first);
    }

    @Test
    void shouldDenyRegistration_whenSessionIsMissingOrExpiresDuringIssuance() {
        var session = new MockHttpSession();
        var binding = SmartSessionBinding.forSession(session);
        assertThat(SmartSessionBinding.forSession(session)).isSameAs(binding);
        assertThat(binding.isLive()).isTrue();
        session.invalidate();

        assertThat(binding.isLive()).isFalse();
        assertThatThrownBy(() -> binding.trackLaunch("digest")).isInstanceOf(SmartProtocolException.class);
        assertThatThrownBy(() -> binding.trackGrant("grant")).isInstanceOf(SmartProtocolException.class);
        assertThatThrownBy(() -> SmartSessionBinding.forSession(null)).isInstanceOf(SmartProtocolException.class);
        assertThatThrownBy(() -> SmartSessionBinding.forSession(session))
                .isInstanceOfSatisfying(SmartProtocolException.class, failure -> {
                    assertThat(failure.getHttpStatus()).isEqualTo(401);
                    assertThat(failure.getErrorCode()).isEqualTo("access_denied");
                });
    }

    @Test
    void shouldRetainCleanupIdentifiers_whenContainerRestoresSession() throws Exception {
        var original = SmartSessionBinding.forSession(new MockHttpSession());
        original.trackLaunch("digest");
        original.trackGrant("grant");
        var bytes = new ByteArrayOutputStream();
        try (var out = new ObjectOutputStream(bytes)) {
            out.writeObject(original);
        }

        var restored = new MockHttpSession();
        try (var in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            restored.setAttribute(SmartSessionBinding.class.getName(), in.readObject());
        }
        var binding = SmartSessionBinding.forSession(restored);
        var revoker = mock(SmartGrantRevocationCollaborator.class);
        SmartSessionBinding.registerRevoker(restored.getServletContext(), () -> revoker);
        restored.invalidate();
        verify(revoker).revokeSessionOnLogout(List.of("grant"), List.of("digest"));
        verifyNoMoreInteractions(revoker);
        assertThat(binding.isLive()).isFalse();
    }

    @Test
    void shouldWithdrawOnlyOutstandingLaunches_whenSessionExpiresBeforeConsent() {
        var session = new MockHttpSession();
        var binding = SmartSessionBinding.forSession(session);
        binding.trackLaunch("digest");
        var revoker = mock(SmartGrantRevocationCollaborator.class);
        SmartSessionBinding.registerRevoker(session.getServletContext(), () -> revoker);
        session.invalidate();
        verify(revoker).revokeSessionOnLogout(List.of(), List.of("digest"));
        verifyNoMoreInteractions(revoker);
        assertThat(binding.isLive()).isFalse();
    }

    @Test
    void shouldInvalidateLocalGrant_evenWhenPersistentCleanupFails() {
        var session = new MockHttpSession();
        var binding = SmartSessionBinding.forSession(session);
        binding.trackGrant("grant");
        var revoker = mock(SmartGrantRevocationCollaborator.class);
        when(revoker.revokeSessionOnLogout(List.of("grant"), List.of())).thenThrow(new IllegalStateException());
        SmartSessionBinding.registerRevoker(session.getServletContext(), () -> revoker);
        session.invalidate();
        verify(revoker).revokeSessionOnLogout(List.of("grant"), List.of());
        assertThat(binding.isLive()).isFalse();
    }

    @Test
    void shouldSkipCleanupCleanly_whenNoRevokerIsRegistered() {
        var session = new MockHttpSession();
        var binding = SmartSessionBinding.forSession(session);
        binding.trackGrant("grant");
        session.invalidate();
        assertThat(binding.isLive()).isFalse();
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldRegisterLazySupplierWithoutResolvingRevoker_whenServletContextIsSet() {
        ObjectProvider<SmartGrantRevocationCollaborator> provider = mock(ObjectProvider.class);
        var revoker = mock(SmartGrantRevocationCollaborator.class);
        when(provider.getIfAvailable()).thenReturn(revoker);
        var servletContext = new MockServletContext();

        new SmartSessionRevocationRegistrar(provider).setServletContext(servletContext);

        verify(provider, never()).getIfAvailable();
        var session = new MockHttpSession(servletContext);
        var binding = SmartSessionBinding.forSession(session);
        binding.trackGrant("grant");
        session.invalidate();

        verify(provider).getIfAvailable();
        verify(revoker).revokeSessionOnLogout(List.of("grant"), List.of());
        verifyNoMoreInteractions(revoker);
        assertThat(binding.isLive()).isFalse();
    }
}
