/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026.
 */

package io.github.carlos_emr.carlos.tickler.pageUtil;

import java.util.Date;
import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.documentManager.data.TicklerAttachmentParameters;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.tickler.service.TicklerEditCommand;
import io.github.carlos_emr.carlos.tickler.service.TicklerEditRefusedException;
import io.github.carlos_emr.carlos.tickler.service.TicklerEditService;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Saves the window to edit a tickler.
 *
 * <p>The window sends its form into a hidden frame and looks there for the page of the answer. It stays open with
 * everything that was typed unless that is the page of a success.</p>
 */
@Controller
public class EditTicklerController {

    private final TicklerEditService ticklerEditService;

    public EditTicklerController(TicklerEditService ticklerEditService) {
        this.ticklerEditService = ticklerEditService;
    }

    /** The right to change ticklers of the patient is asked by the service, which knows the patient. */
    @PostMapping("/tickler/EditTickler")
    @RequiresPrivilege(value = "_tickler", level = SecurityInfoManager.UPDATE)
    public String editTickler(@ModelAttribute TicklerEditForm form, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, PageMessages messages, Model model) {
        Date serviceDate = readServiceDate(form);
        if (form.ticklerNo() == null || form.status() == null || form.priority() == null
                || StringUtils.isBlank(form.assignedToProviders()) || serviceDate == null) {
            return refuse(TicklerEditRefusedException.Reason.UNUSABLE, request, response, messages, model);
        }
        try {
            // Attachments change only if the user has opened their window: a form without the marker says nothing of them.
            ticklerEditService.edit(user, new TicklerEditCommand(form.ticklerNo(), form.status(), form.priority(),
                    form.assignedToProviders(), serviceDate, form.newMessage(), form.ticklerVersion(),
                    TicklerAttachmentParameters.isSubmitted(request) ? TicklerAttachmentParameters.read(request) : null,
                    TicklerAttachmentParameters.readRendered(request)));
        } catch (TicklerEditRefusedException refused) {
            return refuse(refused.getReason(), request, response, messages, model);
        }
        model.addAttribute("parentAjaxId", form.parentAjaxId());
        return "tickler/ticklerEditSuccess";
    }

    private static Date readServiceDate(TicklerEditForm form) {
        try {
            return TicklerFormDate.parse(form.xml_appointment_date());
        } catch (IllegalArgumentException unreadable) {
            return null;
        }
    }

    private static String refuse(TicklerEditRefusedException.Reason reason, HttpServletRequest request,
            HttpServletResponse response, PageMessages messages, Model model) {
        Locale refusalLocale = LocaleUtils.resolveBundleLocale(request);
        return switch (reason) {
            case UNUSABLE -> {
                messages.addError("tickler.ticklerEdit.arg.error");
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                yield "error/failure";
            }
            case CHANGED_BY_OTHERS -> {
                messages.addError("tickler.ticklerEdit.stale.error");
                response.setStatus(HttpServletResponse.SC_CONFLICT);
                response.setHeader("Cache-Control", "no-store");
                model.addAttribute("page", new TicklerRefusalViewModel(refusalLocale, refusalLocale.toLanguageTag()));
                yield "tickler/ticklerEditStaleRefused";
            }
            case ATTACHMENTS -> {
                messages.addError("tickler.ticklerEdit.attachments.error");
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                model.addAttribute("page", new TicklerRefusalViewModel(refusalLocale, refusalLocale.toLanguageTag()));
                yield "tickler/ticklerEditAttachmentsRefused";
            }
        };
    }
}
