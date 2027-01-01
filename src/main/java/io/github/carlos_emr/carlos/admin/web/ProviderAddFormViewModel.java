/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;

/**
 * Immutable page model for {@code WEB-INF/jsp/admin/provideraddarecordhtm.jsp}.
 *
 * @param submissionParamName String hidden input name for duplicate-submission protection
 * @param submissionToken     String issued single-use submission token
 * @param autoProviderNo      boolean whether provider numbers are assigned automatically
 * @param suggestedProviderNo String lowest unused positive numeric provider number
 * @param multisitesEnabled   boolean whether multisite assignments are shown
 * @param sites               List&lt;SiteOption&gt; active sites available to the administrator
 * @param supervisors         List&lt;SupervisorOption&gt; active billing providers eligible as supervisors
 * @param genders             List&lt;SelectOption&gt; gender dropdown choices
 * @param practitionerNoTypes List&lt;SelectOption&gt; active college type lookup items
 * @param rmaEnabled          boolean whether the default clinic NBR dropdown is shown
 * @param clinicNbrs          List&lt;SelectOption&gt; clinic NBR dropdown choices
 * @param billCenters         List&lt;BillCenterOption&gt; billing center choices
 * @since 2027-01-01
 */
public record ProviderAddFormViewModel(
        String submissionParamName,
        String submissionToken,
        boolean autoProviderNo,
        String suggestedProviderNo,
        boolean multisitesEnabled,
        List<SiteOption> sites,
        List<SupervisorOption> supervisors,
        List<SelectOption> genders,
        List<SelectOption> practitionerNoTypes,
        boolean rmaEnabled,
        List<SelectOption> clinicNbrs,
        List<BillCenterOption> billCenters) {

    /** Defensively copies all list components. */
    public ProviderAddFormViewModel {
        submissionParamName = submissionParamName == null ? "" : submissionParamName;
        submissionToken = submissionToken == null ? "" : submissionToken;
        suggestedProviderNo = suggestedProviderNo == null ? "" : suggestedProviderNo;
        sites = sites == null ? List.of() : List.copyOf(sites);
        supervisors = supervisors == null ? List.of() : List.copyOf(supervisors);
        genders = genders == null ? List.of() : List.copyOf(genders);
        practitionerNoTypes = practitionerNoTypes == null ? List.of() : List.copyOf(practitionerNoTypes);
        clinicNbrs = clinicNbrs == null ? List.of() : List.copyOf(clinicNbrs);
        billCenters = billCenters == null ? List.of() : List.copyOf(billCenters);
    }

    /**
     * One active site checkbox option.
     *
     * @param siteId Integer site identifier
     * @param name   String site display name
     */
    public record SiteOption(Integer siteId, String name) {
    }

    /**
     * One supervising provider option.
     *
     * @param providerNo  String provider identifier
     * @param displayName String formatted last and first name
     */
    public record SupervisorOption(String providerNo, String displayName) {
    }

    /**
     * One generic select option.
     *
     * @param code  String option value attribute
     * @param label String visible option text
     */
    public record SelectOption(String code, String label) {
    }

    /**
     * One billing center select option.
     *
     * @param code        String billing center code
     * @param label       String billing center description
     * @param preselected boolean whether this option matches the configured default
     */
    public record BillCenterOption(String code, String label, boolean preselected) {
    }
}
