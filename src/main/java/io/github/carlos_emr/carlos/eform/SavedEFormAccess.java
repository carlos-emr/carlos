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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.eform;

import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.commons.lang3.StringUtils;

/**
 * The role an eForm is kept for ({@code _eform.<role>}), asked for the saved copy as opening it does.
 *
 * <p>Filling in and saving a form does not ask for its role: the schedule and a consultation link to
 * the empty form for everyone with {@code _eform} write. The pages that follow such a save work on
 * the new copy, so the provider who saved a copy may go on with it.</p>
 *
 * @since 2026-12-31
 */
public final class SavedEFormAccess {

    private SavedEFormAccess() {
    }

    /**
     * Requires the role of a saved eForm.
     *
     * @param security SecurityInfoManager the rights of the clinic
     * @param user     LoggedInInfo the authenticated user
     * @param saved    EFormData the saved copy
     * @throws SecurityException if the form is kept for a role that the user cannot read, and another
     *     provider saved this copy
     */
    public static void requireRole(SecurityInfoManager security, LoggedInInfo user, EFormData saved) {
        String role = StringUtils.trimToNull(saved.getRoleType());
        if (role == null || "null".equals(role)) {
            return;
        }
        String provider = user.getLoggedInProviderNo();
        if (provider != null && provider.equals(saved.getProviderNo())) {
            return;
        }
        if (!security.hasPrivilege(user, "_eform." + role, SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_eform." + role + ")");
        }
    }
}
