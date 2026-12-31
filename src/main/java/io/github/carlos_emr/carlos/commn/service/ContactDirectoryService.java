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
 * Modifications made by CARLOS Contributors in 2026: retain unknown contact consent through edits.
 */
package io.github.carlos_emr.carlos.commn.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.ContactSpecialty;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.utility.ContactIds;
import io.github.carlos_emr.carlos.utility.DemographicContactCreator;

/** Searches the clinic's contact directory, and names the contacts linked to a patient. */
@Service
public class ContactDirectoryService {
    private final ContactDao contactDao;
    private final ProfessionalContactDao proContactDao;
    private final DemographicContactDao demographicContactDao;
    private final DemographicDao demographicDao;
    private final ProviderDao providerDao;
    private final ProfessionalSpecialistDao professionalSpecialistDao;
    private final ContactSpecialtyDao contactSpecialtyDao;

    public ContactDirectoryService(ContactDao contactDao, ProfessionalContactDao proContactDao,
            DemographicContactDao demographicContactDao, DemographicDao demographicDao,
            ProviderDao providerDao, ProfessionalSpecialistDao professionalSpecialistDao,
            ContactSpecialtyDao contactSpecialtyDao) {
        this.contactDao = contactDao;
        this.proContactDao = proContactDao;
        this.demographicContactDao = demographicContactDao;
        this.demographicDao = demographicDao;
        this.providerDao = providerDao;
        this.professionalSpecialistDao = professionalSpecialistDao;
        this.contactSpecialtyDao = contactSpecialtyDao;
    }

    /**
     * Return a list of of all the contacts in Oscar's database.
     * Contact, Professional Contact, and Professional Specialists
     */
    public List<Contact> searchAllContacts(String searchMode, String orderBy, String keyword) {
        List<Contact> contacts = new ArrayList<Contact>();
        List<ProfessionalSpecialist> professionalSpecialistContact = switch (StringUtils.defaultString(searchMode)) {
            case "workPhone", "residencePhone", "cellPhone", "fax" ->
                    professionalSpecialistDao.findByContactNumber(searchMode, keyword);
            default -> professionalSpecialistDao.search(keyword);
        };

        // if there is a future in adding personal contacts.
        // contacts.addAll( contactDao.search(searchMode, orderBy, keyword) );
        contacts.addAll(proContactDao.search(searchMode, orderBy, keyword));
        contacts.addAll(DemographicContactCreator.buildContact(professionalSpecialistContact));

        Collections.sort(contacts, DemographicContactCreator.byLastName);

        return contacts;
    }

    /** The persons whose last name begins with the text; "last name, first name" asks for the beginning of both. */
    public List<Contact> searchContacts(String name) {
        return contactDao.search("search_name", "lastName,firstName", name);
    }

    /** The external professionals, searched as {@link #searchContacts(String)} searches the persons. */
    public List<ProfessionalContact> searchProContacts(String name) {
        return proContactDao.search("search_name", "lastName,firstName", name);
    }

    public List<ProfessionalSpecialist> searchProfessionalSpecialists(String name) {
        return professionalSpecialistDao.search(name);
    }

    /**
     * use DemographicManager.getDemographicContacts
     */
    @Deprecated
    public List<DemographicContact> getDemographicContacts(Demographic demographic, String category) {
        List<DemographicContact> contacts = demographicContactDao.findByDemographicNoAndCategory(demographic.getDemographicNo(), category);
        return fillContactNames(contacts);
    }

    /**
     * Use io.github.carlos_emr.carlos.managers.DemographicManager getHealthCareTeam
     */
    @Deprecated
    public List<DemographicContact> fillContactNames(List<DemographicContact> contacts) {

        if (contacts == null) return List.of();
        for (DemographicContact c : contacts) {
            if (c == null) continue;
            Integer contactId = ContactIds.numeric(c.getContactId());
            ProfessionalSpecialist specialist = c.getType() == DemographicContact.TYPE_PROFESSIONALSPECIALIST
                    && contactId != null ? professionalSpecialistDao.find(contactId.intValue()) : null;
            Integer role = ContactIds.numeric(c.getRole());
            if (role != null) {
                // The role chosen for this patient decides: the directory may record another specialty.
                ContactSpecialty specialty = contactSpecialtyDao.find(role.intValue());
                /*
                 * Try to recover if the specialty is null,
                 * then set it to unknown if nothing could be found.
                 *
                 * First look in the contact info for a specialty.
                 */
                if (specialist != null && (specialty == null || "UNKNOWN".equals(specialty.getSpecialty()))) {
                    Integer specialtyType = ContactIds.numeric(specialist.getSpecialtyType());
                    ContactSpecialty recorded = specialtyType == null ? null : contactSpecialtyDao.find(specialtyType.intValue());
                    if (recorded != null) specialty = recorded;
                }

                /*
                 * Try to set "UNKNOWN" if that fails.
                 */
                if (specialty == null) {
                    specialty = contactSpecialtyDao.findBySpecialty("UNKNOWN");
                }

                /*
                 * use a text value as a last resort.
                 */
                if (specialty == null) {
                    c.setRole("UNKNOWN");
                } else {
                    c.setRole(specialty.getSpecialty());
                }

            }

            c.setDetails(null);
            c.setContactName("Error: Contact Support");
            if (c.getType() == DemographicContact.TYPE_PROVIDER) {
                Provider provider = StringUtils.isBlank(c.getContactId()) ? null : providerDao.getProvider(c.getContactId());
                String providerFormattedName = provider == null ? null : provider.getFormattedName();
                if (StringUtils.isNotBlank(providerFormattedName)) c.setContactName(providerFormattedName);
                Contact contact = new ProfessionalContact();
                contact.setWorkPhone("internal");
                contact.setFax("internal");
                c.setDetails(contact);
            } else if (contactId != null && c.getType() == DemographicContact.TYPE_DEMOGRAPHIC) {
                Demographic patient = demographicDao.getClientByDemographicNo(contactId);
                if (patient != null) c.setContactName(patient.getFormattedName());
            } else if (contactId != null && c.getType() == DemographicContact.TYPE_CONTACT) {
                Contact contact = contactDao.find(contactId.intValue());
                if (contact != null) {
                    c.setContactName(contact.getFormattedName());
                    c.setDetails(contact);
                }
            } else if (specialist != null) {
                c.setContactName(specialist.getFormattedName());
                c.setDetails(DemographicContactCreator.buildContact(specialist));
            }
        }

        return contacts;
    }
}
