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

package io.github.carlos_emr.carlos.report.pageUtil;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.report.service.QueryByExampleFavouriteService;
import io.github.carlos_emr.carlos.report.service.QueryByExampleFavouriteService.Favourite;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The favourite queries of the signed-in user of Query by Example. */
@Controller
@RequiresPrivilege({"_admin", "_report"})
public class QueryByExampleFavouriteController {

    private static final String LIST = "/oscarReport/RptByExamplesAllFavorites";

    private final QueryByExampleFavouriteService favourites;

    public QueryByExampleFavouriteController(QueryByExampleFavouriteService favourites) {
        this.favourites = favourites;
    }

    @GetOrPostMapping(LIST)
    public String list(LoggedInInfo user, Model model) {
        model.addAttribute("favorites", favourites.all(user.getLoggedInProviderNo()));
        return "oscarReport/RptByExamplesAllFavorites";
    }

    /**
     * Opens the editor and stores nothing. A query of the history can be longer than an address, so this is a POST.
     *
     * @param id       the favourite to change
     * @param newQuery without a favourite, the query to keep as a new one
     */
    @PostMapping("/oscarReport/RptByExamplesFavoriteEdit")
    public String edit(@RequestParam(required = false) Integer id, @RequestParam(defaultValue = "") String newQuery,
            LoggedInInfo user, Model model) {
        String providerNo = user.getLoggedInProviderNo();
        model.addAttribute("favorite", id != null ? favourites.own(providerNo, id)
                : new Favourite(null, favourites.nameOf(providerNo, newQuery).orElse(""), newQuery));
        return "oscarReport/RptByExamplesFavorite";
    }

    /** Stores the editor: a favourite that is there already with its number, a new one without. */
    @PostMapping(path = "/oscarReport/RptByExamplesFavorite", params = {"!newQuery", "!toDelete"})
    public String save(@RequestParam(required = false) Integer id, @RequestParam(defaultValue = "") String favoriteName,
            @RequestParam(defaultValue = "") String query, LoggedInInfo user) {
        if (id != null) {
            favourites.change(user.getLoggedInProviderNo(), id, favoriteName, query);
        } else {
            favourites.add(user.getLoggedInProviderNo(), favoriteName, query);
        }
        return "redirect:" + LIST;
    }

    @PostMapping("/oscarReport/RptByExamplesFavoriteDelete")
    public String delete(@RequestParam int id, LoggedInInfo user) {
        favourites.delete(user.getLoggedInProviderNo(), id);
        return "redirect:" + LIST;
    }
}
