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
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import io.github.carlos_emr.carlos.commn.model.Institution;

/** The form for one institution of the consultation directory. */
public record ConsultationInstitutionForm(String name, String address, String city, String province, String postal,
        String phone, String fax, String website, String email, String annotation) {

    static ConsultationInstitutionForm of(Institution institution) {
        return new ConsultationInstitutionForm(institution.getName(), institution.getAddress(), institution.getCity(),
                institution.getProvince(), institution.getPostal(), institution.getPhone(), institution.getFax(),
                institution.getWebsite(), institution.getEmail(), institution.getAnnotation());
    }

    /** The form for another institution. The note stays, because it is often the same for several. */
    ConsultationInstitutionForm forTheNextOne() {
        return new ConsultationInstitutionForm(null, null, null, null, null, null, null, null, null, annotation);
    }

    /** Everything but the phone numbers, which have checks and a history of their own. */
    void copyTo(Institution institution) {
        institution.setName(name);
        institution.setAddress(address);
        institution.setCity(city);
        institution.setProvince(province);
        institution.setPostal(postal);
        institution.setWebsite(website);
        institution.setEmail(email);
        institution.setAnnotation(annotation);
    }
}
