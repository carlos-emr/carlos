/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Finds the login records whose user name or provider number begins with a keyword.
 *
 * @since 2026-12-31
 */
@Service
public class LoginSearchViewModelAssembler {

    private final SecurityDao logins;
    private final UserAdminTargetValidator scope;

    public LoginSearchViewModelAssembler(SecurityDao logins, UserAdminTargetValidator scope) {
        this.logins = logins;
        this.scope = scope;
    }

    /**
     * @param mode    {@code search_username} or {@code search_providerno}; with anything else all logins are listed
     * @param keyword the beginning of the name or number; {@code null} for every one
     */
    public LoginSearchViewModel assemble(LoggedInInfo user, String mode, String keyword) {
        return new LoginSearchViewModel(StringUtils.defaultString(keyword),
                inScope(user, find(StringUtils.defaultString(mode), StringUtils.trimToEmpty(keyword) + "%")).stream()
                        .map(login -> new LoginSearchViewModel.Login(login.getId(), login.getUserName(), login.getProviderNo()))
                        .toList());
    }

    private List<Security> find(String mode, String pattern) {
        return switch (mode) {
            case "search_providerno" -> logins.findByLikeProviderNo(pattern);
            case "search_username" -> logins.findByLikeUserName(pattern);
            default -> logins.findAllOrderBy("userName");
        };
    }

    /** Without the logins of the providers that this administrator may not administer. */
    private List<Security> inScope(LoggedInInfo user, List<Security> found) {
        if (scope.isSuperAdmin(user)) {
            return found;
        }
        Set<String> allowed = scope.filterAdministrableProviderNos(user, found.stream().map(Security::getProviderNo).toList());
        return found.stream().filter(login -> allowed.contains(login.getProviderNo())).toList();
    }
}
