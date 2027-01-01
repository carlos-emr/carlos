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
 */


package io.github.carlos_emr.carlos.commn.web;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.service.ClinicInformationService;
import io.github.carlos_emr.carlos.commn.service.ClinicInformationService.ClinicalSettings;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Administration > Clinic/Agency Address: the clinic with its numbers, and the clinical settings for everybody. */
@Controller
public class ClinicManageController {

    private final ClinicDAO clinicDao;
    private final ClinicInformationService information;
    private final SecurityInfoManager rights;

    public ClinicManageController(ClinicDAO clinicDao, ClinicInformationService information,
            SecurityInfoManager rights) {
        this.clinicDao = clinicDao;
        this.information = information;
        this.rights = rights;
    }

    /** @param expectedClinicId the clinic that a link means; the page only ever shows the one that is in use */
    @GetMapping(value = "/admin/ManageClinic", params = "!method")
    @RequiresPrivilege("_admin")
    public String show(@RequestParam(required = false) String expectedClinicId,
                       @RequestParam(defaultValue = "false") boolean saved, LoggedInInfo user, Model model) {
        Clinic clinic = clinicDao.getClinic();
        if (expectedClinicId != null
                && (clinic == null || clinic.getId() <= 0 || !expectedClinicId.equals(clinic.getId().toString()))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        model.addAttribute("clinic", clinic);
        model.addAttribute("clinicSettings", information.settings());
        model.addAttribute("saved", saved);
        model.addAttribute("canWriteClinicAdmin",
                rights.hasPrivilege(user, "_admin", SecurityInfoManager.WRITE, null));
        return "admin/clinicAdmin";
    }

    @PostMapping("/admin/ManageClinicUpdate")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public String update(@ModelAttribute ClinicForm form, HttpServletRequest request, LoggedInInfo user) {
        ClinicalSettings settings = form.settings();
        try {
            information.save(form.id(), form::copyTo, settings, request);
        } catch (OptimisticLockingFailureException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, null, e);
        }
        if (settings != null) {
            LogAction.addLogSynchronous(user, "ClinicManage.update",
                    "enable_digital_signatures=" + settings.enableDigitalSignatures()
                            + ",rx_interaction_warning_level=" + settings.rxInteractionWarningLevel()
                            + ",enable_group_notes=" + settings.enableGroupNotes()
                            + ",enable_encounter_time=" + settings.enableEncounterTime());
        }
        return "redirect:/admin/ManageClinic?saved=true";
    }
}
