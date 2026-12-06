/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.admin.support.AssignableRoles;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.commn.model.Site;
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
 *       rebind {@code Security.providerNo} or escalate via {@code secObjPrivilege}.</li>
 *   <li><strong>Multisite boundary ({@code multisites=on} and {@code _site_access_privacy r}):</strong>
 *       a site-scoped administrator may act only on providers, logins, site assignments, and group
 *       memberships sharing at least one active site with the actor, and may never administer or
 *       assign the configured super-root role ({@code multioffice.admin.role.name}).</li>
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
    public static final String MULTIOFFICE_ADMIN_ROLE_PROP = "multioffice.admin.role.name";

    private static final List<String> PRIVILEGED_ADMIN_OBJECTS = List.of(ADMIN_SECURITY_OBJECT, ALL_SECURITY_OBJECT);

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
     * @param actor LoggedInInfo the acting administrator
     * @return boolean {@code true} when multisites is enabled and {@code actor} holds {@code _site_access_privacy r}
     */
    public boolean isSiteScoped(LoggedInInfo actor) {
        return actor != null
                && IsPropertiesOn.isMultisitesEnable()
                && securityInfoManager.hasPrivilege(actor, SITE_ACCESS_PRIVACY, SecurityInfoManager.READ, null);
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
        List<Site> sites = siteDao.getActiveSitesByProviderNo(normalized);
        if (sites == null || sites.isEmpty()) {
            return Collections.emptySet();
        }
        Set<Integer> ids = new HashSet<>();
        for (Site site : sites) {
            if (site != null && site.getSiteId() != null) {
                ids.add(site.getSiteId());
            }
        }
        return Collections.unmodifiableSet(ids);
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
        Set<String> privilegedGroups = fullAdminGrantingGroups();
        if (privilegedGroups.contains(target)) {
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
            if (isBuiltInAdminRole(roleName) || privilegedGroups.contains(roleName)) {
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
        List<SecUserRole> roles = secUserRoleDao.getUserRoles(target);
        if (roles == null) {
            return false;
        }
        for (SecUserRole role : roles) {
            if (role != null
                    && Boolean.TRUE.equals(role.getActive())
                    && superRootRole.equals(StringUtils.trimToNull(role.getRoleName()))) {
                return true;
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
     * @return boolean {@code true} when the target is within both the actor's site scope and privilege ceiling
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
        if (target == null || target.startsWith("-")) {
            return false;
        }
        if (siteScoped) {
            if (!sharesActiveSiteWith(actor, target) || holdsSuperRootRole(target)) {
                return false;
            }
        }
        if (!fullAdmin && holdsFullAdminAuthority(target)) {
            return false;
        }
        return true;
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
                && !securityInfoManager.hasPrivilege(actor, "_admin.userAdmin", SecurityInfoManager.WRITE, null))) {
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
            if (current == null || !providerNo.equals(current.getProviderNo()) || !mayAssignRole(actor, current.getRoleName())) {
                throw new SecurityException(OUT_OF_SCOPE);
            }
            formerRole = current.getRoleName();
        }
        return save.apply(formerRole);
    }

    /**
     * Returns the configured role names the actor is permitted to assign.
     *
     * <p>Excludes {@code multioffice.admin.role.name} for multisite site-scoped administrators,
     * and excludes {@code admin} as well as any role granting {@code _admin} or {@code _all}
     * for callers lacking full {@code _admin w}.</p>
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

        boolean hasSitePrivacy = securityInfoManager.hasPrivilege(
                actor, SITE_ACCESS_PRIVACY, SecurityInfoManager.READ, null);
        List<String> filtered = AssignableRoles.filter(
                allRoleNames,
                hasSitePrivacy,
                IsPropertiesOn.isMultisitesEnable(),
                CarlosProperties.getInstance().getProperty(MULTIOFFICE_ADMIN_ROLE_PROP, ""));

        if (isFullAdmin(actor)) {
            return filtered;
        }

        Set<String> privilegedGroups = fullAdminGrantingGroups();
        List<String> ceilingFiltered = new ArrayList<>(filtered.size());
        for (String roleName : filtered) {
            String trimmed = StringUtils.trimToNull(roleName);
            if (trimmed == null || isBuiltInAdminRole(trimmed) || privilegedGroups.contains(trimmed)) {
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
        if (isBuiltInAdminRole(normalized) || PRINCIPAL_ROLE_GROUP.equals(normalized)) {
            return true;
        }
        String superRoot = superRootRoleName();
        if (superRoot != null && superRoot.equals(normalized)) {
            return true;
        }
        return fullAdminGrantingGroups().contains(normalized);
    }

    /**
     * Checks whether {@code objectName} names a protected administrative or access-privacy
     * security object that only an unrestricted super-administrator may mutate.
     *
     * @param objectName String the {@code secObjPrivilege.objectName} value
     * @return boolean {@code true} when modifying this security object requires super-admin authority
     */
    // FindSecBugs IMPROPER_UNICODE: security object names are case-folded with Locale.ROOT; locale-safe hardening tracked in #2496. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "security object names are case-folded with Locale.ROOT; locale-safe hardening tracked in #2496")
    public boolean isProtectedSecurityObject(String objectName) {
        String base = baseObjectName(objectName);
        if (base == null) {
            return true;
        }
        base = base.toLowerCase(Locale.ROOT);
        return ADMIN_SECURITY_OBJECT.equals(base)
                || base.startsWith(ADMIN_SECURITY_OBJECT + ".")
                || ALL_SECURITY_OBJECT.equals(base)
                || SITE_ACCESS_PRIVACY.equals(base)
                || TEAM_ACCESS_PRIVACY.equals(base);
    }

    /**
     * Checks whether the actor holds at least the requested privilege ceiling on {@code objectName}.
     *
     * @param actor      LoggedInInfo the acting administrator
     * @param objectName String the target security object name
     * @param privilege  String the requested privilege characters (e.g. {@code r}, {@code w}, {@code x}, {@code o})
     * @return boolean {@code true} when the actor dominates the requested privilege
     */
    // FindSecBugs IMPROPER_UNICODE: privilege strings are case-folded with Locale.ROOT; locale-safe hardening tracked in #2496. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "privilege strings are case-folded with Locale.ROOT; locale-safe hardening tracked in #2496")
    public boolean hasPrivilegeCeilingFor(LoggedInInfo actor, String objectName, String privilege) {
        if (isSuperAdmin(actor)) {
            return true;
        }
        if (actor == null || isProtectedSecurityObject(objectName)) {
            return false;
        }
        String base = baseObjectName(objectName);
        String object = objectName.trim();
        int separator = object.indexOf('$');
        String resource = separator < 0 ? null : StringUtils.trimToNull(object.substring(separator + 1));
        if (separator >= 0 && (resource == null || resource.contains("$"))) return false;
        String normalized = StringUtils.trimToEmpty(privilege).toLowerCase(Locale.ROOT).replace("|", "");
        if (normalized.isEmpty()) {
            return false;
        }
        for (int i = 0; i < normalized.length(); i++) {
            char c = normalized.charAt(i);
            switch (c) {
                case 'o' -> {
                    // Explicit deny (NORIGHTS) on a non-protected object does not escalate privileges.
                }
                case 'r', 'u', 'w', 'd' -> {
                    if (!securityInfoManager.hasPrivilegeReadOnly(actor, base, String.valueOf(c), resource)) {
                        return false;
                    }
                }
                case 'x' -> {
                    if (!securityInfoManager.hasPrivilegeReadOnly(actor, base, SecurityInfoManager.READ, resource)
                            || !securityInfoManager.hasPrivilegeReadOnly(actor, base, SecurityInfoManager.UPDATE, resource)
                            || !securityInfoManager.hasPrivilegeReadOnly(actor, base, SecurityInfoManager.WRITE, resource)
                            || !securityInfoManager.hasPrivilegeReadOnly(actor, base, SecurityInfoManager.DELETE, resource)) {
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
        String normalized = privilege.trim().toLowerCase(Locale.ROOT);
        for (int i = 0; i < normalized.length(); i++) {
            char c = normalized.charAt(i);
            if (c == 'r' || c == 'u' || c == 'w' || c == 'd' || c == 'x') {
                return true;
            }
        }
        return false;
    }

    private Set<String> fullAdminGrantingGroups() {
        List<SecObjPrivilege> rows = secObjPrivilegeDao.findByObjectNames(PRIVILEGED_ADMIN_OBJECTS);
        if (rows == null || rows.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> groups = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (SecObjPrivilege row : rows) {
            if (row == null || row.getId() == null) {
                continue;
            }
            String group = StringUtils.trimToNull(row.getId().getRoleUserGroup());
            if (group != null && isGrantingPrivilege(row.getPrivilege())) {
                groups.add(group);
            }
        }
        return groups;
    }

    // FindSecBugs IMPROPER_UNICODE: role names are case-folded with Locale.ROOT; locale-safe hardening tracked in #2496. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "role names are case-folded with Locale.ROOT; locale-safe hardening tracked in #2496")
    private static boolean isBuiltInAdminRole(String roleName) {
        return ADMIN_ROLE_NAME.equals(roleName.toLowerCase(Locale.ROOT));
    }

    private static String superRootRoleName() {
        return StringUtils.trimToNull(
                CarlosProperties.getInstance().getProperty(MULTIOFFICE_ADMIN_ROLE_PROP, ""));
    }

    private static String baseObjectName(String objectName) {
        String trimmed = StringUtils.trimToNull(objectName);
        if (trimmed == null) {
            return null;
        }
        int dollarIdx = trimmed.indexOf('$');
        String base = dollarIdx >= 0 ? trimmed.substring(0, dollarIdx).trim() : trimmed;
        return base.isEmpty() ? null : base;
    }
}
