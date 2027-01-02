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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.messenger.pageUtil;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Resolves whether Messenger renders the schedule top bar and Exit button for the current request and provider.
 *
 * @since 2026-12-31
 */
@Service
public class MessengerScheduleNavService {

    /** Request parameter name activating the schedule shell on Messenger pages. */
    public static final String PARAM = "scheduleNav";

    /** Request parameter value activating the schedule shell. */
    public static final String ENABLED = "1";

    private final UserPropertyDAO userPropertyDao;

    /**
     * Creates a new schedule navigation resolver.
     *
     * @param userPropertyDao UserPropertyDAO used to look up the provider's schedule navigation preference
     */
    public MessengerScheduleNavService(UserPropertyDAO userPropertyDao) {
        this.userPropertyDao = userPropertyDao;
    }

    /**
     * Resolves the schedule navigation state for a Messenger page render.
     *
     * @param scheduleNavParam String raw value of the {@code scheduleNav} request parameter, may be {@code null}
     * @param user             LoggedInInfo current signed-in provider, may be {@code null}
     * @return MessengerScheduleNav resolved navigation flags and query suffixes
     */
    public MessengerScheduleNav resolve(String scheduleNavParam, LoggedInInfo user) {
        boolean showScheduleNav = ENABLED.equals(scheduleNavParam);
        if (!showScheduleNav) {
            return MessengerScheduleNav.POPUP;
        }
        String mode = UserProperty.SCHEDULE_NAVIGATION_MODE_POPUP;
        String providerNo = user == null ? null : user.getLoggedInProviderNo();
        if (providerNo != null && !providerNo.isEmpty()) {
            UserProperty navProp = userPropertyDao.getProp(providerNo, UserProperty.SCHEDULE_NAVIGATION_MODE);
            UserProperty legacyTabProp = userPropertyDao.getProp(providerNo, UserProperty.ENCOUNTER_OPEN_IN_TAB);
            mode = UserProperty.resolveScheduleNavigationMode(
                    navProp != null ? navProp.getValue() : null,
                    legacyTabProp != null && "yes".equalsIgnoreCase(legacyTabProp.getValue()));
        }
        boolean showExitButton = !UserProperty.SCHEDULE_NAVIGATION_MODE_FOCUSED.equals(mode);
        return new MessengerScheduleNav(true, showExitButton, "&scheduleNav=1", "?scheduleNav=1");
    }
}
