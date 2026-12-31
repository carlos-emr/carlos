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
 * Modifications by CARLOS Contributors, 2026: rewritten from DemographicContactCreator.java.
 */

package io.github.carlos_emr.carlos.commn.web;

import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;

/**
 * The fields that the editors of a person and of a professional have in common.
 *
 * @param id the stored entry, {@code null} for a new one
 * @since 2026-12-29
 */
public record ContactForm(Integer id, String lastName, String firstName, String address, String address2, String city,
                          String province, String country, String postal, String residencePhone, String cellPhone,
                          String workPhone, String workPhoneExtension, String fax, String email, String note) {

    Contact toPerson() {
        return fill(new Contact());
    }

    ProfessionalContact toProfessional(ProfessionalContactForm details) {
        ProfessionalContact contact = fill(new ProfessionalContact());
        contact.setSpecialty(details.specialty());
        contact.setCpso(details.cpso());
        contact.setSystemId(details.systemId());
        return contact;
    }

    private <T extends Contact> T fill(T contact) {
        contact.setId(id);
        contact.setLastName(lastName);
        contact.setFirstName(firstName);
        contact.setAddress(address);
        contact.setAddress2(address2);
        contact.setCity(city);
        contact.setProvince(province);
        contact.setCountry(country);
        contact.setPostal(postal);
        contact.setResidencePhone(residencePhone);
        contact.setCellPhone(cellPhone);
        contact.setWorkPhone(workPhone);
        contact.setWorkPhoneExtension(workPhoneExtension);
        contact.setFax(fax);
        contact.setEmail(email);
        contact.setNote(note);
        return contact;
    }
}
