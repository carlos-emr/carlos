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


package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.ConflictingInstructionsException;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.io.IOException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** The list in which a prescriber changes and deletes the own favourites. It stands beside the page of a patient. */
@Controller
public class RxEditFavoritesController {

    private final SecurityInfoManager securityInfoManager;
    private final RxFavoriteService favorites;
    private final RxEditFavoritesViewModelAssembler viewModelAssembler;

    public RxEditFavoritesController(SecurityInfoManager securityInfoManager, RxFavoriteService favorites,
            RxEditFavoritesViewModelAssembler viewModelAssembler) {
        this.securityInfoManager = securityInfoManager;
        this.favorites = favorites;
        this.viewModelAssembler = viewModelAssembler;
    }

    @GetOrPostMapping("/rx/ViewEditFavorites2")
    @RequiresPrivilege("_rx")
    public String show(LoggedInInfo user, HttpServletRequest request, Model model) {
        RxRequestedPatientAccess.require(securityInfoManager, user, request, "_rx", SecurityInfoManager.READ);
        model.addAttribute("page", viewModelAssembler.assemble(request, "/rx", false));
        return "rx/EditFavorites2";
    }

    /** The same for the pages of CARLOS Rx. */
    @GetOrPostMapping("/carlosrx/ViewEditFavorites2")
    @RequiresPrivilege("_rx")
    public String showInCarlosRx(LoggedInInfo user, HttpServletRequest request, Model model) {
        RxRequestedPatientAccess.require(securityInfoManager, user, request, "_rx", SecurityInfoManager.READ);
        model.addAttribute("page", viewModelAssembler.assemble(request, "/carlosrx", true));
        return "carlosrx/EditFavorites2";
    }

    /** Saves one row; the page stays. */
    @PostMapping({"/rx/saveFavorite", "/carlosrx/saveFavorite"})
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.UPDATE)
    public void save(@Valid @ModelAttribute RxUpdateFavoriteForm form, LoggedInInfo user, HttpServletResponse response) {
        favorites.edit(user.getLoggedInProviderNo(), form);
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    /** Afterwards the list stands at its own address, so that it can be opened again. */
    @PostMapping("/rx/deleteFavorite")
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.UPDATE)
    public String delete(@RequestParam int favoriteId, @RequestParam(required = false) Integer demographicNo,
            LoggedInInfo user) {
        favorites.delete(user.getLoggedInProviderNo(), favoriteId);
        return "redirect:" + LocalAddress.of("/rx/ViewEditFavorites2").withOptional("demographicNo", demographicNo);
    }

    /** The same for the pages of CARLOS Rx. */
    @PostMapping("/carlosrx/deleteFavorite")
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.UPDATE)
    public String deleteInCarlosRx(@RequestParam int favoriteId, @RequestParam(required = false) Integer demographicNo,
            LoggedInInfo user, HttpServletRequest request) {
        favorites.delete(user.getLoggedInProviderNo(), favoriteId);
        return "redirect:" + LocalAddress.of("/carlosrx/ViewEditFavorites2").withOptional("demographicNo", demographicNo)
                .withOptional("chartContext", ChartProgramContext.token(request));
    }

    @ExceptionHandler
    public void refuse(ConflictingInstructionsException refusal, HttpServletResponse response) throws IOException {
        RxSaveRefusals.askForReview(response, "dispensing", refusal.getMessage());
    }
}
