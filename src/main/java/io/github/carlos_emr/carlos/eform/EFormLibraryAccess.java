/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.eform;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Authorizes changes to clinic eForm templates and shared assets. Library write is
 * security-equivalent to broad administrator write (see docs/eform-library-privilege.md).
 * Clinical eForm privileges cover reading templates and working with patient forms.
 *
 * @since 2026-12-04
 */
public final class EFormLibraryAccess {

    public static final String SECURITY_OBJECT = "_admin.eform";
    public static final String BROAD_SECURITY_OBJECT = "_admin";
    public static final String REFUSAL_MESSAGE = "missing required sec object (_admin.eform or _admin)";

    private EFormLibraryAccess() {
    }

    /** Returns whether the authenticated user may change the clinic library. */
    public static boolean canWrite(SecurityInfoManager security, LoggedInInfo loggedInInfo) {
        return loggedInInfo != null
                && (security.hasPrivilege(loggedInInfo, SECURITY_OBJECT, SecurityInfoManager.WRITE, null)
                || security.hasPrivilege(loggedInInfo, BROAD_SECURITY_OBJECT, SecurityInfoManager.WRITE, null));
    }

    /**
     * Requires library write access before executing an action.
     *
     * @throws SecurityException if the user lacks library write access
     */
    public static void requireWrite(SecurityInfoManager security, LoggedInInfo loggedInInfo) {
        if (!canWrite(security, loggedInInfo)) {
            throw new SecurityException(REFUSAL_MESSAGE);
        }
    }
}
