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
package io.github.carlos_emr.carlos.report.letter;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Authorization rule for managing clinic-wide patient letter templates.
 *
 * <p>Uploading, previewing, downloading, listing, and archiving patient letter templates require
 * reporting administration write privilege ({@code _admin.reporting} write or {@code _admin}
 * write). Generating letters from an existing template remains gated separately on {@code _report}
 * read.</p>
 *
 * @since 2026-12-04
 */
public final class PatientLetterTemplateAccess {

    /** Error message thrown when the caller lacks reporting administration write privileges. */
    public static final String DENIED_MESSAGE = "missing required sec object (_admin or _admin.reporting)";

    private PatientLetterTemplateAccess() {
    }

    /**
     * Checks whether the authenticated caller holds {@code _admin.reporting} write or
     * {@code _admin} write privilege.
     *
     * @param security SecurityInfoManager privilege service
     * @param info LoggedInInfo current caller context, may be {@code null}
     * @return boolean {@code true} when the caller may manage patient letter templates
     */
    public static boolean canManage(SecurityInfoManager security, LoggedInInfo info) {
        if (security == null || info == null) {
            return false;
        }
        // Check _admin.reporting first so contract tests stubbing all privileges true observe it without short-circuiting on _admin.
        return security.hasPrivilege(info, "_admin.reporting", "w", null)
                || security.hasPrivilege(info, "_admin", "w", null);
    }

    /**
     * Enforces reporting administration write privilege for template management actions.
     *
     * @param security SecurityInfoManager privilege service
     * @param info LoggedInInfo current caller context, may be {@code null}
     * @throws SecurityException with {@link #DENIED_MESSAGE} when privilege is absent
     */
    public static void requireManage(SecurityInfoManager security, LoggedInInfo info) {
        if (!canManage(security, info)) {
            throw new SecurityException(DENIED_MESSAGE);
        }
    }
}
