/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * Resolves whether a login ({@code security_no}) or provider ({@code provider_no}) is currently
 * live and eligible to hold active sessions or API tokens.
 *
 * <p>Answers are cached for 30 seconds in a bounded Caffeine cache so per-request checks in
 * {@link io.github.carlos_emr.carlos.sec.LoginFilter},
 * {@link io.github.carlos_emr.carlos.webserv.oauth.util.OAuthInterceptor}, and
 * {@link io.github.carlos_emr.carlos.webserv.WsUtils} avoid hitting the database on every request
 * while still honoring out-of-band SQL or CLI changes within 30 seconds. In-application credential
 * and lifecycle changes call {@link #evict(Integer, String)} via
 * {@link AccountAccessRevocationService} so revocation takes effect immediately.</p>
 *
 * <p>Lookup exceptions are never cached and propagate to the caller so transient database failures
 * are surfaced explicitly (for example, HTTP 503 without destroying the session in
 * {@code LoginFilter}).</p>
 *
 * @since 2026-12-06
 */
@Component
public class AccountLivenessResolver {

    private static final String INACTIVE_PROVIDER_STATUS = "0";
    private static final long CACHE_TTL_SECONDS = 30L;
    private static final long CACHE_MAX_SIZE = 10_000L;

    private final SecurityDao securityDao;
    private final ProviderDao providerDao;

    private final Cache<Integer, Boolean> loginLivenessCache = Caffeine.newBuilder()
            .expireAfterWrite(CACHE_TTL_SECONDS, TimeUnit.SECONDS)
            .maximumSize(CACHE_MAX_SIZE)
            .build();

    private final Cache<String, Boolean> providerLivenessCache = Caffeine.newBuilder()
            .expireAfterWrite(CACHE_TTL_SECONDS, TimeUnit.SECONDS)
            .maximumSize(CACHE_MAX_SIZE)
            .build();

    /**
     * Constructs the resolver with its required DAOs.
     *
     * @param securityDao SecurityDao used to load login rows
     * @param providerDao ProviderDao used to load provider records
     */
    @Autowired
    public AccountLivenessResolver(SecurityDao securityDao, ProviderDao providerDao) {
        this.securityDao = Objects.requireNonNull(securityDao, "securityDao must not be null");
        this.providerDao = Objects.requireNonNull(providerDao, "providerDao must not be null");
    }

    /**
     * Reports whether the login row identified by {@code securityNo} exists, is not expired
     * ({@code b_ExpireSet == 1} with a missing or past date), has no mandatory forced password reset
     * pending (see {@link #isSecurityLive}), and references an existing provider whose status is not
     * {@code "0"}. Results are cached for 30 seconds.
     *
     * @param securityNo Integer the {@code security_no} primary key
     * @return boolean {@code true} if the login is live; {@code false} if missing, expired, or inactive
     */
    public boolean isLoginLive(Integer securityNo) {
        if (securityNo == null || securityNo <= 0) {
            return false;
        }
        return Boolean.TRUE.equals(loginLivenessCache.get(securityNo, this::computeLoginLive));
    }

    /**
     * Reports whether the provider identified by {@code providerNo} exists with status other than
     * {@code "0"} and has at least one live login row (unexpired, with no mandatory forced password
     * reset pending). Results are cached for 30 seconds.
     *
     * @param providerNo String the provider number
     * @return boolean {@code true} if the provider is active and has at least one live login
     */
    public boolean isProviderLive(String providerNo) {
        if (providerNo == null || providerNo.isBlank()) {
            return false;
        }
        return Boolean.TRUE.equals(providerLivenessCache.get(providerNo, this::computeProviderLive));
    }

    /**
     * Evicts cached liveness answers for the supplied login and/or provider so subsequent checks
     * re-read committed database state immediately.
     *
     * @param securityNo Integer the login identifier to evict, or {@code null}
     * @param providerNo String the provider number to evict, or {@code null}/blank
     */
    public void evict(Integer securityNo, String providerNo) {
        if (securityNo != null) {
            loginLivenessCache.invalidate(securityNo);
        }
        if (providerNo != null && !providerNo.isBlank()) {
            providerLivenessCache.invalidate(providerNo);
        }
    }

    /**
     * Reports whether a security row is non-null and not expired under the web-login expiry rule.
     *
     * @param security Security candidate login row
     * @return boolean {@code true} when present and not expired
     */
    public static boolean isSecurityUnexpired(Security security) {
        if (security == null) {
            return false;
        }
        if (Integer.valueOf(1).equals(security.getBExpireset())) {
            Date expiry = security.getDateExpiredate();
            return expiry != null && !expiry.before(new Date());
        }
        return true;
    }

    /**
     * Reports whether a security row is non-null, not expired, and not blocked by a pending
     * mandatory forced password reset.
     *
     * @param security Security candidate login row
     * @return boolean {@code true} when eligible to hold active sessions or API tokens
     */
    public static boolean isSecurityLive(Security security) {
        if (!isSecurityUnexpired(security)) {
            return false;
        }
        return !(io.github.carlos_emr.carlos.login.ForcedPasswordReset.isMandatoryPasswordResetEnabled()
                && Boolean.TRUE.equals(security.isForcePasswordReset()));
    }

    private boolean computeLoginLive(Integer securityNo) {
        Security security = securityDao.find(securityNo);
        if (!isSecurityLive(security)) {
            return false;
        }
        String providerNo = security.getProviderNo();
        if (providerNo == null || providerNo.isBlank()) {
            return false;
        }
        Provider provider = providerDao.getProvider(providerNo);
        return isProviderActive(provider);
    }

    private boolean computeProviderLive(String providerNo) {
        Provider provider = providerDao.getProvider(providerNo);
        if (!isProviderActive(provider)) {
            return false;
        }
        List<Security> logins = securityDao.findByProviderNo(providerNo);
        if (logins == null || logins.isEmpty()) {
            return false;
        }
        return logins.stream().anyMatch(AccountLivenessResolver::isSecurityLive);
    }

    private static boolean isProviderActive(Provider provider) {
        return provider != null && !INACTIVE_PROVIDER_STATUS.equals(provider.getStatus());
    }
}
