/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
import io.github.carlos_emr.carlos.commn.SuperRootRole;
import io.github.carlos_emr.carlos.commn.dao.ClinicalProgramStaffDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.ClinicalProgram;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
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
    private final ProviderDataDao providerDataDao;
    private final SiteDao siteDao;
    private final ClinicalProgramStaffDao staffDao;

    @Autowired
    public ProgramAccessService(
            SecurityInfoManager securityInfoManager,
            ProviderSiteDao providerSiteDao,
            ProviderDataDao providerDataDao,
            SiteDao siteDao,
            ClinicalProgramStaffDao staffDao) {
        this.securityInfoManager = securityInfoManager;
        this.providerDataDao = providerDataDao;
        this.siteDao = siteDao;
        this.staffDao = staffDao;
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
        if (StringUtils.isBlank(callerProviderNo)) {
            return Collections.emptySet();
        }
        List<ProviderData> coProviders = providerDataDao.findByProviderSite(callerProviderNo);
        if (coProviders == null || coProviders.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> result = new LinkedHashSet<>();
        for (ProviderData pd : coProviders) {
            if (pd != null && StringUtils.isNotBlank(pd.getId())) {
                result.add(pd.getId().trim());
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
        if (!isSiteRestricted(loggedInInfo)) {
            return true;
        }
        Set<Integer> allowedSites = getProviderSiteIds(loggedInInfo.getLoggedInProviderNo());
        if (allowedSites.isEmpty()) {
            return false;
        }
        return program.getSiteId() == null || allowedSites.contains(program.getSiteId());
    }

    public boolean canAccessProgramQueue(LoggedInInfo loggedInInfo, ClinicalProgram program) {
        if (!isProgramWithinClinicalSiteScope(loggedInInfo, program)) {
            return false;
        }
        if (program.isConfidential()) {
            return staffDao.isActiveStaff(program.getId(), loggedInInfo.getLoggedInProviderNo());
        }
        return true;
    }

    public PatientAccessContext createPatientAccessContext(
            LoggedInInfo loggedInInfo,
            Collection<Integer> demographicNos) {
        boolean siteRestricted = isSiteRestricted(loggedInInfo);
        Set<Integer> allowedSites = siteRestricted
                ? getProviderSiteIds(loggedInInfo.getLoggedInProviderNo())
                : Collections.emptySet();
        Set<String> coProviders = siteRestricted && !allowedSites.isEmpty()
                ? getSiteCoProviderNos(loggedInInfo.getLoggedInProviderNo())
                : Collections.emptySet();

        SecurityInfoManager.PrivilegeSnapshot snapshot = null;
        if (loggedInInfo != null && demographicNos != null && !demographicNos.isEmpty()) {
            List<String> objects = new ArrayList<>(demographicNos.size() * 2);
            for (Integer demoNo : demographicNos) {
                if (demoNo != null && demoNo > 0) {
                    objects.add("_eChart$" + demoNo);
                    objects.add("_demographic$" + demoNo);
                }
            }
            if (!objects.isEmpty()) {
                snapshot = securityInfoManager.readOnlySnapshot(loggedInInfo, objects);
            }
        }
        return new PatientAccessContext(
                loggedInInfo, securityInfoManager, snapshot, siteRestricted, allowedSites, coProviders);
    }

    public boolean canAccessPatient(
            LoggedInInfo loggedInInfo,
            Integer demographicNo,
            Demographic demographic,
            Set<String> siteCoProviders) {
        if (loggedInInfo == null || demographicNo == null || demographicNo <= 0) {
            return false;
        }
        if (!securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo)) {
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
                    : getSiteCoProviderNos(loggedInInfo.getLoggedInProviderNo());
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
        private final boolean siteRestricted;
        private final Set<Integer> allowedSites;
        private final Set<String> siteCoProviders;

        PatientAccessContext(
                LoggedInInfo loggedInInfo,
                SecurityInfoManager securityInfoManager,
                SecurityInfoManager.PrivilegeSnapshot snapshot,
                boolean siteRestricted,
                Set<Integer> allowedSites,
                Set<String> siteCoProviders) {
            this.loggedInInfo = loggedInInfo;
            this.securityInfoManager = securityInfoManager;
            this.snapshot = snapshot;
            this.siteRestricted = siteRestricted;
            this.allowedSites = allowedSites;
            this.siteCoProviders = siteCoProviders;
        }

        public boolean canAccess(Integer demographicNo, Demographic demographic) {
            if (loggedInInfo == null || demographicNo == null || demographicNo <= 0) {
                return false;
            }
            boolean allowed = snapshot != null
                    ? snapshot.isAllowedAccessToPatientRecord(demographicNo)
                    : securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo);
            if (!allowed) {
                return false;
            }
            if (siteRestricted) {
                if (allowedSites.isEmpty() || demographic == null || StringUtils.isBlank(demographic.getProviderNo())) {
                    return false;
                }
                return siteCoProviders.contains(demographic.getProviderNo().trim());
            }
            return true;
        }
    }
}
