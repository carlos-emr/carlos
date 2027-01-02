/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.prescript.web;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.managers.RxFavoriteCopyService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * The page on which a prescriber shares their favourites and copies those that others share. Both changes concern only
 * the prescriber who is signed in; afterwards the page stands at its own address, so that opening it again repeats
 * nothing.
 */
@Controller
@RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
public class CopyFavoritesController {

    private static final int MOST_COPIES = 10_000;

    private final RxFavoriteCopyService favorites;
    private final CopyFavoritesViewModelAssembler viewModelAssembler;

    public CopyFavoritesController(RxFavoriteCopyService favorites,
            CopyFavoritesViewModelAssembler viewModelAssembler) {
        this.favorites = favorites;
        this.viewModelAssembler = viewModelAssembler;
    }

    /**
     * @param source whose favourites are offered; empty until one is chosen
     * @param copied how many have just been copied
     */
    @GetOrPostMapping("/rx/copyFavorite")
    public String show(@RequestParam(name = "ddl_provider", defaultValue = "") String source,
            @RequestParam(required = false) Integer copied, LoggedInInfo user, HttpServletRequest request,
            Model model) {
        addOffer(source, copied, user, request, "/rx", model);
        return "rx/CopyFavorites2";
    }

    /** The same for the pages of CARLOS Rx. */
    @GetOrPostMapping("/carlosrx/copyFavorite")
    public String showInCarlosRx(@RequestParam(name = "ddl_provider", defaultValue = "") String source,
            @RequestParam(required = false) Integer copied, LoggedInInfo user, HttpServletRequest request,
            Model model) {
        addOffer(source, copied, user, request, "/carlosrx", model);
        return "carlosrx/CopyFavorites2";
    }

    private void addOffer(String source, Integer copied, LoggedInInfo user, HttpServletRequest request,
            String basePath, Model model) {
        String selectedSource = source.strip();
        RxFavoriteCopyService.Offer offer = favorites.offer(user.getLoggedInProviderNo(), selectedSource);
        model.addAttribute("providerNo", user.getLoggedInProviderNo());
        model.addAttribute("copyProviderNo", selectedSource);
        model.addAttribute("copyFavorites", offer.favorites());
        model.addAttribute("sharedProviders", offer.providers());
        model.addAttribute("shareFavorites", offer.shared());
        model.addAttribute("copiedFavoritesCount", copied);
        model.addAttribute("page", viewModelAssembler.assemble(
                user.getLoggedInProviderNo(), selectedSource, copied, offer, request, basePath));
    }

    @PostMapping("/rx/copySelectedFavorites")
    public String copy(@RequestParam("ddl_provider") String source, @RequestParam List<Integer> favoriteIds,
            LoggedInInfo user, HttpServletRequest request) {
        int copied = copySelected(source.strip(), favoriteIds, user, request);
        return "redirect:" + page("/rx/copyFavorite", request).with("ddl_provider", source.strip()).with("copied", copied);
    }

    /** The same for the pages of CARLOS Rx. */
    @PostMapping("/carlosrx/copySelectedFavorites")
    public String copyInCarlosRx(@RequestParam("ddl_provider") String source, @RequestParam List<Integer> favoriteIds,
            LoggedInInfo user, HttpServletRequest request) {
        int copied = copySelected(source.strip(), favoriteIds, user, request);
        return "redirect:" + page("/carlosrx/copyFavorite", request).with("ddl_provider", source.strip())
                .with("copied", copied);
    }

    private int copySelected(String source, List<Integer> favoriteIds, LoggedInInfo user, HttpServletRequest request) {
        requireOwnDestination(user, request);
        // An empty field is read as a missing number.
        if (source.isEmpty() || favoriteIds.isEmpty() || favoriteIds.contains(null) || favoriteIds.size() > MOST_COPIES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return favorites.copy(source, user.getLoggedInProviderNo(), favoriteIds);
    }

    /**
     * @param share  1 if other prescribers may copy the favourites, 0 if not
     * @param source whose favourites are selected on the page, if any
     */
    @PostMapping("/rx/saveFavoriteSharing")
    public String saveSharing(@RequestParam("rb_share") String share,
            @RequestParam(name = "ddl_provider", defaultValue = "") String source,
            LoggedInInfo user, HttpServletRequest request) {
        store(share, user, request);
        return "redirect:" + page("/rx/copyFavorite", request)
                .withOptional("ddl_provider", source.isBlank() ? null : source.strip());
    }

    /** The same for the pages of CARLOS Rx. */
    @PostMapping("/carlosrx/saveFavoriteSharing")
    public String saveSharingInCarlosRx(@RequestParam("rb_share") String share,
            @RequestParam(name = "ddl_provider", defaultValue = "") String source,
            LoggedInInfo user, HttpServletRequest request) {
        store(share, user, request);
        return "redirect:" + page("/carlosrx/copyFavorite", request)
                .withOptional("ddl_provider", source.isBlank() ? null : source.strip());
    }

    private void store(String share, LoggedInInfo user, HttpServletRequest request) {
        requireOwnDestination(user, request);
        if (!"0".equals(share) && !"1".equals(share)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        favorites.share(user.getLoggedInProviderNo(), "1".equals(share));
    }

    /** Only the signed-in prescriber's own favourites change. A request that names somebody else is refused. */
    private static void requireOwnDestination(LoggedInInfo user, HttpServletRequest request) {
        for (String field : List.of("providerNo", "userProviderNo")) {
            String[] named = request.getParameterValues(field);
            if (named != null && !Stream.of(named).allMatch(user.getLoggedInProviderNo()::equals)) {
                throw new SecurityException("missing required sec object (_rx)");
            }
        }
    }

    private static LocalAddress page(String address, HttpServletRequest request) {
        return LocalAddress.of(address).withOptional("demographicNo", request.getParameter("demographicNo"))
                .withOptional("chartContext", ChartProgramContext.token(request));
    }
}
