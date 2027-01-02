/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Magenta Health
 * Toronto, Ontario, Canada
 */
package io.github.carlos_emr.carlos.email.admin;

import java.io.IOException;
import java.util.Locale;
import java.util.Map;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.commn.model.EmailLog.EmailStatus;
import io.github.carlos_emr.carlos.managers.EmailComposeManager;
import io.github.carlos_emr.carlos.managers.EmailManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The administration of email: the list of what was sent, and how an outgoing account is set up. */
@Controller
public class ManageEmailsController {

    private final EmailManager emailManager;
    private final EmailComposeManager emailComposeManager;
    private final SecurityInfoManager rights;

    public ManageEmailsController(EmailManager emailManager, EmailComposeManager emailComposeManager,
            SecurityInfoManager rights) {
        this.emailManager = emailManager;
        this.emailComposeManager = emailComposeManager;
        this.rights = rights;
    }

    @GetMapping(path = "/admin/ManageEmails", params = "!method")
    @RequiresPrivilege("_admin.email")
    public String show(LoggedInInfo user, Model model) {
        requireEmail(user, SecurityInfoManager.READ);
        model.addAttribute("emailStatusList", EmailStatus.values());
        model.addAttribute("senderAccountList", emailComposeManager.getAllSenderAccounts());
        return "admin/manageEmails";
    }

    @PostMapping("/admin/ManageEmailsSearch")
    @RequiresPrivilege("_admin.email")
    public String search(@ModelAttribute EmailSearchForm search, LoggedInInfo user, Model model) {
        requireEmail(user, SecurityInfoManager.READ);
        model.addAttribute("emailStatusResults", emailManager.getEmailStatusByDateDemographicSenderStatus(user,
                search.dateBegin(), search.dateEnd(), search.demographic_no(), search.senderEmailAddress(),
                search.emailStatus()));
        return "admin/emailStatusResults";
    }

    /** Marks an email as settled that failed or was never confirmed. The answer names it, or says why it was not. */
    @PostMapping("/admin/ManageEmailsResolve")
    @RequiresPrivilege(value = "_admin.email", level = SecurityInfoManager.WRITE)
    public void resolve(@RequestParam Integer logId, LoggedInInfo user, Locale locale, HttpServletResponse response)
            throws IOException {
        requireEmail(user, SecurityInfoManager.WRITE);
        EmailLog email = emailManager.updateEmailStatus(user, logId, EmailStatus.RESOLVED, null);
        if (email != null && email.getStatus() == EmailStatus.RESOLVED) {
            JsonResponseWriter.write(response, Map.of("resolvedLogId", logId.toString()));
            return;
        }
        String reason;
        if (email == null) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            reason = "admin.manageEmails.notFound";
        } else {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            reason = email.isStillSending() ? "admin.manageEmails.stillSending" : "admin.manageEmails.notResolvable";
        }
        JsonResponseWriter.write(response, Map.of("errorMessage", LocaleUtils.getMessage(locale, reason)));
    }

    /** The list shows emails to patients, so the right to the administration alone does not open it. */
    private void requireEmail(LoggedInInfo user, String level) {
        if (!rights.hasPrivilege(user, "_email", level, null)) {
            throw new SecurityException("missing required sec object (_email)");
        }
    }

    @GetMapping("/admin/ViewConfigureEmail")
    @RequiresPrivilege("_admin")
    public String showAccountSetup() {
        return "admin/configureEmail";
    }
}
