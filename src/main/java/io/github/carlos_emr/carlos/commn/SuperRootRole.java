/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn;

import java.util.List;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.utility.AsciiStrings;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The multisite super-root role named by {@code multioffice.admin.role.name}: "the real admin role
 * (the super root in oscar)".
 *
 * <p>A full administrator ({@code _admin w}) holding an active assignment of this role is the
 * installation's unrestricted administrator, even when one of their roles grants
 * {@code _site_access_privacy}. The seed data grants that object to the {@code admin} role and the
 * shipped configuration names {@code admin} as the super-root role, so without this rule a
 * multisite installation would have nobody who may administer administrators, change protected
 * privileges, generate clinic-wide BC Teleplan batches or open the batches made before the upgrade,
 * and nobody could repair that from the UI. Site-scoped administrators can neither assign this role
 * nor administer its holders ({@code UserAdminTargetValidator}).</p>
 *
 * <p>This narrows only the release's new administrative and BC Teleplan boundaries. Which sites,
 * providers and appointments a login sees ({@link SiteChoice}) is unchanged.</p>
 *
 * @since 2026-12-07
 */
public final class SuperRootRole {

    /** Configuration property naming the super-root role. */
    public static final String PROPERTY = "multioffice.admin.role.name";

    private SuperRootRole() {
    }

    /**
     * The configured super-root role name.
     *
     * @return String the trimmed role name, or {@code null} when none is configured
     */
    public static String configuredName() {
        return StringUtils.trimToNull(CarlosProperties.getInstance().getProperty(PROPERTY, ""));
    }

    /**
     * Whether the login is the installation's unrestricted administrator: it holds {@code _admin}
     * write and an active assignment of the configured super-root role. Role names compare
     * ASCII case-insensitively, so no other Unicode character folds into the role name.
     *
     * @param security SecurityInfoManager the privilege and role lookup
     * @param login    LoggedInInfo the login
     * @return boolean {@code true} when the login is a full administrator holding the super-root role
     */
    public static boolean isHeldByFullAdministrator(SecurityInfoManager security, LoggedInInfo login) {
        String name = configuredName();
        if (name == null || security == null || login == null
                || !security.hasPrivilege(login, "_admin", SecurityInfoManager.WRITE, null)) {
            return false;
        }
        List<Secuserrole> roles = security.getRoles(login);
        if (roles == null) {
            return false;
        }
        for (Secuserrole role : roles) {
            if (role != null && Integer.valueOf(1).equals(role.getActiveyn())
                    && AsciiStrings.equalsIgnoreCase(StringUtils.trimToNull(role.getRoleName()), name)) {
                return true;
            }
        }
        return false;
    }
}
