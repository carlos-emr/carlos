// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
package io.github.carlos_emr.carlos.managers;

import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.SecObjectNameDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;

/** Keeps provider numbers out of the shared role and security object namespaces. */
@Service
public class ProviderNumberValidator {
    private static final Pattern NEW_NUMBER = Pattern.compile("[1-9][0-9]{0,5}");
    private static final Pattern EXISTING_NUMBER = Pattern.compile("[A-Za-z0-9]{1,6}");

    private final SecRoleDao roles;
    private final SecObjectNameDao objects;

    public ProviderNumberValidator(SecRoleDao roles, SecObjectNameDao objects) {
        this.roles = roles;
        this.objects = objects;
    }

    /** Check the final number, including one allocated by automatic numbering. */
    public boolean isValid(String number) {
        return number != null && NEW_NUMBER.matcher(number).matches() && isAvailable(number);
    }

    /** An unchanged legacy identifier can contain letters or leading zeros. */
    public boolean isValidExisting(String number) {
        return number != null && EXISTING_NUMBER.matcher(number).matches() && isAvailable(number);
    }

    private boolean isAvailable(String number) {
        String normalized = OscarRoleObjectPrivilege.normalizeRole(number);
        return !isRoleName(roles, normalized) && objects.findDistinctObjectNames().stream()
                .map(OscarRoleObjectPrivilege::normalizeRole).noneMatch(normalized::equals);
    }

    // Match exactly as the privilege evaluator does, including padded names and ASCII case.
    static boolean isRoleName(SecRoleDao roles, String normalized) {
        return OscarRoleObjectPrivilege.isSyntheticPseudoRole(normalized) || roles.findAllNames().stream()
                .map(OscarRoleObjectPrivilege::normalizeRole).anyMatch(normalized::equals);
    }
}
