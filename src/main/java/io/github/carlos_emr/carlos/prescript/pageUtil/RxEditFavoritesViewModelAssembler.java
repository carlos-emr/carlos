/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.prescript.data.RxCodesData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;

/**
 * Assembles {@link RxEditFavoritesViewModel} for {@code EditFavorites2.jsp} under both {@code /rx}
 * and {@code /carlosrx}.
 *
 * @since 2027-01-01
 */
@Service
public class RxEditFavoritesViewModelAssembler {

    /**
     * Builds the view model for the editable favourites list.
     *
     * @param request HttpServletRequest current request carrying Rx patient context
     * @param basePath String route prefix ({@code "/rx"} or {@code "/carlosrx"})
     * @param carlosRx boolean {@code true} for the CARLOS Rx workspace
     * @return RxEditFavoritesViewModel immutable display state
     */
    public RxEditFavoritesViewModel assemble(HttpServletRequest request, String basePath, boolean carlosRx) {
        RxSessionBean bean = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "r");
        boolean sessionValid = bean != null && bean.isValid();
        int demographicNo = sessionValid ? bean.getDemographicNo() : 0;
        String chartContext = Objects.toString(ChartProgramContext.token(request), "");
        String contextPath = request.getContextPath();
        String favoriteGroupsUrl = contextPath + LocalAddress.of(basePath + "/favoriteGroups")
                .with("demographicNo", demographicNo);
        String searchDrugUrl = contextPath + LocalAddress.of(basePath + "/searchDrug")
                .with("demographicNo", demographicNo);
        String deleteFavoriteAction = contextPath + basePath + "/deleteFavorite";
        RxEditFavoritesViewModel.Settings settings = new RxEditFavoritesViewModel.Settings(
                contextPath + basePath + "/saveFavorite",
                searchDrugUrl,
                !carlosRx,
                "Please enter a favorite name.",
                "Incorrect entry in field Take Min.",
                "Incorrect entry in field Take Max.",
                "Incorrect entry in field Duration.",
                "Incorrect entry in field Quantity.",
                "Incorrect entry in field Repeat.",
                "Server Error ",
                "An error occurred while saving. Please refresh and try again.",
                "Are you sure you want to delete favorite: \n");

        if (!sessionValid) {
            return new RxEditFavoritesViewModel(false, 0, chartContext, favoriteGroupsUrl, searchDrugUrl,
                    deleteFavoriteAction, List.of(), settings);
        }

        RxPrescriptionData.Favorite[] favorites = new RxPrescriptionData().getFavorites(bean.getProviderNo());
        RxCodesData.FrequencyCode[] freqCodes = new RxCodesData().getFrequencyCodes();

        List<RxEditFavoritesViewModel.FavoriteRow> rows = new ArrayList<>(favorites.length);
        for (RxPrescriptionData.Favorite fav : favorites) {
            String special = fav.getSpecial();
            if (special == null || "null".equals(special)) {
                special = "";
            }
            rows.add(new RxEditFavoritesViewModel.FavoriteRow(
                    fav.getFavoriteId(),
                    Objects.toString(fav.getFavoriteName(), ""),
                    fav.usesCustomNameEditor(),
                    Objects.toString(fav.getBN(), ""),
                    Objects.toString(fav.getGN(), ""),
                    Objects.toString(fav.getCustomName(), ""),
                    Objects.toString(fav.getTakeMinString(), ""),
                    Objects.toString(fav.getTakeMaxString(), ""),
                    frequencyOptions(freqCodes, fav.getFrequencyCode()),
                    fav.getDuration() == null ? "" : fav.getDuration(),
                    durationUnitOptions(fav.getDurationUnit()),
                    Objects.toString(fav.getQuantityWithUnit(), ""),
                    RxUtil.recordedDispenseUnit(fav.getUnitName()) != null,
                    Objects.toString(fav.getRecordedRepeat(), ""),
                    fav.getNosubs(),
                    fav.getPrn(),
                    fav.getCustomInstr(),
                    special.trim()));
        }

        return new RxEditFavoritesViewModel(
                true,
                demographicNo,
                chartContext,
                favoriteGroupsUrl,
                searchDrugUrl,
                deleteFavoriteAction,
                rows,
                settings);
    }

    private static List<RxEditFavoritesViewModel.OptionItem> frequencyOptions(
            RxCodesData.FrequencyCode[] catalog, String savedFrequency) {
        List<RxEditFavoritesViewModel.OptionItem> options = new ArrayList<>();
        boolean blank = savedFrequency == null || savedFrequency.isBlank();
        boolean catalogued = !blank && Arrays.stream(catalog)
                .anyMatch(code -> savedFrequency.equals(code.getFreqCode()));
        if (blank) {
            options.add(new RxEditFavoritesViewModel.OptionItem("", "", true));
        } else if (!catalogued) {
            options.add(new RxEditFavoritesViewModel.OptionItem(savedFrequency, savedFrequency, true));
        }
        for (RxCodesData.FrequencyCode code : catalog) {
            String freqCode = code.getFreqCode();
            options.add(new RxEditFavoritesViewModel.OptionItem(
                    freqCode, freqCode, !blank && freqCode != null && !freqCode.isBlank() && freqCode.equals(savedFrequency)));
        }
        return options;
    }

    private static List<RxEditFavoritesViewModel.OptionItem> durationUnitOptions(String savedUnit) {
        List<RxEditFavoritesViewModel.OptionItem> options = new ArrayList<>(4);
        if (!"D".equals(savedUnit) && !"W".equals(savedUnit) && !"M".equals(savedUnit)) {
            String displayUnit = Objects.toString(savedUnit, "");
            options.add(new RxEditFavoritesViewModel.OptionItem(displayUnit, displayUnit, true));
        }
        options.add(new RxEditFavoritesViewModel.OptionItem("D", "Day(s)", "D".equals(savedUnit)));
        options.add(new RxEditFavoritesViewModel.OptionItem("W", "Week(s)", "W".equals(savedUnit)));
        options.add(new RxEditFavoritesViewModel.OptionItem("M", "Month(s)", "M".equals(savedUnit)));
        return options;
    }
}
