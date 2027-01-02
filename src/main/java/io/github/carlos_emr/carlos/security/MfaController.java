/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.security;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.managers.UserSessionManagerImpl;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Changes the second factor of a login: an administrator resets it when a user has lost the authenticator. */
@Controller
public class MfaController {

    private final SecurityManager logins;
    private final AccountAccessRevocationService revocations;
    private final UserAdminTargetValidator targets;

    public MfaController(SecurityManager logins, AccountAccessRevocationService revocations, UserAdminTargetValidator targets) {
        this.logins = logins;
        this.revocations = revocations;
        this.targets = targets;
    }

    /**
     * Deletes the secret of the authenticator, so that the next sign-in asks to set one up, and ends every access that the login has.
     * All of it is stored, or nothing; the browser sessions of the login end afterwards.
     *
     * <p>Answers with a status only: 200, 404 when the login is gone, 409 when it was changed in the meantime and nothing was reset.
     *
     * @param securityId the login, which the administrator must be allowed to manage
     */
    @PostMapping("/securityRecord/mfaReset")
    @RequiresPrivilege(value = {"_admin", "_admin.userAdmin"}, level = SecurityInfoManager.WRITE)
    public void reset(@RequestParam int securityId, LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) {
        HttpSession kept = isOwnLogin(securityId, request) ? null : request.getSession(false);
        response.setStatus(targets.changeStaffLogin(user, () -> resetLogin(securityId, user, kept)));
    }

    private int resetLogin(int securityId, LoggedInInfo user, HttpSession kept) {
        Security login = logins.find(user, securityId);
        if (login == null) {
            return HttpServletResponse.SC_NOT_FOUND;
        }
        if (!targets.mayAdministerProvider(user, login.getProviderNo())) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }
        return revocations.resetMfaAndRevoke(user, login, kept) ? HttpServletResponse.SC_OK : HttpServletResponse.SC_CONFLICT;
    }

    /** An administrator who resets the own second factor keeps no session either. */
    private static boolean isOwnLogin(int securityId, HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        return session != null
                && Integer.valueOf(securityId).equals(session.getAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE));
    }
}
