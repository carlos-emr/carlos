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

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * The lists of eForms outside the library, the windows for attachments, and the parts that an opened form fetches.
 * Installed eForms name some of these addresses.
 *
 * @since 2026-04-15
 */
@Controller
public class EFormListController {

    /** The forms that can be added for a patient. */
    @GetMapping("/eform/efmformslistadd")
    @RequiresPrivilege(value = "_eform", level = SecurityInfoManager.WRITE)
    public String formsToAdd() {
        return "eform/efmformslistadd";
    }

    @GetMapping("/eform/efmpatientformlist")
    @RequiresPrivilege("_eform")
    public String ofPatient() {
        return "eform/efmpatientformlist";
    }

    /** The stored copies of one form. */
    @GetMapping("/eform/efmpatientformlistsingle")
    @RequiresPrivilege("_eform")
    public String ofPatientAndForm() {
        return "eform/efmpatientformlistsingle";
    }

    @GetMapping("/eform/efmpatientformlistdeleted")
    @RequiresPrivilege("_eform")
    public String deletedOfPatient() {
        return "eform/efmpatientformlistdeleted";
    }

    /** The stored forms that belong to no patient. */
    @GetMapping("/eform/efmmanageindependent")
    @RequiresPrivilege(value = "_eform", level = SecurityInfoManager.WRITE)
    public String withoutPatient() {
        return "eform/efmmanageindependent";
    }

    @GetMapping("/eform/efmmanageindependentdeleted")
    @RequiresPrivilege(value = "_eform", level = SecurityInfoManager.WRITE)
    public String deletedWithoutPatient() {
        return "eform/efmmanageindependentdeleted";
    }

    @GetMapping("/eform/attachEform")
    @RequiresPrivilege("_eform")
    public String attachmentPicker() {
        return "eform/attachEform";
    }

    @GetMapping("/eform/displayAttachedFiles")
    @RequiresPrivilege("_eform")
    public String attachedFiles() {
        return "eform/displayAttachedFiles";
    }

    /** The Rich Text Letters that clinics have installed contain the .jsp address. */
    @GetMapping({"/eform/efmformrtl_templates", "/eform/efmformrtl_templates.jsp"})
    @RequiresPrivilege("_eform")
    public String letterTemplates() {
        return "eform/efmformrtl_templates";
    }

    @GetMapping("/eform/eformFloatingToolbar/eform_floating_toolbar")
    @RequiresPrivilege("_eform")
    public String toolbar() {
        return "forward:/WEB-INF/jsp/eform/eformFloatingToolbar/eform_floating_toolbar.jspf";
    }
}
