/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.admin.service;

import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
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

    /** What the catalogue says about a name. */
    public enum NameState { TOO_SHORT, FREE, EDITABLE, BLOCKED }

    /** @param name the name as it is stored if a role has it, otherwise as it was asked for */
    public record NameSearch(String name, NameState state) {
    }

    /** Catalogue changes apply across all sites. */
    public boolean isSiteScoped(LoggedInInfo actor) {
        return targets.isSiteScoped(actor);
    }

    public List<String> names() {
        return roles.findAllNames();
    }

    /**
     * Looks a name up.
     *
     * @param mayChange whether this user may change the catalogue; somebody who only reads it sees every role that exists
     *                  as {@link NameState#EDITABLE}
     */
    @Transactional(readOnly = true)
    public NameSearch search(LoggedInInfo actor, String name, boolean mayChange) {
        if (name.length() < 2) {
            return new NameSearch(name, NameState.TOO_SHORT);
        }
        SecRole existing = roles.findByName(name);
        if (existing != null) {
            String stored = existing.getName();
            return new NameSearch(stored, !mayChange || editable(actor, stored) ? NameState.EDITABLE : NameState.BLOCKED);
        }
        return new NameSearch(name, available(name) ? NameState.FREE : NameState.BLOCKED);
    }

    /**
     * Adds a role.
     *
     * @return whether it was stored; a name that is taken or not usable is not
     * @throws SecurityException for an administrator of single sites
     */
    @Transactional
    public boolean add(LoggedInInfo actor, String name, String ip) {
        lock(actor);
        if (!available(name)) {
            return false;
        }
        SecRole role = new SecRole();
        role.setName(name);
        role.setDescription(name);
        roles.persist(role);
        audit(actor, LogConst.ADD, name, ip);
        return true;
    }

    /**
     * Gives a role that nobody holds and that has no rights yet another name.
     *
     * @return whether it was stored
     * @throws SecurityException for an administrator of single sites
     */
    @Transactional
    public boolean rename(LoggedInInfo actor, String original, String name, String ip) {
        lock(actor);
        SecRole role = available(name) ? roles.findByName(original) : null;
        if (role == null || !original.equals(role.getName()) || !editable(actor, original)) {
            return false;
        }
        if (original.equals(role.getDescription())) {
            role.setDescription(name);
        }
        role.setName(name);
        roles.merge(role);
        audit(actor, LogConst.UPDATE, name, ip);
        return true;
    }

    /** Names are compared under the lock, so two administrators cannot store the same one. */
    private void lock(LoggedInInfo actor) {
        targets.lockForStaffAdministration(actor);
        if (isSiteScoped(actor)) {
            throw new SecurityException("missing required sec object (_admin or _admin.userAdmin)");
        }
    }

    private static void audit(LoggedInInfo actor, String action, String name, String ip) {
        LogAction.addLogStrict(actor.getLoggedInProviderNo(), action, LogConst.CON_ROLE, name, ip, null, null);
    }

    /** A fresh name must not pick up another group's grants or existing assignments. */
    private boolean available(String name) {
        if (!usable(name) || roles.findByName(name) != null) {
            return false;
        }
        String key = comparisonKey(name);
        return roles.findAllNames().stream().noneMatch(existing -> key.equals(comparisonKey(existing)));
    }

    /** Renaming only secRole would leave name-based assignments and privileges behind. */
    private boolean editable(LoggedInInfo actor, String name) {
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
