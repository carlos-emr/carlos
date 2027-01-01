/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.eform.web;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.eform.viewmodel.EFormAttachmentsViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * The lists of eForms outside the library, the windows for attachments, and the parts that an opened form fetches.
 * Installed eForms name some of these addresses.
 *
 * @since 2026-04-15
 */
@Controller
public class EFormListController {

    private final EFormListViewModelAssembler assembler;

    public EFormListController(EFormListViewModelAssembler assembler) {
        this.assembler = assembler;
    }

    /** The forms that can be added for a patient. */
    @GetMapping("/eform/efmformslistadd")
    @RequiresPrivilege(value = "_eform", level = SecurityInfoManager.WRITE)
    public String formsToAdd(LoggedInInfo user, HttpServletRequest request, Model model) {
        model.addAttribute("page", assembler.assembleFormsToAdd(user, request));
        return "eform/efmformslistadd";
    }

    @GetMapping("/eform/efmpatientformlist")
    @RequiresPrivilege("_eform")
    public String ofPatient(LoggedInInfo user, HttpServletRequest request, Model model) {
        model.addAttribute("page", assembler.assemblePatientForms(user, request));
        return "eform/efmpatientformlist";
    }

    /** The stored copies of one form. */
    @GetMapping("/eform/efmpatientformlistsingle")
    @RequiresPrivilege("_eform")
    public String ofPatientAndForm(LoggedInInfo user, HttpServletRequest request, Model model) {
        model.addAttribute("page", assembler.assembleSinglePatientForm(user, request));
        return "eform/efmpatientformlistsingle";
    }

    @GetMapping("/eform/efmpatientformlistdeleted")
    @RequiresPrivilege("_eform")
    public String deletedOfPatient(LoggedInInfo user, HttpServletRequest request, Model model) {
        model.addAttribute("page", assembler.assemblePatientDeletedForms(user, request));
        return "eform/efmpatientformlistdeleted";
    }

    /** The stored forms that belong to no patient. */
    @GetMapping("/eform/efmmanageindependent")
    @RequiresPrivilege(value = "_eform", level = SecurityInfoManager.WRITE)
    public String withoutPatient(LoggedInInfo user, HttpServletRequest request, Model model) {
        model.addAttribute("page", assembler.assembleIndependentForms(user, request, false));
        return "eform/efmmanageindependent";
    }

    @GetMapping("/eform/efmmanageindependentdeleted")
    @RequiresPrivilege(value = "_eform", level = SecurityInfoManager.WRITE)
    public String deletedWithoutPatient(LoggedInInfo user, HttpServletRequest request, Model model) {
        model.addAttribute("page", assembler.assembleIndependentForms(user, request, true));
        return "eform/efmmanageindependentdeleted";
    }

    @GetMapping("/eform/attachEform")
    @RequiresPrivilege("_eform")
    public String attachmentPicker(
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response, Model model)
            throws IOException {
        EFormAttachmentsViewModel.Picker picker = assembler.assembleAttachmentPicker(user, request);
        if (picker != null) {
            if ("BAD_DEMOGRAPHIC".equals(picker.state())) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid demographic number");
                return null;
            }
            if ("FORBIDDEN".equals(picker.state())) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN, "Access denied");
                return null;
            }
            if (picker.isNeedsSave()) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            }
        }
        model.addAttribute("page", picker);
        return "eform/attachEform";
    }

    @GetMapping("/eform/displayAttachedFiles")
    @RequiresPrivilege("_eform")
    public String attachedFiles(
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response, Model model)
            throws IOException {
        EFormAttachmentsViewModel.Panel panel =
                assembler.assembleAttachedFilesPanel(user, request.getParameter("requestId"));
        if (panel == null) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        model.addAttribute("page", panel);
        return "eform/displayAttachedFiles";
    }

    /** The Rich Text Letters that clinics have installed contain the .jsp address. */
    @GetMapping({"/eform/efmformrtl_templates", "/eform/efmformrtl_templates.jsp"})
    @RequiresPrivilege("_eform")
    public String letterTemplates(Model model) {
        model.addAttribute("page", assembler.assembleRtlTemplates());
        return "eform/efmformrtl_templates";
    }

    @GetMapping("/eform/eformFloatingToolbar/eform_floating_toolbar")
    @RequiresPrivilege("_eform")
    public String toolbar(HttpServletRequest request, Model model) {
        model.addAttribute("page", assembler.assembleToolbar(request));
        return "forward:/WEB-INF/jsp/eform/eformFloatingToolbar/eform_floating_toolbar.jspf";
    }
}
