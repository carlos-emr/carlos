/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.hrm.web;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The right to administer HRM, which either of two security objects gives.
 *
 * @since 2026-12-29
 */
final class HrmAdminRight {

    private HrmAdminRight() {
    }

    /** @param level for example {@link SecurityInfoManager#WRITE} */
    static boolean has(SecurityInfoManager rights, LoggedInInfo user, String level) {
        return rights.hasPrivilege(user, "_hrm.administrator", level, null)
                || rights.hasPrivilege(user, "_admin.hrm", level, null);
    }
}
