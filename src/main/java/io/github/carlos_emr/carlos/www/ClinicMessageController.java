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

    public ClinicMessageController(ClinicMessageManager clinicMessages, ClinicMessageSiteLoader sites) {
        this.clinicMessages = clinicMessages;
        this.sites = sites;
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
        return listPage(user, model);
    }

    /** The form, empty for a new message. */
    @GetMapping("/ClinicMessageEdit")
    @RequiresPrivilege(value = {"_admin", "_admin.systemMessage"}, level = SecurityInfoManager.WRITE)
    public String edit(@RequestParam(required = false) Integer id, LoggedInInfo user, PageMessages messages, Model model) {
        if (id == null) {
            return formPage(ClinicMessageForm.empty(), true, user, model);
        }
        SystemMessage stored = clinicMessages.getMessageForEdit(user, id);
        if (stored == null) {
            messages.addError("admin.clinicMessages.msgNotFound");
            return listPage(user, model);
        }
        return formPage(ClinicMessageForm.of(stored), true, user, model);
    }

    @PostMapping("/ClinicMessageSave")
    @RequiresPrivilege(value = {"_admin", "_admin.systemMessage"}, level = SecurityInfoManager.WRITE)
    public String save(@ModelAttribute("clinicMessage") ClinicMessageForm form, LoggedInInfo user, PageMessages messages,
            Model model) {
        try {
            clinicMessages.saveMessage(user, form.id(), form.message(), form.siteId(), form.expiry());
        } catch (ClinicMessageRefusedException refused) {
            messages.addError(refused.textKey());
            return formPage(form, false, user, model);
        }
        return "redirect:/ClinicMessage?done=saved";
    }

    @PostMapping("/ClinicMessageExpire")
    @RequiresPrivilege(value = {"_admin", "_admin.systemMessage"}, level = SecurityInfoManager.WRITE)
    public String expire(@RequestParam Integer id, LoggedInInfo user, PageMessages messages, Model model) {
        if (clinicMessages.expireMessage(user, id)) {
            return "redirect:/ClinicMessage?done=expired";
        }
        messages.addError("admin.clinicMessages.msgNotFound");
        return listPage(user, model);
    }

    @PostMapping("/ClinicMessageDelete")
    @RequiresPrivilege(value = {"_admin", "_admin.systemMessage"}, level = SecurityInfoManager.WRITE)
    public String delete(@RequestParam Integer id, LoggedInInfo user, PageMessages messages, Model model) {
        if (clinicMessages.deleteMessage(user, id)) {
            return "redirect:/ClinicMessage?done=deleted";
        }
        messages.addError("admin.clinicMessages.msgNotFound");
        return listPage(user, model);
    }

    private String listPage(LoggedInInfo user, Model model) {
        model.addAttribute("clinicMessages", clinicMessages.getMessagesForAdmin(user));
        model.addAttribute("siteNames", sites.names());
        return "admin/messages/clinicMessageList";
    }

    /** @param stored whether the site of the form comes from the stored message, not from the request */
    private String formPage(ClinicMessageForm form, boolean stored, LoggedInInfo user, Model model) {
        model.addAttribute("clinicMessage", form);
        model.addAttribute("siteChoice", sites.choiceFor(user, form.siteId(), stored));
        return "admin/messages/clinicMessageForm";
    }
}
