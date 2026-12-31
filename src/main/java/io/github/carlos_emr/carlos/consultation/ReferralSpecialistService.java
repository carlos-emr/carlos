/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.consultation;

import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceSpecialistsDao;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.ServiceSpecialists;
import io.github.carlos_emr.carlos.commn.model.ServiceSpecialistsPK;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Directory reads and atomic specialist registration for consultation requests. */
@Service
@Transactional(readOnly = true)
public class ReferralSpecialistService {
    private final SecurityInfoManager security;
    private final ProfessionalSpecialistDao directory;
    private final ConsultationServiceDao services;
    private final ServiceSpecialistsDao assignments;

    public ReferralSpecialistService(SecurityInfoManager security, ProfessionalSpecialistDao directory,
                                     ConsultationServiceDao services, ServiceSpecialistsDao assignments) {
        this.security = security;
        this.directory = directory;
        this.services = services;
        this.assignments = assignments;
    }

    private void requireConsultation(LoggedInInfo user, String privilege) {
        if (!security.hasPrivilege(user, "_con", privilege, null)) {
            throw new SecurityException("missing required sec object (_con)");
        }
    }

    public ProfessionalSpecialist find(LoggedInInfo user, int id) {
        requireConsultation(user, SecurityInfoManager.READ);
        return directory.find(id);
    }

    public List<ProfessionalSpecialist> search(LoggedInInfo user, String keyword) {
        requireConsultation(user, SecurityInfoManager.READ);
        return directory.search(keyword);
    }

    /** Validate before writing and retain all prior service memberships. */
    @Transactional
    public void saveProfessionalSpecialist(LoggedInInfo user, ProfessionalSpecialist specialist) {
        requireConsultation(user, SecurityInfoManager.WRITE);
        Integer serviceId = activeServiceId(specialist.getSpecialtyType());
        if (specialist.getId() == null) {
            directory.persist(specialist);
        } else {
            directory.merge(specialist);
        }
        if (serviceId == null) return;

        ServiceSpecialistsPK key = new ServiceSpecialistsPK(serviceId, specialist.getId());
        if (assignments.find(key) == null) {
            ServiceSpecialists membership = new ServiceSpecialists();
            membership.setId(key);
            assignments.persist(membership);
        }
    }

    private Integer activeServiceId(String specialty) {
        if (specialty == null || specialty.isBlank() || "0".equals(specialty)) return null;
        if (!specialty.matches("[0-9]{1,9}")) {
            throw new IllegalArgumentException("Invalid consultation specialty");
        }
        Integer id = Integer.valueOf(specialty);
        var service = services.find(id);
        if (service == null || !ConsultationServiceDao.ACTIVE.equals(service.getActive())) {
            throw new IllegalArgumentException("Consultation specialty is not active");
        }
        return id;
    }
}
