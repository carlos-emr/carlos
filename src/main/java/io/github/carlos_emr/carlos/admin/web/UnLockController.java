/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.admin.web;

import java.util.HashSet;
import java.util.Set;
import java.util.Vector;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.login.LoginCheckLogin;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.SiteChoice;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Admin action for unlocking locked user accounts.
 *
 * <p>Viewing the lock list requires any of {@code _admin r}, {@code _admin.userAdmin r}, or
 * {@code _admin.unlockAccount r} privilege. On POST with a {@code submit} parameter,
 * requires the corresponding write privilege ({@code _admin w}, {@code _admin.userAdmin w}, or
 * {@code _admin.unlockAccount w}), unlocks the specified username via {@link LoginCheckLogin},
 * and adds an audit log entry.
 * On a multisite installation with site-access privacy, both listing and unlocking are restricted
 * to accounts sharing a site with the administrator, but only in username lock mode
 * ({@code login_lock=true}). In the default IP-based mode the lock list is keyed by client
 * address, which no site owns, so filtering by username would hide every entry and refuse
 * every unlock; there the full list is shown. Loads the permitted lock
 * list into the {@code lockList} request attribute.</p>
 *
 * @since 2026-04-05
 */
@PageController
public class UnLockController extends PageSupport {

    private final transient SecurityInfoManager securityInfoManager;

    private final transient SecurityDao securityDao;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public UnLockController() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(SecurityDao.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     * @param securityDao SecurityDao the injected collaborator
     */
    public UnLockController(SecurityInfoManager securityInfoManager, SecurityDao securityDao) {
        this.securityInfoManager = securityInfoManager;
        this.securityDao = securityDao;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @RequestMapping(path = "/admin/UnLock", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/admin/unLock.jsp")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute() {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.userAdmin", "r", null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.unlockAccount", "r", null)) {
            throw new SecurityException("missing required sec object (_admin, _admin.userAdmin, or _admin.unlockAccount)");
        }

        // Site scoping is meaningful only when lock keys are usernames (login_lock=true); with it
        // unset the keys are client addresses, which have no site (see LoginCheckLogin.isBlock).
        boolean isSiteAccessPrivacy = "true".equals(CarlosProperties.getInstance().getProperty("login_lock", "").trim())
                && SiteChoice.isSiteAccessRestricted(securityInfoManager, loggedInInfo);
        // Compared without letter case (LoginCheckLogin.foldUserName): the security table matches
        // user names case-insensitively, and the lock list shows whatever spelling was typed at
        // the login form (the first one recorded at one of the addresses the name is tracked at),
        // so "JSMITH" is the same account as "jsmith".
        Set<String> permittedUsers = new HashSet<>();
        if (isSiteAccessPrivacy) {
            for (Security account : securityDao.findByProviderSite(loggedInInfo.getLoggedInProviderNo())) {
                permittedUsers.add(LoginCheckLogin.foldUserName(account.getUserName()));
            }
        }

        String submit = request.getParameter("submit");
        if ("POST".equalsIgnoreCase(request.getMethod()) && submit != null) {
            if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.WRITE, null)
                    && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.userAdmin", SecurityInfoManager.WRITE, null)
                    && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.unlockAccount", SecurityInfoManager.WRITE, null)) {
                throw new SecurityException("missing required sec object (_admin, _admin.userAdmin, or _admin.unlockAccount)");
            }
            String userName = request.getParameter("userName");
            if (userName != null && !userName.isEmpty()) {
                if (isSiteAccessPrivacy && !permittedUsers.contains(LoginCheckLogin.foldUserName(userName))) {
                    throw new SecurityException("Account is outside the permitted sites");
                }
                LoginCheckLogin loginCheckLogin = new LoginCheckLogin();
                boolean wasLocked = loginCheckLogin.unlock(userName);

                if (wasLocked) {
                    String providerNo = loggedInInfo.getLoggedInProviderNo();
                    String ip = request.getRemoteAddr();
                    LogAction.addLog(providerNo, "unlock", "adminUnlock", userName, ip);
                    request.setAttribute("msg", "Account unlocked: ".concat(userName));
                } else {
                    request.setAttribute("msg",
                            "Account was not in the lock list (it may have already been unlocked): ".concat(userName));
                }
            } else {
                request.setAttribute("msg", "No username was selected.");
            }
        }

        // Always load the current lock list
        LoginCheckLogin loginCheckLogin = new LoginCheckLogin();
        @SuppressWarnings("unchecked")
        Vector<String> lockList = loginCheckLogin.findLockList();
        if (isSiteAccessPrivacy) {
            lockList.removeIf(userName -> !permittedUsers.contains(LoginCheckLogin.foldUserName(userName)));
        }
        request.setAttribute("lockList", lockList);

        return SUCCESS;
    }
}
