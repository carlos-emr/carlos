/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.programs.service;

import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.ClinicalProgramDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicalProgramReferralDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicalProgramStaffDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.ClinicalProgram;
import io.github.carlos_emr.carlos.commn.model.ClinicalProgramStaff;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.programs.dto.ClinicalProgramFormDto;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.PersistenceException;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Default implementation of {@link ClinicalProgramManager}.
 *
 * @since 2026-12-13
 */
@Service
@Transactional
public class ClinicalProgramManagerImpl implements ClinicalProgramManager {

    private static final int MAX_NAME_LENGTH = 120;
    private static final int MAX_DESCRIPTION_LENGTH = 2000;
    private static final int MAX_PROVIDER_NO_LENGTH = 6;

    private final ClinicalProgramDao programDao;
    private final ClinicalProgramStaffDao staffDao;
    private final ClinicalProgramReferralDao referralDao;
    private final SiteDao siteDao;
    private final ProgramAccessService accessService;

    @Autowired
    public ClinicalProgramManagerImpl(
            ClinicalProgramDao programDao,
            ClinicalProgramStaffDao staffDao,
            ClinicalProgramReferralDao referralDao,
            SiteDao siteDao,
            ProgramAccessService accessService) {
        this.programDao = programDao;
        this.staffDao = staffDao;
        this.referralDao = referralDao;
        this.siteDao = siteDao;
        this.accessService = accessService;
    }

    @Override
    @Transactional(readOnly = true)
    public void requireAdminPrivilege(LoggedInInfo loggedInInfo, String right) {
        accessService.requireAdminPrivilege(loggedInInfo, right);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClinicalProgram> getProgramsForAdmin(LoggedInInfo loggedInInfo) {
        accessService.requireAdminPrivilege(loggedInInfo, "r");
        if (accessService.isSiteRestricted(loggedInInfo)) {
            Set<Integer> allowedSites = accessService.getProviderSiteIds(loggedInInfo.getLoggedInProviderNo());
            if (allowedSites.isEmpty()) {
                return Collections.emptyList();
            }
            return programDao.findBySiteIds(allowedSites);
        }
        return programDao.findAllOrdered();
    }

    @Override
    @Transactional(readOnly = true)
    public ClinicalProgram getProgramForEdit(LoggedInInfo loggedInInfo, Integer programId) {
        accessService.requireAdminPrivilege(loggedInInfo, "w");
        if (programId == null || programId <= 0) {
            return null;
        }
        ClinicalProgram program = programDao.find(programId);
        if (program == null) {
            throw new SecurityException("Clinical program is not accessible.");
        }
        verifyAdminProgramAccessible(loggedInInfo, program.getSiteId());
        return program;
    }

    @Override
    public ClinicalProgram saveProgram(LoggedInInfo loggedInInfo, ClinicalProgramFormDto form) {
        accessService.requireAdminPrivilege(loggedInInfo, "w");
        if (form == null) {
            throw new IllegalArgumentException("Program details are required.");
        }
        String name = StringUtils.trimToNull(form.getName());
        if (name == null) {
            throw new IllegalArgumentException("Program name is required.");
        }
        if (name.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("Program name exceeds maximum length of 120 characters.");
        }
        String description = StringUtils.trimToNull(form.getDescription());
        if (description != null && description.length() > MAX_DESCRIPTION_LENGTH) {
            throw new IllegalArgumentException("Program description exceeds maximum length.");
        }
        Integer capacity = form.getCapacity();
        if (capacity != null && capacity < 1) {
            throw new IllegalArgumentException("Capacity must be at least 1 when specified.");
        }
        String defaultLead = StringUtils.trimToNull(form.getDefaultLeadProviderNo());
        if (defaultLead != null && defaultLead.length() > MAX_PROVIDER_NO_LENGTH) {
            throw new IllegalArgumentException("Default lead provider number is invalid.");
        }

        // The column keeps whole seconds, and the form that follows is compared with it.
        Date now = Date.from(Instant.now().truncatedTo(ChronoUnit.SECONDS));
        boolean isUpdate = form.getId() != null && form.getId() > 0;
        ClinicalProgram entity = null;
        if (isUpdate) {
            // Locked first: the whole row is written back, and removeStaff clears its default lead.
            entity = programDao.findForUpdate(form.getId());
            if (entity == null) {
                throw new SecurityException("Clinical program is not accessible.");
            }
            verifyAdminProgramAccessible(loggedInInfo, entity.getSiteId());
            if (form.getVersion() != null && !form.getVersion().equals(ClinicalProgramFormDto.versionOf(entity))) {
                throw new IllegalStateException("Somebody else has changed this program since you opened it. "
                        + "Nothing was saved. Open the program again and repeat your change.");
            }
        }

        Integer effectiveSiteId = IsPropertiesOn.isMultisitesEnable() ? form.getSiteId() : null;
        // Enforce caller site scope BEFORE probing siteDao.getById so a site-restricted admin
        // cannot enumerate whether an out-of-scope site ID exists or is inactive.
        accessService.verifyAdminSiteScope(loggedInInfo, effectiveSiteId);
        if (effectiveSiteId != null) {
            Site site = siteDao.getById(effectiveSiteId);
            if (site == null) {
                throw new IllegalArgumentException("Selected site was not found.");
            }
            boolean preservingExistingInactiveSite = isUpdate && effectiveSiteId.equals(entity.getSiteId());
            if (site.getStatus() != 1 && !preservingExistingInactiveSite) {
                throw new IllegalArgumentException("Selected site is inactive.");
            }
        }
        if (defaultLead != null) {
            accessService.validateActiveProviderInScope(loggedInInfo, defaultLead, effectiveSiteId, true);
        }

        if (isUpdate) {
            entity.setName(name);
            entity.setDescription(description);
            if (IsPropertiesOn.isMultisitesEnable()) {
                // The form asks for the site only then.
                entity.setSiteId(effectiveSiteId);
            }
            entity.setCapacity(capacity);
            entity.setWaitlistEnabled(form.isWaitlistEnabled());
            entity.setConfidential(form.isConfidential());
            entity.setActive(form.isActive());
            entity.setDefaultLeadProviderNo(defaultLead);
            entity.setUpdatedAt(now);
            programDao.merge(entity);
        } else {
            entity = new ClinicalProgram();
            entity.setName(name);
            entity.setDescription(description);
            entity.setSiteId(effectiveSiteId);
            entity.setCapacity(capacity);
            entity.setWaitlistEnabled(form.isWaitlistEnabled());
            entity.setConfidential(form.isConfidential());
            entity.setActive(form.isActive());
            entity.setDefaultLeadProviderNo(defaultLead);
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            programDao.persist(entity);
        }

        String auditData = "programId=" + entity.getId()
                + ",siteId=" + (entity.getSiteId() != null ? entity.getSiteId() : "all")
                + ",confidential=" + entity.isConfidential();
        LogAction.addLogSynchronous(
                loggedInInfo,
                isUpdate ? "ClinicalProgram.update" : "ClinicalProgram.create",
                auditData);
        return entity;
    }

    @Override
    public boolean setActive(LoggedInInfo loggedInInfo, Integer programId, boolean active) {
        accessService.requireAdminPrivilege(loggedInInfo, "w");
        if (programId == null || programId <= 0) {
            throw new SecurityException("Clinical program is not accessible.");
        }
        // Locked first: the whole row is written back, and removeStaff clears its default lead.
        ClinicalProgram entity = programDao.findForUpdate(programId);
        if (entity == null) {
            throw new SecurityException("Clinical program is not accessible.");
        }
        verifyAdminProgramAccessible(loggedInInfo, entity.getSiteId());
        entity.setActive(active);
        entity.setUpdatedAt(new Date());
        programDao.merge(entity);
        LogAction.addLogSynchronous(
                loggedInInfo,
                active ? "ClinicalProgram.activate" : "ClinicalProgram.deactivate",
                "programId=" + entity.getId());
        return true;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClinicalProgramStaff> getActiveStaff(LoggedInInfo loggedInInfo, Integer programId) {
        accessService.requireAdminPrivilege(loggedInInfo, "r");
        if (programId == null || programId <= 0) {
            return Collections.emptyList();
        }
        ClinicalProgram program = programDao.find(programId);
        if (program == null) {
            throw new SecurityException("Clinical program is not accessible.");
        }
        verifyAdminProgramAccessible(loggedInInfo, program.getSiteId());
        return staffDao.findActiveByProgramId(programId);
    }

    @Override
    public ClinicalProgramStaff addStaff(LoggedInInfo loggedInInfo, Integer programId, String providerNo, boolean lead) {
        accessService.requireAdminPrivilege(loggedInInfo, "w");
        if (programId == null || programId <= 0) {
            throw new IllegalArgumentException("Program ID is required.");
        }
        String cleanedProviderNo = StringUtils.trimToNull(providerNo);
        if (cleanedProviderNo == null || cleanedProviderNo.length() > MAX_PROVIDER_NO_LENGTH) {
            throw new IllegalArgumentException("Valid provider number is required.");
        }
        // Serialize concurrent staff mutations for the same program on the parent row lock.
        ClinicalProgram program = programDao.findForUpdate(programId);
        if (program == null) {
            throw new SecurityException("Clinical program is not accessible.");
        }
        verifyAdminProgramAccessible(loggedInInfo, program.getSiteId());
        accessService.validateActiveProviderInScope(loggedInInfo, cleanedProviderNo, program.getSiteId(), true);

        ClinicalProgramStaff existing = staffDao.findByProgramAndProvider(programId, cleanedProviderNo);
        if (existing != null) {
            existing.setActive(true);
            existing.setLead(lead);
            staffDao.merge(existing);
            LogAction.addLogSynchronous(
                    loggedInInfo,
                    "ClinicalProgram.addStaff",
                    "programId=" + programId + ",providerNo=" + cleanedProviderNo + ",lead=" + lead);
            return existing;
        }

        ClinicalProgramStaff member = new ClinicalProgramStaff();
        member.setProgramId(programId);
        member.setProviderNo(cleanedProviderNo);
        member.setLead(lead);
        member.setActive(true);
        member.setCreatedAt(new Date());
        try {
            staffDao.persist(member);
        } catch (DataIntegrityViolationException | PersistenceException ex) {
            throw new IllegalStateException("Provider is already assigned to this clinical program.", ex);
        }
        LogAction.addLogSynchronous(
                loggedInInfo,
                "ClinicalProgram.addStaff",
                "programId=" + programId + ",providerNo=" + cleanedProviderNo + ",lead=" + lead);
        return member;
    }

    @Override
    public boolean removeStaff(LoggedInInfo loggedInInfo, Integer programId, String providerNo) {
        accessService.requireAdminPrivilege(loggedInInfo, "w");
        if (programId == null || programId <= 0 || StringUtils.isBlank(providerNo)) {
            return false;
        }
        ClinicalProgram program = programDao.findForUpdate(programId);
        if (program == null) {
            throw new SecurityException("Clinical program is not accessible.");
        }
        verifyAdminProgramAccessible(loggedInInfo, program.getSiteId());

        String cleanedProviderNo = providerNo.trim();
        ClinicalProgramStaff existing = staffDao.findByProgramAndProvider(programId, cleanedProviderNo);
        if (existing == null || !existing.isActive()) {
            return false;
        }
        existing.setActive(false);
        staffDao.merge(existing);
        if (cleanedProviderNo.equals(StringUtils.trimToNull(program.getDefaultLeadProviderNo()))) {
            program.setDefaultLeadProviderNo(null);
            program.setUpdatedAt(new Date());
            programDao.merge(program);
        }
        LogAction.addLogSynchronous(
                loggedInInfo,
                "ClinicalProgram.removeStaff",
                "programId=" + programId + ",providerNo=" + cleanedProviderNo);
        return true;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Integer, Long> getEnrolledCounts(LoggedInInfo loggedInInfo, Collection<Integer> programIds) {
        accessService.requireReportPrivilege(loggedInInfo);
        if (programIds == null || programIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<ClinicalProgram> programs = programDao.findByIds(programIds);
        if (programs.isEmpty()) {
            return Collections.emptyMap();
        }
        Set<Integer> staffProgramIds = getActiveStaffProgramIds(loggedInInfo);
        var siteScope = accessService.clinicalSiteScope(loggedInInfo);
        List<Integer> allowedIds = new ArrayList<>(programs.size());
        for (ClinicalProgram program : programs) {
            if (program == null || program.getId() == null) {
                continue;
            }
            if (!siteScope.allows(program.getSiteId())) {
                continue;
            }
            if (program.isConfidential() && !staffProgramIds.contains(program.getId())) {
                continue;
            }
            allowedIds.add(program.getId());
        }
        if (allowedIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return referralDao.countEnrolledByProgramIds(allowedIds);
    }

    @Override
    @Transactional(readOnly = true)
    public Set<Integer> getActiveStaffProgramIds(LoggedInInfo loggedInInfo) {
        if (loggedInInfo == null || StringUtils.isBlank(loggedInInfo.getLoggedInProviderNo())) {
            return Collections.emptySet();
        }
        return staffDao.findActiveProgramIdsByProviderNo(loggedInInfo.getLoggedInProviderNo());
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isSiteRestricted(LoggedInInfo loggedInInfo) {
        return accessService.isSiteRestricted(loggedInInfo);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Site> getSelectableSites(LoggedInInfo loggedInInfo) {
        return accessService.getSelectableSites(loggedInInfo);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Provider> getSelectableProviders(LoggedInInfo loggedInInfo) {
        return accessService.getSelectableProviders(loggedInInfo);
    }

    private void verifyAdminProgramAccessible(LoggedInInfo loggedInInfo, Integer siteId) {
        try {
            accessService.verifyAdminSiteScope(loggedInInfo, siteId);
        } catch (SecurityException ex) {
            throw new SecurityException("Clinical program is not accessible.", ex);
        }
    }
}
