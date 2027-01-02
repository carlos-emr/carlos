/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

import java.util.List;

/**
 * View model for {@code WEB-INF/jsp/rx/ChooseDrug.jsp} and {@code WEB-INF/jsp/carlosrx/ChooseDrug.jsp}.
 *
 * @param demographicNo active authorised patient demographic id (empty when not set)
 * @param demoParam explicit requested demographic parameter echoed into hidden form inputs
 * @param rxActionPath {@code "rx"} or {@code "carlosrx"}
 * @param rxPopup whether the picker runs in popup card selection mode ({@code rx2=true})
 * @param searchNotSubmitted {@code true} when opened without search criteria
 * @param searchFailed {@code true} when DrugRef search reported an error
 * @param errorMessage error message from DrugRef when {@code searchFailed} is {@code true}
 * @param routeSearchEnabled whether {@code drugref_route_search=on} is configured
 * @param routes selectable route filter checkboxes
 * @param generics matching generic drugs
 * @param brands matching brand drugs
 * @param classes matching AHFS drug classes
 * @param hasResults {@code true} when at least one generic or brand match exists
 * @param drugInfoBaseUrl base URL for the local drug information page
 * @param searchDrugUrl URL for search navigation and form action
 * @param chooseDrugUrl URL for staging a chosen drug via POST
 * @since 2027-01-01
 */
public record RxChooseDrugViewModel(
        String demographicNo,
        String demoParam,
        String rxActionPath,
        boolean rxPopup,
        boolean searchNotSubmitted,
        boolean searchFailed,
        String errorMessage,
        boolean routeSearchEnabled,
        List<RouteOption> routes,
        List<DrugRow> generics,
        List<DrugRow> brands,
        List<DrugRow> classes,
        boolean hasResults,
        String drugInfoBaseUrl,
        String searchDrugUrl,
        String chooseDrugUrl) {

    /**
     * One route filter checkbox row.
     *
     * @param index zero-based checkbox index
     * @param inputId DOM id attribute for the checkbox
     * @param fieldName request parameter name ({@code route0}, ...)
     * @param label trimmed route label and value
     * @param checked whether the checkbox was submitted as selected
     */
    public record RouteOption(int index, String inputId, String fieldName, String label, boolean checked) {
    }

    /**
     * One row in the generic, brand, or class result list.
     *
     * @param pKey DrugRef product/ingredient key
     * @param fullName full product or class name
     * @param displayName truncated display name for generic column, or full name otherwise
     * @param altRow {@code true} for alternating shaded row background
     */
    public record DrugRow(String pKey, String fullName, String displayName, boolean altRow) {
    }
}
