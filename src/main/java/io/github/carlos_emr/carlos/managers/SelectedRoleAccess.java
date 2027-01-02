/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege.PrivilegeRow;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

/** The additional check of pages that select their roles from the signed-in session. */
@Service
public final class SelectedRoleAccess {
    private final SecurityInfoManager security;
    private final SecObjPrivilegeDao privileges;

    public SelectedRoleAccess(SecurityInfoManager security, SecObjPrivilegeDao privileges) {
        this.security = security;
        this.privileges = privileges;
    }

    /**
     * Checks one general object as a role tag with the session's userrole and user attributes does.
     * Only selected roles still held can grant the right. Individual rules use the authenticated provider.
     */
    public boolean allows(LoggedInInfo user, String sessionRoles, String sessionUser, String object, String right) {
        String provider = user == null ? null : user.getLoggedInProviderNo();
        if (StringUtils.isBlank(provider)) {
            return false;
        }
        Set<String> selected = OscarRoleObjectPrivilege.parseRoleSet(sessionRoles + "," + sessionUser);
        List<String> roles = OscarRoleObjectPrivilege.resolveActiveRoleNames(security, user).stream()
                .filter(role -> selected.contains(OscarRoleObjectPrivilege.normalizeRole(role))).toList();
        String group = OscarRoleObjectPrivilege.providerGroup(security, provider);
        List<PrivilegeRow> rows = privileges.findByObjectNames(List.of(object)).stream()
                .map(OscarRoleObjectPrivilege::toPrivilegeRow).toList();
        return OscarRoleObjectPrivilege.evaluateRows(rows, object, group, roles, false, right);
    }
}
