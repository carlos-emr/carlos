/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.admin.service;

import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.daos.security.SecuserroleDao;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Serializes delegated role changes on the target provider before evaluating current scope. */
@Service
public class ProviderRoleUpdateService {
    private final UserAdminTargetValidator targets;
    private final SecuserroleDao roles;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    public ProviderRoleUpdateService(UserAdminTargetValidator targets, SecuserroleDao roles) {
        this.targets = targets;
        this.roles = roles;
    }

    @Transactional
    public boolean replace(LoggedInInfo actor, String providerNo, int roleId, String previousRole, String replacement) {
        Secuserrole current = lockRoleAndCheckScope(actor, providerNo, roleId);
        if (current == null) {
            return false;
        }
        if (!targets.mayAssignRole(actor, replacement)) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }
        if (!Objects.equals(previousRole, current.getRoleName())) {
            return false;
        }
        roles.updateRoleName(roleId, replacement);
        return true;
    }

    @Transactional
    public boolean delete(LoggedInInfo actor, String providerNo, int roleId, String previousRole) {
        Secuserrole current = lockRoleAndCheckScope(actor, providerNo, roleId);
        if (current == null || !Objects.equals(previousRole, current.getRoleName())) {
            return false;
        }
        roles.deleteById(roleId);
        return true;
    }

    @Transactional
    public void add(LoggedInInfo actor, String providerNo, String roleName) {
        lockProviderAndCheckScope(actor, providerNo);
        if (!targets.mayAssignRole(actor, roleName)) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }
        Secuserrole row = new Secuserrole();
        row.setProviderNo(providerNo);
        row.setRoleName(roleName);
        row.setActiveyn(1);
        roles.save(row);
    }

    private Secuserrole lockRoleAndCheckScope(LoggedInInfo actor, String providerNo, int roleId) {
        lockProviderAndCheckScope(actor, providerNo);
        Secuserrole current = entityManager.find(Secuserrole.class, roleId, LockModeType.PESSIMISTIC_WRITE);
        if (current != null && (!providerNo.equals(current.getProviderNo())
                || (current.getRoleName() != null && !targets.mayManageExistingRole(actor, current.getRoleName())))) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }
        return current;
    }

    private void lockProviderAndCheckScope(LoggedInInfo actor, String providerNo) {
        // Role and privilege edits share one administration lock, taken before any row lock, so a
        // concurrent change to the actor's own roles is seen before this one is checked.
        targets.lockForStaffAdministration(actor);
        if (providerNo == null || providerNo.isBlank()
                || entityManager.find(ProviderData.class, providerNo, LockModeType.PESSIMISTIC_WRITE) == null
                || !targets.mayAdministerProvider(actor, providerNo)) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }
    }
}
