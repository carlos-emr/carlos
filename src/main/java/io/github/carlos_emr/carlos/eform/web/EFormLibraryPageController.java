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

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * The pages of the eForm library: its lists, its editor and its generator. The right is the one of
 * {@link io.github.carlos_emr.carlos.eform.EFormLibraryAccess}.
 *
 * @since 2026-04-15
 */
@Controller
@RequiresPrivilege(value = {"_admin.eform", "_admin"}, level = SecurityInfoManager.WRITE)
public class EFormLibraryPageController {

    @GetMapping("/eform/efmformmanager")
    public String forms() {
        return "eform/efmformmanager";
    }

    @GetMapping("/eform/efmformmanagerdeleted")
    public String deletedForms() {
        return "eform/efmformmanagerdeleted";
    }

    /** The generator posts the form it has made, because it is too long for an address. Nothing is stored here. */
    @GetOrPostMapping("/eform/efmformmanageredit")
    public String editor() {
        return "eform/efmformmanageredit";
    }

    @GetMapping("/eform/efmimagemanager")
    public String images() {
        return "eform/efmimagemanager";
    }

    @GetMapping("/eform/efmmanageformgroups")
    public String groups() {
        return "eform/efmmanageformgroups";
    }

    @GetMapping("/eform/eformGenerator")
    public String generator() {
        return "eform/eformGenerator";
    }

    /** The list of the database tags that a form can use. */
    @GetMapping("/eform/Eform_dbtags")
    public String databaseTags() {
        return "forward:/WEB-INF/jsp/eform/Eform_dbtags.html";
    }

    @GetMapping("/eform/partials/upload")
    public String upload() {
        return "eform/partials/upload";
    }

    @GetMapping("/eform/partials/import")
    public String importForms() {
        return "eform/partials/import";
    }

    @GetMapping("/eform/partials/upload_image")
    public String uploadImage() {
        return "eform/partials/upload_image";
    }
}
