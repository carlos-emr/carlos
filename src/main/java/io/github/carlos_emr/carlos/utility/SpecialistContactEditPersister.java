// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import java.util.ConcurrentModificationException;
import java.util.Date;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Checks the rendered version and replaces contact fields while holding the specialist row lock. */
@Service
public class SpecialistContactEditPersister {
    @PersistenceContext
    private EntityManager entityManager;
    private final SecurityInfoManager security;

    public SpecialistContactEditPersister(SecurityInfoManager security) { this.security = security; }

    @Transactional
    public ProfessionalSpecialist update(LoggedInInfo info, ProfessionalContact contact, String expectedVersion) {
        return update(info, contact, expectedVersion, null);
    }

    /** Compare posted controls under the same row lock as the editor's optimistic version check. */
    @Transactional
    public ProfessionalSpecialist update(LoggedInInfo info, ProfessionalContact contact, String expectedVersion,
                                         jakarta.servlet.http.HttpServletRequest request) {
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
            updated = DemographicContactCreator.convertProfessionalContactAsProfessionalSpecialist(info, contact);
        } else {
            var phones = DemographicContactCreator.specialistPhones(request, current);
            var checked = phones.requireValid();
            phones.save(checked, () -> DemographicContactCreator.copySpecialistDetails(info, contact, current), current::getId);
        }
        updated.setLastUpdated(new Date());
        entityManager.flush();
        return updated;
    }
}
