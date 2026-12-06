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

import java.text.MessageFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.RecycleBinDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.RecycleBin;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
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

    /**
     * One privilege grant entry submitted by the Provider Privilege add form.
     *
     * @param objectName String target security object name
     * @param privilege  String concatenated privilege letters (e.g. {@code r}, {@code rw}, {@code x}, {@code o})
     * @param priority   String raw priority string from the form
     */
    public record PrivilegeGrant(String objectName, String privilege, String priority) {
    }

    private static final Logger logger = MiscUtils.getLogger();

    private final SecObjPrivilegeDao secObjPrivilegeDao;
    private final SecRoleDao secRoleDao;
    private final RecycleBinDao recycleBinDao;
    private final UserAdminTargetValidator targetValidator;

    /**
     * Creates the service with Spring-injected DAO and validation collaborators.
     *
     * @param secObjPrivilegeDao SecObjPrivilegeDao security object privilege persistence DAO
     * @param secRoleDao         SecRoleDao security role lookup DAO
     * @param recycleBinDao      RecycleBinDao archive DAO for update and delete snapshots
     * @param targetValidator    UserAdminTargetValidator shared privilege-ceiling and site-scope validator
     */
    @Autowired
    public ProviderPrivilegeService(SecObjPrivilegeDao secObjPrivilegeDao,
                                    SecRoleDao secRoleDao,
                                    RecycleBinDao recycleBinDao,
                                    UserAdminTargetValidator targetValidator) {
        this.secObjPrivilegeDao = secObjPrivilegeDao;
        this.secRoleDao = secRoleDao;
        this.recycleBinDao = recycleBinDao;
        this.targetValidator = targetValidator;
    }

    /**
     * Persists one or more new {@code secObjPrivilege} rows for {@code roleUserGroup}.
     *
     * @param actor         LoggedInInfo the authenticated administrator
     * @param roleUserGroup String target role name or provider number
     * @param grants        List&lt;PrivilegeGrant&gt; privilege rows to create
     * @param remoteIp      String client IP address for audit logging
     * @param locale        Locale locale used to format status messages
     * @return String HTML-safe status message describing the created entries
     * @throws SecurityException when the caller lacks {@code _admin w} or attempts an out-of-scope / escalated grant
     */
    public String addPrivileges(LoggedInInfo actor,
                                String roleUserGroup,
                                List<PrivilegeGrant> grants,
                                String remoteIp,
                                Locale locale) {
        requireAdminWrite(actor);
        String targetGroup = StringUtils.trimToEmpty(roleUserGroup);
        if (targetGroup.isEmpty() || grants == null || grants.isEmpty()) {
            return "";
        }

        // Validate every entry before persisting any row so a mixed batch fails atomically.
        for (PrivilegeGrant grant : grants) {
            if (grant == null) {
                continue;
            }
            String objectName = StringUtils.trimToEmpty(grant.objectName());
            if (objectName.isEmpty()) {
                continue;
            }
            validateMutationScope(actor, targetGroup, objectName, grant.privilege(), true);
        }

        ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", locale != null ? locale : Locale.getDefault());
        String actorProviderNo = actor.getLoggedInProviderNo();
        StringBuilder msg = new StringBuilder();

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
            boolean failed = secObjPrivilegeDao.find(pk) != null;
            if (!failed) {
                SecObjPrivilege sop = new SecObjPrivilege();
                sop.setId(pk);
                sop.setPrivilege(privilege);
                sop.setPriority(priority);
                sop.setProviderNo(actorProviderNo);

                try {
                    secObjPrivilegeDao.persist(sop);
                } catch (DataIntegrityViolationException divEx) {
                    failed = true;
                    logger.warn("Duplicate or invalid secObjPrivilege grant rejected for object {}", objectName);
                }
            }
            if (failed) {
                msg.append(MessageFormat.format(
                        bundle.getString("admin.providerPrivilege.msgUpdateFailed"),
                        encodedGroup,
                        encodedObject,
                        SafeEncode.forHtml(privilege)));
            } else {
                msg.append(MessageFormat.format(
                        bundle.getString("admin.providerPrivilege.msgAdded"),
                        encodedGroup,
                        encodedObject,
                        SafeEncode.forHtml(privilege)));
                LogAction.addLog(actorProviderNo, LogConst.ADD, LogConst.CON_PRIVILEGE,
                        targetGroup + "|" + objectName + "|" + privilege, remoteIp);
            }
        }
        return msg.toString();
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
     * @return String HTML-safe status message describing the update outcome
     * @throws SecurityException when the caller lacks {@code _admin w} or attempts an out-of-scope / escalated update
     */
    public String updatePrivilege(LoggedInInfo actor,
                                  String roleUserGroup,
                                  String objectName,
                                  String newPrivilege,
                                  String newPriority,
                                  String remoteIp,
                                  Locale locale) {
        requireAdminWrite(actor);
        String targetGroup = StringUtils.trimToEmpty(roleUserGroup);
        String targetObject = StringUtils.trimToEmpty(objectName);
        String privilege = StringUtils.trimToEmpty(newPrivilege);
        validateMutationScope(actor, targetGroup, targetObject, privilege, true);

        ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", locale != null ? locale : Locale.getDefault());
        String encodedGroup = SafeEncode.forHtmlContent(targetGroup);
        String encodedObject = SafeEncode.forHtmlContent(targetObject);
        String actorProviderNo = actor.getLoggedInProviderNo();

        SecObjPrivilege sop = secObjPrivilegeDao.find(new SecObjPrivilegePrimaryKey(targetGroup, targetObject));
        if (sop == null) {
            return MessageFormat.format(
                    bundle.getString("admin.providerPrivilege.msgUpdateFailed"),
                    encodedGroup,
                    encodedObject,
                    SafeEncode.forHtml(privilege));
        }

        String oldPrivilege = StringUtils.trimToEmpty(sop.getPrivilege());
        requireFullCeilingToModifyDenyRow(actor, targetObject, oldPrivilege);

        archiveToRecycleBin(actorProviderNo, sop);

        sop.setProviderNo(actorProviderNo);
        sop.setPrivilege(privilege);
        sop.setPriority(parsePriority(newPriority));
        secObjPrivilegeDao.merge(sop);

        LogAction.addLog(actorProviderNo, LogConst.UPDATE, LogConst.CON_PRIVILEGE,
                targetGroup + "|" + targetObject + "|" + privilege, remoteIp);
        return MessageFormat.format(
                bundle.getString("admin.providerPrivilege.msgUpdated"),
                encodedGroup,
                encodedObject,
                SafeEncode.forHtml(privilege));
    }

    /**
     * Deletes an existing {@code secObjPrivilege} row after archiving its values to {@code RecycleBin}.
     *
     * @param actor         LoggedInInfo the authenticated administrator
     * @param roleUserGroup String target role name or provider number
     * @param objectName    String target security object name
     * @param remoteIp      String client IP address for audit logging
     * @param locale        Locale locale used to format status messages
     * @return String HTML-safe status message describing the deletion outcome
     * @throws SecurityException when the caller lacks {@code _admin w} or attempts an out-of-scope / protected deletion
     */
    public String deletePrivilege(LoggedInInfo actor,
                                  String roleUserGroup,
                                  String objectName,
                                  String remoteIp,
                                  Locale locale) {
        requireAdminWrite(actor);
        String targetGroup = StringUtils.trimToEmpty(roleUserGroup);
        String targetObject = StringUtils.trimToEmpty(objectName);
        validateMutationScope(actor, targetGroup, targetObject, null, false);

        ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", locale != null ? locale : Locale.getDefault());
        String encodedGroup = SafeEncode.forHtmlContent(targetGroup);
        String encodedObject = SafeEncode.forHtmlContent(targetObject);
        String actorProviderNo = actor.getLoggedInProviderNo();

        SecObjPrivilege sop = secObjPrivilegeDao.find(new SecObjPrivilegePrimaryKey(targetGroup, targetObject));
        if (sop == null) {
            return MessageFormat.format(
                    bundle.getString("admin.providerPrivilege.msgDeleteFailed"),
                    encodedGroup,
                    encodedObject,
                    "");
        }

        String oldPrivilege = StringUtils.trimToEmpty(sop.getPrivilege());
        requireFullCeilingToModifyDenyRow(actor, targetObject, oldPrivilege);
        secObjPrivilegeDao.remove(sop.getId());
        archiveToRecycleBin(actorProviderNo, sop);

        LogAction.addLog(actorProviderNo, LogConst.DELETE, LogConst.CON_PRIVILEGE,
                targetGroup + "|" + targetObject, remoteIp);
        return MessageFormat.format(
                bundle.getString("admin.providerPrivilege.msgDeleted"),
                encodedGroup,
                encodedObject,
                SafeEncode.forHtml(oldPrivilege));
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
            if (!targetValidator.mayAssignRole(actor, roleUserGroup)) {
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
     * Modifying or deleting an explicit deny ({@code o} / NORIGHTS) can unmask an underlying
     * lower-priority grant. Require super-admin or full object ceiling ({@code x}) before
     * allowing a deny row to be updated or removed.
     */
    private void requireFullCeilingToModifyDenyRow(LoggedInInfo actor, String targetObject, String oldPrivilege) {
        if (!targetValidator.isSuperAdmin(actor)
                && oldPrivilege.toLowerCase(Locale.ROOT).contains("o")
                && !targetValidator.hasPrivilegeCeilingFor(actor, targetObject, "x")) {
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
