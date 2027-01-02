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

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.apache.commons.collections4.SetUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DepartmentDao;
import io.github.carlos_emr.carlos.commn.dao.InstitutionDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceSpecialistsDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationServices;
import io.github.carlos_emr.carlos.commn.model.Department;
import io.github.carlos_emr.carlos.commn.model.Institution;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.ServiceSpecialists;
import io.github.carlos_emr.carlos.commn.model.ServiceSpecialistsPK;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.consultation.ReferralSpecialistService;
import io.github.carlos_emr.carlos.phone.PhoneColumnForm;
import io.github.carlos_emr.carlos.phone.PhoneFormResult;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Stores the consultation directory: services, specialists, institutions and departments. The methods that add an entry
 * take the claim of the form that adds it, null for a form without a token.
 */
@Service
public class ConsultationDirectoryPersister {

    private final ConsultationServiceDao services;
    private final ServiceSpecialistsDao assignments;
    private final ProfessionalSpecialistDao specialists;
    private final ReferralSpecialistService specialistWriter;
    private final InstitutionDao institutions;
    private final DepartmentDao departments;
    private final PhoneOriginalDao phoneOriginals;
    private final PlatformTransactionManager transactionManager;

    public ConsultationDirectoryPersister(ConsultationServiceDao services, ServiceSpecialistsDao assignments,
            ProfessionalSpecialistDao specialists, ReferralSpecialistService specialistWriter,
            InstitutionDao institutions, DepartmentDao departments, PhoneOriginalDao phoneOriginals,
            PlatformTransactionManager transactionManager) {
        this.services = services;
        this.assignments = assignments;
        this.specialists = specialists;
        this.specialistWriter = specialistWriter;
        this.institutions = institutions;
        this.departments = departments;
        this.phoneOriginals = phoneOriginals;
        this.transactionManager = transactionManager;
    }

    @Transactional
    public void add(ConsultationServices service, FormSubmissionGuard.Claim claim) {
        storageStarted(claim);
        services.persist(service);
    }

    /** New requests cannot name these services any more. Requests that name one keep it. */
    @Transactional
    public void withdrawServices(Collection<Integer> serviceIds) {
        for (Integer id : inOneOrder(serviceIds)) {
            ConsultationServices service = services.findForUpdate(id);
            if (service != null) {
                service.setActive(ConsultationServiceDao.INACTIVE);
                services.merge(service);
            }
        }
    }

    /**
     * The service has exactly these specialists afterwards.
     *
     * @return false if there is no such service; nothing is stored then
     */
    @Transactional
    public boolean assign(int serviceId, List<Integer> specialistIds) {
        // Two administrators who change the same service take turns. The second one starts from what the first one stored.
        if (services.findForUpdate(serviceId) == null) {
            return false;
        }
        Set<Integer> wanted = new LinkedHashSet<>(specialistIds);
        Set<Integer> stored = assignments.findByServiceId(serviceId).stream()
                .map(assignment -> assignment.getId().getSpecId()).collect(Collectors.toSet());
        for (Integer specialistId : SetUtils.difference(stored, wanted)) {
            assignments.remove(new ServiceSpecialistsPK(serviceId, specialistId));
        }
        for (Integer specialistId : SetUtils.difference(wanted, stored)) {
            ServiceSpecialists assignment = new ServiceSpecialists();
            assignment.setId(new ServiceSpecialistsPK(serviceId, specialistId));
            assignments.persist(assignment);
        }
        return true;
    }

    /**
     * Adds the specialist, or changes a stored one.
     *
     * @throws IllegalArgumentException if the specialist names a service that is not in use
     */
    @Transactional
    public void save(LoggedInInfo user, ProfessionalSpecialist specialist, FormSubmissionGuard.Claim claim) {
        storageStarted(claim);
        specialistWriter.saveProfessionalSpecialist(user, specialist);
    }

    /**
     * Adds or updates a specialist together with any server-side phone normalization records.
     *
     * @throws IllegalArgumentException if the specialist names a service that is not in use
     */
    @Transactional
    public void saveSpecialist(LoggedInInfo user, ProfessionalSpecialist specialist, PhoneColumnForm phones,
            PhoneFormResult checked, FormSubmissionGuard.Claim claim) {
        phones.save(checked, () -> {
            storageStarted(claim);
            specialistWriter.saveProfessionalSpecialist(user, specialist);
        }, specialist::getId, phoneOriginals, transactionManager);
    }

    /** Requests keep the specialists that they name. The lists do not show them any more. */
    @Transactional
    public void deleteSpecialists(LoggedInInfo user, Collection<Integer> specialistIds) {
        for (Integer id : inOneOrder(specialistIds)) {
            ProfessionalSpecialist specialist = specialists.findForUpdate(id);
            if (specialist != null) {
                specialist.setDeleted(true);
                specialists.merge(specialist);
                LogAction.addLogSynchronous(user, LogConst.DELETE, "specialist id=" + id);
            }
        }
    }

    @Transactional
    public void add(Institution institution, FormSubmissionGuard.Claim claim) {
        storageStarted(claim);
        institutions.persist(institution);
    }

    @Transactional
    public void addInstitution(ConsultationInstitutionForm form, Institution institution, PhoneColumnForm phones,
            PhoneFormResult checked, FormSubmissionGuard.Claim claim) {
        phones.save(checked, () -> {
            form.copyTo(institution);
            storageStarted(claim);
            institutions.persist(institution);
        }, institution::getId, phoneOriginals, transactionManager);
    }

    @Transactional
    public void change(Institution institution) {
        institutions.merge(institution);
    }

    @Transactional
    public void updateInstitution(ConsultationInstitutionForm form, Institution institution, PhoneColumnForm phones,
            PhoneFormResult checked) {
        phones.save(checked, () -> {
            form.copyTo(institution);
            institutions.merge(institution);
        }, institution::getId, phoneOriginals, transactionManager);
    }

    @Transactional
    public void deleteInstitutions(LoggedInInfo user, Collection<Integer> institutionIds) {
        for (Integer id : inOneOrder(institutionIds)) {
            institutions.remove(id);
            LogAction.addLogSynchronous(user, LogConst.DELETE, "institution id=" + id);
        }
    }

    @Transactional
    public void add(Department department, FormSubmissionGuard.Claim claim) {
        storageStarted(claim);
        departments.persist(department);
    }

    @Transactional
    public void change(Department department) {
        departments.merge(department);
    }

    @Transactional
    public void deleteDepartments(LoggedInInfo user, Collection<Integer> departmentIds) {
        for (Integer id : inOneOrder(departmentIds)) {
            departments.remove(id);
            LogAction.addLogSynchronous(user, LogConst.DELETE, "department id=" + id);
        }
    }

    /** Two administrators who tick the same entries would otherwise wait for each other. */
    private static Set<Integer> inOneOrder(Collection<Integer> ids) {
        return new TreeSet<>(ids);
    }

    private static void storageStarted(FormSubmissionGuard.Claim claim) {
        if (claim != null) {
            claim.storageStarted();
        }
    }
}
