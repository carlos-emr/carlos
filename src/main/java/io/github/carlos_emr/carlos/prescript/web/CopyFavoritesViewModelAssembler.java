/*
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.prescript.web;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.model.Favorites;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.RxFavoriteCopyService;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import io.github.carlos_emr.carlos.utility.DoseText;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

/**
 * Assembles {@link CopyFavoritesViewModel} from {@link RxFavoriteCopyService.Offer} and
 * {@link ProviderDao} so {@code CopyFavorites2.jsp} requires no scriptlets or bean lookups.
 *
 * @since 2027-01-01
 */
@Service
public class CopyFavoritesViewModelAssembler {

    private final ProviderDao providerDao;

    /**
     * Creates a new assembler.
     *
     * @param providerDao ProviderDao used to format sharing provider names
     */
    public CopyFavoritesViewModelAssembler(ProviderDao providerDao) {
        this.providerDao = providerDao;
    }

    /**
     * Builds the view model for the copy-favourites page.
     *
     * @param providerNo String signed-in provider number
     * @param source String selected sharing provider number (already stripped)
     * @param copied Integer optional count of favourites just copied
     * @param offer RxFavoriteCopyService.Offer authorized offer from the copy service
     * @param request HttpServletRequest current request carrying Rx patient context
     * @param basePath String route prefix ({@code "/rx"} or {@code "/carlosrx"})
     * @return CopyFavoritesViewModel immutable display state
     */
    public CopyFavoritesViewModel assemble(String providerNo, String source, Integer copied,
            RxFavoriteCopyService.Offer offer, HttpServletRequest request, String basePath) {
        RxSessionBean bean = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "r");
        boolean sessionValid = bean != null && bean.isValid();
        int demographicNo = sessionValid ? bean.getDemographicNo() : 0;

        String contextPath = request.getContextPath();
        String searchDrugUrl = contextPath + LocalAddress.of(basePath + "/searchDrug")
                .with("demographicNo", demographicNo);
        String copyFavoriteAction = contextPath + basePath + "/copyFavorite";
        String saveSharingAction = contextPath + basePath + "/saveFavoriteSharing";
        String copySelectedAction = contextPath + basePath + "/copySelectedFavorites";

        if (!sessionValid) {
            return new CopyFavoritesViewModel(false, 0, source, offer.shared(), copied,
                    List.of(), List.of(), searchDrugUrl, copyFavoriteAction, saveSharingAction, copySelectedAction);
        }

        List<CopyFavoritesViewModel.ProviderOption> providers = new ArrayList<>();
        if (offer.providers() != null) {
            for (String sharedProviderNo : offer.providers()) {
                if (sharedProviderNo == null || sharedProviderNo.equals(providerNo)) {
                    continue;
                }
                Provider sharedProvider = providerDao.getProvider(sharedProviderNo);
                if (sharedProvider == null) {
                    continue;
                }
                providers.add(new CopyFavoritesViewModel.ProviderOption(
                        sharedProviderNo,
                        sharedProvider.getFormattedName(),
                        sharedProviderNo.equals(source)));
            }
        }

        List<CopyFavoritesViewModel.FavoriteRow> rows = new ArrayList<>();
        if (offer.favorites() != null) {
            for (Favorites fav : offer.favorites()) {
                boolean isCustom = StringUtils.isBlank(fav.getBn()) && StringUtils.isNotBlank(fav.getCustomName());
                // favorites.takemin and takemax are single-precision columns; narrow before DoseText (#6185).
                rows.add(new CopyFavoritesViewModel.FavoriteRow(
                        fav.getId() == null ? 0 : fav.getId(),
                        fav.getFavoriteName(),
                        isCustom ? fav.getCustomName() : fav.getBn(),
                        fav.getGn(),
                        DoseText.of((float) fav.getTakeMin()),
                        DoseText.of((float) fav.getTakeMax()),
                        fav.getSpecial()));
            }
        }

        return new CopyFavoritesViewModel(
                true,
                demographicNo,
                source,
                offer.shared(),
                copied,
                providers,
                rows,
                searchDrugUrl,
                copyFavoriteAction,
                saveSharingAction,
                copySelectedAction);
    }
}
