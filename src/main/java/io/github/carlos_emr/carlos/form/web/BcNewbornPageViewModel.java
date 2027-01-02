/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.form.web;

import java.util.Map;

/**
 * Immutable view model rendered by the BC Newborn 2003 and BC Newborn 2008 form JSP pages.
 *
 * @param formClass     form class identifier ({@code BCNewBorn} or {@code BCNewBorn2008})
 * @param link          JSP filename posted back as {@code form_link}
 * @param pageKey       logical page name without extension (e.g., {@code formbcnewbornpg1})
 * @param demographicNo patient demographic ID
 * @param formId        saved form revision ID, or {@code 0} for a new record
 * @param providerNo    signed-in provider number posted back as {@code provider_no}
 * @param viewOnly      whether the page renders in read-only view mode ({@code view=1})
 * @param syncRequired  whether current demographic details differ from the stored snapshot
 * @param historyet     optional {@code historyet} request parameter value
 * @param resource      configured form resource URL (or default fallback)
 * @param projectHome   servlet context path without its leading slash
 * @param bcarHospital  configured {@code BCAR_hospital} default hospital name, or {@code null}
 * @param values        immutable map of stored form column values
 * @param settings      client-side configuration serialized via {@code carlos:forJsonAttribute}
 * @since 2027-01-02
 */
public record BcNewbornPageViewModel(
        String formClass,
        String link,
        String pageKey,
        int demographicNo,
        int formId,
        String providerNo,
        boolean viewOnly,
        boolean syncRequired,
        String historyet,
        String resource,
        String projectHome,
        String bcarHospital,
        Map<String, String> values,
        ClientSettings settings) {

    public BcNewbornPageViewModel {
        values = values == null ? Map.of() : Map.copyOf(values);
    }

    /**
     * Returns {@code "checked"} when the stored checkbox column is marked checked, otherwise {@code ""}.
     *
     * @param column String column key
     * @return String {@code "checked"} or {@code ""}
     */
    public String checked(String column) {
        return FormPageAssemblerSupport.checkedAttr(values, column);
    }

    /**
     * Current demographic snapshot copied into the header fields when the user clicks Synchronize.
     *
     * @param c_surname   current surname
     * @param c_givenName current given name
     * @param c_address   current street address
     * @param c_city      current city
     * @param c_province  current province
     * @param c_postal    current postal code
     * @param c_phone     current phone number
     */
    public record SyncData(
            String c_surname,
            String c_givenName,
            String c_address,
            String c_city,
            String c_province,
            String c_postal,
            String c_phone) {
    }

    /**
     * Client-side settings consumed by {@code /js/form/carlosBcNewborn.js}.
     *
     * @param pageKey  logical page name selecting validation and print rules
     * @param syncData current demographic values for Synchronize
     */
    public record ClientSettings(String pageKey, SyncData syncData) {
    }
}
