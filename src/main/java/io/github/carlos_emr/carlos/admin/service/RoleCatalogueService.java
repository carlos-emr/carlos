/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.admin.service;

import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Adds and renames unused roles in the clinic-wide catalogue. */
@Service
public class RoleCatalogueService {
    private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{Nd}][\\p{L}\\p{M}\\p{Nd} ._-]*");
    private static final Pattern SPACING = Pattern.compile("[\\s\\p{Z}]+");
    private final SecRoleDao roles;
    private final UserAdminTargetValidator targets;

    public RoleCatalogueService(SecRoleDao roles, UserAdminTargetValidator targets) {
        this.roles = roles;
        this.targets = targets;
    }

    /** Catalogue changes apply across all sites. */
    public boolean isSiteScoped(LoggedInInfo actor) {
        return targets.isSiteScoped(actor);
    }

    /** The hidden form field describes the requested operation only. Recheck both names under the lock. */
    @Transactional
    public boolean save(LoggedInInfo actor, String operation, String name) {
        targets.lockForStaffAdministration(actor);
        if (isSiteScoped(actor) || operation == null || !available(name)) {
            return false;
        }
        if (operation.equals("add" + name)) {
            SecRole role = new SecRole();
            role.setName(name);
            role.setDescription(name);
            roles.persist(role);
            return true;
        }
        if (!operation.startsWith("edit")) {
            return false;
        }
        String original = operation.substring(4);
        SecRole role = roles.findByName(original);
        if (role == null || !original.equals(role.getName()) || !editable(actor, original)) {
            return false;
        }
        if (original.equals(role.getDescription())) {
            role.setDescription(name);
        }
        role.setName(name);
        roles.merge(role);
        return true;
    }

    /** A fresh name must not pick up another group's grants or existing assignments. */
    public boolean available(String name) {
        if (!usable(name) || roles.findByName(name) != null) {
            return false;
        }
        String key = comparisonKey(name);
        return roles.findAllNames().stream().noneMatch(existing -> key.equals(comparisonKey(existing)));
    }

    /** Renaming only secRole would leave name-based assignments and privileges behind. */
    public boolean editable(LoggedInInfo actor, String name) {
        return usable(name) && targets.mayManageExistingRole(actor, name);
    }

    private boolean usable(String name) {
        return name != null && name.length() >= 2 && name.length() <= 30
                && NAME.matcher(name).matches() && !name.endsWith(" ") && !name.contains("  ")
                && name.codePoints().anyMatch(Character::isLetter)
                && !targets.isPrivilegedRoleGroup(name) && !roles.isRoleNameInUse(name);
    }

    private static String comparisonKey(String name) {
        return SPACING.matcher(name).replaceAll("").toLowerCase(Locale.ROOT);
    }
}
