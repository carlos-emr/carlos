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
package io.github.carlos_emr.carlos.www;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.SystemMessage;
import io.github.carlos_emr.carlos.managers.ClinicMessageManager;
import io.github.carlos_emr.carlos.managers.ClinicMessageRefusedException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Administration &gt; System Management &gt; Clinic Messages: the announcements that the schedule shows until they
 * expire. An administrator who is restricted to some sites sees and changes the messages of these sites only, which
 * {@link ClinicMessageManager} checks for each message.
 *
 * @since 2026-12-13
 */
@Controller
public class ClinicMessageController {

    private final ClinicMessageManager clinicMessages;
    private final ClinicMessageSiteLoader sites;
    private final SecurityInfoManager rights;

    public ClinicMessageController(ClinicMessageManager clinicMessages, ClinicMessageSiteLoader sites,
            SecurityInfoManager rights) {
        this.clinicMessages = clinicMessages;
        this.sites = sites;
        this.rights = rights;
    }

    /** @param done what the request before this one did: {@code saved}, {@code expired} or {@code deleted} */
    @GetMapping(path = "/ClinicMessage", params = "!method")
    @RequiresPrivilege({"_admin", "_admin.systemMessage"})
    public String list(@RequestParam(defaultValue = "") String done, LoggedInInfo user, PageMessages messages, Model model) {
        switch (done) {
            case "saved" -> messages.addNote("admin.clinicMessages.msgSaved");
            case "expired" -> messages.addNote("admin.clinicMessages.msgExpired");
            case "deleted" -> messages.addNote("admin.clinicMessages.msgDeleted");
            default -> { }
        }
        return listPage(user, model, canWrite(user));
    }

    /** The form, empty for a new message. */
    @GetMapping("/ClinicMessageEdit")
    @RequiresPrivilege(value = {"_admin", "_admin.systemMessage"}, level = SecurityInfoManager.WRITE)
    public String edit(@RequestParam(required = false) Integer id, LoggedInInfo user, PageMessages messages, Model model,
            HttpServletRequest request) {
        if (id == null) {
            return formPage(ClinicMessageForm.empty(), true, user, model, request);
        }
        SystemMessage stored = clinicMessages.getMessageForEdit(user, id);
        if (stored == null) {
            messages.addError("admin.clinicMessages.msgNotFound");
            return listPage(user, model, true);
        }
        return formPage(ClinicMessageForm.of(stored), true, user, model, request);
    }

    /**
     * Stores a message. A new one is stored once for each form that was opened: the same form sent again, by a second
     * click or a reload, ends where the first one did.
     */
    @PostMapping("/ClinicMessageSave")
    @RequiresPrivilege(value = {"_admin", "_admin.systemMessage"}, level = SecurityInfoManager.WRITE)
    public String save(@ModelAttribute("clinicMessage") ClinicMessageForm form,
            @RequestParam(name = FormSubmissionGuard.PARAMETER, required = false) String token, LoggedInInfo user,
            PageMessages messages, Model model, HttpServletRequest request, HttpServletResponse response) {
        String sent = DigestUtils.sha256Hex(form.toString());
        HttpSession session = request.getSession(false);
        if (session == null && token != null && !token.isBlank()) {
            FormSubmissionGuard.refuse(request, response, FormSubmissionGuard.Verdict.STALE);
            return "common/formSubmissionRefused";
        }
        var attempt = FormSubmissionGuard.attempt(session, token, FormSubmissionGuard.Scope.CLINIC_MESSAGE_ADD,
                null, FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        switch (attempt.verdict()) {
            case ABSENT, PROCEED -> {
                try (FormSubmissionGuard.Claim claim = attempt.claim()) {
                    clinicMessages.saveMessage(user, form.id(), form.message(), form.siteId(), form.expiry());
                    if (claim != null) {
                        claim.saved(sent);
                    }
                } catch (ClinicMessageRefusedException refused) {
                    messages.addError(refused.textKey());
                    return formPage(form, false, user, model, request);
                }
                return "redirect:/ClinicMessage?done=saved";
            }
            case ALREADY_SAVED -> {
                if (sent.equals(attempt.result())) {
                    return "redirect:/ClinicMessage?done=saved";
                }
                FormSubmissionGuard.refuse(request, response, FormSubmissionGuard.Verdict.UNCONFIRMED);
            }
            default -> FormSubmissionGuard.refuse(request, response, attempt.verdict());
        }
        return "common/formSubmissionRefused";
    }

    @PostMapping("/ClinicMessageExpire")
    @RequiresPrivilege(value = {"_admin", "_admin.systemMessage"}, level = SecurityInfoManager.WRITE)
    public String expire(@RequestParam Integer id, LoggedInInfo user, PageMessages messages, Model model) {
        if (clinicMessages.expireMessage(user, id)) {
            return "redirect:/ClinicMessage?done=expired";
        }
        messages.addError("admin.clinicMessages.msgNotFound");
        return listPage(user, model, true);
    }

    @PostMapping("/ClinicMessageDelete")
    @RequiresPrivilege(value = {"_admin", "_admin.systemMessage"}, level = SecurityInfoManager.WRITE)
    public String delete(@RequestParam Integer id, LoggedInInfo user, PageMessages messages, Model model) {
        if (clinicMessages.deleteMessage(user, id)) {
            return "redirect:/ClinicMessage?done=deleted";
        }
        messages.addError("admin.clinicMessages.msgNotFound");
        return listPage(user, model, true);
    }

    private String listPage(LoggedInInfo user, Model model, boolean canWrite) {
        model.addAttribute("clinicMessages", clinicMessages.getMessagesForAdmin(user));
        model.addAttribute("siteNames", sites.names());
        model.addAttribute("canWriteClinicMessages", canWrite);
        return "admin/messages/clinicMessageList";
    }

    private boolean canWrite(LoggedInInfo user) {
        return rights.hasPrivilege(user, "_admin", SecurityInfoManager.WRITE, null)
                || rights.hasPrivilege(user, "_admin.systemMessage", SecurityInfoManager.WRITE, null);
    }

    /** @param stored whether the site of the form comes from the stored message, not from the request */
    private String formPage(ClinicMessageForm form, boolean stored, LoggedInInfo user, Model model,
            HttpServletRequest request) {
        model.addAttribute("clinicMessage", form);
        HttpSession session = request.getSession(false);
        if (form.id() == null && session != null) {
            model.addAttribute("submissionToken",
                    FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.CLINIC_MESSAGE_ADD, null));
        }
        model.addAttribute("siteChoice", sites.choiceFor(user, form.siteId(), stored));
        return "admin/messages/clinicMessageForm";
    }
}
