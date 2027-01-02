/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.appt.status.web;

import java.util.List;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.appt.status.service.AppointmentStatusMgr;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/** The statuses of an appointment: their descriptions and colours, and which of them can be chosen. */
@Controller
@RequiresPrivilege(value = "_admin.schedule", level = SecurityInfoManager.WRITE)
public class AppointmentStatusController {

    private static final int DESCRIPTION_MAX_LENGTH = 30;
    private static final Pattern COLOUR = Pattern.compile("#[0-9A-Fa-f]{6}");
    private static final String DEFAULT_COLOUR = "#FFFFFF";

    private final AppointmentStatusMgr statuses;

    public AppointmentStatusController(AppointmentStatusMgr statuses) {
        this.statuses = statuses;
    }

    @GetMapping(value = "/appointment/apptStatusSetting",
            params = {"dispatch!=changestatus", "dispatch!=modify", "dispatch!=reset", "dispatch!=update"})
    @RequiresPrivilege("_admin.schedule")
    public String showStatuses(Model model) {
        List<AppointmentStatus> all = statuses.getAllStatus();
        model.addAttribute("allStatus", all);
        int usedButInactive = statuses.checkStatusUsuage(all);
        if (usedButInactive >= 0) {
            model.addAttribute("useStatus", all.get(usedButInactive).getStatus());
        }
        return "appointment/appointmentstatussetting";
    }

    @GetMapping("/appointment/apptStatusSettingEdit")
    @RequiresPrivilege("_admin.schedule")
    public String editStatus(@RequestParam(required = false) Integer id, Model model, PageMessages messages) {
        AppointmentStatus status = find(id, messages);
        if (status == null) {
            return showStatuses(model);
        }
        String colour = isColour(status.getColor()) ? status.getColor() : DEFAULT_COLOUR;
        return showEditor(status, status.getDescription(), colour, model);
    }

    @PostMapping("/appointment/apptStatusSettingSave")
    public String saveStatus(@ModelAttribute AppointmentStatusForm form, Model model, PageMessages messages) {
        AppointmentStatus status = find(form.id(), messages);
        if (status == null) {
            return showStatuses(model);
        }
        checkTexts(form, messages);
        if (messages.hasErrors()) {
            return showEditor(status, form.apptDesc(), form.apptColor(), model);
        }
        // For a stored colour that no colour field can show, the editor holds white until the user chooses one.
        boolean keepsColour = !isColour(status.getColor()) && !form.replaceLegacyColor()
                && DEFAULT_COLOUR.equals(form.apptColor());
        statuses.modifyStatus(status.getId(), form.apptDesc().trim(),
                keepsColour ? status.getColor() : form.apptColor());
        messages.addNote("admin.appt.status.mgr.message.updated");
        return showStatuses(model);
    }

    /** Gives every status the description and colour that CARLOS comes with. */
    @PostMapping("/appointment/apptStatusSettingReset")
    public String resetStatuses(Model model, PageMessages messages) {
        statuses.reset();
        messages.addNote("admin.appt.status.mgr.message.reset");
        return showStatuses(model);
    }

    @PostMapping("/appointment/apptStatusSettingSetActive")
    public String setActive(@RequestParam(required = false) Integer id, @RequestParam(required = false) Integer active,
                            Model model, PageMessages messages) {
        AppointmentStatus status = find(id, messages);
        if (status == null) {
            return showStatuses(model);
        }
        if (status.getEditable() != 1) {
            messages.addError("admin.appt.status.mgr.error.notEditable");
        } else if (active == null || active != 0 && active != 1) {
            messages.addError("admin.appt.status.mgr.error.invalidActive");
        } else {
            statuses.changeStatus(id, active);
            messages.addNote("admin.appt.status.mgr.message.activationUpdated");
        }
        return showStatuses(model);
    }

    /** The status with this number, or {@code null} after an error for the user. */
    private AppointmentStatus find(Integer id, PageMessages messages) {
        if (id == null || id <= 0) {
            messages.addError("admin.appt.status.mgr.error.invalidId");
            return null;
        }
        AppointmentStatus status = statuses.getStatus(id);
        if (status == null) {
            messages.addError("admin.appt.status.mgr.error.notFound");
        }
        return status;
    }

    private static void checkTexts(AppointmentStatusForm form, PageMessages messages) {
        String description = StringUtils.trimToEmpty(form.apptDesc());
        if (description.isEmpty()) {
            messages.addError("admin.appt.status.mgr.error.descriptionRequired");
        } else if (description.length() > DESCRIPTION_MAX_LENGTH) {
            messages.addError("admin.appt.status.mgr.error.descriptionLength");
        }
        if (!isColour(form.apptColor())) {
            messages.addError("admin.appt.status.mgr.error.color");
        }
    }

    private static boolean isColour(String text) {
        return text != null && COLOUR.matcher(text).matches();
    }

    private static String showEditor(AppointmentStatus status, String description, String colour, Model model) {
        model.addAttribute("id", status.getId());
        model.addAttribute("apptStatus", status.getStatus());
        model.addAttribute("apptDesc", description);
        model.addAttribute("apptOldColor", status.getColor());
        model.addAttribute("apptColor", colour);
        model.addAttribute("legacyColor", !isColour(status.getColor()));
        return "appointment/appointmentstatusedit";
    }
}
