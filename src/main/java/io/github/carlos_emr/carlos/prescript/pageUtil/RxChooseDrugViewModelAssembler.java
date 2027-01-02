/**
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.prescript.data.RxDrugData;

/**
 * Assembles {@link RxChooseDrugViewModel} for {@code rx/ChooseDrug.jsp} and {@code carlosrx/ChooseDrug.jsp}.
 *
 * @since 2027-01-01
 */
public final class RxChooseDrugViewModelAssembler {

    private static final int MAX_GENERIC_NAME_LENGTH = 47;

    private RxChooseDrugViewModelAssembler() {
    }

    /**
     * Builds an immutable {@link RxChooseDrugViewModel} from the authorised Rx workspace and search result.
     *
     * @param request current HTTP request
     * @param bean authorised {@link RxSessionBean} for this patient
     * @param drugSearch drug lookup result, or {@code null} when unavailable or not yet submitted
     * @param demoParam explicit requested demographic parameter, or {@code null}
     * @param searchNotSubmitted {@code true} when no search parameters were submitted
     * @param carlosRx {@code true} for {@code /carlosrx/}, {@code false} for {@code /rx/}
     * @return immutable view model for the JSP
     */
    public static RxChooseDrugViewModel assemble(HttpServletRequest request, RxSessionBean bean,
            RxDrugData.DrugSearch drugSearch, String demoParam, boolean searchNotSubmitted, boolean carlosRx) {
        String actionPath = carlosRx ? "carlosrx" : "rx";
        String ctx = request.getContextPath();
        boolean rxPopup = "true".equals(request.getParameter("rx2"));
        String demographicNo = bean == null ? "" : String.valueOf(bean.getDemographicNo());
        String safeDemoParam = Objects.toString(demoParam, "");

        String configuredRoutes = Objects.toString(CarlosProperties.getInstance().getProperty("drugref_route"), "");
        String[] rawRoutes = ("Oral," + configuredRoutes).split(",");
        List<RxChooseDrugViewModel.RouteOption> routes = new ArrayList<>(rawRoutes.length);
        for (int j = 0; j < rawRoutes.length; j++) {
            String trimmed = rawRoutes[j].trim();
            routes.add(new RxChooseDrugViewModel.RouteOption(
                    j,
                    "rx-route-" + j,
                    "route" + j,
                    trimmed,
                    request.getParameter("route" + j) != null));
        }

        List<RxChooseDrugViewModel.DrugRow> generics = new ArrayList<>();
        List<RxChooseDrugViewModel.DrugRow> brands = new ArrayList<>();
        List<RxChooseDrugViewModel.DrugRow> classes = new ArrayList<>();
        boolean grey = false;
        if (drugSearch != null) {
            for (Object entry : safeList(drugSearch.getGen())) {
                if (entry instanceof RxDrugData.MinDrug drug) {
                    String name = Objects.toString(drug.name, "");
                    generics.add(new RxChooseDrugViewModel.DrugRow(
                            Objects.toString(drug.pKey, ""), name, truncate(name), grey));
                    grey = !grey;
                }
            }
            for (Object entry : safeList(drugSearch.getBrand())) {
                if (entry instanceof RxDrugData.MinDrug drug) {
                    String name = Objects.toString(drug.name, "");
                    brands.add(new RxChooseDrugViewModel.DrugRow(
                            Objects.toString(drug.pKey, ""), name, name, grey));
                    grey = !grey;
                }
            }
            boolean greyClass = false;
            for (Object entry : safeList(drugSearch.getAfhcClass())) {
                if (entry instanceof RxDrugData.MinDrug drug) {
                    String name = Objects.toString(drug.name, "");
                    classes.add(new RxChooseDrugViewModel.DrugRow(
                            Objects.toString(drug.pKey, ""), name, name, greyClass));
                    greyClass = !greyClass;
                }
            }
        }

        boolean failed = drugSearch != null && drugSearch.failed;
        String errorMessage = failed ? Objects.toString(drugSearch.errorMessage, "") : "";
        boolean routeSearchEnabled = "on".equals(CarlosProperties.getInstance().getProperty("drugref_route_search"));

        return new RxChooseDrugViewModel(
                demographicNo,
                safeDemoParam,
                actionPath,
                rxPopup,
                searchNotSubmitted,
                failed,
                errorMessage,
                routeSearchEnabled,
                List.copyOf(routes),
                List.copyOf(generics),
                List.copyOf(brands),
                List.copyOf(classes),
                !brands.isEmpty() || !generics.isEmpty(),
                ctx + "/" + actionPath + "/drugInfo",
                ctx + "/" + actionPath + "/searchDrug",
                ctx + "/" + actionPath + "/chooseDrug");
    }

    private static List<?> safeList(List<?> list) {
        return list == null ? List.of() : list;
    }

    private static String truncate(String name) {
        return name.length() > MAX_GENERIC_NAME_LENGTH ? name.substring(0, MAX_GENERIC_NAME_LENGTH) + "..." : name;
    }
}
