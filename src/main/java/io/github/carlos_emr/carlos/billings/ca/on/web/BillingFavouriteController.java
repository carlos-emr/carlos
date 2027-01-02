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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnFavouriteViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFavouriteService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnFavouriteViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The window of the billing favourites ("super codes"), which the billing form opens. The user searches a name first and
 * then adds, changes or deletes the favourite.
 *
 * @since 2026-04-13
 */
@Controller
public class BillingFavouriteController {

    private final BillingOnFavouriteViewModelAssembler editor;
    private final BillingFavouriteService favourites;

    public BillingFavouriteController(BillingOnFavouriteViewModelAssembler editor, BillingFavouriteService favourites) {
        this.editor = editor;
        this.favourites = favourites;
    }

    @GetMapping(value = "/billing/CA/ON/ViewBillingONFavourite", params = {"!submit", "!action"})
    @RequiresPrivilege("_billing")
    public String openEditor(Model model) {
        return page(editor.beforeSearch(), model);
    }

    @PostMapping("/billing/CA/ON/BillingONFavouriteSearch")
    @RequiresPrivilege("_billing")
    public String searchName(@RequestParam("name") String name, Model model) {
        return page(editor.search(name), model);
    }

    @PostMapping("/billing/CA/ON/BillingONFavouriteSave")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String saveFavourite(@Valid @ModelAttribute BillingFavouriteForm favourite, LoggedInInfo user, Model model) {
        return page(editor.afterChange(favourites.save(favourite, user.getLoggedInProviderNo())), model);
    }

    @PostMapping("/billing/CA/ON/BillingONFavouriteAdd")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String addFavourite(@Valid @ModelAttribute BillingFavouriteForm favourite, LoggedInInfo user, Model model) {
        return page(editor.afterChange(favourites.add(favourite, user.getLoggedInProviderNo())), model);
    }

    @PostMapping("/billing/CA/ON/BillingONFavouriteDelete")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String deleteFavourite(@RequestParam("name") String name, LoggedInInfo user, Model model) {
        return page(editor.afterChange(favourites.delete(name, user.getLoggedInProviderNo())), model);
    }

    private static String page(BillingOnFavouriteViewModel favouriteModel, Model model) {
        model.addAttribute("favouriteModel", favouriteModel);
        return "billing/CA/ON/billingONfavourite";
    }
}
