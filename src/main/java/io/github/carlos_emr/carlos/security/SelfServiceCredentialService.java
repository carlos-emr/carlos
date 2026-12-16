/*
 * Copyright (c) 2026 CARLOS EMR Contributors.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.security;

import java.time.Duration;
import java.util.Objects;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PasswordPolicy;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Verify every requested change before rotating credentials and revoking grants together. */
@Service
public class SelfServiceCredentialService {
    private static final int LIMIT = 5;
    private final Cache<Integer, Integer> failures = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofMinutes(5)).build();
    private final SecurityDao accounts;
    private final SecurityManager passwords;
    private final AccountAccessRevocationService revocation;

    public SelfServiceCredentialService(SecurityDao accounts, SecurityManager passwords,
                                        AccountAccessRevocationService revocation) {
        this.accounts = accounts;
        this.passwords = passwords;
        this.revocation = revocation;
    }

    /** Called from the POST-only provider password gate. A refusal never saves a partial change. */
    @Transactional
    public boolean change(LoggedInInfo actor, HttpServletRequest request) {
        return change(actor, request, false);
    }

    /** Use the same account limit for the preferences form and ignore unrelated PIN fields. */
    @Transactional
    public boolean changePreferencePassword(LoggedInInfo actor, HttpServletRequest request) {
        return change(actor, request, true);
    }

    private boolean change(LoggedInInfo actor, HttpServletRequest request, boolean preferences) {
        Security signedIn = actor == null ? null : actor.getLoggedInSecurity();
        if (signedIn == null || signedIn.getId() == null || actor.getLoggedInProviderNo() == null) {
            return false;
        }
        Integer id = signedIn.getId();
        Security current = accounts.findForUpdate(id);
        if (current == null || !Objects.equals(current.getProviderNo(), actor.getLoggedInProviderNo())) {
            return false;
        }
        // Only authenticated, locked account IDs can enter this five-minute cache.
        // No size eviction can shorten an active account's backoff.
        int count = failures.asMap().getOrDefault(id, 0);
        if (count >= LIMIT) {
            return false;
        }

        String oldPin = request.getParameter("pin");
        String pin = request.getParameter("newpin");
        String confirmPin = request.getParameter("confirmpin");
        String oldPassword = request.getParameter(preferences ? "current_password" : "oldpassword");
        String password = request.getParameter(preferences ? "new_password" : "mypassword");
        String confirmPassword = preferences ? password : request.getParameter("confirmpassword");
        boolean pinChange = !preferences && supplied(oldPin, pin, confirmPin);
        boolean passwordChange = supplied(oldPassword, password, confirmPassword);
        if (!pinChange && !passwordChange) {
            return false;
        }
        if ((pinChange && !PinCredentials.matches(passwords, oldPin, current.getPin()))
                || (passwordChange && (oldPassword == null || oldPassword.isEmpty()
                        || !passwords.matchesPassword(oldPassword, current.getPassword())))) {
            failures.asMap().merge(id, 1, Integer::sum);
            return false;
        }
        CarlosProperties policy = CarlosProperties.getInstance();
        if (pinChange && (!PinCredentials.validForLogin(pin) || !pin.equals(confirmPin) || pin.equals(oldPin)
                || !PasswordPolicy.validatePinLength(pin, policy).isValid())) {
            return false;
        }
        if (passwordChange && (password == null || !password.equals(confirmPassword)
                || !PasswordPolicy.validate(password, policy).isValid()
                || passwords.matchesPassword(password, current.getPassword())
                || passwords.checkPasswordAgainstPrevious(password, current.getProviderNo()))) {
            return false;
        }
        boolean saved = revocation.updateOwnCredentials(actor, current,
                passwordChange ? passwords.encodePassword(password) : null,
                pinChange ? PinCredentials.encodeNew(passwords, pin) : null, request);
        if (saved) {
            failures.invalidate(id);
        }
        return saved;
    }

    private static boolean supplied(String... values) {
        for (String value : values) {
            if (value != null && !value.isEmpty()) {
                return true;
            }
        }
        return false;
    }
}
