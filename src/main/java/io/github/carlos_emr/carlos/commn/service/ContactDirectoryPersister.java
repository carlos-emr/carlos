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
package io.github.carlos_emr.carlos.commn.service;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.beans.BeanUtils;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.AbstractDao;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.phone.PhoneColumnForm;
import io.github.carlos_emr.carlos.utility.DemographicContactCreator;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Writes the clinic's contact directory: people, professionals entered by hand, and new specialists.
 *
 * <p>The phone numbers come from the request, because their rules need the text that the user saw and typed.
 * {@link PhoneColumnForm.Refused} says which of them cannot be stored.
 */
@Service
@Transactional
public class ContactDirectoryPersister {

    private final ContactDao contactDao;
    private final ProfessionalContactDao professionalDao;
    private final ProfessionalSpecialistDao specialistDao;

    public ContactDirectoryPersister(ContactDao contactDao, ProfessionalContactDao professionalDao,
            ProfessionalSpecialistDao specialistDao) {
        this.contactDao = contactDao;
        this.professionalDao = professionalDao;
        this.specialistDao = specialistDao;
    }

    /**
     * Changes a person, or adds one when {@code entered} has no id.
     *
     * @return the stored entry, or {@code null} when the directory has none with this id
     * @throws OptimisticLockingFailureException when somebody has removed the entry
     */
    public Contact savePerson(Contact entered, HttpServletRequest request, String prefix) {
        return save(contactDao, new Contact(), entered, request, prefix);
    }

    /** Changes or adds a professional entered by hand, in the same way as {@link #savePerson}. */
    public ProfessionalContact saveProfessional(ProfessionalContact entered, HttpServletRequest request, String prefix) {
        return save(professionalDao, new ProfessionalContact(), entered, request, prefix);
    }

    /** Adds a specialist. {@code SpecialistContactEditPersister} changes one. */
    public ProfessionalSpecialist addSpecialist(LoggedInInfo user, ProfessionalContact entered, HttpServletRequest request) {
        ProfessionalSpecialist row = new ProfessionalSpecialist();
        PhoneColumnForm phones = DemographicContactCreator.specialistPhones(request, row);
        phones.save(phones.requireValid(), () -> {
            DemographicContactCreator.copySpecialistDetails(user, entered, row);
            specialistDao.persist(row);
        }, row::getId);
        return row;
    }

    private <T extends Contact> T save(AbstractDao<T> dao, T newRow, T entered, HttpServletRequest request, String prefix) {
        Integer id = entered.getId();
        boolean isNew = id == null || id == 0;
        T row = isNew ? newRow : dao.find(id.intValue());
        if (row == null) return null;
        if (row.isDeleted()) throw new OptimisticLockingFailureException("Contact is no longer available");

        PhoneColumnForm phones = phones(row, request, prefix);
        phones.save(phones.requireValid(), () -> {
            // The phone numbers are written by their own rules; "phone" and "organizationName" are aliases.
            BeanUtils.copyProperties(entered, row, "id", "deleted", "organizationName", "phone", "residencePhone",
                    "cellPhone", "workPhone", "workPhoneExtension", "fax");
            if (isNew) {
                dao.persist(row);
            } else {
                contactDao.mergeActive(row);
            }
        }, row::getId);
        return row;
    }

    private static PhoneColumnForm phones(Contact row, HttpServletRequest request, String prefix) {
        String label = "demographic.contactForm.";
        PhoneColumnForm phones = new PhoneColumnForm(request, "Contact", label + "note");
        phones.add("residencePhone", prefix + "residencePhone", label + "resPhone", row.getResidencePhone(),
                row::setResidencePhone, () -> row.residencePhoneAsNumber().stored());
        phones.add("cellPhone", prefix + "cellPhone", label + "cellPhone", row.getCellPhone(),
                row::setCellPhone, () -> row.cellPhoneAsNumber().stored());
        phones.addWithExtension("workPhone", prefix + "workPhone", label + "workPhone", row.getWorkPhone(),
                row::setWorkPhone, row::storedWorkPhone,
                "workPhoneExtension", prefix + "workPhoneExtension", label + "ext",
                row.getWorkPhoneExtension(), row::setWorkPhoneExtension, row::getWorkPhoneExtension);
        phones.add("fax", prefix + "fax", label + "fax", row.getFax(), row::setFax, () -> row.faxAsNumber().stored());
        return phones;
    }
}
