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

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.eform.viewmodel.EFormUploadViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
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

    private final EFormLibraryViewModelAssembler assembler;
    private final SecRoleDao secRoleDao;

    /**
     * Creates the controller with library page assembler and role repository.
     *
     * @param assembler  EFormLibraryViewModelAssembler assembler for library pages
     * @param secRoleDao SecRoleDao role repository for the upload partial dropdown
     */
    public EFormLibraryPageController(EFormLibraryViewModelAssembler assembler, SecRoleDao secRoleDao) {
        this.assembler = assembler;
        this.secRoleDao = secRoleDao;
    }

    @GetMapping("/eform/efmformmanager")
    public String forms(LoggedInInfo user, HttpServletRequest request, Model model) {
        model.addAttribute("page", assembler.assembleManager(user, request));
        return "eform/efmformmanager";
    }

    @GetMapping("/eform/efmformmanagerdeleted")
    public String deletedForms(LoggedInInfo user, HttpServletRequest request, Model model) {
        model.addAttribute("page", assembler.assembleDeletedManager(user, request));
        return "eform/efmformmanagerdeleted";
    }

    /** The generator posts the form it has made, because it is too long for an address. Nothing is stored here. */
    @GetOrPostMapping("/eform/efmformmanageredit")
    public String editor(HttpServletRequest request, Model model) {
        model.addAttribute("page", assembler.assembleEditor(request));
        return "eform/efmformmanageredit";
    }

    @GetMapping("/eform/efmimagemanager")
    public String images(HttpServletRequest request, Model model) {
        model.addAttribute("page", assembler.assembleImageManager(request));
        return "eform/efmimagemanager";
    }

    @GetMapping("/eform/efmmanageformgroups")
    public String groups(LoggedInInfo user, HttpServletRequest request, Model model) {
        model.addAttribute("page", assembler.assembleGroups(user, request));
        return "eform/efmmanageformgroups";
    }

    @GetMapping("/eform/eformGenerator")
    public String generator(HttpServletRequest request, Model model) {
        model.addAttribute("page", assembler.assembleGenerator(request));
        return "eform/eformGenerator";
    }

    /** The list of the database tags that a form can use. */
    @GetMapping("/eform/Eform_dbtags")
    public String databaseTags() {
        return "forward:/WEB-INF/jsp/eform/Eform_dbtags.html";
    }

    @GetMapping("/eform/partials/upload")
    public String upload(Model model) {
        model.addAttribute("page", EFormUploadViewModel.from(secRoleDao));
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
