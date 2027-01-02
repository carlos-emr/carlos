/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.admin.web.ProviderPrivilegeViewModel.PrivilegeEntry;
import io.github.carlos_emr.carlos.admin.web.ProviderPrivilegeViewModel.ProviderOption;
import io.github.carlos_emr.carlos.admin.web.ProviderPrivilegeViewModel.RightOption;
import io.github.carlos_emr.carlos.admin.web.ProviderPrivilegeViewModel.SecurityObjectOption;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjectNameDao;
import io.github.carlos_emr.carlos.commn.dao.SecPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjectName;
import io.github.carlos_emr.carlos.commn.model.SecPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles scoped view data for {@code WEB-INF/jsp/admin/providerPrivilege.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class ProviderPrivilegeViewModelAssembler {

    private static final List<String> PRIORITIES = List.of("10", "9", "8", "7", "6", "5", "4", "3", "2", "1", "0");

    private final SecRoleDao secRoleDao;
    private final SecPrivilegeDao secPrivilegeDao;
    private final SecObjectNameDao secObjectNameDao;
    private final ProviderDataDao providerDataDao;
    private final SecObjPrivilegeDao secObjPrivilegeDao;
    private final UserAdminTargetValidator targetValidator;

    /**
     * Creates a new assembler.
     *
     * @param secRoleDao         SecRoleDao role catalogue DAO
     * @param secPrivilegeDao    SecPrivilegeDao privilege definition DAO
     * @param secObjectNameDao   SecObjectNameDao security object DAO
     * @param providerDataDao    ProviderDataDao provider directory DAO
     * @param secObjPrivilegeDao SecObjPrivilegeDao privilege grant DAO
     * @param targetValidator    UserAdminTargetValidator delegated-admin boundary validator
     */
    public ProviderPrivilegeViewModelAssembler(
            SecRoleDao secRoleDao,
            SecPrivilegeDao secPrivilegeDao,
            SecObjectNameDao secObjectNameDao,
            ProviderDataDao providerDataDao,
            SecObjPrivilegeDao secObjPrivilegeDao,
            UserAdminTargetValidator targetValidator) {
        this.secRoleDao = secRoleDao;
        this.secPrivilegeDao = secPrivilegeDao;
        this.secObjectNameDao = secObjectNameDao;
        this.providerDataDao = providerDataDao;
        this.secObjPrivilegeDao = secObjPrivilegeDao;
        this.targetValidator = targetValidator;
    }

    /**
     * Loads the scoped role, provider, security object, and privilege rows for the given filter keyword.
     *
     * @param loggedInInfo LoggedInInfo authenticated administrator
     * @param keywordParam String optional filter keyword matching a role prefix or object prefix
     * @return ProviderPrivilegeViewModel immutable page model
     */
    @Transactional(readOnly = true)
    public ProviderPrivilegeViewModel assemble(LoggedInInfo loggedInInfo, String keywordParam) {
        String keyword = keywordParam != null ? keywordParam : "";
        boolean isFullAdmin = targetValidator.isFullAdmin(loggedInInfo);
        boolean isSuperAdmin = targetValidator.isSuperAdmin(loggedInInfo);
        boolean isSiteScoped = targetValidator.isSiteScoped(loggedInInfo);

        List<SecRole> orderedRoles = nonNull(secRoleDao.findAllOrderByRole());
        Set<String> allRoleNames = new HashSet<>();
        for (SecRole role : orderedRoles) {
            allRoleNames.add(role.getName());
        }

        List<String> assignableRoles = loadAssignableRoles(loggedInInfo, isSuperAdmin, isSiteScoped, orderedRoles);
        List<RightOption> rights = loadRights();
        List<SecurityObjectOption> securityObjects = loadSecurityObjects(isSuperAdmin);
        List<ProviderOption> providers = loadProviders(loggedInInfo, isSuperAdmin);

        Map<String, String> providerDisplayNames = new HashMap<>();
        for (ProviderOption provider : providers) {
            providerDisplayNames.put(provider.providerNo(), provider.displayName());
        }

        List<PrivilegeEntry> entries = loadEntries(loggedInInfo, keyword, isFullAdmin, isSuperAdmin, isSiteScoped,
                allRoleNames, providerDisplayNames);

        return new ProviderPrivilegeViewModel(
                keyword,
                isFullAdmin,
                isSuperAdmin,
                rights,
                assignableRoles,
                providers,
                entries,
                securityObjects,
                PRIORITIES);
    }

    private List<String> loadAssignableRoles(
            LoggedInInfo loggedInInfo, boolean isSuperAdmin, boolean isSiteScoped, List<SecRole> orderedRoles) {
        List<String> roleNames = new ArrayList<>();
        if (isSuperAdmin) {
            for (SecRole role : orderedRoles) {
                roleNames.add(role.getName());
            }
        } else if (!isSiteScoped) {
            for (String assignableRole : nonNull(targetValidator.assignableRoleNames(loggedInInfo))) {
                if (!targetValidator.isPrivilegedRoleGroup(assignableRole)) {
                    roleNames.add(assignableRole);
                }
            }
        }
        return roleNames;
    }

    private List<RightOption> loadRights() {
        List<RightOption> rights = new ArrayList<>();
        boolean needsBreak = true;
        for (SecPrivilege privilege : nonNull(secPrivilegeDao.findAll())) {
            String code = privilege.getPrivilege() == null ? "" : privilege.getPrivilege();
            String description = privilege.getDescription() == null ? "" : privilege.getDescription();
            boolean startsNewLine = false;
            if (needsBreak && code.startsWith("o")) {
                startsNewLine = true;
                needsBreak = false;
            }
            rights.add(new RightOption(code, description.replaceAll("Only", "O"), description, startsNewLine));
        }
        return rights;
    }

    private List<SecurityObjectOption> loadSecurityObjects(boolean isSuperAdmin) {
        List<SecObjectName> objectEntities = nonNull(secObjectNameDao.findAll());
        Map<String, String> descriptionsById = new HashMap<>();
        Set<String> allowedIds = new LinkedHashSet<>();

        for (SecObjectName objectName : objectEntities) {
            String id = objectName.getId();
            if (id != null) {
                descriptionsById.put(id, objectName.getDescription());
                if (isSuperAdmin || !targetValidator.isProtectedSecurityObject(id)) {
                    allowedIds.add(id);
                }
            }
        }

        for (String objectName : nonNull(secObjectNameDao.findDistinctObjectNames())) {
            if (objectName != null && (isSuperAdmin || !targetValidator.isProtectedSecurityObject(objectName))) {
                allowedIds.add(objectName);
            }
        }

        List<SecurityObjectOption> options = new ArrayList<>();
        for (String objectName : allowedIds) {
            if (objectName.indexOf('$') >= 0) {
                continue;
            }
            String queueDescription = "";
            if (objectName.startsWith("_queue.")) {
                String raw = descriptionsById.get(objectName);
                if (raw != null && !"null".equalsIgnoreCase(raw) && !raw.trim().isEmpty()) {
                    queueDescription = "(" + raw + ")";
                }
            }
            options.add(new SecurityObjectOption(objectName, queueDescription));
        }
        return options;
    }

    private List<ProviderOption> loadProviders(LoggedInInfo loggedInInfo, boolean isSuperAdmin) {
        List<ProviderData> allProviders = nonNull(providerDataDao.findAllOrderByLastName());
        Set<String> allowedIds = null;
        if (!isSuperAdmin && !allProviders.isEmpty()) {
            List<String> candidateIds = new ArrayList<>(allProviders.size());
            for (ProviderData provider : allProviders) {
                candidateIds.add(provider.getId());
            }
            allowedIds = targetValidator.filterAdministrableProviderNos(loggedInInfo, candidateIds);
        }

        List<ProviderOption> options = new ArrayList<>();
        for (ProviderData provider : allProviders) {
            if (isSuperAdmin || (allowedIds != null && allowedIds.contains(provider.getId()))) {
                options.add(new ProviderOption(provider.getId(), provider.getLastName() + "," + provider.getFirstName()));
            }
        }
        return options;
    }

    private List<PrivilegeEntry> loadEntries(
            LoggedInInfo loggedInInfo,
            String keyword,
            boolean isFullAdmin,
            boolean isSuperAdmin,
            boolean isSiteScoped,
            Set<String> allRoleNames,
            Map<String, String> providerDisplayNames) {
        List<SecObjPrivilege> grants = (keyword.isEmpty() || allRoleNames.contains(keyword))
                ? nonNull(secObjPrivilegeDao.findByRoleUserGroup(keyword + "%"))
                : nonNull(secObjPrivilegeDao.findByObjectName(keyword + "%"));

        List<PrivilegeEntry> entries = new ArrayList<>();
        for (SecObjPrivilege grant : grants) {
            String rawRoleUser = grant.getId().getRoleUserGroup();
            String rawObjectName = grant.getId().getObjectName();
            boolean isGlobalRoleRow = allRoleNames.contains(rawRoleUser);
            if (!isSuperAdmin && !isGlobalRoleRow
                    && !UserAdminTargetValidator.PRINCIPAL_ROLE_GROUP.equals(rawRoleUser)
                    && !targetValidator.mayAdministerProvider(loggedInInfo, rawRoleUser)) {
                continue;
            }
            boolean canMutateRow = isFullAdmin && (isSuperAdmin
                    || (!targetValidator.isPrivilegedRoleGroup(rawRoleUser)
                            && !targetValidator.isProtectedSecurityObject(rawObjectName)
                            && (!isSiteScoped || !isGlobalRoleRow)));
            boolean editable = canMutateRow && !("admin".equals(rawRoleUser) && "_admin".equals(rawObjectName));
            String roleDisplayName = providerDisplayNames.getOrDefault(rawRoleUser, rawRoleUser);
            String privilege = grant.getPrivilege() == null ? "" : grant.getPrivilege();
            entries.add(new PrivilegeEntry(
                    rawRoleUser,
                    roleDisplayName,
                    rawObjectName,
                    privilege,
                    String.valueOf(grant.getPriority()),
                    editable));
        }
        return entries;
    }

    private static <T> List<T> nonNull(List<T> list) {
        return list == null ? List.of() : list;
    }
}
