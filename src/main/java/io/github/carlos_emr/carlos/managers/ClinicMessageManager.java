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

import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.commn.model.SystemMessage;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.util.Date;
import java.util.List;
import java.util.Set;

/**
 * Manages clinic-wide and site-scoped clinic announcement messages stored in {@code SystemMessage}.
 *
 * @since 2026-12-13
 */
public interface ClinicMessageManager {

    /**
     * Returns clinic messages visible to the calling administrator, scoped to their assigned sites
     * when multisite is enabled and the caller holds {@code _site_access_privacy}.
     *
     * @param loggedInInfo LoggedInInfo current user session
     * @return List of SystemMessage ordered by expiryDate descending
     */
    List<SystemMessage> getMessagesForAdmin(LoggedInInfo loggedInInfo);

    /**
     * Returns active (non-expired) clinic messages visible on the schedule banner for the logged-in
     * provider and currently selected site name (if multisite is enabled).
     *
     * @param loggedInInfo     LoggedInInfo current user session
     * @param selectedSiteName String currently selected site name on the schedule, or null/"none" for all clinics
     * @return List of active SystemMessage ordered by creationDate descending
     */
    List<SystemMessage> getActiveMessagesForSchedule(LoggedInInfo loggedInInfo, String selectedSiteName);

    /**
     * Loads a single clinic message for editing, enforcing admin privilege and multisite ownership.
     *
     * @param loggedInInfo LoggedInInfo current user session
     * @param id           Integer message ID
     * @return SystemMessage or null if not found
     */
    SystemMessage getMessageForEdit(LoggedInInfo loggedInInfo, Integer id);

    /**
     * Creates or updates a clinic message with privilege, multisite ownership, and audit enforcement.
     *
     * @param loggedInInfo LoggedInInfo current user session
     * @param id           Integer existing message ID, or null to create
     * @param text         String message body (trimmed, non-blank)
     * @param siteId       Integer optional site ID (ignored when multisite is disabled)
     * @param expiryDate   Date expiry timestamp
     * @return SystemMessage persisted or updated entity
     * @throws ClinicMessageRefusedException if there is no such message, or its text, expiry or site is not accepted
     */
    SystemMessage saveMessage(LoggedInInfo loggedInInfo, Integer id, String text, Integer siteId, Date expiryDate);

    /**
     * Immediately expires a clinic message by setting its expiry date to the current time.
     *
     * @param loggedInInfo LoggedInInfo current user session
     * @param id           Integer message ID
     * @return boolean true if the message was found and expired
     */
    boolean expireMessage(LoggedInInfo loggedInInfo, Integer id);

    /**
     * Deletes a clinic message after checking privilege and multisite ownership.
     *
     * @param loggedInInfo LoggedInInfo current user session
     * @param id           Integer message ID
     * @return boolean true if the message was found and deleted
     */
    boolean deleteMessage(LoggedInInfo loggedInInfo, Integer id);

    /**
     * Returns whether the caller is restricted to specific sites under multisite mode.
     *
     * @param loggedInInfo LoggedInInfo current user session
     * @return boolean true if multisite is enabled and caller has {@code _site_access_privacy}
     */
    boolean isSiteRestricted(LoggedInInfo loggedInInfo);

    /**
     * Returns the list of sites selectable by this administrator.
     *
     * @param loggedInInfo LoggedInInfo current user session
     * @return List of Site objects
     */
    List<Site> getSelectableSites(LoggedInInfo loggedInInfo);

    /**
     * Resolves the set of site IDs assigned to the provider.
     *
     * @param providerNo String provider number
     * @return Set of Integer site IDs
     */
    Set<Integer> getProviderSiteIds(String providerNo);
}
