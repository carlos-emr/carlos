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
package io.github.carlos_emr.carlos.schedule.web;

import java.util.List;

import io.github.carlos_emr.carlos.commn.SiteChoice;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.AsciiStrings;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Enforces {@code _site_access_privacy} on provider-scoped schedule editor and viewer actions
 * when the installation runs in multisite mode.
 *
 * <p>When multisite mode is active and the caller holds {@code _site_access_privacy} read
 * privilege, the caller may inspect or edit only their own schedule or schedules of providers
 * sharing at least one active clinic site. Global {@code "Public"} templates remain accessible
 * on template editor/preview actions that explicitly permit them.</p>
 *
 * @since 2026-12-06
 */
public final class ScheduleSiteAccessValidator {

    private static final String PUBLIC_TEMPLATE_OWNER = "Public";
    private static final String SITE_NONE = "NONE";

    private ScheduleSiteAccessValidator() {
    }

    /**
     * Verifies that {@code loggedInInfo} is permitted to access or modify schedule data for
     * {@code targetProviderNo} under {@code _site_access_privacy}.
     *
     * @param securityInfoManager SecurityInfoManager authorization manager
     * @param loggedInInfo        LoggedInInfo current user session context
     * @param targetProviderNo    String requested provider number (or {@code "Public"} when permitted)
     * @param allowPublic         boolean {@code true} for template endpoints where {@code "Public"}
     *                            denotes shared templates
     * @throws SecurityException when the caller is site-restricted and shares no active site with
     *                           the target provider
     */
    public static void requireProviderAccess(SecurityInfoManager securityInfoManager,
                                             LoggedInInfo loggedInInfo,
                                             String targetProviderNo,
                                             boolean allowPublic) {
        requireProviderAccess(securityInfoManager, null, loggedInInfo, targetProviderNo, allowPublic);
    }

    /**
     * Verifies provider site access using an explicit {@link SiteDao} collaborator (resolving
     * lazily from Spring only when site-access privacy is active).
     *
     * @param securityInfoManager SecurityInfoManager authorization manager
     * @param siteDao             SiteDao optional site DAO (may be {@code null} to resolve via Spring)
     * @param loggedInInfo        LoggedInInfo current user session context
     * @param targetProviderNo    String requested provider number
     * @param allowPublic         boolean {@code true} to allow {@code "Public"} template owner
     * @throws SecurityException when the caller is site-restricted and shares no active site with
     *                           the target provider
     */
    public static void requireProviderAccess(SecurityInfoManager securityInfoManager,
                                             SiteDao siteDao,
                                             LoggedInInfo loggedInInfo,
                                             String targetProviderNo,
                                             boolean allowPublic) {
        if (!SiteChoice.isSiteAccessRestricted(securityInfoManager, loggedInInfo)) {
            return;
        }
        if (targetProviderNo == null || targetProviderNo.isBlank()) {
            throw new SecurityException("missing required sec object (_site_access_privacy)");
        }
        String target = targetProviderNo.trim();
        if (allowPublic && AsciiStrings.equalsIgnoreCase(PUBLIC_TEMPLATE_OWNER, target)) {
            return;
        }
        String currentProviderNo = loggedInInfo.getLoggedInProviderNo();
        if (currentProviderNo != null && currentProviderNo.equals(target)) {
            return;
        }
        if (currentProviderNo == null || currentProviderNo.isBlank()) {
            throw new SecurityException("missing required sec object (_site_access_privacy)");
        }
        SiteDao resolvedDao = siteDao != null ? siteDao : SpringUtils.getBean(SiteDao.class);
        List<Site> callerSites = resolvedDao.getActiveSitesByProviderNo(currentProviderNo);
        List<Site> targetSites = resolvedDao.getActiveSitesByProviderNo(target);
        if (!sharesActiveSite(callerSites, targetSites)) {
            throw new SecurityException("missing required sec object (_site_access_privacy)");
        }
    }

    /**
     * Verifies that a multisite schedule location ({@code reason}) belongs to one of the caller's
     * active sites and to the target provider's active sites when {@code _site_access_privacy} is enforced.
     *
     * @param securityInfoManager SecurityInfoManager authorization manager
     * @param siteDao             SiteDao optional site DAO (may be {@code null} to resolve via Spring)
     * @param loggedInInfo        LoggedInInfo current user session context
     * @param targetProviderNo    String provider whose schedule override is being saved
     * @param siteName            String submitted multisite location name (blank or {@code "NONE"} permitted)
     * @throws SecurityException when the caller is site-restricted and the site name is outside
     *                           the caller's or target provider's active sites
     */
    public static void requireSiteNameAccess(SecurityInfoManager securityInfoManager,
                                             SiteDao siteDao,
                                             LoggedInInfo loggedInInfo,
                                             String targetProviderNo,
                                             String siteName) {
        if (!SiteChoice.isSiteAccessRestricted(securityInfoManager, loggedInInfo)) {
            return;
        }
        if (siteName == null || siteName.isBlank() || SITE_NONE.equals(siteName.trim())) {
            return;
        }
        String currentProviderNo = loggedInInfo.getLoggedInProviderNo();
        if (currentProviderNo == null || currentProviderNo.isBlank()
                || targetProviderNo == null || targetProviderNo.isBlank()) {
            throw new SecurityException("missing required sec object (_site_access_privacy)");
        }
        String normalizedSiteName = siteName.trim();
        SiteDao resolvedDao = siteDao != null ? siteDao : SpringUtils.getBean(SiteDao.class);
        List<Site> callerSites = resolvedDao.getActiveSitesByProviderNo(currentProviderNo);
        if (SiteChoice.offeredOrNull(normalizedSiteName, callerSites) == null) {
            throw new SecurityException("missing required sec object (_site_access_privacy)");
        }
        String target = targetProviderNo.trim();
        if (!currentProviderNo.equals(target)) {
            List<Site> targetSites = resolvedDao.getActiveSitesByProviderNo(target);
            if (SiteChoice.offeredOrNull(normalizedSiteName, targetSites) == null) {
                throw new SecurityException("missing required sec object (_site_access_privacy)");
            }
        }
    }

    private static boolean sharesActiveSite(List<Site> callerSites, List<Site> targetSites) {
        if (callerSites == null || callerSites.isEmpty() || targetSites == null || targetSites.isEmpty()) {
            return false;
        }
        for (Site targetSite : targetSites) {
            if (targetSite == null) {
                continue;
            }
            for (Site callerSite : callerSites) {
                if (sameSite(callerSite, targetSite)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean sameSite(Site left, Site right) {
        if (left == null || right == null) {
            return false;
        }
        if (left.getSiteId() != null && right.getSiteId() != null) {
            return left.getSiteId().equals(right.getSiteId());
        }
        return left.getName() != null && left.getName().equals(right.getName());
    }
}
