/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.test.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * The rights of the account a {@link JspRenderServer} renders for, object by object, where
 * {@link JspRenderServer.Builder#grantRole(String, String)} gives one right on every object. A test may change them
 * between two renders of one server.
 */
public final class JspAccountRights {

    private static final String ROLE = "doctor";
    /** The provider number the account signs in with. */
    public static final String PROVIDER_NO = "999998";

    private volatile UnaryOperator<String> rightOn = object -> null;

    /**
     * Sets the rights the account holds from now on.
     *
     * @param rights the right ({@code r}, {@code w} or {@code x}) held on an object, or {@code null} for none
     */
    public void hold(UnaryOperator<String> rights) {
        rightOn = Objects.requireNonNull(rights, "rights");
    }

    /** Registers the account's role and rights with a server under construction, in place of {@code grantRole}. */
    public JspRenderServer.Builder register(JspRenderServer.Builder builder) {
        Secuserrole assignment = new Secuserrole();
        assignment.setRoleName(ROLE);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.getRoles(any())).thenReturn(List.of(assignment));
        SecObjPrivilegeDao privileges = mock(SecObjPrivilegeDao.class);
        when(privileges.findByObjectNames(any())).thenAnswer(call -> {
            Collection<String> objects = call.getArgument(0);
            return objects.stream().filter(object -> rightOn.apply(object) != null).map(this::grant).toList();
        });
        return builder.bean(SecurityInfoManager.class, security).bean(SecObjPrivilegeDao.class, privileges);
    }

    /** Signs the account in on the session of a request that is about to be rendered. */
    public void signIn(HttpServletRequest request) {
        Provider provider = new Provider();
        provider.setProviderNo(PROVIDER_NO);
        LoggedInInfo loggedInInfo = new LoggedInInfo();
        loggedInInfo.setLoggedInProvider(provider);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        request.getSession().setAttribute("userrole", ROLE);
        request.getSession().setAttribute("user", PROVIDER_NO);
    }

    private SecObjPrivilege grant(String object) {
        SecObjPrivilege grant = new SecObjPrivilege();
        grant.setId(new SecObjPrivilegePrimaryKey(ROLE, object));
        grant.setPrivilege(rightOn.apply(object));
        grant.setPriority(0);
        return grant;
    }
}
