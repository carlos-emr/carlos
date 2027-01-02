// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import java.util.ConcurrentModificationException;
import java.util.Date;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;

/** Checks the rendered version and replaces contact fields while holding the specialist row lock. */
@Service
public class SpecialistContactEditPersister {
    @PersistenceContext
    private EntityManager entityManager;
    private final SecurityInfoManager security;
    private final ProfessionalSpecialistDao specialists;
    private final PhoneOriginalDao phoneOriginals;
    private final PlatformTransactionManager transactionManager;

    public SpecialistContactEditPersister(SecurityInfoManager security, ProfessionalSpecialistDao specialists,
            PhoneOriginalDao phoneOriginals, PlatformTransactionManager transactionManager) {
        this.security = security;
        this.specialists = specialists;
        this.phoneOriginals = phoneOriginals;
        this.transactionManager = transactionManager;
    }

    @Transactional
    public ProfessionalSpecialist update(LoggedInInfo info, ProfessionalContact contact, String expectedVersion) {
        return update(info, contact, expectedVersion, null, null);
    }

    /**
     * Compare posted controls under the same row lock as the editor's optimistic version check.
     *
     * @param shownRole the role the editor showed as the specialty of a member of one patient's team, or null
     *                  when the specialist was edited outside a team. The directory serves every patient, so its
     *                  specialty follows the edit only when it was the value shown; another one was never on screen.
     */
    @Transactional
    public ProfessionalSpecialist update(LoggedInInfo info, ProfessionalContact contact, String expectedVersion,
                                         jakarta.servlet.http.HttpServletRequest request, String shownRole) {
        if (!security.hasPrivilege(info, "_demographic", SecurityInfoManager.WRITE, (String) null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        ProfessionalSpecialist current = entityManager.find(ProfessionalSpecialist.class, contact.getId(),
                LockModeType.PESSIMISTIC_WRITE);
        if (current == null || expectedVersion == null || !SpecialistContactEditVersion.of(current).equals(expectedVersion)) {
            throw new ConcurrentModificationException("Specialist contact has changed");
        }
        // Validate editor-only restrictions before the converter mutates the managed entity.
        // The converter avoids the trimming address setter when the address is unchanged.
        SpecialistContactAddress.update(current.getStreetAddress(), contact);
        ProfessionalSpecialist updated = current;
        if (request == null) {
            // Existing callers supply only an already-bound contact, without an HTTP form.
            updated = DemographicContactCreator.convertProfessionalContactAsProfessionalSpecialist(info, contact,
                    security, specialists);
        } else {
            var phones = DemographicContactCreator.specialistPhones(request, current);
            var checked = phones.requireValid();
            String specialty = current.getSpecialtyType();
            phones.save(checked, () -> {
                DemographicContactCreator.copySpecialistDetails(info, contact, current, security);
                if (shownRole != null && !shownRole.equals(specialty)) current.setSpecialtyType(specialty);
            }, current::getId, phoneOriginals, transactionManager);
        }
        updated.setLastUpdated(new Date());
        entityManager.flush();
        return updated;
    }
}
