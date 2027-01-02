/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.access;

import java.util.List;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;

/**
 * The user of a CARLOS session, in the form Spring Security asks for. Its principal is the
 * {@link LoggedInInfo}; the rights stay where they are and are looked up when a rule asks for one.
 *
 * @since 2026-12-29
 */
public final class SignedInUser extends AbstractAuthenticationToken {

    private static final long serialVersionUID = 1L;

    private static final Authentication NOBODY =
            new AnonymousAuthenticationToken("carlos", "nobody", AuthorityUtils.createAuthorityList("NOBODY"));

    private final LoggedInInfo user;

    private SignedInUser(LoggedInInfo user) {
        super(List.of());
        this.user = user;
        setAuthenticated(true);
    }

    /**
     * Reads the user of a protected page without creating a session. The session can end between
     * the access check and the handler, for example when another window signs out.
     *
     * @throws SecurityException if the request no longer has a signed-in user
     */
    public static LoggedInInfo require(HttpServletRequest request) {
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (user == null) {
            throw new SecurityException("this address needs a signed-in user");
        }
        return user;
    }

    static Authentication of(HttpServletRequest request) {
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
        return user == null ? NOBODY : new SignedInUser(user);
    }

    @Override
    public Object getPrincipal() {
        return user;
    }

    @Override
    public Object getCredentials() {
        return null;
    }

    @Override
    public String getName() {
        return user.getLoggedInProviderNo();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof SignedInUser same && user == same.user;
    }

    @Override
    public int hashCode() {
        return System.identityHashCode(user);
    }
}
