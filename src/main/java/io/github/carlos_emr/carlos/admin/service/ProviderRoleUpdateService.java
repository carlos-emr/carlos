/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.admin.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.commn.dao.RecycleBinDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.commn.model.RecycleBin;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import io.github.carlos_emr.carlos.daos.security.SecuserroleDao;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Changes the roles of a provider. Every change waits for the lock of the role administration and for the row of the
 * provider, and only then asks what the administrator may do and reads what it changes. The role, its copy in the recycle
 * bin, the primary role and the audit row are stored together or not at all.
 *
 * <p>The number of the program is that of the program that holds the primary roles, or {@code null} if there is none.</p>
 */
@Service
public class ProviderRoleUpdateService {
    private final UserAdminTargetValidator targets;
    private final SecuserroleDao roles;
    private final SecRoleDao configuredRoles;
    private final ProgramProviderDAO memberships;
    private final RecycleBinDao recycleBin;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    public ProviderRoleUpdateService(UserAdminTargetValidator targets, SecuserroleDao roles, SecRoleDao configuredRoles,
            ProgramProviderDAO memberships, RecycleBinDao recycleBin) {
        this.targets = targets;
        this.roles = roles;
        this.configuredRoles = configuredRoles;
        this.memberships = memberships;
        this.recycleBin = recycleBin;
    }

    /** What became of a role that an administrator gave to a provider. */
    public enum Assignment {
        STORED,
        /** The provider holds the role already. Nothing was stored, so that deleting one row takes the role away. */
        HELD_ALREADY,
        /** A colleague has changed or removed the row in the meantime. Nothing was stored. */
        ROW_CHANGED
    }

    /**
     * Puts another role in the place of one that the provider holds.
     *
     * @param previousRole the role that the administrator saw
     */
    @Transactional
    public Assignment replace(LoggedInInfo actor, String providerNo, int roleId, String previousRole, String replacement,
            Long programId, String ip) {
        Secuserrole current = lockRoleAndCheckScope(actor, providerNo, roleId);
        if (current == null) {
            return Assignment.ROW_CHANGED;
        }
        requireAssignable(actor, replacement);
        if (!Objects.equals(previousRole, current.getRoleName())) {
            return Assignment.ROW_CHANGED;
        }
        if (activeRoles(providerNo).stream().anyMatch(role -> replacement.equals(role.getRoleName())
                && !Objects.equals(roleId, role.getId()))) {
            return Assignment.HELD_ALREADY;
        }
        roles.updateRoleName(roleId, replacement);
        keepCopy(actor, providerNo, previousRole, "<role_id>" + roleId + "</role_id>");
        audit(actor, LogConst.UPDATE, providerNo + "|" + previousRole + ">" + replacement, ip);
        if (programId != null) {
            // The primary role follows this change only when it was the replaced role, or when none was set yet.
            ProgramProvider membership = memberships.getProgramProvider(providerNo, programId) == null
                    ? newMembership(providerNo, programId)
                    : membershipWithRole(providerNo, programId, previousRole);
            if (membership != null) {
                makePrimary(membership, configuredRoles.findByName(replacement));
            }
        }
        return Assignment.STORED;
    }

    /**
     * Takes a role away. If it was the primary role, another active role of the provider becomes the primary one.
     *
     * @param previousRole the role that the administrator saw
     * @return whether the role was deleted; it is not if a colleague has changed or removed it in the meantime
     */
    @Transactional
    public boolean delete(LoggedInInfo actor, String providerNo, int roleId, String previousRole, Long programId, String ip) {
        Secuserrole current = lockRoleAndCheckScope(actor, providerNo, roleId);
        if (current == null || !Objects.equals(previousRole, current.getRoleName())) {
            return false;
        }
        roles.deleteById(roleId);
        keepCopy(actor, providerNo, previousRole, "");
        audit(actor, LogConst.DELETE, providerNo + "|" + previousRole, ip);
        ProgramProvider membership = programId == null ? null : membershipWithRole(providerNo, programId, previousRole);
        if (membership != null) {
            SecRole next = activeRoles(providerNo).stream().map(Secuserrole::getRoleName).map(configuredRoles::findByName)
                    .filter(Objects::nonNull).findFirst().orElse(null);
            if (next == null) {
                memberships.deleteProgramProvider(membership.getId());
            } else {
                makePrimary(membership, next);
            }
        }
        return true;
    }

    /**
     * Gives a provider a role that is not active for this provider yet; the same form sent twice stores one row. It becomes
     * the primary role only of a provider who has none.
     */
    @Transactional
    public Assignment add(LoggedInInfo actor, String providerNo, String roleName, Long programId, String ip) {
        lockProviderAndCheckScope(actor, providerNo);
        requireAssignable(actor, roleName);
        if (holds(providerNo, roleName)) {
            return Assignment.HELD_ALREADY;
        }
        Secuserrole row = new Secuserrole();
        row.setProviderNo(providerNo);
        row.setRoleName(roleName);
        row.setActiveyn(1);
        roles.save(row);
        audit(actor, LogConst.ADD, providerNo + "|" + roleName, ip);
        if (programId != null && memberships.getProgramProvider(providerNo, programId) == null) {
            makePrimary(newMembership(providerNo, programId), configuredRoles.findByName(roleName));
        }
        return Assignment.STORED;
    }

    /**
     * Makes a role the primary role of a provider.
     *
     * @return whether it was; only a role that the provider holds and that is active can be the primary one
     */
    @Transactional
    public boolean setPrimary(LoggedInInfo actor, String providerNo, String roleName, long programId, String ip) {
        lockProviderAndCheckScope(actor, providerNo);
        requireAssignable(actor, roleName);
        SecRole role = holds(providerNo, roleName) ? configuredRoles.findByName(roleName) : null;
        if (role == null) {
            return false;
        }
        ProgramProvider membership = memberships.getProgramProvider(providerNo, programId);
        makePrimary(membership == null ? newMembership(providerNo, programId) : membership, role);
        audit(actor, LogConst.UPDATE, providerNo + "|primaryRole>" + roleName, ip);
        return true;
    }

    private static ProgramProvider newMembership(String providerNo, Long programId) {
        ProgramProvider membership = new ProgramProvider();
        membership.setProgramId(programId);
        membership.setProviderNo(providerNo);
        return membership;
    }

    /** @return {@code null} also for a role that is no longer configured: it cannot be the primary one */
    private ProgramProvider membershipWithRole(String providerNo, Long programId, String roleName) {
        SecRole role = configuredRoles.findByName(roleName);
        return role == null ? null : memberships.getProgramProvider(providerNo, programId, role.getId().longValue());
    }

    private void makePrimary(ProgramProvider membership, SecRole role) {
        membership.setRoleId(role.getId().longValue());
        memberships.saveProgramProvider(membership);
    }

    private boolean holds(String providerNo, String roleName) {
        return activeRoles(providerNo).stream().anyMatch(role -> roleName.equals(role.getRoleName()));
    }

    /** What is stored now: until this transaction is committed, the cache still holds the roles as they were before it. */
    @SuppressWarnings("unchecked")
    private List<Secuserrole> activeRoles(String providerNo) {
        try (var _ = DaoCacheSupport.bypassAuthorizationCaches()) {
            return roles.findActiveByProviderNo(providerNo);
        }
    }

    private void keepCopy(LoggedInInfo actor, String providerNo, String roleName, String more) {
        RecycleBin copy = new RecycleBin();
        copy.setProviderNo(actor.getLoggedInProviderNo());
        copy.setUpdateDateTime(new Date());
        copy.setTableName("secUserRole");
        copy.setKeyword(providerNo + "|" + roleName);
        copy.setTableContent("<provider_no>" + providerNo + "</provider_no><role_name>" + roleName + "</role_name>" + more);
        recycleBin.persist(copy);
    }

    /** In this transaction: a change that is undone leaves no audit row, and none is stored without its audit row. */
    private static void audit(LoggedInInfo actor, String action, String contentId, String ip) {
        LogAction.addLogStrict(actor.getLoggedInProviderNo(), action, LogConst.CON_ROLE, contentId, ip, null, null);
    }

    private void requireAssignable(LoggedInInfo actor, String roleName) {
        if (!targets.mayAssignRole(actor, roleName)) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }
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
