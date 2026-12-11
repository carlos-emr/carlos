/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.webserv.rest.conversion;

import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicContactFewTo1;
import org.springframework.stereotype.Component;

@Component
public class DemographicContactFewConverter {

    public DemographicContactFewTo1 getAsTransferObject(DemographicContact d, Object obj) throws ConversionException {
        return getAsTransferObject(d, obj, null, null);
    }

    public DemographicContactFewTo1 getAsTransferObject(DemographicContact d, Object obj,
                                                        String preferred, String cell) throws ConversionException {
        DemographicContactFewTo1 t = new DemographicContactFewTo1();

        t.setRole(d.getRole());
        t.setEc(d.getEc());
        t.setSdm(d.getSdm());
        t.setCategory(d.getCategory());

        if (d.getType() == DemographicContact.TYPE_DEMOGRAPHIC) {
            Demographic demographic = (Demographic) obj;
            t.setFirstName(demographic.getFirstName());
            t.setLastName(demographic.getLastName());

            String home = demographic.getPhone();
            String work = demographic.getPhone2();
            String selected = switch (preferred == null ? "" : preferred) {
                case "home" -> home;
                case "work" -> work;
                case "cell" -> cell;
                default -> null;
            };
            if (!hasPhone(selected)) {
                if (preferred == null && markedNumber(home) != null) selected = home;
                else if (preferred == null && markedNumber(work) != null) selected = work;
                else if (preferred == null && markedNumber(cell) != null) selected = cell;
                else selected = hasPhone(home) ? home : hasPhone(work) ? work : cell;
            }
            String unmarked = markedNumber(selected);
            t.setPhone(unmarked != null ? unmarked : selected == null ? "" : selected);
        } else if (d.getType() == DemographicContact.TYPE_PROVIDER) {
            Provider provider = (Provider) obj;
            t.setFirstName(provider.getFirstName());
            t.setLastName(provider.getLastName());
            t.setPhone(provider.getPhone());
        } else if (d.getType() == DemographicContact.TYPE_PROFESSIONALSPECIALIST) {
            ProfessionalSpecialist specialist = (ProfessionalSpecialist) obj;
            t.setFirstName(specialist.getFirstName());
            t.setLastName(specialist.getLastName());
            t.setPhone(specialist.getPhoneNumber());
        } else if (d.getType() == DemographicContact.TYPE_CONTACT) {
            Contact contact = (Contact) obj;
            t.setFirstName(contact.getFirstName());
            t.setLastName(contact.getLastName());
            if (contact.getResidencePhone() != null) t.setPhone(contact.getResidencePhone());
            else if (contact.getWorkPhone() != null) t.setPhone(contact.getWorkPhone());
            else if (contact.getCellPhone() != null) t.setPhone(contact.getCellPhone());
        }
        return t;
    }

    private static boolean hasPhone(String phone) {
        return phone != null && !phone.isBlank();
    }

    private static String markedNumber(String phone) {
        if (!hasPhone(phone) || phone.indexOf('*') < 0) return null;
        var reading = io.github.carlos_emr.carlos.phone.PhoneNumberParser.read(phone,
                io.github.carlos_emr.carlos.phone.PhoneReadContext.of(
                        io.github.carlos_emr.carlos.phone.PhoneFieldKind.PATIENT_PHONE,
                        io.github.carlos_emr.carlos.phone.PhoneRoute.FORM));
        return reading.markedPreferred() ? reading.number().toString() : null;
    }
}
