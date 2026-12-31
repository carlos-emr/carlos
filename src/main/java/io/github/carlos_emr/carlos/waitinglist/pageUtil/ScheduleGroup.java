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
 * Modifications by CARLOS Contributors, 2026: rewritten from WLWaitingListBeanHandler.java and WLPatientWaitingListBean.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.waitinglist.pageUtil;

import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.utility.SessionConstants;

import jakarta.servlet.http.HttpServletRequest;

/**
 * The schedule group that the signed-in user works with: waiting lists belong to a group.
 *
 * @since 2026-12-31
 */
final class ScheduleGroup {

    private ScheduleGroup() { }

    /** @return its name, or an empty text if the user has none */
    static String of(HttpServletRequest request) {
        ProviderPreference preference = (ProviderPreference) request.getSession()
                .getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE);
        return preference == null || preference.getMyGroupNo() == null ? "" : preference.getMyGroupNo();
    }
}
