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
 * Modifications by CARLOS Contributors, 2026: rewritten from Contact2Action.java.
 */
package io.github.carlos_emr.carlos.commn.service;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.BeanUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.AbstractDao;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.PhoneColumnForm;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.utility.DemographicContactCreator;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpecialistContactEditPersister;

/**
 * Writes the clinic's contact directory: people, professionals entered by hand, and specialists. An entry without an id
 * is added.
 *
 * <p>The phone numbers come from the request, because their rules need the text that the user saw and typed.
 * {@link PhoneColumnForm.Refused} says which of them cannot be stored.
 */
@Service
@Transactional
public class ContactDirectoryPersister {

    /** Fields of the forms, which have the names of the properties. */
    private static final String HOME_PHONE = "residencePhone";
    private static final String CELL_PHONE = "cellPhone";
    private static final String WORK_PHONE = "workPhone";
    private static final String WORK_EXTENSION = "workPhoneExtension";

    private final ContactDao contactDao;
    private final ProfessionalContactDao professionalDao;
    private final ProfessionalSpecialistDao specialistDao;
    private final SpecialistContactEditPersister specialistEdits;
    private final SecurityInfoManager security;
    private final PhoneOriginalDao phoneOriginals;
    private final PlatformTransactionManager transactionManager;

    public ContactDirectoryPersister(ContactDao contactDao, ProfessionalContactDao professionalDao,
            ProfessionalSpecialistDao specialistDao, SpecialistContactEditPersister specialistEdits,
            SecurityInfoManager security, PhoneOriginalDao phoneOriginals,
            PlatformTransactionManager transactionManager) {
        this.contactDao = contactDao;
        this.professionalDao = professionalDao;
        this.specialistDao = specialistDao;
        this.specialistEdits = specialistEdits;
        this.security = security;
        this.phoneOriginals = phoneOriginals;
        this.transactionManager = transactionManager;
    }

    /** @throws OptimisticLockingFailureException when the directory has no such person any more */
    public Contact savePerson(Contact entered, HttpServletRequest request) {
        return save(contactDao, Contact.class, new Contact(), entered, request);
    }

    /** @throws OptimisticLockingFailureException when the directory has no such professional any more */
    public ProfessionalContact saveProfessional(ProfessionalContact entered, HttpServletRequest request) {
        return save(professionalDao, ProfessionalContact.class, new ProfessionalContact(), entered, request);
    }

    private <T extends Contact> T save(AbstractDao<T> dao, Class<T> kind, T newRow, T entered,
            HttpServletRequest request) {
        // The whole row is written back. Locked before it is read, it cannot undo what a colleague saves meanwhile.
        T row = isNew(entered) ? newRow : contactDao.findForUpdate(kind, entered.getId());
        if (row == null || row.isDeleted()) throw new OptimisticLockingFailureException("Contact is no longer available");

        PhoneColumnForm phones = phones(row, request);
        phones.save(phones.requireValid(), () -> {
            // The phone numbers are written by their own rules; "phone" and "organizationName" are aliases.
            BeanUtils.copyProperties(entered, row, "id", "deleted", "organizationName", "phone", HOME_PHONE,
                    CELL_PHONE, WORK_PHONE, WORK_EXTENSION, "fax");
            if (isNew(entered)) {
                dao.persist(row);
            } else {
                contactDao.mergeActive(row);
            }
        }, row::getId, phoneOriginals, transactionManager);
        return row;
    }

    private static boolean isNew(Contact entered) {
        return entered.getId() == null || entered.getId() == 0;
    }

    private static PhoneColumnForm phones(Contact row, HttpServletRequest request) {
        String label = "demographic.contactForm.";
        PhoneColumnForm phones = new PhoneColumnForm(request, "Contact", label + "note");
        phones.add(HOME_PHONE, HOME_PHONE, label + "resPhone", row.getResidencePhone(),
                row::setResidencePhone, () -> row.residencePhoneAsNumber().stored());
        phones.add(CELL_PHONE, CELL_PHONE, label + "cellPhone", row.getCellPhone(),
                row::setCellPhone, () -> row.cellPhoneAsNumber().stored());
        phones.addWithExtension(WORK_PHONE, WORK_PHONE, label + "workPhone", row.getWorkPhone(),
                row::setWorkPhone, row::storedWorkPhone,
                WORK_EXTENSION, WORK_EXTENSION, label + "ext",
                row.getWorkPhoneExtension(), row::setWorkPhoneExtension, row::getWorkPhoneExtension);
        phones.add("fax", "fax", label + "fax", row.getFax(), row::setFax, () -> row.faxAsNumber().stored());
        return phones;
    }

    /**
     * @param editVersion the version of the specialist that the editor showed
     * @param shownRole   the role shown as the specialty, see {@link SpecialistContactEditPersister#update}
     * @throws DuplicateKeyException when another specialist has the referral number of a new one
     * @throws java.util.ConcurrentModificationException when the specialist has changed since the editor was opened
     * @throws IllegalArgumentException for an address that cannot be stored
     */
    public ProfessionalSpecialist saveSpecialist(LoggedInInfo user, ProfessionalContact entered, String editVersion,
            String shownRole, HttpServletRequest request) {
        return isNew(entered) ? addSpecialist(user, entered, request)
                : specialistEdits.update(user, entered, editVersion, request, shownRole);
    }

    private ProfessionalSpecialist addSpecialist(LoggedInInfo user, ProfessionalContact entered, HttpServletRequest request) {
        if (specialistDao.getByReferralNo(StringUtils.trim(entered.getCpso())) != null) {
            throw new DuplicateKeyException("Another specialist has this referral number");
        }
        ProfessionalSpecialist row = new ProfessionalSpecialist();
        PhoneColumnForm phones = DemographicContactCreator.specialistPhones(request, row);
        phones.save(phones.requireValid(), () -> {
            DemographicContactCreator.copySpecialistDetails(user, entered, row, security);
            specialistDao.persist(row);
        }, row::getId, phoneOriginals, transactionManager);
        return row;
    }
}
