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
package io.github.carlos_emr.carlos.integration.dhdr.dto;

import io.github.carlos_emr.carlos.integration.cms.model.CmsContextLog;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrTransactionLog;

import java.util.Map;
import java.util.Objects;

/**
 * The two lists of the transaction log page (DHDR15.01, CM07.01, OAG04.01): DHDR interactions
 * and Context Management interactions, each paged on its own, with the users' names.
 *
 * @param dhdr      DhdrAuditPage&lt;DhdrTransactionLog&gt; the DHDR interactions
 * @param cms       DhdrAuditPage&lt;CmsContextLog&gt; the Context Management interactions
 * @param userNames Map&lt;String, String&gt; each listed user's first and last name by provider
 *                  number; a user with no name on file is absent
 * @since 2026-12-08
 */
public record DhdrTransactionLogPages(
        DhdrAuditPage<DhdrTransactionLog> dhdr,
        DhdrAuditPage<CmsContextLog> cms,
        Map<String, String> userNames) {

    /** Requires both pages and copies the names. */
    public DhdrTransactionLogPages {
        Objects.requireNonNull(dhdr, "dhdr");
        Objects.requireNonNull(cms, "cms");
        userNames = userNames == null ? Map.of() : Map.copyOf(userNames);
    }
}
