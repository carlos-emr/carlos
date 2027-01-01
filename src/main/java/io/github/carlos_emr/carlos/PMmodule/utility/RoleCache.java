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
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * Modifications by CARLOS Contributors, 2026.
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.PMmodule.utility;

import io.github.carlos_emr.carlos.PMmodule.dao.DefaultRoleAccessDAO;
import io.github.carlos_emr.carlos.PMmodule.model.DefaultRoleAccess;
import io.github.carlos_emr.carlos.commn.dao.CaisiAccessTypeDao;
import io.github.carlos_emr.carlos.commn.model.CaisiAccessType;
import io.github.carlos_emr.carlos.daos.security.SecroleDao;
import io.github.carlos_emr.carlos.model.security.Secrole;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Publishes an immutable snapshot of roles, access types, and default role access grants loaded
 * from injected DAOs.
 */
@Component
public class RoleCache {

    private record Snapshot(
            Map<Long, Secrole> roles,
            Map<String, Integer> accessTypes,
            Map<Long, Set<Long>> defaultAccess) {}

    private final SecroleDao secroleDao;
    private final DefaultRoleAccessDAO defaultRoleAccessDAO;
    private final CaisiAccessTypeDao accessTypeDao;
    private final Object updateLock = new Object();
    private final AtomicReference<Snapshot> snapshot = new AtomicReference<>();

    /**
     * Creates a role cache backed by the supplied DAOs.
     *
     * @param secroleDao SecroleDao used to load role definitions
     * @param defaultRoleAccessDAO DefaultRoleAccessDAO used to load default role grants
     * @param accessTypeDao CaisiAccessTypeDao used to load access type identifiers
     */
    @Autowired
    public RoleCache(
            SecroleDao secroleDao,
            DefaultRoleAccessDAO defaultRoleAccessDAO,
            CaisiAccessTypeDao accessTypeDao) {
        this.secroleDao = secroleDao;
        this.defaultRoleAccessDAO = defaultRoleAccessDAO;
        this.accessTypeDao = accessTypeDao;
    }

    /** A failed or held reload must preserve the previous complete policy, never publish partial maps. */
    public void reload() {
        synchronized (updateLock) {
            Map<String, Integer> accessTypes = new HashMap<>();
            for (CaisiAccessType at : accessTypeDao.findAll())
                accessTypes.put(at.getName(), at.getId());
            Map<Long, Secrole> roles = new HashMap<>();
            for (Secrole role : secroleDao.getRoles()) roles.put(role.getId(), role);
            Map<Long, Set<Long>> defaults = new HashMap<>();
            for (DefaultRoleAccess access : defaultRoleAccessDAO.findAll()) {
                defaults.computeIfAbsent(access.getAccessTypeId(), ignored -> new HashSet<>())
                        .add(access.getRoleId());
            }
            Map<Long, Set<Long>> frozenDefaults = new HashMap<>();
            defaults.forEach((type, selected) -> frozenDefaults.put(type, Set.copyOf(selected)));
            snapshot.set(
                    new Snapshot(
                            Map.copyOf(roles), Map.copyOf(accessTypes), Map.copyOf(frozenDefaults)));
        }
    }

    /**
     * Returns whether the given role holds default access to the named access type.
     *
     * @param accessTypeName String access type name
     * @param roleId long role identifier
     * @return boolean {@code true} if granted by the current snapshot, otherwise {@code false}
     */
    public boolean hasAccess(String accessTypeName, long roleId) {
        Snapshot current = requiredSnapshot();
        Integer accessTypeId = current.accessTypes().get(accessTypeName);
        if (accessTypeId == null) {
            MiscUtils.getLogger().warn("Access Type not found:" + accessTypeName);
            return false;
        }
        Set<Long> roles = current.defaultAccess().get(accessTypeId.longValue());
        return roles != null && roles.contains(roleId);
    }

    /**
     * Returns the cached role for the given identifier.
     *
     * @param id Long role identifier
     * @return Secrole matching role, or {@code null} when absent
     */
    public Secrole getRole(Long id) {
        return requiredSnapshot().roles().get(id);
    }

    /**
     * Replaces one role entry in the published snapshot while preserving access types and defaults.
     *
     * @param roleId Long role identifier
     * @param role Secrole replacement role
     */
    public void setRole(Long roleId, Secrole role) {
        synchronized (updateLock) {
            Snapshot current = requiredSnapshot();
            Map<Long, Secrole> roles = new HashMap<>(current.roles());
            roles.put(roleId, role);
            snapshot.set(
                    new Snapshot(Map.copyOf(roles), current.accessTypes(), current.defaultAccess()));
        }
    }

    private Snapshot requiredSnapshot() {
        Snapshot current = snapshot.get();
        if (current == null) throw new IllegalStateException("ROLE_CACHE_NOT_INITIALIZED");
        return current;
    }
}
