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
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.carlos.commn.model.*;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao;
import io.github.carlos_emr.carlos.commn.dao.CtlRelationshipsDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * this class contains the utility methods for creating generic Contact objects and adds these
 * objects to a DemographicContact object as contact details.
 * This is a little backwards in order to combine several contact systems into one. Eventually
 * we could live without this class.
 */
public class DemographicContactCreator {

    static Logger logger = MiscUtils.getLogger();

    public static List<DemographicContact> addContactDetailsToDemographicContact(
            List<DemographicContact> demographicContactList, ContactDao contactDao,
            ContactSpecialtyDao contactSpecialtyDao, CtlRelationshipsDao ctlRelationshipsDao,
            ProviderDao providerDao, ProfessionalSpecialistDao professionalSpecialistDao) {
        return fillContactNames(demographicContactList, contactDao, contactSpecialtyDao, ctlRelationshipsDao,
                providerDao, professionalSpecialistDao);
    }

    public static DemographicContact addContactDetailsToDemographicContact(
            DemographicContact demographicContact, ContactDao contactDao,
            ContactSpecialtyDao contactSpecialtyDao, CtlRelationshipsDao ctlRelationshipsDao,
            ProviderDao providerDao, ProfessionalSpecialistDao professionalSpecialistDao) {
        return fillContactName(demographicContact, contactDao, contactSpecialtyDao, ctlRelationshipsDao,
                providerDao, professionalSpecialistDao);
    }

    private static List<DemographicContact> fillContactNames(
            List<DemographicContact> demographicContacts, ContactDao contactDao,
            ContactSpecialtyDao contactSpecialtyDao, CtlRelationshipsDao ctlRelationshipsDao,
            ProviderDao providerDao, ProfessionalSpecialistDao professionalSpecialistDao) {

        if (demographicContacts == null || demographicContacts.size() < 1) {
            return demographicContacts;
        }

        for (DemographicContact demographicContact : demographicContacts) {
            fillContactName(demographicContact, contactDao, contactSpecialtyDao, ctlRelationshipsDao,
                    providerDao, professionalSpecialistDao);
        }

        return demographicContacts;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static DemographicContact fillContactName(
            DemographicContact demographicContact, ContactDao contactDao,
            ContactSpecialtyDao contactSpecialtyDao, CtlRelationshipsDao ctlRelationshipsDao,
            ProviderDao providerDao, ProfessionalSpecialistDao professionalSpecialistDao) {
        if (demographicContact == null) {
            return demographicContact;
        }
        Provider provider;
        Contact contact;
        ProfessionalSpecialist professionalSpecialist;
        ContactSpecialty specialty;
        CtlRelationships contactRelationship;
        String providerFormattedName = "";
        String demographicContactRole = demographicContact.getRole();
        Integer roleid = null;

        if (!StringUtils.isBlank(demographicContactRole)) {
            demographicContactRole = demographicContactRole.trim();

            if (StringUtils.isNumeric(demographicContactRole)) {
                roleid = toInteger(demographicContactRole, "HealthCareTeamCreator.fillContactName");
            }
        }

        if (roleid != null) {
            if (DemographicContact.CATEGORY_PROFESSIONAL.equalsIgnoreCase(demographicContact.getCategory())) {
                specialty = contactSpecialtyDao.find(roleid);
                if (specialty != null) {
                    demographicContactRole = specialty.getSpecialty();
                }

            } else if (DemographicContact.CATEGORY_PERSONAL.equalsIgnoreCase(demographicContact.getCategory())) {
                contactRelationship = ctlRelationshipsDao.find(roleid);
                if (contactRelationship != null) {
                    demographicContactRole = contactRelationship.getValue();
                }
            }
        }

        if (demographicContactRole != null) {
            demographicContact.setRole(demographicContactRole);
        } else {
            demographicContact.setRole("");
        }

        if (demographicContact.getType() == DemographicContact.TYPE_PROVIDER) {
            provider = providerDao.getProvider(demographicContact.getContactId());
            if (provider != null) {
                providerFormattedName = provider.getFormattedName();
            }
            if (StringUtils.isBlank(providerFormattedName)) {
                providerFormattedName = "Error: Contact Support";
                logger.error("Formatted name for provder was not avaialable. Contact number: " + demographicContact.getContactId());
            }
            demographicContact.setContactName(providerFormattedName);
            contact = new ProfessionalContact();
            contact.setWorkPhone("internal");
            contact.setFax("internal");
            demographicContact.setDetails(contact);
        }

        // A link whose target row is gone keeps no details rather than failing the whole team
        // list (every page that shows the team, the consultation request included); callers
        // already treat a member without ProfessionalContact details as not contactable. The
        // name and details are cleared, not just left unset: DemographicManager enriches the
        // same instance again (MRP, member-by-role), and a row removed in between must not
        // leave the first lookup's values behind.
        if (demographicContact.getType() == DemographicContact.TYPE_CONTACT) {
            Integer id = ContactIds.numeric(demographicContact.getContactId());
            contact = id == null ? null : contactDao.find(id.intValue());
            if (contact == null) {
                logger.warn("Health care team link {} names a contact that no longer exists",
                        () -> LogSafe.sanitizeObject(demographicContact.getId()));
                demographicContact.setContactName(null);
                demographicContact.setDetails(null);
            } else {
                demographicContact.setContactName(contact.getFormattedName());
                demographicContact.setDetails(contact);
            }
        }

        if (demographicContact.getType() == DemographicContact.TYPE_PROFESSIONALSPECIALIST) {
            Integer id = ContactIds.numeric(demographicContact.getContactId());
            professionalSpecialist = id == null ? null : professionalSpecialistDao.find(id.intValue());
            if (professionalSpecialist == null) {
                logger.warn("Health care team link {} names a directory specialist that no longer exists",
                        () -> LogSafe.sanitizeObject(demographicContact.getId()));
                demographicContact.setContactName(null);
                demographicContact.setDetails(null);
            } else {
                demographicContact.setContactName(professionalSpecialist.getFormattedName());
                contact = buildContact(professionalSpecialist);
                // buildContact always reports a live contact; carry the directory row's own flag
                // so a deleted specialist is not offered as a consultant the save then refuses
                // (ConsultationHealthCareTeamViewModel, issue #6202).
                contact.setDeleted(professionalSpecialist.isDeleted());
                demographicContact.setDetails(contact);
            }
        }

        return demographicContact;
    }

    public static final List<Contact> buildContact(final List<?> contact) {
        List<Contact> contactlist = new ArrayList<Contact>();
        Contact contactitem;
        Iterator<?> contactiterator = contact.iterator();
        while (contactiterator.hasNext()) {
            contactitem = buildContact(contactiterator.next());
            contactlist.add(contactitem);
        }
        return contactlist;
    }

    /**
     * Return a generic Contact class from any other class of
     * contact.
     *
     * @return
     */
    public static final Contact buildContact(final Object contactobject) {
        ProfessionalContact contact = new ProfessionalContact();

        Integer id = null;
        String systemId = "";
        String firstName = "";
        String lastName = "";
        String address = "";
        String address2 = "";
        String city = "";
        String country = "";
        String postal = "";
        String province = "";
        boolean deleted = false;
        String cellPhone = "-";
        String workPhone = "";
        String email = "";
        String residencePhone = "";
        String fax = "";
        String specialty = "";
        String cpso = "";

        if (contactobject instanceof ProfessionalSpecialist) {

            ProfessionalSpecialist professionalSpecialist = (ProfessionalSpecialist) contactobject;

            SpecialistContactAddress parsed = SpecialistContactAddress.parse(professionalSpecialist.getStreetAddress());
            address = parsed.street();
            city = parsed.city();
            postal = parsed.postal();
            province = parsed.province();
            country = parsed.country();

            // mark the contact with Specialist Type - Later parsed in client Javascript.
            // using SystemId as a transient parameter only.
            systemId = DemographicContact.TYPE_PROFESSIONALSPECIALIST + "";
            id = professionalSpecialist.getId();
            firstName = professionalSpecialist.getFirstName();
            lastName = professionalSpecialist.getLastName();
            email = professionalSpecialist.getEmailAddress();
            residencePhone = professionalSpecialist.getPrivatePhoneNumber();
            cellPhone = professionalSpecialist.getCellPhoneNumber();
            workPhone = professionalSpecialist.getPhoneNumber();
            fax = professionalSpecialist.getFaxNumber();
            cpso = professionalSpecialist.getReferralNo();

        }

        contact.setId(id);
        contact.setSystemId(systemId);
        contact.setFirstName(firstName);
        contact.setLastName(lastName);
        contact.setAddress(address);
        contact.setAddress2(address2);
        contact.setCity(city);
        contact.setCountry(country);
        contact.setPostal(postal);
        contact.setProvince(province);
        contact.setDeleted(deleted);
        contact.setCellPhone(cellPhone);
        contact.setWorkPhone(workPhone);
        var number = contact.workPhoneAsNumber();
        if (number.isNumber() && !number.extension().isEmpty()) {
            contact.setWorkPhone(number.withoutExtension().stored());
            contact.setWorkPhoneExtension(number.extension());
        }
        contact.setResidencePhone(residencePhone);
        contact.setFax(fax);
        contact.setEmail(email);
        contact.setSpecialty(specialty);
        contact.setCpso(cpso);

        return contact;
    }

    /**
     * The directory specialist a contact-editor form edits, with the form's values applied: the
     * {@code professionalSpecialists} row whose id is the contact's id (a new one for an id below
     * 1), as the editor of a professional contact saves it for a {@code TYPE_PROFESSIONALSPECIALIST} contact.
     * Not for a consultation letter's health-care-team consultant, whose id is a {@code Contact}
     * id: that is {@link ProfessionalSpecialist#healthCareTeamConsultant}.
     *
     * @param loggedInInfo LoggedInInfo caller context checked for {@code _demographic} read rights
     * @param contact ProfessionalContact form values to convert
     * @param securityInfoManager SecurityInfoManager used to verify {@code _demographic} read rights
     * @param professionalSpecialistDao ProfessionalSpecialistDao used when updating an existing specialist ID
     * @return ProfessionalSpecialist newly created or updated specialist entity
     * @throws SecurityException without {@code _demographic} read rights
     */
    public static ProfessionalSpecialist convertProfessionalContactAsProfessionalSpecialist(
            LoggedInInfo loggedInInfo, ProfessionalContact contact, SecurityInfoManager securityInfoManager,
            ProfessionalSpecialistDao professionalSpecialistDao) {
        if (!Objects.requireNonNull(securityInfoManager, "SecurityInfoManager is required")
                .hasPrivilege(loggedInInfo, "_demographic", "r", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        return convertProfessionalContactAsProfessionalSpecialist(contact, professionalSpecialistDao);
    }

    private static ProfessionalSpecialist convertProfessionalContactAsProfessionalSpecialist(
            final ProfessionalContact contact, final ProfessionalSpecialistDao professionalSpecialistDao) {

        Integer contactId = contact.getId();
        ProfessionalSpecialist professionalSpecialist = null;
        String workPhone = StringUtils.trimToNull(contact.getWorkPhone());
        String workExt = StringUtils.trimToNull(contact.getWorkPhoneExtension());

        if (contactId == null) {
            contactId = 0;
        }

        // The contact editor shows a directory specialist as a contact whose id is the
        // specialist's own (TYPE_PROFESSIONALSPECIALIST), so a positive id is that row and its
        // edits are merged into it. Never use this for a Contact-table contact: its id names no
        // specialist. A consultation letter uses ProfessionalSpecialist.healthCareTeamConsultant.
        if (contactId > 0) {
            professionalSpecialist = Objects.requireNonNull(professionalSpecialistDao,
                    "ProfessionalSpecialistDao is required").find(contactId);
        } else {
            professionalSpecialist = new ProfessionalSpecialist();
        }

        copySpecialistDetails(contact, professionalSpecialist);
        professionalSpecialist.setPhoneNumber(workPhone == null ? null
                : workExt == null ? workPhone : workPhone + " ext " + workExt);
        professionalSpecialist.setFaxNumber(contact.getFax());
        professionalSpecialist.setPrivatePhoneNumber(contact.getResidencePhone());
        professionalSpecialist.setCellPhoneNumber(contact.getCellPhone());
        return professionalSpecialist;
    }

    /** The same transient controls used to draw a directory specialist in the health-care-team editor. */
    public static io.github.carlos_emr.carlos.phone.PhoneColumnForm specialistPhones(
            jakarta.servlet.http.HttpServletRequest request, ProfessionalSpecialist row) {
        Contact shown = buildContact(row);
        var form = new io.github.carlos_emr.carlos.phone.PhoneColumnForm(request, "professionalSpecialists",
                "demographic.contactForm.note");
        String label = "demographic.contactForm.";
        form.addJoined("phone", "workPhone", label + "workPhone", shown.getWorkPhone(),
                "workPhoneExtension", label + "ext", shown.getWorkPhoneExtension(), row.getPhoneNumber(),
                row::setPhoneNumber, () -> row.getPhoneNumber() == null ? null : row.phoneNumberAsNumber().stored());
        form.add("privatePhoneNumber", "residencePhone", label + "resPhone", shown.getResidencePhone(),
                row::setPrivatePhoneNumber, () -> row.privatePhoneNumberAsNumber().stored());
        form.add("cellPhoneNumber", "cellPhone", label + "cellPhone", shown.getCellPhone(),
                row::setCellPhoneNumber, () -> row.cellPhoneNumberAsNumber().stored());
        form.add("fax", "fax", label + "fax", shown.getFax(), row::setFaxNumber,
                () -> row.getFaxNumber() == null ? null : row.faxNumberAsNumber().stored());
        return form;
    }

    /**
     * Copy the non-phone fields of the authorized directory specialist editor.
     *
     * @param info LoggedInInfo caller context checked for {@code _demographic} read rights
     * @param contact ProfessionalContact source fields
     * @param row ProfessionalSpecialist target entity
     * @param securityInfoManager SecurityInfoManager used to verify {@code _demographic} read rights
     * @throws SecurityException without {@code _demographic} read rights
     */
    public static void copySpecialistDetails(LoggedInInfo info, ProfessionalContact contact,
                                             ProfessionalSpecialist row, SecurityInfoManager securityInfoManager) {
        if (!Objects.requireNonNull(securityInfoManager, "SecurityInfoManager is required")
                .hasPrivilege(info, "_demographic", "r", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        copySpecialistDetails(contact, row);
    }

    private static void copySpecialistDetails(ProfessionalContact contact, ProfessionalSpecialist professionalSpecialist) {
        String originalAddress = professionalSpecialist.getStreetAddress();
        String updatedAddress = SpecialistContactAddress.write(originalAddress, contact);
        if (!java.util.Objects.equals(originalAddress, updatedAddress)) professionalSpecialist.setStreetAddress(updatedAddress);
        professionalSpecialist.setFirstName(contact.getFirstName());
        professionalSpecialist.setLastName(contact.getLastName());
        professionalSpecialist.setEmailAddress(contact.getEmail());
        professionalSpecialist.setReferralNo(contact.getCpso() == null ? null : contact.getCpso().trim());
        professionalSpecialist.setSpecialtyType(contact.getSpecialty());
    }

    /**
     * Sort Contacts Alpha
     */
    public static Comparator<Contact> byLastName = new Comparator<Contact>() {
        // Annotated on compare() rather than the field: FindSecBugs reports the case fold
        // against this anonymous class's method, which a field-level suppression never covers.
        // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (last-name sort); not a security or authorization decision. See docs/static-analysis-workflows.md
        @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (last-name sort); not a security or authorization decision")
        @Override
        public int compare(Contact contact1, Contact contact2) {
            String lastname1 = contact1.getLastName();
            String lastname2 = contact2.getLastName();
            if (lastname1 == null) return (lastname2 == null) ? 0 : -1;
            if (lastname2 == null) return 1;
            // Deliberately toUpperCase(...).compareTo(...) rather than compareToIgnoreCase():
            // String.toUpperCase applies full case mapping ("\u00DF" -> "SS"), whereas
            // compareToIgnoreCase folds one char at a time and leaves "\u00DF" as-is, which
            // would move German names such as "Wei\u00DF" from sorting as "WEISS" to sorting
            // after every Latin letter. Locale.ROOT keeps the fold locale-independent.
            return lastname1.toUpperCase(Locale.ROOT).compareTo(lastname2.toUpperCase(Locale.ROOT));
        }
    };


    private static final Integer toInteger(final String numberstring, final String methodSignature) {
        Integer number = null;
        try {
            number = Integer.parseInt(numberstring);
        } catch (NumberFormatException e) {
            MiscUtils.getLogger().warn("Error converting String to Integer for method DemographicManager." + methodSignature);
            return null;
        }
        return number;
    }
}
