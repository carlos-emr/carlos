/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
/*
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
package io.github.carlos_emr.carlos.admin.service;

import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.SiteChoice;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.login.LoginCheckLogin;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The accounts and client addresses that are counted or locked after wrong passwords.
 *
 * <p>With {@code login_lock=true} the entries are user names. At a clinic with several sites an administrator with site
 * access privacy then sees and unlocks only the accounts of their own sites. Otherwise the entries are client
 * addresses, which belong to no site, and everybody sees all of them.</p>
 *
 * @since 2026-12-31
 */
@Service
public class AccountLockService {

    private final SecurityInfoManager rights;
    private final SecurityDao accounts;

    public AccountLockService(SecurityInfoManager rights, SecurityDao accounts) {
        this.rights = rights;
        this.accounts = accounts;
    }

    /** The entries that this user may unlock, also those that are only counted so far. */
    public List<String> listFor(LoggedInInfo user) {
        Predicate<String> own = ownEntries(user);
        return new LoginCheckLogin().findLockList().stream().filter(own).toList();
    }

    /**
     * Whether {@code user} holds write privilege to unlock accounts, matching {@code UnLockController#unlock}.
     *
     * @param user LoggedInInfo signed-in user
     * @return boolean {@code true} when any unlocking privilege grants write access
     */
    public boolean canUnlock(LoggedInInfo user) {
        return user != null && (rights.hasPrivilege(user, "_admin", SecurityInfoManager.WRITE, null)
                || rights.hasPrivilege(user, "_admin.userAdmin", SecurityInfoManager.WRITE, null)
                || rights.hasPrivilege(user, "_admin.unlockAccount", SecurityInfoManager.WRITE, null));
    }

    /**
     * Takes an entry out of the list and records who did it.
     *
     * @param address the client address of the user, for the audit
     * @return false if there was no such entry
     * @throws SecurityException if the account belongs to none of the user's sites
     */
    public boolean unlock(LoggedInInfo user, String entry, String address) {
        if (!ownEntries(user).test(entry)) {
            throw new SecurityException("Account is outside the permitted sites");
        }
        boolean unlocked = new LoginCheckLogin().unlock(entry);
        if (unlocked) {
            LogAction.addLog(user.getLoggedInProviderNo(), "unlock", "adminUnlock", entry, address);
        }
        return unlocked;
    }

    /**
     * Compares without letter case: the security table does so with user names, and an entry has the spelling that was
     * typed at the login form.
     */
    private Predicate<String> ownEntries(LoggedInInfo user) {
        boolean byName = "true".equals(CarlosProperties.getInstance().getProperty("login_lock", "").trim());
        if (!byName || !SiteChoice.isSiteAccessRestricted(rights, user)) {
            return entry -> true;
        }
        Set<String> names = accounts.findByProviderSite(user.getLoggedInProviderNo()).stream().map(Security::getUserName)
                .map(LoginCheckLogin::foldUserName).collect(Collectors.toSet());
        return entry -> names.contains(LoginCheckLogin.foldUserName(entry));
    }
}
