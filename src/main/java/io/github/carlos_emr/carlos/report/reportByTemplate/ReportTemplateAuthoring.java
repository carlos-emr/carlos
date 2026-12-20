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
package io.github.carlos_emr.carlos.report.reportByTemplate;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Authorization for creating, uploading, editing or deleting report templates.
 *
 * @since 2026-12-04
 */
public final class ReportTemplateAuthoring {
    public static final String REFUSAL = "missing required sec object (_admin or _admin.reporting)";

    private ReportTemplateAuthoring() {
    }

    /**
     * Checks template authoring privileges without recording a failed write check.
     *
     * @param security the privilege service
     * @param user the signed-in user, or {@code null}
     * @return whether the user may author templates
     */
    public static boolean isAllowed(SecurityInfoManager security, LoggedInInfo user) {
        return user != null && (security.hasPrivilegeReadOnly(user, "_admin", SecurityInfoManager.WRITE, null)
                || security.hasPrivilegeReadOnly(user, "_admin.reporting", SecurityInfoManager.WRITE, null));
    }

    /**
     * Requires write access on {@code _admin} or {@code _admin.reporting} before editing templates.
     *
     * @param security the privilege service
     * @param user the signed-in user, or {@code null}
     * @throws SecurityException if the user may not author templates
     */
    public static void require(SecurityInfoManager security, LoggedInInfo user) {
        if (user == null || !(security.hasPrivilege(user, "_admin", SecurityInfoManager.WRITE, null)
                || security.hasPrivilege(user, "_admin.reporting", SecurityInfoManager.WRITE, null))) {
            throw new SecurityException(REFUSAL);
        }
    }
}
