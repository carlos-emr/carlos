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
package io.github.carlos_emr.carlos.admin.web;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The record of a provider as the forms to add and to change one send it.
 *
 * @param provider_no      the number; where CARLOS chooses the numbers, only a placeholder for a new provider
 * @param dob              the date of birth, as {@code yyyy-MM-dd}
 * @param billcenter       the code of the billing centre
 * @param officialLastName with the two first names what the provider is called in official papers; only for a stored provider
 * @param sites            the ticked sites where the provider works; {@code null} if the form was sent without the list
 * @since 2026-12-31
 */
public record ProviderRecordForm(String provider_no, String last_name, String first_name, String provider_type, String specialty,
        String team, String sex, String dob, String address, String phone, String workphone, String email, String xml_p_pager,
        String xml_p_cell, String xml_p_phone2, String xml_p_fax, String ohip_no, String rma_no, String billing_no, String hso_no,
        String xml_p_specialty_code, String xml_p_billinggroup_no, String practitionerNoType, String practitionerNo,
        String status, String provider_activity, String supervisor, String billcenter, String officialFirstName,
        String officialSecondName, String officialLastName, String xml_p_nbr, String xml_p_slpusername, String xml_p_slppassword,
        List<Integer> sites) {

    public ProviderRecordForm {
        // A browser sends nothing for a box without a tick, so the page sends one empty value beside the boxes.
        sites = sites == null ? null : sites.stream().filter(Objects::nonNull).toList();
    }

    /** The ticked sites, or none if the form was sent without the list. */
    public List<Integer> workingSites() {
        return sites == null ? List.of() : sites;
    }

    /** The fields that the comments of a provider hold as elements of these names. A field that was not sent is left out. */
    public Map<String, String> commentElements() {
        Map<String, String> elements = new LinkedHashMap<>();
        elements.put("xml_p_pager", xml_p_pager);
        elements.put("xml_p_cell", xml_p_cell);
        elements.put("xml_p_phone2", xml_p_phone2);
        elements.put("xml_p_fax", xml_p_fax);
        elements.put("xml_p_specialty_code", xml_p_specialty_code);
        elements.put("xml_p_billinggroup_no", xml_p_billinggroup_no);
        elements.put("xml_p_nbr", xml_p_nbr);
        elements.put("xml_p_slpusername", xml_p_slpusername);
        elements.put("xml_p_slppassword", xml_p_slppassword);
        elements.values().removeIf(Objects::isNull);
        return elements;
    }
}
