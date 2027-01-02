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
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.admin.service;

import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.admin.support.AssignableRoles;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.SuperRootRole;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Shared server-side target, privilege-ceiling, and multisite boundary validator for
 * user, role, privilege, provider, and group administration.
 *
 * <p>Enforces two complementary authorization boundaries consistently across write services,
 * Struts actions, edit forms, and administrative listings:</p>
 * <ul>
 *   <li><strong>Privilege dominance (single-site and multisite):</strong> a delegated user
 *       administrator holding {@code _admin.userAdmin w} without full {@code _admin w} cannot
 *       administer accounts that hold full {@code _admin} / {@code _all} authority, cannot assign
 *       the {@code admin} role or any role granting {@code _admin} / {@code _all}, and cannot
 *       rebind {@code Security.providerNo} or escalate via {@code secObjPrivilege}. Such an
 *       administrator also cannot assign or remove a role that grants protected {@code _admin.*}
 *       or access-privacy rights they do not hold themselves, nor any role granting
 *       {@code _admin.userAdmin} (user administration is delegated only by a full administrator).
 *       No administrator except an unrestricted super-administrator may administer their own
 *       account.</li>
 *   <li><strong>Multisite boundary ({@code multisites=on} and {@code _site_access_privacy r}):</strong>
 *       a site-scoped administrator may act only on providers, logins, site assignments, and group
 *       memberships sharing at least one active site with the actor, and may never administer or
 *       assign the configured super-root role ({@code multioffice.admin.role.name}). A full
 *       administrator holding that role is the installation's unrestricted administrator and is
 *       never site-scoped ({@link #isSiteScoped}).</li>
 * </ul>
 *
 * @since 2026-12-06
 */
@Service
@Transactional(readOnly = true)
public class UserAdminTargetValidator {

    /** Standardized error message for target-scope and privilege-ceiling refusals. */
    public static final String OUT_OF_SCOPE = "target is outside this administrator's site scope";

    /** Security object representing full clinic administration. */
    public static final String ADMIN_SECURITY_OBJECT = "_admin";

    /** Wildcard security object representing all clinic privileges. */
    public static final String ALL_SECURITY_OBJECT = "_all";

    /** Built-in administrator role name. */
    public static final String ADMIN_ROLE_NAME = "admin";

    /** Special principal wildcard group in {@code secObjPrivilege}. */
    public static final String PRINCIPAL_ROLE_GROUP = "_principal";

    /** Multisite access-privacy security object. */
    public static final String SITE_ACCESS_PRIVACY = "_site_access_privacy";

    /** Team access-privacy security object. */
    public static final String TEAM_ACCESS_PRIVACY = "_team_access_privacy";

    /** Configuration property naming the multisite super-root role. */
    public static final String MULTIOFFICE_ADMIN_ROLE_PROP = SuperRootRole.PROPERTY;

    /** The delegation object itself; a role granting it is never assignable by a delegated administrator. */
    public static final String USER_ADMIN_SECURITY_OBJECT = "_admin.userAdmin";

    private static final List<String> PRIVILEGED_ADMIN_OBJECTS = List.of(ADMIN_SECURITY_OBJECT, ALL_SECURITY_OBJECT);

    /**
     * {@code secObjPrivilege.objectName} LIKE patterns that reach every protected object below
     * {@code _admin} / {@code _all} ({@link #isProtectedSecurityObject} confirms each match).
     */
    private static final List<String> PROTECTED_SUB_OBJECT_PATTERNS =
            List.of(ADMIN_SECURITY_OBJECT + ".%", SITE_ACCESS_PRIVACY + "%", TEAM_ACCESS_PRIVACY + "%",
                    "_hrm.administrator%", "_cds_import%", "_cds_export%", "_demographicExport%");

    private final SecurityInfoManager securityInfoManager;
    private final SiteDao siteDao;
    private final SecUserRoleDao secUserRoleDao;
    private final SecurityDao securityDao;
    private final SecObjPrivilegeDao secObjPrivilegeDao;
    private final SecRoleDao secRoleDao;

    /**
     * Creates the validator with Spring-injected security and persistence collaborators.
     *
     * @param securityInfoManager SecurityInfoManager privilege evaluator for the acting session
     * @param siteDao             SiteDao active-site lookup for multisite boundary checks
     * @param secUserRoleDao      SecUserRoleDao active role assignments for target providers
     * @param securityDao         SecurityDao login record lookup for security-record targets
     * @param secObjPrivilegeDao  SecObjPrivilegeDao privilege table lookup for admin-role dominance
     * @param secRoleDao          SecRoleDao configured security roles
     */
    @Autowired
    public UserAdminTargetValidator(SecurityInfoManager securityInfoManager,
                                    SiteDao siteDao,
                                    SecUserRoleDao secUserRoleDao,
                                    SecurityDao securityDao,
                                    SecObjPrivilegeDao secObjPrivilegeDao,
                                    SecRoleDao secRoleDao) {
        this.securityInfoManager = securityInfoManager;
        this.siteDao = siteDao;
        this.secUserRoleDao = secUserRoleDao;
        this.securityDao = securityDao;
        this.secObjPrivilegeDao = secObjPrivilegeDao;
        this.secRoleDao = secRoleDao;
    }

    /**
     * Checks whether the actor holds full {@code _admin} write privilege.
     *
     * @param actor LoggedInInfo the acting administrator
     * @return boolean {@code true} when {@code actor} has {@code _admin w}
     */
    public boolean isFullAdmin(LoggedInInfo actor) {
        return actor != null
                && securityInfoManager.hasPrivilege(actor, ADMIN_SECURITY_OBJECT, SecurityInfoManager.WRITE, null);
    }

    /**
     * Checks whether multisite site-access privacy restricts the actor.
     *
     * <p>A full administrator ({@code _admin w}) who holds the configured super-root role
     * ({@code multioffice.admin.role.name}, "the real admin role", see {@link SuperRootRole}) is
     * never site-scoped: that role names the installation's unrestricted administrators, whom
     * site-scoped administrators may neither administer nor assign. The seed data grants the {@code admin} role
     * {@code _site_access_privacy} and the shipped configuration names {@code admin} as the
     * super-root role, so without this exemption a multisite installation would have no
     * unrestricted administrator after upgrading, and nobody could repair that from the UI.</p>
     *
     * @param actor LoggedInInfo the acting administrator
     * @return boolean {@code true} when multisites is enabled, {@code actor} holds
     *         {@code _site_access_privacy r}, and {@code actor} is not a full administrator holding
     *         the super-root role
     */
    public boolean isSiteScoped(LoggedInInfo actor) {
        if (actor == null
                || !IsPropertiesOn.isMultisitesEnable()
                || !securityInfoManager.hasPrivilegeOrThrow(actor, SITE_ACCESS_PRIVACY, SecurityInfoManager.READ, null)) {
            return false;
        }
        return !SuperRootRole.isHeldByFullAdministrator(securityInfoManager, actor);
    }

    /**
     * Checks whether the actor is an unrestricted super-administrator (full {@code _admin w}
     * and not restricted by multisite {@code _site_access_privacy}).
     *
     * @param actor LoggedInInfo the acting administrator
     * @return boolean {@code true} when the actor has unrestricted administrative authority
     */
    public boolean isSuperAdmin(LoggedInInfo actor) {
        return isFullAdmin(actor) && !isSiteScoped(actor);
    }

    /**
     * Returns the set of active site IDs assigned to the given provider.
     *
     * @param providerNo String the provider number
     * @return Set&lt;Integer&gt; active site IDs assigned to {@code providerNo}; never {@code null}
     */
    public Set<Integer> assignedActiveSiteIds(String providerNo) {
        String normalized = StringUtils.trimToNull(providerNo);
        if (normalized == null) {
            return Collections.emptySet();
        }
        return siteDao.findActiveSiteIdsByProviderNo(normalized);
    }

    /**
     * Checks whether the actor and target provider share at least one active site.
     *
     * @param actor            LoggedInInfo the acting administrator
     * @param targetProviderNo String the target provider number
     * @return boolean {@code true} when both providers share at least one active site
     */
    public boolean sharesActiveSiteWith(LoggedInInfo actor, String targetProviderNo) {
        if (actor == null) {
            return false;
        }
        String actorProviderNo = StringUtils.trimToNull(actor.getLoggedInProviderNo());
        String target = StringUtils.trimToNull(targetProviderNo);
        if (actorProviderNo == null || target == null || target.startsWith("-")) {
            return false;
        }
        Set<Integer> actorSites = assignedActiveSiteIds(actorProviderNo);
        if (actorSites.isEmpty()) {
            return false;
        }
        Set<Integer> targetSites = assignedActiveSiteIds(target);
        for (Integer siteId : targetSites) {
            if (actorSites.contains(siteId)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Checks whether the actor may assign a provider to the given site ID.
     *
     * @param actor  LoggedInInfo the acting administrator
     * @param siteId Integer the candidate site ID
     * @return boolean {@code true} when unrestricted or {@code siteId} is one of the actor's active sites
     */
    public boolean mayAssignSite(LoggedInInfo actor, Integer siteId) {
        if (actor == null || siteId == null) {
            return false;
        }
        if (!isSiteScoped(actor)) {
            return true;
        }
        return assignedActiveSiteIds(actor.getLoggedInProviderNo()).contains(siteId);
    }

    /**
     * Checks whether the actor may assign a provider to every site ID in the collection.
     *
     * @param actor   LoggedInInfo the acting administrator
     * @param siteIds Collection&lt;Integer&gt; candidate site IDs
     * @return boolean {@code true} when unrestricted or every site ID belongs to the actor's active sites
     */
    public boolean mayAssignSites(LoggedInInfo actor, Collection<Integer> siteIds) {
        if (actor == null) {
            return false;
        }
        if (!isSiteScoped(actor) || siteIds == null || siteIds.isEmpty()) {
            return true;
        }
        Set<Integer> allowed = assignedActiveSiteIds(actor.getLoggedInProviderNo());
        for (Integer siteId : siteIds) {
            if (siteId == null || !allowed.contains(siteId)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Checks whether a target provider currently holds full {@code _admin} or {@code _all}
     * authority through an active role assignment or a direct provider privilege row.
     *
     * @param providerNo String the target provider number
     * @return boolean {@code true} when the provider holds full administrative authority
     */
    public boolean holdsFullAdminAuthority(String providerNo) {
        String target = StringUtils.trimToNull(providerNo);
        if (target == null) {
            return false;
        }
        return holdsFullAdminAuthority(target, fullAdminGrantingGroups());
    }

    private boolean holdsFullAdminAuthority(String target, Set<String> privilegedGroupsLower) {
        if (privilegedGroupsLower.contains(asciiLower(target))) {
            return true;
        }
        List<SecUserRole> roles = secUserRoleDao.getUserRoles(target);
        if (roles == null) {
            return false;
        }
        for (SecUserRole role : roles) {
            if (role == null || !Boolean.TRUE.equals(role.getActive())) {
                continue;
            }
            String roleName = StringUtils.trimToNull(role.getRoleName());
            if (roleName == null) {
                continue;
            }
            String roleLower = asciiLower(roleName);
            if (ADMIN_ROLE_NAME.equals(roleLower) || privilegedGroupsLower.contains(roleLower)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Checks whether a target provider holds an active assignment of the configured
     * multisite super-root role ({@code multioffice.admin.role.name}).
     *
     * @param providerNo String the target provider number
     * @return boolean {@code true} when the provider holds the active super-root role
     */
    public boolean holdsSuperRootRole(String providerNo) {
        String superRootRole = superRootRoleName();
        String target = StringUtils.trimToNull(providerNo);
        if (superRootRole == null || target == null) {
            return false;
        }
        return holdsSuperRootRole(target, asciiLower(superRootRole));
    }

    private boolean holdsSuperRootRole(String target, String superRootLower) {
        if (superRootLower == null) {
            return false;
        }
        List<SecUserRole> roles = secUserRoleDao.getUserRoles(target);
        if (roles == null) {
            return false;
        }
        for (SecUserRole role : roles) {
            if (role != null && Boolean.TRUE.equals(role.getActive())) {
                String assigned = StringUtils.trimToNull(role.getRoleName());
                if (assigned != null && superRootLower.equals(asciiLower(assigned))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Checks whether the actor may administer the target provider (roles, login credentials,
     * MFA state, or provider record).
     *
     * @param actor      LoggedInInfo the acting administrator
     * @param providerNo String the target provider number
     * @return boolean {@code true} when the target is within both the actor's site scope and privilege
     *         ceiling; always {@code false} for the actor's own provider number unless the actor is an
     *         unrestricted super-administrator
     */
    public boolean mayAdministerProvider(LoggedInInfo actor, String providerNo) {
        if (actor == null) {
            return false;
        }
        boolean fullAdmin = isFullAdmin(actor);
        boolean siteScoped = isSiteScoped(actor);
        if (fullAdmin && !siteScoped) {
            return true;
        }

        String target = StringUtils.trimToNull(providerNo);
        if (target == null || target.startsWith("-") || target.equals(StringUtils.trim(actor.getLoggedInProviderNo()))) {
            // Below super-admin, an administrator never administers their own account: otherwise a
            // delegated or site-scoped admin could grant themselves roles or strip a restricting one.
            return false;
        }
        if (siteScoped && (!sharesActiveSiteWith(actor, target) || holdsSuperRootRole(target))) {
            return false;
        }
        // Only unrestricted super-admins (handled above) may administer accounts holding full _admin/_all authority.
        return !holdsFullAdminAuthority(target);
    }

    /**
     * Batch-filters a collection of candidate provider numbers to those the actor is permitted
     * to administer, hoisting shared actor-level lookups (privilege flags, active actor sites,
     * full-admin privilege groups, and super-root role name) once for the entire page.
     *
     * @param actor       LoggedInInfo the acting administrator
     * @param providerNos Collection&lt;String&gt; candidate provider numbers
     * @return Set&lt;String&gt; subset of {@code providerNos} that {@code actor} may administer
     */
    public Set<String> filterAdministrableProviderNos(LoggedInInfo actor, Collection<String> providerNos) {
        if (actor == null || providerNos == null || providerNos.isEmpty()) {
            return Collections.emptySet();
        }
        boolean fullAdmin = isFullAdmin(actor);
        boolean siteScoped = isSiteScoped(actor);
        if (fullAdmin && !siteScoped) {
            Set<String> allowed = new HashSet<>(providerNos);
            allowed.remove(null);
            return allowed;
        }

        Set<Integer> actorSites = siteScoped ? assignedActiveSiteIds(actor.getLoggedInProviderNo()) : Collections.emptySet();
        if (siteScoped && actorSites.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> privilegedGroupsLower = fullAdminGrantingGroups();
        String superRoot = siteScoped ? superRootRoleName() : null;
        String superRootLower = superRoot != null ? asciiLower(superRoot) : null;
        String self = StringUtils.trim(actor.getLoggedInProviderNo());

        Set<String> allowed = new HashSet<>();
        Set<String> seen = new HashSet<>();
        for (String raw : providerNos) {
            String target = StringUtils.trimToNull(raw);
            if (target == null || target.startsWith("-") || target.equals(self) || !seen.add(raw)) {
                continue;
            }
            if (matchesSiteScope(target, siteScoped, actorSites, superRootLower)
                    && !holdsFullAdminAuthority(target, privilegedGroupsLower)) {
                allowed.add(raw);
            }
        }
        return allowed;
    }

    private boolean matchesSiteScope(String target, boolean siteScoped, Set<Integer> actorSites, String superRoot) {
        return !siteScoped || (!Collections.disjoint(actorSites, assignedActiveSiteIds(target))
                && !holdsSuperRootRole(target, superRoot));
    }

    /**
     * Checks whether the actor may administer the login identified by {@code securityNo}.
     *
     * @param actor      LoggedInInfo the acting administrator
     * @param securityNo Integer the {@code security.security_no} identifier
     * @return boolean {@code true} when the actor may administer the login's owning provider
     */
    public boolean mayAdministerLogin(LoggedInInfo actor, Integer securityNo) {
        if (actor == null || securityNo == null) {
            return false;
        }
        if (isSuperAdmin(actor)) {
            return true;
        }
        Security login = securityDao.find(securityNo);
        if (login == null) {
            return false;
        }
        return mayAdministerProvider(actor, login.getProviderNo());
    }

    /** Acquire the administration lock and re-read the actor's authority inside a caller's write transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockForStaffAdministration(LoggedInInfo actor) {
        secRoleDao.lockRoleAdministration();
        if (actor == null || (!isFullAdmin(actor)
                && !securityInfoManager.hasPrivilege(actor, USER_ADMIN_SECURITY_OBJECT, SecurityInfoManager.WRITE, null))) {
            throw new SecurityException(OUT_OF_SCOPE);
        }
    }

    /** Keep a login mutation and its target check in the same transaction as the current role state. */
    @Transactional
    public <T> T changeStaffLogin(LoggedInInfo actor, Supplier<T> write) {
        lockForStaffAdministration(actor);
        return write.get();
    }

    /**
     * Rechecks the actor, target, and stored assignment under the same lock and transaction as
     * the role and program-membership writes. Passes the stored former role to the audit writer.
     */
    @Transactional
    public String changeStaffRole(LoggedInInfo actor, String providerNo, String newRole, Integer assignmentId,
                                  Function<String, String> save) {
        lockForStaffAdministration(actor);
        if (!mayAdministerProvider(actor, providerNo)
                || (newRole != null && !"-".equals(newRole) && !mayAssignRole(actor, newRole))) {
            throw new SecurityException(OUT_OF_SCOPE);
        }
        String formerRole = null;
        if (assignmentId != null) {
            SecUserRole current = secUserRoleDao.find(assignmentId.longValue());
            if (current == null || !providerNo.equals(current.getProviderNo()) || !mayManageExistingRole(actor, current.getRoleName())) {
                throw new SecurityException(OUT_OF_SCOPE);
            }
            formerRole = current.getRoleName();
        }
        boolean scoped = inheritSitePrivacy(actor, providerNo);
        String result = save.apply(formerRole);
        if (scoped) requireEffectiveSitePrivacy(providerNo);
        return result;
    }

    /** Pin site privacy independently of role changes inside the staff write transaction. */
    boolean inheritSitePrivacy(LoggedInInfo actor, String providerNo) {
        if (!isSiteScoped(actor)) return false;
        String principal = asciiLower(providerNo.trim());
        for (SecRole role : secRoleDao.findAllOrderByRole()) {
            if (role != null && role.getName() != null && principal.equals(asciiLower(role.getName().trim()))) {
                throw new SecurityException(OUT_OF_SCOPE);
            }
        }
        SecObjPrivilegePrimaryKey id = new SecObjPrivilegePrimaryKey(providerNo, SITE_ACCESS_PRIVACY);
        SecObjPrivilege existing = secObjPrivilegeDao.findForUpdate(id);
        if (existing != null) {
            var row = new OscarRoleObjectPrivilege.PrivilegeRow(SITE_ACCESS_PRIVACY, providerNo,
                    existing.getPrivilege(), existing.getPriority());
            if (!OscarRoleObjectPrivilege.evaluateRows(List.of(row), SITE_ACCESS_PRIVACY,
                    providerNo, List.of(), false, "r")) throw new SecurityException(OUT_OF_SCOPE);
            return true;
        }
        SecObjPrivilege privacy = new SecObjPrivilege();
        privacy.setId(id);
        privacy.setPrivilege("r");
        privacy.setPriority(1);
        privacy.setProviderNo(actor.getLoggedInProviderNo());
        secObjPrivilegeDao.persist(privacy);
        return true;
    }

    /** Evaluate the saved roles before commit. A higher priority role may override the direct grant. */
    void requireEffectiveSitePrivacy(String providerNo) {
        try (var ignored = DaoCacheSupport.bypassAuthorizationCaches()) {
            List<String> roles = secUserRoleDao.getUserRoles(providerNo).stream()
                    .map(SecUserRole::getRoleName).toList();
            var rows = secObjPrivilegeDao.findByObjectNames(List.of(SITE_ACCESS_PRIVACY)).stream()
                    .map(row -> new OscarRoleObjectPrivilege.PrivilegeRow(row.getId().getObjectName(),
                            row.getId().getRoleUserGroup(), row.getPrivilege(), row.getPriority()))
                    .toList();
            if (!OscarRoleObjectPrivilege.evaluateRows(rows, SITE_ACCESS_PRIVACY, providerNo, roles, false, "r")) {
                throw new SecurityException(OUT_OF_SCOPE);
            }
        }
    }

    /**
     * Returns the configured role names the actor is permitted to assign.
     *
     * <p>Only unrestricted super-administrators ({@code _admin w} and not site-scoped, see
     * {@link #isSiteScoped}) may assign {@code admin}, the configured super-root role,
     * or any role granting {@code _admin} or {@code _all}. An administrator without full
     * {@code _admin w} is further limited to roles whose grants on protected objects
     * ({@code _admin.*}, {@code _site_access_privacy}, {@code _team_access_privacy}) they hold
     * themselves, and never a role granting {@code _admin.userAdmin}. Deny ({@code o}) rows are
     * ignored: they only narrow the target's access.</p>
     *
     * @param actor LoggedInInfo the acting administrator
     * @return List&lt;String&gt; assignable role names in configured display order; never {@code null}
     */
    public List<String> assignableRoleNames(LoggedInInfo actor) {
        if (actor == null) {
            return Collections.emptyList();
        }
        List<SecRole> roles = secRoleDao.findAllOrderByRole();
        List<String> allRoleNames = new ArrayList<>();
        if (roles != null) {
            for (SecRole role : roles) {
                if (role != null && role.getName() != null) {
                    allRoleNames.add(role.getName());
                }
            }
        }

        boolean siteScoped = isSiteScoped(actor);
        List<String> filtered = AssignableRoles.filter(
                allRoleNames,
                siteScoped,
                IsPropertiesOn.isMultisitesEnable(),
                CarlosProperties.getInstance().getProperty(MULTIOFFICE_ADMIN_ROLE_PROP, ""));

        boolean fullAdmin = isFullAdmin(actor);
        if (fullAdmin && !siteScoped) {
            return filtered;
        }

        Set<String> privilegedGroupsLower = fullAdminGrantingGroups();
        // A site-scoped full administrator already holds _admin w, which every _admin.* page accepts,
        // so only a delegated administrator is held to the protected sub-object ceiling.
        Set<String> beyondDelegatedCeiling = fullAdmin && !siteScoped ? Collections.emptySet() : rolesBeyondDelegatedCeiling(actor);
        List<String> ceilingFiltered = new ArrayList<>(filtered.size());
        for (String roleName : filtered) {
            String trimmed = StringUtils.trimToNull(roleName);
            if (trimmed == null) {
                continue;
            }
            String roleLower = asciiLower(trimmed);
            if (ADMIN_ROLE_NAME.equals(roleLower) || privilegedGroupsLower.contains(roleLower)
                    || beyondDelegatedCeiling.contains(roleLower)) {
                continue;
            }
            ceilingFiltered.add(roleName);
        }
        return ceilingFiltered;
    }

    /**
     * Checks whether the actor may assign {@code roleName}.
     *
     * @param actor    LoggedInInfo the acting administrator
     * @param roleName String the candidate role name
     * @return boolean {@code true} when {@code roleName} is configured and within the actor's ceiling
     */
    public boolean mayAssignRole(LoggedInInfo actor, String roleName) {
        if (actor == null || StringUtils.isBlank(roleName)) {
            return false;
        }
        return assignableRoleNames(actor).contains(roleName);
    }

    /**
     * Checks whether the actor may replace or remove an assignment that already names {@code roleName}.
     *
     * <p>An unrestricted super-administrator may manage any existing assignment, including one whose
     * role is no longer configured in {@code secRole} or is stored in another letter case: those rows
     * exist in legacy data and only a super-administrator can clean them up. Every other administrator
     * may manage only assignments whose role they could assign, so a delegated or site-scoped
     * administrator cannot strip or rename an {@code admin}, super-root or other privileged role.</p>
     *
     * @param actor    LoggedInInfo the acting administrator
     * @param roleName String the role name stored on the existing assignment
     * @return boolean {@code true} when the actor may change or remove that assignment
     */
    public boolean mayManageExistingRole(LoggedInInfo actor, String roleName) {
        return isSuperAdmin(actor) || mayAssignRole(actor, roleName);
    }

    /**
     * Checks whether {@code roleUserGroup} names a privileged role or wildcard group
     * that only an unrestricted super-administrator may mutate in {@code secObjPrivilege}.
     *
     * @param roleUserGroup String the {@code secObjPrivilege.roleUserGroup} value
     * @return boolean {@code true} when modifying this group requires super-admin authority
     */
    public boolean isPrivilegedRoleGroup(String roleUserGroup) {
        String normalized = StringUtils.trimToNull(roleUserGroup);
        if (normalized == null) {
            return true;
        }
        String lower = asciiLower(normalized);
        if (ADMIN_ROLE_NAME.equals(lower) || PRINCIPAL_ROLE_GROUP.equals(lower)) {
            return true;
        }
        String superRoot = superRootRoleName();
        if (superRoot != null && asciiLower(superRoot).equals(lower)) {
            return true;
        }
        return fullAdminGrantingGroups().contains(lower);
    }

    /**
     * Checks whether {@code objectName} names a protected administrative or access-privacy
     * security object (or a malformed comma-delimited multi-object expression) that only
     * an unrestricted super-administrator may mutate.
     *
     * @param objectName String the {@code secObjPrivilege.objectName} value
     * @return boolean {@code true} when modifying this security object requires super-admin authority
     */
    public boolean isProtectedSecurityObject(String objectName) {
        String base = baseObjectName(objectName);
        if (base == null) {
            return true;
        }
        return ADMIN_SECURITY_OBJECT.equals(base)
                || base.startsWith(ADMIN_SECURITY_OBJECT + ".")
                || ALL_SECURITY_OBJECT.equals(base)
                || SITE_ACCESS_PRIVACY.equals(base)
                || TEAM_ACCESS_PRIVACY.equals(base)
                || Set.of("_hrm.administrator", "_cds_import", "_cds_export", "_demographicexport").contains(base);
    }

    /**
     * Checks whether the actor holds at least the requested privilege ceiling on {@code objectName}.
     *
     * <p>When {@code objectName} carries a {@code $} resource suffix (e.g. {@code _demographic$123}),
     * evaluates the actor's effective privilege through {@link SecurityInfoManager#hasPrivilegeReadOnly}
     * with the resource suffix so resource-specific overrides and {@code NORIGHTS} denies take
     * precedence without mutating session account-lock state.</p>
     *
     * @param actor      LoggedInInfo the acting administrator
     * @param objectName String the target security object name
     * @param privilege  String the requested privilege characters (e.g. {@code r}, {@code w}, {@code x}, {@code o})
     * @return boolean {@code true} when the actor dominates the requested privilege
     */
    public boolean hasPrivilegeCeilingFor(LoggedInInfo actor, String objectName, String privilege) {
        if (isSuperAdmin(actor)) {
            return true;
        }
        if (actor == null || isProtectedSecurityObject(objectName)) {
            return false;
        }
        return holdsEveryRight(actor, objectName, privilege);
    }

    /**
     * Checks whether the actor holds every right in {@code privilege} on {@code objectName}
     * (with any {@code $} resource suffix), ignoring deny ({@code o}) bits. Applies no
     * protected-object or super-admin rule of its own.
     */
    private boolean holdsEveryRight(LoggedInInfo actor, String objectName, String privilege) {
        String trimmedObj = StringUtils.trimToNull(objectName);
        if (trimmedObj == null || trimmedObj.indexOf(',') >= 0) {
            return false;
        }
        int dollarIdx = trimmedObj.indexOf('$');
        String baseObj = dollarIdx >= 0 ? trimmedObj.substring(0, dollarIdx).trim() : trimmedObj;
        String resourceSuffix = dollarIdx >= 0 ? trimmedObj.substring(dollarIdx + 1).trim() : null;
        if (baseObj.isEmpty() || (dollarIdx >= 0
                && (resourceSuffix == null || resourceSuffix.isEmpty() || resourceSuffix.indexOf('$') >= 0))) {
            return false;
        }

        String normalized = asciiLower(StringUtils.trimToEmpty(privilege)).replace("|", "");
        if (normalized.isEmpty()) {
            return false;
        }
        for (int i = 0; i < normalized.length(); i++) {
            char c = normalized.charAt(i);
            switch (c) {
                case 'o' -> {
                    // An explicit deny (NORIGHTS) only narrows access, so it needs no matching right.
                }
                case 'r', 'u', 'w', 'd' -> {
                    if (!actorHoldsRight(actor, baseObj, String.valueOf(c), resourceSuffix)) {
                        return false;
                    }
                }
                case 'x' -> {
                    if (!actorHoldsRight(actor, baseObj, SecurityInfoManager.READ, resourceSuffix)
                            || !actorHoldsRight(actor, baseObj, SecurityInfoManager.UPDATE, resourceSuffix)
                            || !actorHoldsRight(actor, baseObj, SecurityInfoManager.WRITE, resourceSuffix)
                            || !actorHoldsRight(actor, baseObj, SecurityInfoManager.DELETE, resourceSuffix)) {
                        return false;
                    }
                }
                default -> {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean actorHoldsRight(LoggedInInfo actor, String baseObj, String right, String resourceSuffix) {
        if (resourceSuffix != null) {
            return securityInfoManager.hasPrivilegeReadOnly(actor, baseObj, right, resourceSuffix);
        }
        return securityInfoManager.hasPrivilege(actor, baseObj, right, null);
    }

    /**
     * Checks whether a {@code secObjPrivilege.privilege} string grants any right
     * (as opposed to being empty or an explicit {@code o} / NORIGHTS denial).
     *
     * @param privilege String the stored privilege string
     * @return boolean {@code true} when at least one grant bit ({@code r}, {@code u}, {@code w}, {@code d}, {@code x}) is present
     */
    static boolean isGrantingPrivilege(String privilege) {
        if (privilege == null) {
            return false;
        }
        String normalized = asciiLower(privilege.trim());
        for (int i = 0; i < normalized.length(); i++) {
            char c = normalized.charAt(i);
            if (c == 'r' || c == 'u' || c == 'w' || c == 'd' || c == 'x') {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns the lower-cased role groups a delegated (non-full) administrator may not assign or
     * remove: those granting {@code _admin.userAdmin}, or any right on a protected sub-object
     * ({@code _admin.*}, {@code _site_access_privacy}, {@code _team_access_privacy}) the actor does
     * not hold. This is the same ceiling the privilege editor applies, read from the role's rows.
     */
    private Set<String> rolesBeyondDelegatedCeiling(LoggedInInfo actor) {
        Set<String> beyond = new HashSet<>();
        Map<String, Boolean> heldGrants = new HashMap<>();
        for (String pattern : PROTECTED_SUB_OBJECT_PATTERNS) {
            List<SecObjPrivilege> rows = secObjPrivilegeDao.findByObjectName(pattern);
            if (rows == null) {
                continue;
            }
            for (SecObjPrivilege row : rows) {
                if (row == null || row.getId() == null) {
                    continue;
                }
                String group = StringUtils.trimToNull(row.getId().getRoleUserGroup());
                String objectName = row.getId().getObjectName();
                if (group == null || !isGrantingPrivilege(row.getPrivilege()) || !isProtectedSecurityObject(objectName)) {
                    continue;
                }
                String objectLower = asciiLower(objectName.trim());
                boolean held = heldGrants.computeIfAbsent(objectLower + '|' + asciiLower(row.getPrivilege().trim()),
                        key -> !asciiLower(USER_ADMIN_SECURITY_OBJECT).equals(baseObjectName(objectName))
                                && holdsEveryRight(actor, objectName, row.getPrivilege()));
                if (!held) {
                    beyond.add(asciiLower(group));
                }
            }
        }
        return beyond;
    }

    private Set<String> fullAdminGrantingGroups() {
        List<SecObjPrivilege> rows = secObjPrivilegeDao.findByObjectNames(PRIVILEGED_ADMIN_OBJECTS);
        if (rows == null || rows.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> groups = new HashSet<>();
        for (SecObjPrivilege row : rows) {
            if (row == null || row.getId() == null) {
                continue;
            }
            String group = StringUtils.trimToNull(row.getId().getRoleUserGroup());
            if (group != null && isGrantingPrivilege(row.getPrivilege())) {
                groups.add(asciiLower(group));
            }
        }
        return groups;
    }

    private static String superRootRoleName() {
        return SuperRootRole.configuredName();
    }

    private static String baseObjectName(String objectName) {
        String trimmed = StringUtils.trimToNull(objectName);
        if (trimmed == null || trimmed.indexOf(',') >= 0) {
            return null;
        }
        int dollarIdx = trimmed.indexOf('$');
        String base = dollarIdx >= 0 ? trimmed.substring(0, dollarIdx).trim() : trimmed;
        return base.isEmpty() ? null : asciiLower(base);
    }

    /**
     * Lowercases ASCII {@code 'A'..'Z'} to {@code 'a'..'z'} without Unicode case-folding so
     * non-ASCII characters (such as Kelvin sign or dotted capital I) cannot fold into ASCII
     * security identifiers.
     *
     * @param value String input value (must not be {@code null})
     * @return String ASCII-lowercased string
     */
    static String asciiLower(String value) {
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            out.append(c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c);
        }
        return out.toString();
    }
}
