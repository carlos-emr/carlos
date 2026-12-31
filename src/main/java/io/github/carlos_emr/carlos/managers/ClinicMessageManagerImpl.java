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
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.dao.SystemMessageDao;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.commn.model.SystemMessage;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Default implementation of {@link ClinicMessageManager} with multisite fail-closed access checks
 * and opaque-ID audit logging.
 *
 * @since 2026-12-13
 */
@Service
@Transactional
public class ClinicMessageManagerImpl implements ClinicMessageManager {

    private static final int MAX_MESSAGE_LENGTH = 4000;

    private final SystemMessageDao systemMessageDao;
    private final SiteDao siteDao;
    private final SecurityInfoManager securityInfoManager;

    @Autowired
    public ClinicMessageManagerImpl(
            SystemMessageDao systemMessageDao,
            SiteDao siteDao,
            SecurityInfoManager securityInfoManager) {
        this.systemMessageDao = systemMessageDao;
        this.siteDao = siteDao;
        this.securityInfoManager = securityInfoManager;
    }

    @Override
    @Transactional(readOnly = true)
    public List<SystemMessage> getMessagesForAdmin(LoggedInInfo loggedInInfo) {
        requireAdminPrivilege(loggedInInfo, "r");
        if (isSiteRestricted(loggedInInfo)) {
            Set<Integer> allowedSites = getProviderSiteIds(loggedInInfo.getLoggedInProviderNo());
            if (allowedSites.isEmpty()) {
                return Collections.emptyList();
            }
            return systemMessageDao.findBySiteIds(allowedSites);
        }
        return systemMessageDao.findAll();
    }

    @Override
    @Transactional(readOnly = true)
    public List<SystemMessage> getActiveMessagesForSchedule(LoggedInInfo loggedInInfo, String selectedSiteName) {
        if (loggedInInfo == null || loggedInInfo.getLoggedInProviderNo() == null) {
            return Collections.emptyList();
        }
        Date now = new Date();
        if (!IsPropertiesOn.isMultisitesEnable()) {
            return systemMessageDao.findActiveForSites(now, Collections.emptyList());
        }

        boolean restricted = isSiteRestrictedForSchedule(loggedInInfo);
        Set<Integer> providerSites = getProviderSiteIds(loggedInInfo.getLoggedInProviderNo());

        String trimmedSite = StringUtils.trimToNull(selectedSiteName);
        if (trimmedSite != null && !"none".equalsIgnoreCase(trimmedSite) && !"all".equalsIgnoreCase(trimmedSite)) {
            Site site = siteDao.findByName(trimmedSite);
            if (site != null && site.getSiteId() != null && site.getStatus() == 1) {
                if (restricted && !providerSites.contains(site.getSiteId())) {
                    return Collections.emptyList();
                }
                return systemMessageDao.findActiveForSites(now, Collections.singleton(site.getSiteId()));
            }
        }

        if (restricted) {
            if (providerSites.isEmpty()) {
                return Collections.emptyList();
            }
            return systemMessageDao.findActiveForSites(now, providerSites);
        }

        Set<Integer> allActiveSiteIds = getAllActiveSiteIds();
        return systemMessageDao.findActiveForSites(now, allActiveSiteIds);
    }

    @Override
    @Transactional(readOnly = true)
    public SystemMessage getMessageForEdit(LoggedInInfo loggedInInfo, Integer id) {
        requireAdminPrivilege(loggedInInfo, "w");
        if (id == null || id <= 0) {
            return null;
        }
        SystemMessage existing = systemMessageDao.find(id);
        if (existing == null) {
            return null;
        }
        verifySiteOwnership(loggedInInfo, existing.getSiteId());
        return existing;
    }

    @Override
    public SystemMessage saveMessage(LoggedInInfo loggedInInfo, Integer id, String text, Integer siteId, Date expiryDate) {
        requireAdminPrivilege(loggedInInfo, "w");

        if (id != null && id <= 0) {
            throw new ClinicMessageRefusedException("admin.clinicMessages.msgNotFound");
        }
        String cleaned = StringUtils.trimToNull(text);
        if (cleaned == null) {
            throw new ClinicMessageRefusedException("admin.clinicMessages.msgTextRequired");
        }
        if (cleaned.length() > MAX_MESSAGE_LENGTH) {
            throw new ClinicMessageRefusedException("admin.clinicMessages.msgTextTooLong");
        }
        if (expiryDate == null) {
            throw new ClinicMessageRefusedException("admin.clinicMessages.msgExpiryRequired");
        }

        SystemMessage entity = null;
        boolean isUpdate = id != null;
        if (isUpdate) {
            entity = systemMessageDao.find(id);
            if (entity == null) {
                throw new ClinicMessageRefusedException("admin.clinicMessages.msgNotFound");
            }
            verifySiteOwnership(loggedInInfo, entity.getSiteId());
        }

        Integer effectiveSiteId = IsPropertiesOn.isMultisitesEnable() ? siteId : null;
        // Enforce caller site scope BEFORE probing siteDao.getById so a site-restricted admin
        // cannot enumerate whether an out-of-scope site ID exists or is inactive.
        if (isSiteRestricted(loggedInInfo)) {
            Set<Integer> allowedSites = getProviderSiteIds(loggedInInfo.getLoggedInProviderNo());
            if (allowedSites.isEmpty() || effectiveSiteId == null || !allowedSites.contains(effectiveSiteId)) {
                throw new SecurityException("Clinic message site is outside authorized site scope.");
            }
        }
        if (effectiveSiteId != null) {
            Site site = siteDao.getById(effectiveSiteId);
            if (site == null) {
                throw new ClinicMessageRefusedException("admin.clinicMessages.msgSiteNotFound");
            }
            boolean preservingExistingInactiveSite = isUpdate && effectiveSiteId.equals(entity.getSiteId());
            if (site.getStatus() != 1 && !preservingExistingInactiveSite) {
                throw new ClinicMessageRefusedException("admin.clinicMessages.msgSiteInactive");
            }
        }

        if (isUpdate) {
            entity.setMessage(cleaned);
            entity.setSiteId(effectiveSiteId);
            entity.setExpiryDate(expiryDate);
            systemMessageDao.merge(entity);
        } else {
            entity = new SystemMessage();
            entity.setId(null);
            entity.setMessage(cleaned);
            entity.setSiteId(effectiveSiteId);
            entity.setCreationDate(new Date());
            entity.setExpiryDate(expiryDate);
            systemMessageDao.persist(entity);
        }

        String auditData = "messageId=" + entity.getId()
                + ",siteId=" + (entity.getSiteId() != null ? entity.getSiteId() : "all");
        LogAction.addLogSynchronous(loggedInInfo, isUpdate ? "ClinicMessage.update" : "ClinicMessage.create", auditData);
        return entity;
    }

    @Override
    public boolean expireMessage(LoggedInInfo loggedInInfo, Integer id) {
        requireAdminPrivilege(loggedInInfo, "w");
        if (id == null || id <= 0) {
            return false;
        }
        SystemMessage entity = systemMessageDao.find(id);
        if (entity == null) {
            return false;
        }
        verifySiteOwnership(loggedInInfo, entity.getSiteId());
        // Subtract 1 second so MariaDB DATETIME(0) half-up rounding never lands in the future.
        entity.setExpiryDate(new Date(System.currentTimeMillis() - 1000L));
        systemMessageDao.merge(entity);
        LogAction.addLogSynchronous(loggedInInfo, "ClinicMessage.expire", "messageId=" + entity.getId());
        return true;
    }

    @Override
    public boolean deleteMessage(LoggedInInfo loggedInInfo, Integer id) {
        requireAdminPrivilege(loggedInInfo, "w");
        if (id == null || id <= 0) {
            return false;
        }
        SystemMessage entity = systemMessageDao.find(id);
        if (entity == null) {
            return false;
        }
        verifySiteOwnership(loggedInInfo, entity.getSiteId());
        systemMessageDao.remove(entity);
        LogAction.addLogSynchronous(loggedInInfo, "ClinicMessage.delete", "messageId=" + id);
        return true;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isSiteRestricted(LoggedInInfo loggedInInfo) {
        return isSiteRestrictedForSchedule(loggedInInfo)
                && !io.github.carlos_emr.carlos.commn.SuperRootRole.isHeldByFullAdministrator(
                        securityInfoManager, loggedInInfo);
    }

    private boolean isSiteRestrictedForSchedule(LoggedInInfo loggedInInfo) {
        return loggedInInfo != null
                && IsPropertiesOn.isMultisitesEnable()
                && securityInfoManager.hasPrivilege(loggedInInfo, "_site_access_privacy", "r", null);
    }

    @Override
    @Transactional(readOnly = true)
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

    @Override
    @Transactional(readOnly = true)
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

    private Set<Integer> getAllActiveSiteIds() {
        List<Site> allActive = siteDao.getAllActiveSites();
        if (allActive == null || allActive.isEmpty()) {
            return Collections.emptySet();
        }
        Set<Integer> ids = new LinkedHashSet<>();
        for (Site site : allActive) {
            if (site != null && site.getSiteId() != null) {
                ids.add(site.getSiteId());
            }
        }
        return ids;
    }

    private void requireAdminPrivilege(LoggedInInfo loggedInInfo, String right) {
        if (loggedInInfo == null
                || (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", right, null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.systemMessage", right, null))) {
            throw new SecurityException("missing required sec object (_admin or _admin.systemMessage)");
        }
    }

    private void verifySiteOwnership(LoggedInInfo loggedInInfo, Integer messageSiteId) {
        if (!isSiteRestricted(loggedInInfo)) {
            return;
        }
        Set<Integer> allowedSites = getProviderSiteIds(loggedInInfo.getLoggedInProviderNo());
        if (allowedSites.isEmpty() || messageSiteId == null || !allowedSites.contains(messageSiteId)) {
            throw new SecurityException("Clinic message is outside authorized site scope.");
        }
    }
}
