/**
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 */
package io.github.carlos_emr.carlos.providers.gate;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Shared appointment-read gate used by provider schedule entry points.
 *
 * <p>The provider schedule landing JSP directly includes the day/month JSPs so the response
 * buffering filters can append their scripts without truncating the first render. Keep that direct
 * include paired with this shared privilege check so it remains aligned with the Struts view gates.</p>
 *
 * @since 2026-05-18
 */
public final class ProviderAppointmentReadGate {

    public static final String SECURITY_OBJECT = "_appointment";
    public static final String ACCESS_RIGHT = "r";

    private ProviderAppointmentReadGate() {
    }

    /**
     * Returns whether the current provider session may read appointment schedule views.
     */
    public static boolean hasAccess(SecurityInfoManager securityInfoManager, LoggedInInfo loggedInInfo) {
        return securityInfoManager != null
                && loggedInInfo != null
                && securityInfoManager.hasPrivilege(loggedInInfo, SECURITY_OBJECT, ACCESS_RIGHT, null);
    }
}
