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
 * Modifications by CARLOS Contributors, 2026: rewritten from ProviderNotification2Action.java.
 */

package io.github.carlos_emr.carlos.commn.service;

import java.time.Instant;
import java.util.Date;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.UserDSMessagePrefsDao;
import io.github.carlos_emr.carlos.commn.model.UserDSMessagePrefs;

/**
 * Stores that a provider has seen a message about a resource.
 *
 * @since 2026-12-31
 */
@Service
public class ProviderNotificationPersister {

    /** The most characters that the type and the number of a resource can have in the table. */
    public static final int LONGEST = 255;

    private final UserDSMessagePrefsDao notifications;

    public ProviderNotificationPersister(UserDSMessagePrefsDao notifications) {
        this.notifications = notifications;
    }

    /** Archives the older notes of the provider about this resource and stores a new one. @return its number */
    @Transactional
    public Integer replace(String providerNo, String resourceType, String resourceId) {
        for (UserDSMessagePrefs older : notifications.findMessages(providerNo, resourceType, resourceId, false)) {
            older.setArchived(true);
            notifications.merge(older);
        }
        UserDSMessagePrefs seen = new UserDSMessagePrefs();
        seen.setProviderNo(providerNo);
        seen.setResourceType(resourceType);
        seen.setResourceId(resourceId);
        seen.setArchived(false);
        seen.setResourceUpdatedDate(Date.from(Instant.now()));
        notifications.persist(seen);
        return seen.getId();
    }
}
