/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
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

import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.TreeSet;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.commn.dao.RecycleBinDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.RecycleBin;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * Service handling {@code secObjPrivilege} create, update, and delete mutations
 * previously embedded in {@code providerPrivilege.jsp} scriptlets.
 *
 * <p>Enforces full {@code _admin w} privilege on every write operation (rejecting
 * delegated {@code _admin.userAdmin w} callers lacking {@code _admin w}), and for
 * non-super-admins (such as multisite site-scoped administrators) enforces strict
 * privilege-ceiling, protected-object ({@code _admin}, {@code _all},
 * {@code _site_access_privacy}, {@code _team_access_privacy}), protected-role
 * ({@code admin}, {@code _principal}, super-root), and shared-site boundaries.</p>
 *
 * @since 2026-12-06
 */
@Service
@Transactional
public class ProviderPrivilegeService {

    private static final String OSCAR_RESOURCES = "oscarResources";

    /**
     * One privilege grant entry submitted by the Provider Privilege add form.
     *
     * @param objectName String target security object name
     * @param privilege  String concatenated privilege letters (e.g. {@code r}, {@code rw}, {@code x}, {@code o})
     * @param priority   String raw priority string from the form
     */
    public record PrivilegeGrant(String objectName, String privilege, String priority) {
    }

    /**
     * What a privilege write said and whether it changed any row.
     *
     * @param message String HTML-safe status message for the page, possibly empty
     * @param changed boolean {@code true} when at least one row was created, updated or deleted;
     *                {@code false} when the write was refused or found nothing to change
     */
    public record PrivilegeWriteResult(String message, boolean changed) {
    }

    private static final Logger logger = MiscUtils.getLogger();

    private final SecObjPrivilegeDao secObjPrivilegeDao;
    private final SecRoleDao secRoleDao;
    private final RecycleBinDao recycleBinDao;
    private final UserAdminTargetValidator targetValidator;
    private final SecUserRoleDao roleAssignments;
    private final SmartGrantRevocationCollaborator smartRevocation;

    /**
     * Creates the service with Spring-injected DAO and validation collaborators.
     *
     * @param secObjPrivilegeDao SecObjPrivilegeDao security object privilege persistence DAO
     * @param secRoleDao         SecRoleDao security role lookup DAO
     * @param recycleBinDao      RecycleBinDao archive DAO for update and delete snapshots
     * @param targetValidator    UserAdminTargetValidator shared privilege-ceiling and site-scope validator
     * @param roleAssignments    SecUserRoleDao role membership lookup
     * @param smartRevocation    SmartGrantRevocationCollaborator grant and launch withdrawal in the write transaction
     */
    @Autowired
    public ProviderPrivilegeService(SecObjPrivilegeDao secObjPrivilegeDao,
                                    SecRoleDao secRoleDao,
                                    RecycleBinDao recycleBinDao,
                                    UserAdminTargetValidator targetValidator,
                                    SecUserRoleDao roleAssignments,
                                    @Lazy SmartGrantRevocationCollaborator smartRevocation) {
        this.secObjPrivilegeDao = secObjPrivilegeDao;
        this.secRoleDao = secRoleDao;
        this.recycleBinDao = recycleBinDao;
        this.targetValidator = targetValidator;
        this.roleAssignments = roleAssignments;
        this.smartRevocation = smartRevocation;
    }

    /**
     * Persists one or more new {@code secObjPrivilege} rows for {@code roleUserGroup}.
     *
     * @param actor         LoggedInInfo the authenticated administrator
     * @param roleUserGroup String target role name or provider number
     * @param grants        List&lt;PrivilegeGrant&gt; privilege rows to create
     * @param remoteIp      String client IP address for audit logging
     * @param locale        Locale locale used to format status messages
     * @return PrivilegeWriteResult the status message describing the created entries, and whether
     *         any row was created
     * @throws SecurityException when the caller lacks {@code _admin w} or attempts an out-of-scope / escalated grant
     */
    public PrivilegeWriteResult addPrivileges(LoggedInInfo actor,
                                String roleUserGroup,
                                List<PrivilegeGrant> grants,
                                String remoteIp,
                                Locale locale) {
        secRoleDao.lockRoleAdministration();
        requireAdminWrite(actor);
        String targetGroup = StringUtils.trimToEmpty(roleUserGroup);
        if (targetGroup.isEmpty() || grants == null || grants.isEmpty()) {
            return new PrivilegeWriteResult("", false);
        }

        // Validate every entry before persisting any row so a mixed batch fails atomically.
        validateGrants(actor, targetGroup, grants);

        ResourceBundle bundle = ResourceBundle.getBundle(OSCAR_RESOURCES, locale != null ? locale : Locale.getDefault());
        String actorProviderNo = actor.getLoggedInProviderNo();
        StringBuilder msg = new StringBuilder();
        Set<SecObjPrivilegePrimaryKey> seenInBatch = new HashSet<>();
        List<String> created = new ArrayList<>();

        for (PrivilegeGrant grant : grants) {
            if (grant == null) {
                continue;
            }
            String objectName = StringUtils.trimToEmpty(grant.objectName());
            if (objectName.isEmpty()) {
                continue;
            }
            String privilege = StringUtils.trimToEmpty(grant.privilege());
            int priority = parsePriority(grant.priority());

            String encodedGroup = SafeEncode.forHtmlContent(targetGroup);
            String encodedObject = SafeEncode.forHtmlContent(objectName);

            SecObjPrivilegePrimaryKey pk = new SecObjPrivilegePrimaryKey(targetGroup, objectName);
            if (!seenInBatch.add(pk) || secObjPrivilegeDao.find(pk) != null) {
                logger.warn("Duplicate secObjPrivilege grant rejected for object {}", LogSafe.sanitize(objectName));
                msg.append(MessageFormat.format(
                        bundle.getString("admin.providerPrivilege.msgUpdateFailed"),
                        encodedGroup,
                        encodedObject,
                        SafeEncode.forHtml(privilege)));
                continue;
            }

            SecObjPrivilege sop = new SecObjPrivilege();
            sop.setId(pk);
            sop.setPrivilege(privilege);
            sop.setPriority(priority);
            sop.setProviderNo(actorProviderNo);

            secObjPrivilegeDao.persist(sop);
            created.add(objectName);
            msg.append(MessageFormat.format(
                    bundle.getString("admin.providerPrivilege.msgAdded"),
                    encodedGroup,
                    encodedObject,
                    SafeEncode.forHtml(privilege)));
            LogAction.addLogSynchronous(actorProviderNo, LogConst.ADD, LogConst.CON_PRIVILEGE,
                    targetGroup + "|" + objectName + "|" + privilege, remoteIp);
        }
        if (!created.isEmpty()) {
            revokeSmartGrants(targetGroup, created);
        }
        return new PrivilegeWriteResult(msg.toString(), !created.isEmpty());
    }

    private void validateGrants(LoggedInInfo actor, String targetGroup, List<PrivilegeGrant> grants) {
        for (PrivilegeGrant grant : grants) {
            String objectName = grant == null ? "" : StringUtils.trimToEmpty(grant.objectName());
            if (!objectName.isEmpty()) {
                validateMutationScope(actor, targetGroup, objectName, grant.privilege(), true);
            }
        }
    }

    /**
     * Updates an existing {@code secObjPrivilege} row after archiving its previous values to {@code RecycleBin}.
     *
     * @param actor         LoggedInInfo the authenticated administrator
     * @param roleUserGroup String target role name or provider number
     * @param objectName    String target security object name
     * @param newPrivilege  String replacement privilege string
     * @param newPriority   String replacement priority value
     * @param remoteIp      String client IP address for audit logging
     * @param locale        Locale locale used to format status messages
     * @return PrivilegeWriteResult the status message describing the update outcome, and whether
     *         the privilege or priority changed
     * @throws SecurityException when the caller lacks {@code _admin w} or attempts an out-of-scope / escalated update
     */
    public PrivilegeWriteResult updatePrivilege(LoggedInInfo actor,
                                  String roleUserGroup,
                                  String objectName,
                                  String newPrivilege,
                                  String newPriority,
                                  String remoteIp,
                                  Locale locale) {
        secRoleDao.lockRoleAdministration();
        requireAdminWrite(actor);
        String rawGroup = StringUtils.defaultString(roleUserGroup);
        String rawObject = StringUtils.defaultString(objectName);
        String targetGroup = rawGroup.trim();
        String targetObject = rawObject.trim();
        String privilege = StringUtils.trimToEmpty(newPrivilege);
        validateMutationScope(actor, targetGroup, targetObject, privilege, true);

        ResourceBundle bundle = ResourceBundle.getBundle(OSCAR_RESOURCES, locale != null ? locale : Locale.getDefault());
        String encodedGroup = SafeEncode.forHtmlContent(targetGroup);
        String encodedObject = SafeEncode.forHtmlContent(targetObject);
        String actorProviderNo = actor.getLoggedInProviderNo();

        SecObjPrivilege sop = findExistingPrivilege(rawGroup, rawObject, targetGroup, targetObject);
        if (sop == null) {
            return new PrivilegeWriteResult(MessageFormat.format(
                    bundle.getString("admin.providerPrivilege.msgUpdateFailed"),
                    encodedGroup,
                    encodedObject,
                    SafeEncode.forHtml(privilege)), false);
        }

        requireExistingRowCeiling(actor, targetObject, sop.getPrivilege());
        int priority = parsePriority(newPriority);
        String message = MessageFormat.format(bundle.getString("admin.providerPrivilege.msgUpdated"),
                encodedGroup, encodedObject, SafeEncode.forHtml(privilege));
        if (privilege.equals(sop.getPrivilege()) && priority == sop.getPriority()) {
            return new PrivilegeWriteResult(message, false);
        }
        archiveToRecycleBin(actorProviderNo, sop);

        sop.setProviderNo(actorProviderNo);
        sop.setPrivilege(privilege);
        sop.setPriority(priority);
        secObjPrivilegeDao.merge(sop);
        revokeSmartGrants(targetGroup, List.of(targetObject));

        LogAction.addLogSynchronous(actorProviderNo, LogConst.UPDATE, LogConst.CON_PRIVILEGE,
                targetGroup + "|" + targetObject + "|" + privilege, remoteIp);
        return new PrivilegeWriteResult(message, true);
    }

    /**
     * Deletes an existing {@code secObjPrivilege} row after archiving its values to {@code RecycleBin}.
     *
     * @param actor         LoggedInInfo the authenticated administrator
     * @param roleUserGroup String target role name or provider number
     * @param objectName    String target security object name
     * @param remoteIp      String client IP address for audit logging
     * @param locale        Locale locale used to format status messages
     * @return PrivilegeWriteResult the status message describing the deletion outcome, and whether
     *         the row was found and deleted
     * @throws SecurityException when the caller lacks {@code _admin w} or attempts an out-of-scope / protected deletion
     */
    public PrivilegeWriteResult deletePrivilege(LoggedInInfo actor,
                                  String roleUserGroup,
                                  String objectName,
                                  String remoteIp,
                                  Locale locale) {
        secRoleDao.lockRoleAdministration();
        requireAdminWrite(actor);
        String rawGroup = StringUtils.defaultString(roleUserGroup);
        String rawObject = StringUtils.defaultString(objectName);
        String targetGroup = rawGroup.trim();
        String targetObject = rawObject.trim();
        validateMutationScope(actor, targetGroup, targetObject, null, false);

        ResourceBundle bundle = ResourceBundle.getBundle(OSCAR_RESOURCES, locale != null ? locale : Locale.getDefault());
        String encodedGroup = SafeEncode.forHtmlContent(targetGroup);
        String encodedObject = SafeEncode.forHtmlContent(targetObject);
        String actorProviderNo = actor.getLoggedInProviderNo();

        SecObjPrivilege sop = findExistingPrivilege(rawGroup, rawObject, targetGroup, targetObject);
        if (sop == null) {
            return new PrivilegeWriteResult(MessageFormat.format(
                    bundle.getString("admin.providerPrivilege.msgDeleteFailed"),
                    encodedGroup,
                    encodedObject,
                    ""), false);
        }

        String oldPrivilege = StringUtils.trimToEmpty(sop.getPrivilege());
        requireExistingRowCeiling(actor, targetObject, oldPrivilege);
        secObjPrivilegeDao.remove(sop.getId());
        revokeSmartGrants(targetGroup, List.of(targetObject));
        archiveToRecycleBin(actorProviderNo, sop);

        LogAction.addLogSynchronous(actorProviderNo, LogConst.DELETE, LogConst.CON_PRIVILEGE,
                targetGroup + "|" + targetObject, remoteIp);
        return new PrivilegeWriteResult(MessageFormat.format(
                bundle.getString("admin.providerPrivilege.msgDeleted"),
                encodedGroup,
                encodedObject,
                SafeEncode.forHtml(oldPrivilege)), true);
    }

    // Resolve recipients and withdraw access before commit. Failures must roll the privilege
    // write back, including any withdrawals already made for other members of the same role.
    private void revokeSmartGrants(String targetGroup, List<String> changedObjects) {
        if (com.google.common.base.Ascii.equalsIgnoreCase(
                io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege.EVERYONE, targetGroup)) {
            Set<Integer> patients = new TreeSet<>();
            for (String objectName : changedObjects) {
                Integer patient = extractPatientScopeDemographicNo(objectName);
                if (patient == null) {
                    smartRevocation.revokeAll("GLOBAL_PRIVILEGE_CHANGED");
                    return;
                }
                patients.add(patient);
            }
            for (Integer patient : patients) {
                smartRevocation.revokeByDemographicNo(patient, "PATIENT_LOCKOUT_CHANGED");
            }
            return;
        }

        // roleUserGroup can name a provider directly or a role. Form batches in a stable order.
        Set<String> providers = new TreeSet<>();
        providers.add(targetGroup);
        for (SecUserRole holder : roleAssignments.getSecUserRolesByRoleName(targetGroup)) {
            if (holder != null && holder.getActive() && StringUtils.isNotBlank(holder.getProviderNo())) {
                providers.add(holder.getProviderNo().trim());
            }
        }
        smartRevocation.revokeByProviderNos(List.copyOf(providers), "PROVIDER_OR_ROLE_CHANGED");
    }

    private static Integer extractPatientScopeDemographicNo(String objectName) {
        int dollar = objectName.lastIndexOf('$');
        if (dollar <= 0) {
            return null;
        }
        String prefix = objectName.substring(0, dollar);
        if (!prefix.matches("^[A-Za-z0-9_.-]+$")) {
            return null;
        }
        String suffix = PatientRecordAccess.canonicalizePositiveDemographicNo(objectName.substring(dollar + 1));
        return suffix == null ? null : Integer.valueOf(suffix);
    }

    private SecObjPrivilege findExistingPrivilege(String rawGroup, String rawObject,
                                                  String trimmedGroup, String trimmedObject) {
        SecObjPrivilege exact = secObjPrivilegeDao.find(new SecObjPrivilegePrimaryKey(rawGroup, rawObject));
        if (exact != null || (rawGroup.equals(trimmedGroup) && rawObject.equals(trimmedObject))) {
            return exact;
        }
        return secObjPrivilegeDao.find(new SecObjPrivilegePrimaryKey(trimmedGroup, trimmedObject));
    }

    /**
     * Enforces full {@code _admin w} write authority for {@code secObjPrivilege} mutations.
     *
     * @param actor LoggedInInfo the acting administrator
     * @throws SecurityException when {@code actor} does not hold {@code _admin w}
     */
    public void requireAdminWrite(LoggedInInfo actor) {
        if (!targetValidator.isFullAdmin(actor)) {
            throw new SecurityException("missing required sec object (_admin)");
        }
    }

    private void validateMutationScope(LoggedInInfo actor,
                                       String roleUserGroup,
                                       String objectName,
                                       String privilege,
                                       boolean checkPrivilegeCeiling) {
        if (targetValidator.isSuperAdmin(actor)) {
            return;
        }
        if (targetValidator.isPrivilegedRoleGroup(roleUserGroup)
                || targetValidator.isProtectedSecurityObject(objectName)) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }
        boolean isConfiguredRole = secRoleDao.findByName(roleUserGroup) != null;
        if (isConfiguredRole) {
            // SecRole rows apply clinic-wide across all sites; multisite site-scoped admins
            // may manage per-provider privilege rows in their active sites only, not global roles.
            if (targetValidator.isSiteScoped(actor) || !targetValidator.mayAssignRole(actor, roleUserGroup)) {
                throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
            }
        } else if (!targetValidator.mayAdministerProvider(actor, roleUserGroup)) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }
        if (checkPrivilegeCeiling && !targetValidator.hasPrivilegeCeilingFor(actor, objectName, privilege)) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }
    }

    /**
     * Prevents a non-super-admin from deleting or overwriting an existing privilege row that
     * exceeds their own ceiling, or from unmasking underlying grants by altering/deleting an
     * explicit {@code o} (NORIGHTS) deny row without full {@code x} ceiling on the object.
     */
    private void requireExistingRowCeiling(LoggedInInfo actor, String targetObject, String existingPrivilege) {
        if (targetValidator.isSuperAdmin(actor)) {
            return;
        }
        String existing = StringUtils.trimToEmpty(existingPrivilege);
        if (UserAdminTargetValidator.asciiLower(existing).contains("o")) {
            if (!targetValidator.hasPrivilegeCeilingFor(actor, targetObject, "x")) {
                throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
            }
            return;
        }
        if (!existing.isEmpty() && !targetValidator.hasPrivilegeCeilingFor(actor, targetObject, existing)) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }
    }

    private void archiveToRecycleBin(String actorProviderNo, SecObjPrivilege sop) {
        String group = sop.getId().getRoleUserGroup();
        String obj = sop.getId().getObjectName();
        RecycleBin recycleBin = new RecycleBin();
        recycleBin.setProviderNo(actorProviderNo);
        recycleBin.setUpdateDateTime(new Date());
        recycleBin.setTableName("secObjPrivilege");
        recycleBin.setKeyword(group + "|" + obj);

        String xml = "<roleUserGroup>" + SafeEncode.forXmlContent(group) + "</roleUserGroup>"
                + "<objectName>" + SafeEncode.forXmlContent(obj) + "</objectName>"
                + "<privilege>" + SafeEncode.forXmlContent(sop.getPrivilege()) + "</privilege>"
                + "<priority>" + sop.getPriority() + "</priority>"
                + "<provider_no>" + SafeEncode.forXmlContent(sop.getProviderNo()) + "</provider_no>";
        recycleBin.setTableContent(xml);
        recycleBinDao.persist(recycleBin);
    }

    private static int parsePriority(String rawPriority) {
        String trimmed = StringUtils.trimToEmpty(rawPriority);
        if (trimmed.isEmpty()) {
            return 0;
        }
        try {
            return Integer.parseInt(trimmed);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
