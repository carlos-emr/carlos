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
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;

/**
 * The menus at the side of the prescription pages, each under the name of its JSP. A menu lists what concerns the patient
 * of the request, so it needs the right to that patient.
 */
@Controller
@RequiresPrivilege("_rx")
public class RxSideMenuController {

    private final SecurityInfoManager securityInfoManager;
    private final RxSideMenuViewModelAssembler sideMenuAssembler;

    public RxSideMenuController(SecurityInfoManager securityInfoManager,
            RxSideMenuViewModelAssembler sideMenuAssembler) {
        this.securityInfoManager = securityInfoManager;
        this.sideMenuAssembler = sideMenuAssembler;
    }

    @GetOrPostMapping("/rx/ViewSideLinksEditFavorites2")
    public String showWithEditLink(LoggedInInfo user, HttpServletRequest request, Model model) {
        requirePatient(user, request);
        model.addAttribute("rxSideMenu", sideMenuAssembler.assemble(user, request, false, true));
        return "rx/SideLinksEditFavorites2";
    }

    @GetOrPostMapping("/carlosrx/ViewSideLinksEditFavorites2")
    public String showWithEditLinkInCarlosRx(LoggedInInfo user, HttpServletRequest request, Model model) {
        requirePatient(user, request);
        model.addAttribute("rxSideMenu", sideMenuAssembler.assemble(user, request, true, true));
        return "carlosrx/SideLinksEditFavorites2";
    }

    @GetOrPostMapping("/rx/ViewSideLinksNoEditFavorites")
    public String showFavorites(LoggedInInfo user, HttpServletRequest request, Model model) {
        requirePatient(user, request);
        model.addAttribute("rxSideMenu", sideMenuAssembler.assemble(user, request, false, false));
        return "rx/SideLinksNoEditFavorites";
    }

    @GetOrPostMapping("/carlosrx/ViewSideLinksNoEditFavorites")
    public String showFavoritesInCarlosRx(LoggedInInfo user, HttpServletRequest request, Model model) {
        requirePatient(user, request);
        model.addAttribute("rxSideMenu", sideMenuAssembler.assemble(user, request, true, false));
        return "carlosrx/SideLinksNoEditFavorites";
    }

    @GetOrPostMapping("/rx/ViewSideLinksNoEditFavorites2")
    public String showForOneRecord(LoggedInInfo user, HttpServletRequest request, Model model) {
        requirePatient(user, request);
        model.addAttribute("rxSideMenu", sideMenuAssembler.assemble(user, request, false, false));
        return "rx/SideLinksNoEditFavorites2";
    }

    @GetOrPostMapping("/carlosrx/ViewSideLinksNoEditFavorites2")
    public String showForOneRecordInCarlosRx(LoggedInInfo user, HttpServletRequest request, Model model) {
        requirePatient(user, request);
        model.addAttribute("rxSideMenu", sideMenuAssembler.assemble(user, request, true, false));
        return "carlosrx/SideLinksNoEditFavorites2";
    }

    private void requirePatient(LoggedInInfo user, HttpServletRequest request) {
        RxRequestedPatientAccess.require(securityInfoManager, user, request, "_rx", SecurityInfoManager.READ);
    }
}
