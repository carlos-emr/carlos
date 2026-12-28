/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Names the CARLOS accounts behind the security numbers that the ONE ID tables hold, for the
 * administration pages. It needs no ONE ID setting, so it also works while those are damaged.
 *
 * @since 2026-12-25
 */
public class OneIdAccountNameResolver {

    private final SecurityDao securityDao;
    private final ProviderDao providerDao;

    public OneIdAccountNameResolver(SecurityDao securityDao, ProviderDao providerDao) {
        this.securityDao = Objects.requireNonNull(securityDao, "securityDao");
        this.providerDao = Objects.requireNonNull(providerDao, "providerDao");
    }

    /**
     * @param securityNos Collection&lt;Integer&gt; security numbers; {@code null} entries are left out
     * @return Map&lt;Integer, String&gt; "Last name, First name (login name)" for each number, or the
     *         number itself when the login has been deleted
     */
    public Map<Integer, String> describe(Collection<Integer> securityNos) {
        Map<Integer, String> names = new HashMap<>();
        securityNos.stream().filter(Objects::nonNull).distinct()
                .forEach(securityNo -> names.put(securityNo, describe(securityNo)));
        return names;
    }

    private String describe(Integer securityNo) {
        Security login = securityDao.find(securityNo);
        if (login == null) {
            return securityNo.toString();
        }
        Provider provider = providerDao.getProvider(login.getProviderNo());
        return (provider != null ? provider.getFormattedName() : login.getProviderNo())
                + " (" + login.getUserName() + ")";
    }

    /**
     * Reads what an administrator typed to name an account.
     *
     * @param typed String a login name, or the security number of a login that may be deleted by now
     * @return Optional&lt;Integer&gt; the security number, empty when there is no such login
     */
    public Optional<Integer> findSecurityNo(String typed) {
        String account = typed.trim();
        List<Security> logins = securityDao.findByUserName(account);
        if (!logins.isEmpty()) {
            return Optional.of(logins.getFirst().getSecurityNo());
        }
        try {
            return Optional.of(Integer.valueOf(account)).filter(securityNo -> securityNo > 0);
        } catch (NumberFormatException notANumber) {
            return Optional.empty();
        }
    }
}
