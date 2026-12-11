/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.security;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link AccountLivenessResolver} covering login/provider liveness rules,
 * 30-second Caffeine caching, explicit eviction, and non-cached exception propagation.
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("security")
@DisplayName("AccountLivenessResolver")
class AccountLivenessResolverUnitTest {

    private SecurityDao securityDao;
    private ProviderDao providerDao;
    private AccountLivenessResolver resolver;

    @BeforeEach
    void setUp() {
        securityDao = mock(SecurityDao.class);
        providerDao = mock(ProviderDao.class);
        resolver = new AccountLivenessResolver(securityDao, providerDao);
    }

    private static Security activeLogin(int id, String providerNo) {
        Security s = new Security();
        s.setId(id);
        s.setProviderNo(providerNo);
        s.setBExpireset(0);
        s.setForcePasswordReset(Boolean.FALSE);
        return s;
    }

    private static Provider provider(String providerNo, String status) {
        Provider p = new Provider();
        p.setProviderNo(providerNo);
        p.setStatus(status);
        return p;
    }

    @Test
    @DisplayName("should return true and cache result for an active login")
    void shouldReturnTrueAndCacheResult_forActiveLogin() {
        when(securityDao.find(Integer.valueOf(42))).thenReturn(activeLogin(42, "100"));
        when(providerDao.getProvider("100")).thenReturn(provider("100", "1"));

        assertThat(resolver.isLoginLive(42)).isTrue();
        assertThat(resolver.isLoginLive(42)).isTrue();

        verify(securityDao, times(1)).find(Integer.valueOf(42));
        verify(providerDao, times(1)).getProvider("100");
    }

    @Test
    @DisplayName("should treat null provider status as active to match login policy")
    void shouldTreatNullStatusAsActive_forProvider() {
        when(securityDao.find(Integer.valueOf(42))).thenReturn(activeLogin(42, "100"));
        when(providerDao.getProvider("100")).thenReturn(provider("100", null));

        assertThat(resolver.isLoginLive(42)).isTrue();
    }

    @Test
    @DisplayName("should return false when login id is null or non-positive")
    void shouldReturnFalse_whenLoginIdIsInvalid() {
        assertThat(resolver.isLoginLive(null)).isFalse();
        assertThat(resolver.isLoginLive(0)).isFalse();
        assertThat(resolver.isLoginLive(-1)).isFalse();
        verifyNoInteractions(securityDao, providerDao);
    }

    @Test
    @DisplayName("should return false when security record is missing")
    void shouldReturnFalse_whenSecurityRecordMissing() {
        when(securityDao.find(Integer.valueOf(42))).thenReturn(null);

        assertThat(resolver.isLoginLive(42)).isFalse();
        verifyNoInteractions(providerDao);
    }

    @Test
    @DisplayName("should return false when security record is expired with past date")
    void shouldReturnFalse_whenSecurityExpiredWithPastDate() {
        Security expired = activeLogin(42, "100");
        expired.setBExpireset(1);
        expired.setDateExpiredate(new Date(System.currentTimeMillis() - 60_000L));
        when(securityDao.find(Integer.valueOf(42))).thenReturn(expired);

        assertThat(resolver.isLoginLive(42)).isFalse();
        verifyNoInteractions(providerDao);
    }

    @Test
    @DisplayName("should return false when security record has expire flag set without date")
    void shouldReturnFalse_whenSecurityExpireSetWithoutDate() {
        Security expired = activeLogin(42, "100");
        expired.setBExpireset(1);
        expired.setDateExpiredate(null);
        when(securityDao.find(Integer.valueOf(42))).thenReturn(expired);

        assertThat(resolver.isLoginLive(42)).isFalse();
    }

    @Test
    @DisplayName("should return true when security record expires in the future")
    void shouldReturnTrue_whenSecurityExpiresInFuture() {
        Security live = activeLogin(42, "100");
        live.setBExpireset(1);
        live.setDateExpiredate(new Date(System.currentTimeMillis() + 86_400_000L));
        when(securityDao.find(Integer.valueOf(42))).thenReturn(live);
        when(providerDao.getProvider("100")).thenReturn(provider("100", "1"));

        assertThat(resolver.isLoginLive(42)).isTrue();
    }

    @Test
    @DisplayName("should return false when backing provider is inactive or missing")
    void shouldReturnFalse_whenProviderIsInactiveOrMissing() {
        when(securityDao.find(Integer.valueOf(42))).thenReturn(activeLogin(42, "100"));
        when(providerDao.getProvider("100")).thenReturn(provider("100", "0"));
        assertThat(resolver.isLoginLive(42)).isFalse();

        when(securityDao.find(Integer.valueOf(43))).thenReturn(activeLogin(43, "101"));
        when(providerDao.getProvider("101")).thenReturn(null);
        assertThat(resolver.isLoginLive(43)).isFalse();

        when(securityDao.find(Integer.valueOf(44))).thenReturn(activeLogin(44, "  "));
        assertThat(resolver.isLoginLive(44)).isFalse();
    }

    @Test
    @DisplayName("should return true for provider with active status and at least one live login")
    void shouldReturnTrue_whenProviderHasLiveLogin() {
        Security expired = activeLogin(1, "100");
        expired.setBExpireset(1);
        expired.setDateExpiredate(new Date(0));
        Security live = activeLogin(2, "100");
        when(providerDao.getProvider("100")).thenReturn(provider("100", "1"));
        when(securityDao.findByProviderNo("100")).thenReturn(List.of(expired, live));

        assertThat(resolver.isProviderLive("100")).isTrue();
        assertThat(resolver.isProviderLive("100")).isTrue();
        verify(providerDao, times(1)).getProvider("100");
    }

    @Test
    @DisplayName("should return false for provider with no live logins, inactive status, or blank id")
    void shouldReturnFalse_whenProviderIsNotLive() {
        assertThat(resolver.isProviderLive(null)).isFalse();
        assertThat(resolver.isProviderLive("   ")).isFalse();

        when(providerDao.getProvider("100")).thenReturn(provider("100", "0"));
        assertThat(resolver.isProviderLive("100")).isFalse();

        when(providerDao.getProvider("101")).thenReturn(provider("101", "1"));
        when(securityDao.findByProviderNo("101")).thenReturn(Collections.emptyList());
        assertThat(resolver.isProviderLive("101")).isFalse();

        Security onlyExpired = activeLogin(3, "102");
        onlyExpired.setBExpireset(1);
        onlyExpired.setDateExpiredate(new Date(0));
        when(providerDao.getProvider("102")).thenReturn(provider("102", "1"));
        when(securityDao.findByProviderNo("102")).thenReturn(List.of(onlyExpired));
        assertThat(resolver.isProviderLive("102")).isFalse();
    }

    @Test
    @DisplayName("should re-read database state after cache eviction")
    void shouldReReadDatabaseState_afterEviction() {
        Provider p = provider("100", "1");
        when(securityDao.find(Integer.valueOf(42))).thenReturn(activeLogin(42, "100"));
        when(securityDao.findByProviderNo("100")).thenReturn(List.of(activeLogin(42, "100")));
        when(providerDao.getProvider("100")).thenReturn(p);

        assertThat(resolver.isLoginLive(42)).isTrue();
        assertThat(resolver.isProviderLive("100")).isTrue();

        p.setStatus("0");
        resolver.evict(42, "100");

        assertThat(resolver.isLoginLive(42)).isFalse();
        assertThat(resolver.isProviderLive("100")).isFalse();
        verify(securityDao, times(2)).find(Integer.valueOf(42));
    }

    @Test
    @DisplayName("should propagate DAO exceptions without caching failure")
    void shouldPropagateExceptionWithoutCaching_whenDaoThrows() {
        when(securityDao.find(Integer.valueOf(42)))
                .thenThrow(new IllegalStateException("FAKE-transient-db-blip"))
                .thenReturn(activeLogin(42, "100"));
        when(providerDao.getProvider("100")).thenReturn(provider("100", "1"));

        assertThatThrownBy(() -> resolver.isLoginLive(42))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("FAKE-transient-db-blip");
        assertThat(resolver.isLoginLive(42)).isTrue();
    }

    @Test
    @DisplayName("should return false for forced-password-reset logins when mandatory_password_reset is enabled")
    void shouldRespectMandatoryPasswordReset_whenEvaluatingLiveness() {
        Security forced = activeLogin(55, "155");
        forced.setForcePasswordReset(Boolean.TRUE);
        when(securityDao.find(Integer.valueOf(55))).thenReturn(forced);
        when(securityDao.findByProviderNo("155")).thenReturn(List.of(forced));
        when(providerDao.getProvider("155")).thenReturn(provider("155", "1"));

        io.github.carlos_emr.CarlosProperties props = io.github.carlos_emr.CarlosProperties.getInstance();
        String prev = props.getProperty("mandatory_password_reset", null);
        try {
            props.setProperty("mandatory_password_reset", "true");
            assertThat(resolver.isLoginLive(55)).isFalse();
            assertThat(resolver.isProviderLive("155")).isFalse();

            props.setProperty("mandatory_password_reset", "false");
            resolver.evict(55, "155");
            assertThat(resolver.isLoginLive(55)).isTrue();
            assertThat(resolver.isProviderLive("155")).isTrue();
        } finally {
            if (prev == null) {
                props.remove("mandatory_password_reset");
            } else {
                props.setProperty("mandatory_password_reset", prev);
            }
        }
    }
}
