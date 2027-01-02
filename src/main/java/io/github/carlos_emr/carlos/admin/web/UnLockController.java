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

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.admin.service.AccountLockService;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Lists the accounts that are locked after wrong passwords and unlocks them.
 *
 * @since 2026-04-05
 */
@Controller
public class UnLockController {

    private static final String PAGE = "admin/unLock";

    private final AccountLockService locks;

    public UnLockController(AccountLockService locks) {
        this.locks = locks;
    }

    @GetMapping(value = "/admin/UnLock", params = "!submit")
    @RequiresPrivilege({"_admin", "_admin.userAdmin", "_admin.unlockAccount"})
    public String show(LoggedInInfo user, Model model) {
        model.addAttribute("lockList", locks.listFor(user));
        model.addAttribute("canUnlock", locks.canUnlock(user));
        return PAGE;
    }

    /** @param entry the user name or client address as the list shows it */
    @PostMapping("/admin/UnLockAccount")
    @RequiresPrivilege(value = {"_admin", "_admin.userAdmin", "_admin.unlockAccount"}, level = SecurityInfoManager.WRITE)
    public String unlock(@RequestParam(name = "userName", defaultValue = "") String entry, LoggedInInfo user,
            HttpServletRequest request, Model model) {
        if (entry.isEmpty()) {
            model.addAttribute("result", "admin.unLock.msgNothingChosen");
        } else {
            boolean unlocked = locks.unlock(user, entry, request.getRemoteAddr());
            model.addAttribute("result", unlocked ? "admin.unLock.msgUnlocked" : "admin.unLock.msgNotLocked");
            model.addAttribute("entry", entry);
        }
        return show(user, model);
    }
}
