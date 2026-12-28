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

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.SuperRootRole;
import io.github.carlos_emr.carlos.commn.dao.ClinicalProgramStaffDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.ClinicalProgram;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderSite;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Centralized RBAC, multisite fail-closed scoping, patient-record lockout, and confidential
 * program staff authorization helper for Clinical Programs.
 *
 * @since 2026-12-13
 */
@Service
@Transactional(readOnly = true)
public class ProgramAccessService {

    private final SecurityInfoManager securityInfoManager;
    private final ProviderSiteDao providerSiteDao;
    private final SiteDao siteDao;
    private final ClinicalProgramStaffDao staffDao;
    private ProviderDao providerDao;

    @Autowired
    public ProgramAccessService(
            SecurityInfoManager securityInfoManager,
            ProviderSiteDao providerSiteDao,
            SiteDao siteDao,
            ClinicalProgramStaffDao staffDao) {
        this.securityInfoManager = securityInfoManager;
        this.providerSiteDao = providerSiteDao;
        this.siteDao = siteDao;
        this.staffDao = staffDao;
    }

    @Autowired(required = false)
    public void setProviderDao(ProviderDao providerDao) {
        this.providerDao = providerDao;
    }

    public void requireAdminPrivilege(LoggedInInfo loggedInInfo, String right) {
        if (loggedInInfo == null
                || (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", right, null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.programs", right, null))) {
            throw new SecurityException("missing required sec object (_admin or _admin.programs)");
        }
    }

    public void requireProgramPrivilege(LoggedInInfo loggedInInfo, String right) {
        if (loggedInInfo == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_program", right, null)) {
            throw new SecurityException("missing required sec object (_program)");
        }
    }

    public void requireReportPrivilege(LoggedInInfo loggedInInfo) {
        if (loggedInInfo == null
                || (!securityInfoManager.hasPrivilege(loggedInInfo, "_program", "r", null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.programs", "r", null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.reporting", "r", null))) {
            throw new SecurityException("missing required sec object for clinical program reports");
        }
    }

    public boolean isSiteRestricted(LoggedInInfo loggedInInfo) {
        return loggedInInfo != null
                && IsPropertiesOn.isMultisitesEnable()
                && securityInfoManager.hasPrivilege(loggedInInfo, "_site_access_privacy", "r", null)
                && !SuperRootRole.isHeldByFullAdministrator(securityInfoManager, loggedInInfo);
    }

    public Set<Integer> getProviderSiteIds(String providerNo) {
        if (StringUtils.isBlank(providerNo)) {
            return Collections.emptySet();
        }
        List<Site> activeSites = siteDao.getActiveSitesByProviderNo(providerNo);
        if (activeSites == null || activeSites.isEmpty()) {
            return Collections.emptySet();
        }
        Set<Integer> ids = new LinkedHashSet<>();
        for (Site site : activeSites) {
            if (site != null && site.getSiteId() != null) {
                ids.add(site.getSiteId());
            }
        }
        return ids;
    }

    public Set<String> getSiteCoProviderNos(String callerProviderNo) {
        return getSiteCoProviderNos(callerProviderNo, getProviderSiteIds(callerProviderNo));
    }

    private Set<String> getSiteCoProviderNos(String callerProviderNo, Set<Integer> activeSiteIds) {
        if (StringUtils.isBlank(callerProviderNo) || activeSiteIds.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> result = new LinkedHashSet<>();
        result.add(callerProviderNo.trim());
        for (Integer siteId : activeSiteIds) {
            List<ProviderSite> siteLinks = providerSiteDao.findBySiteId(siteId);
            if (siteLinks != null) {
                for (ProviderSite link : siteLinks) {
                    if (link != null && link.getId() != null && StringUtils.isNotBlank(link.getId().getProviderNo())) {
                        result.add(link.getId().getProviderNo().trim());
                    }
                }
            }
        }
        return result;
    }

    public List<Site> getSelectableSites(LoggedInInfo loggedInInfo) {
        if (!IsPropertiesOn.isMultisitesEnable()) {
            return Collections.emptyList();
        }
        if (isSiteRestricted(loggedInInfo)) {
            List<Site> assigned = siteDao.getActiveSitesByProviderNo(loggedInInfo.getLoggedInProviderNo());
            return assigned != null ? assigned : Collections.emptyList();
        }
        List<Site> allActive = siteDao.getAllActiveSites();
        return allActive != null ? allActive : Collections.emptyList();
    }

    /**
     * Returns active providers visible to the caller, filtered to co-site providers when the
     * caller is subject to multisite site-access privacy restrictions.
     *
     * @param loggedInInfo LoggedInInfo current caller context
     * @return List of active providers within authorized site scope
     */
    public List<Provider> getSelectableProviders(LoggedInInfo loggedInInfo) {
        if (providerDao == null) {
            return Collections.emptyList();
        }
        List<Provider> allActive = providerDao.getActiveProviders();
        if (allActive == null || allActive.isEmpty()) {
            return Collections.emptyList();
        }
        if (!isSiteRestricted(loggedInInfo)) {
            return allActive;
        }
        Set<Integer> allowedSites = getProviderSiteIds(loggedInInfo.getLoggedInProviderNo());
        if (allowedSites.isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> coProviders = getSiteCoProviderNos(loggedInInfo.getLoggedInProviderNo(), allowedSites);
        if (coProviders.isEmpty()) {
            return Collections.emptyList();
        }
        List<Provider> filtered = new ArrayList<>();
        for (Provider provider : allActive) {
            if (provider != null && provider.getProviderNo() != null
                    && coProviders.contains(provider.getProviderNo().trim())) {
                filtered.add(provider);
            }
        }
        return filtered;
    }

    /**
     * Validates that a target provider exists, is active, and satisfies caller and program site
     * scope rules.
     *
     * @param loggedInInfo LoggedInInfo caller context
     * @param providerNo String trimmed provider number to validate
     * @param programSiteId Integer optional program site ID (null for clinic-wide programs)
     * @param enforceProgramSite boolean whether to require provider membership in {@code programSiteId}
     */
    public void validateActiveProviderInScope(
            LoggedInInfo loggedInInfo,
            String providerNo,
            Integer programSiteId,
            boolean enforceProgramSite) {
        if (StringUtils.isBlank(providerNo)) {
            return;
        }
        String cleaned = providerNo.trim();
        if (providerDao != null) {
            Provider provider = providerDao.getProvider(cleaned);
            if (provider == null || !"1".equals(provider.getStatus())) {
                throw new IllegalArgumentException("Selected provider was not found or is inactive.");
            }
        }
        if (isSiteRestricted(loggedInInfo)) {
            Set<Integer> allowedSites = getProviderSiteIds(loggedInInfo.getLoggedInProviderNo());
            Set<String> coProviders = allowedSites.isEmpty()
                    ? Collections.emptySet()
                    : getSiteCoProviderNos(loggedInInfo.getLoggedInProviderNo(), allowedSites);
            if (!coProviders.contains(cleaned)) {
                throw new SecurityException("Selected provider is outside authorized site scope.");
            }
        }
        if (enforceProgramSite && programSiteId != null && IsPropertiesOn.isMultisitesEnable()) {
            Set<Integer> providerSites = getProviderSiteIds(cleaned);
            if (!providerSites.contains(programSiteId)) {
                throw new IllegalArgumentException("Selected provider is not assigned to the program's site.");
            }
        }
    }

    /**
     * Returns {@code true} when a default-lead provider is active and, for a site-scoped program,
     * assigned to that program's site. Used when falling back to a program's default lead so an
     * "All Clinics" default lead is preserved across sites while stale/inactive leads degrade to
     * unassigned.
     */
    public boolean isDefaultLeadEligibleForProgram(String providerNo, Integer programSiteId) {
        if (StringUtils.isBlank(providerNo)) {
            return false;
        }
        String cleaned = providerNo.trim();
        if (providerDao != null) {
            Provider provider = providerDao.getProvider(cleaned);
            if (provider == null || !"1".equals(provider.getStatus())) {
                return false;
            }
        }
        if (programSiteId != null && IsPropertiesOn.isMultisitesEnable()) {
            return getProviderSiteIds(cleaned).contains(programSiteId);
        }
        return true;
    }

    public void verifyAdminSiteScope(LoggedInInfo loggedInInfo, Integer programSiteId) {
        if (!isSiteRestricted(loggedInInfo)) {
            return;
        }
        Set<Integer> allowedSites = getProviderSiteIds(loggedInInfo.getLoggedInProviderNo());
        if (allowedSites.isEmpty() || programSiteId == null || !allowedSites.contains(programSiteId)) {
            throw new SecurityException("Clinical program is outside authorized site scope.");
        }
    }

    public boolean isProgramWithinClinicalSiteScope(LoggedInInfo loggedInInfo, ClinicalProgram program) {
        if (program == null) {
            return false;
        }
        return isProgramWithinClinicalSiteScope(loggedInInfo, program.getSiteId());
    }

    public boolean isProgramWithinClinicalSiteScope(LoggedInInfo loggedInInfo, Integer programSiteId) {
        return clinicalSiteScope(loggedInInfo).allows(programSiteId);
    }

    /** Resolve the caller's memberships once for a list of clinical programs. */
    ClinicalSiteScope clinicalSiteScope(LoggedInInfo loggedInInfo) {
        boolean restricted = isSiteRestricted(loggedInInfo);
        return new ClinicalSiteScope(restricted,
                restricted ? getProviderSiteIds(loggedInInfo.getLoggedInProviderNo()) : Set.of());
    }

    record ClinicalSiteScope(boolean restricted, Set<Integer> allowedSites) {
        boolean allows(Integer siteId) {
            return !restricted || (!allowedSites.isEmpty() && (siteId == null || allowedSites.contains(siteId)));
        }
    }

    public boolean canAccessProgramQueue(LoggedInInfo loggedInInfo, ClinicalProgram program) {
        if (program == null) {
            return false;
        }
        return canAccessProgramQueue(loggedInInfo, program.getId(), program.getSiteId(), program.isConfidential());
    }

    public boolean canAccessProgramQueue(
            LoggedInInfo loggedInInfo,
            Integer programId,
            Integer programSiteId,
            boolean confidential) {
        if (!isProgramWithinClinicalSiteScope(loggedInInfo, programSiteId)) {
            return false;
        }
        if (confidential) {
            return loggedInInfo != null && staffDao.isActiveStaff(programId, loggedInInfo.getLoggedInProviderNo());
        }
        return true;
    }

    public PatientAccessContext createPatientAccessContext(
            LoggedInInfo loggedInInfo,
            Collection<Integer> demographicNos) {
        return createPatientAccessContext(loggedInInfo, demographicNos, "r");
    }

    public PatientAccessContext createPatientAccessContext(
            LoggedInInfo loggedInInfo,
            Collection<Integer> demographicNos,
            String requiredProgramRight) {
        return createPatientAccessContext(loggedInInfo, demographicNos, requiredProgramRight, true);
    }

    /**
     * Builds a patient-access context for aggregate clinical-program reporting. Callers authorized
     * via {@code _admin}, {@code _admin.programs}, or {@code _admin.reporting} still have per-patient
     * record lockouts and multisite MRP scoping enforced without requiring clinical {@code _program:r}
     * and {@code _demographic:r} rights on every chart.
     *
     * @param loggedInInfo LoggedInInfo current caller context
     * @param demographicNos Collection of patient IDs referenced by candidate report referrals
     * @return PatientAccessContext configured for aggregate reporting
     */
    public PatientAccessContext createReportPatientAccessContext(
            LoggedInInfo loggedInInfo,
            Collection<Integer> demographicNos) {
        boolean hasAdminReportPrivilege = loggedInInfo != null
                && (securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)
                || securityInfoManager.hasPrivilege(loggedInInfo, "_admin.programs", "r", null)
                || securityInfoManager.hasPrivilege(loggedInInfo, "_admin.reporting", "r", null));
        return createPatientAccessContext(loggedInInfo, demographicNos, "r", !hasAdminReportPrivilege);
    }

    private PatientAccessContext createPatientAccessContext(
            LoggedInInfo loggedInInfo,
            Collection<Integer> demographicNos,
            String requiredProgramRight,
            boolean requireClinicalPrivileges) {
        ClinicalSiteScope siteScope = clinicalSiteScope(loggedInInfo);
        Set<String> coProviders = siteScope.restricted()
                ? getSiteCoProviderNos(loggedInInfo.getLoggedInProviderNo(), siteScope.allowedSites())
                : Collections.emptySet();
        String effectiveRight = StringUtils.isBlank(requiredProgramRight) ? "r" : requiredProgramRight;

        SecurityInfoManager.PrivilegeSnapshot snapshot = null;
        if (loggedInInfo != null && demographicNos != null && !demographicNos.isEmpty()) {
            List<String> objects = new ArrayList<>(demographicNos.size() * 3 + 2);
            if (requireClinicalPrivileges) {
                objects.add("_demographic");
                objects.add("_program");
            }
            for (Integer demoNo : demographicNos) {
                if (demoNo != null && demoNo > 0) {
                    objects.add("_eChart$" + demoNo);
                    if (requireClinicalPrivileges) {
                        objects.add("_demographic$" + demoNo);
                        objects.add("_program$" + demoNo);
                    }
                }
            }
            snapshot = securityInfoManager.readOnlySnapshot(loggedInInfo, objects);
        }
        return new PatientAccessContext(
                loggedInInfo,
                securityInfoManager,
                snapshot,
                siteScope,
                coProviders,
                effectiveRight,
                requireClinicalPrivileges);
    }

    public boolean canAccessPatient(
            LoggedInInfo loggedInInfo,
            Integer demographicNo,
            Demographic demographic,
            Set<String> siteCoProviders) {
        return canAccessPatient(loggedInInfo, demographicNo, demographic, siteCoProviders, "r");
    }

    public boolean canAccessPatient(
            LoggedInInfo loggedInInfo,
            Integer demographicNo,
            Demographic demographic,
            Set<String> siteCoProviders,
            String requiredProgramRight) {
        if (loggedInInfo == null || demographicNo == null || demographicNo <= 0) {
            return false;
        }
        String demoKey = String.valueOf(demographicNo);
        String effectiveRight = StringUtils.isBlank(requiredProgramRight) ? "r" : requiredProgramRight;
        if (!securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo)
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_program", effectiveRight, demoKey)
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", demoKey)) {
            return false;
        }
        if (isSiteRestricted(loggedInInfo)) {
            Set<Integer> allowedSites = getProviderSiteIds(loggedInInfo.getLoggedInProviderNo());
            if (allowedSites.isEmpty()) {
                return false;
            }
            if (demographic == null || StringUtils.isBlank(demographic.getProviderNo())) {
                return false;
            }
            Set<String> coProviders = siteCoProviders != null
                    ? siteCoProviders
                    : getSiteCoProviderNos(loggedInInfo.getLoggedInProviderNo(), allowedSites);
            return coProviders.contains(demographic.getProviderNo().trim());
        }
        return true;
    }

    /**
     * Precomputed per-request patient-access context avoiding N+1 privilege and site queries
     * when filtering waitlist queues, schedule badges, and aggregate reports.
     *
     * @since 2026-12-13
     */
    public static final class PatientAccessContext {
        private final LoggedInInfo loggedInInfo;
        private final SecurityInfoManager securityInfoManager;
        private final SecurityInfoManager.PrivilegeSnapshot snapshot;
        private final ClinicalSiteScope siteScope;
        private final Set<String> siteCoProviders;
        private final String requiredProgramRight;
        private final boolean requireClinicalPrivileges;

        PatientAccessContext(
                LoggedInInfo loggedInInfo,
                SecurityInfoManager securityInfoManager,
                SecurityInfoManager.PrivilegeSnapshot snapshot,
                ClinicalSiteScope siteScope,
                Set<String> siteCoProviders,
                String requiredProgramRight,
                boolean requireClinicalPrivileges) {
            this.loggedInInfo = loggedInInfo;
            this.securityInfoManager = securityInfoManager;
            this.snapshot = snapshot;
            this.siteScope = siteScope;
            this.siteCoProviders = siteCoProviders;
            this.requiredProgramRight = requiredProgramRight;
            this.requireClinicalPrivileges = requireClinicalPrivileges;
        }

        boolean allowsProgramSite(Integer siteId) {
            return siteScope.allows(siteId);
        }

        public boolean canAccess(Integer demographicNo, Demographic demographic) {
            if (loggedInInfo == null || demographicNo == null || demographicNo <= 0) {
                return false;
            }
            String demoKey = String.valueOf(demographicNo);
            boolean allowed;
            if (snapshot != null) {
                allowed = snapshot.isAllowedAccessToPatientRecord(demographicNo)
                        && (!requireClinicalPrivileges
                        || (snapshot.hasPrivilege("_program", requiredProgramRight, demoKey)
                        && snapshot.hasPrivilege("_demographic", "r", demoKey)));
            } else {
                allowed = securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo)
                        && (!requireClinicalPrivileges
                        || (securityInfoManager.hasPrivilege(loggedInInfo, "_program", requiredProgramRight, demoKey)
                        && securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", demoKey)));
            }
            if (!allowed) {
                return false;
            }
            if (siteScope.restricted()) {
                if (siteScope.allowedSites().isEmpty() || demographic == null || StringUtils.isBlank(demographic.getProviderNo())) {
                    return false;
                }
                return siteCoProviders.contains(demographic.getProviderNo().trim());
            }
            return true;
        }
    }
}
