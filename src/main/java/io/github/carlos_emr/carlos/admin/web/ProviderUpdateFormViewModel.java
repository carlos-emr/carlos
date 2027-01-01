/*
 * SPDX-License-Identifier: GPL-3.0-or-later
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
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;

/**
 * View model for {@code WEB-INF/jsp/admin/providerupdateprovider.jsp}.
 *
 * @param found                boolean whether the requested provider exists
 * @param providerNo           String provider identifier
 * @param lastName             String last name
 * @param firstName            String first name
 * @param multisitesEnabled    boolean whether multisite assignments are rendered
 * @param sites                List&lt;SiteOption&gt; active sites with checked and disabled flags
 * @param providerType         String stored provider type (empty string when unset)
 * @param providerTypeOptions  List&lt;SelectOption&gt; standard types plus stored unlisted type if needed
 * @param resident             boolean whether the provider type is {@code resident}
 * @param supervisors          List&lt;SelectOption&gt; billing providers selectable as supervisor
 * @param specialty            String specialty text
 * @param team                 String team text
 * @param sexOptions           List&lt;SelectOption&gt; sex choices
 * @param dob                  String date of birth formatted as {@code yyyy-MM-dd}
 * @param address              String street address
 * @param phone                String home phone
 * @param workPhone            String work phone
 * @param email                String email address
 * @param pager                String pager XML comment field
 * @param cell                 String cell XML comment field
 * @param phone2               String alternate phone XML comment field
 * @param fax                  String fax XML comment field
 * @param ohipNo               String OHIP / MSP number
 * @param rmaNo                String third-party billing number
 * @param billingNo            String billing number
 * @param hsoNo                String alternate billing number
 * @param activeStatus         boolean whether status equals {@code "1"}
 * @param specialtyCode        String specialty code XML comment field
 * @param billingGroupNo       String normalized 4-character billing group number or empty string
 * @param lookupListAvailable  boolean whether the {@code practitionerNoType} lookup list exists
 * @param practitionerTypes    List&lt;PractitionerTypeOption&gt; active types plus stored retired type
 * @param practitionerNo       String college identifier
 * @param officialFirstName    String official first name property
 * @param officialSecondName   String official second name property
 * @param officialLastName     String official last name property
 * @param rmaEnabled           boolean whether default clinic NBR selector is shown
 * @param clinicNbrs           List&lt;SelectOption&gt; clinic NBR options
 * @param billCenters          List&lt;SelectOption&gt; billing centre options
 * @param slpUsername          String self-learning username XML comment field
 * @param slpPassword          String self-learning password XML comment field
 * @param signedConfidentiality String confidentiality signature date/text
 * @param settings             Settings client-side validation messages
 * @since 2027-01-01
 */
public record ProviderUpdateFormViewModel(
        boolean found,
        String providerNo,
        String lastName,
        String firstName,
        boolean multisitesEnabled,
        List<SiteOption> sites,
        String providerType,
        List<SelectOption> providerTypeOptions,
        boolean resident,
        List<SelectOption> supervisors,
        String specialty,
        String team,
        List<SelectOption> sexOptions,
        String dob,
        String address,
        String phone,
        String workPhone,
        String email,
        String pager,
        String cell,
        String phone2,
        String fax,
        String ohipNo,
        String rmaNo,
        String billingNo,
        String hsoNo,
        boolean activeStatus,
        String specialtyCode,
        String billingGroupNo,
        boolean lookupListAvailable,
        List<PractitionerTypeOption> practitionerTypes,
        String practitionerNo,
        String officialFirstName,
        String officialSecondName,
        String officialLastName,
        boolean rmaEnabled,
        List<SelectOption> clinicNbrs,
        List<SelectOption> billCenters,
        String slpUsername,
        String slpPassword,
        String signedConfidentiality,
        Settings settings) {

    /** Defensively copies all option lists. */
    public ProviderUpdateFormViewModel {
        sites = sites == null ? List.of() : List.copyOf(sites);
        providerTypeOptions = providerTypeOptions == null ? List.of() : List.copyOf(providerTypeOptions);
        supervisors = supervisors == null ? List.of() : List.copyOf(supervisors);
        sexOptions = sexOptions == null ? List.of() : List.copyOf(sexOptions);
        practitionerTypes = practitionerTypes == null ? List.of() : List.copyOf(practitionerTypes);
        clinicNbrs = clinicNbrs == null ? List.of() : List.copyOf(clinicNbrs);
        billCenters = billCenters == null ? List.of() : List.copyOf(billCenters);
    }

    /**
     * Generic select option projection.
     *
     * @param optionValue String submitted option value
     * @param label       String displayed option label
     * @param selected    boolean whether this option is preselected
     */
    public record SelectOption(String optionValue, String label, boolean selected) {
    }

    /**
     * Active site checkbox option.
     *
     * @param siteId   String site identifier
     * @param siteName String site display name
     * @param checked  boolean whether the provider is assigned to this site
     * @param disabled boolean whether the administrator lacks access to toggle this site
     */
    public record SiteOption(String siteId, String siteName, boolean checked, boolean disabled) {
    }

    /**
     * Practitioner number type option preserving a stored retired choice.
     *
     * @param optionValue String option code
     * @param label       String option display text
     * @param selected    boolean whether currently stored on this provider
     * @param retired     boolean whether the lookup list item is inactive
     */
    public record PractitionerTypeOption(String optionValue, String label, boolean selected, boolean retired) {
    }

    /**
     * Client-side configuration serialized via {@code carlos:forJsonAttribute}.
     *
     * @param inputKeyword      String localized missing required field message
     * @param chooseCollegeType String localized missing college type message
     */
    public record Settings(String inputKeyword, String chooseCollegeType) {
    }
}
